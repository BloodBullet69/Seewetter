//! News from the network: one text behind an https address, kept in a file.
//!
//! The fetching is done by a second, short-lived start of this program: `seewetter --fetch <file> <address>`. In the lake
//! itself the network parts of Windows would stay for good after the first fetch, more than 1 MB of them, and whatever
//! goes wrong in there would go wrong for the lake. The helper costs a quarter of a second of 2.5 MB once an hour.

use std::{
    env, ffi::c_void, fs, hash::{BuildHasher, Hasher, RandomState}, io, mem::size_of,
    os::windows::{io::AsRawHandle, process::CommandExt}, path::{Path, PathBuf}, process::{Child, Command, Stdio}, ptr::null_mut,
    sync::{Arc, OnceLock}, thread, time::{Duration, SystemTime},
};
use windows::{
    Win32::{
        Foundation::{HANDLE, HWND, LPARAM, WAIT_OBJECT_0, WPARAM},
        NetworkManagement::IpHelper::{CancelMibChangeNotify2, NotifyNetworkConnectivityHintChange},
        Networking::{WinHttp::*, WinSock::{NL_NETWORK_CONNECTIVITY_HINT, NetworkConnectivityLevelHintInternetAccess}},
        System::Threading::{BELOW_NORMAL_PRIORITY_CLASS, CREATE_NO_WINDOW, WaitForSingleObject},
        UI::WindowsAndMessaging::PostMessageW,
    },
    core::{Error, HSTRING, PCWSTR, w},
};

use crate::{conf, zone};

/// An answer older than this is due for a new one.
const HOUR: Duration = Duration::from_secs(60 * 60);
/// Waiting after the first, second, third and every further failure.
const PATIENCE: [Duration; 4] = [Duration::from_secs(60), Duration::from_secs(5 * 60), Duration::from_secs(15 * 60), HOUR];
/// Even good reasons do not lead to more than one attempt in this time: a network can come and go every second.
const PAUSE: Duration = Duration::from_secs(15);
/// After this the helper is stopped, whatever it waits for.
const LONGEST: Duration = Duration::from_secs(50);
/// A forecast has some twenty thousand letters; whatever is far longer is no forecast.
const MOST: usize = 1 << 20;
/// WINHTTP_DECOMPRESSION_FLAG_GZIP, which the bindings leave out.
const GZIP: u32 = 1;

/// Where to ring when something has happened: a window and the message it gets.
#[derive(Clone, Copy)]
pub struct Bell { window: isize, message: u32 }

impl Bell {
    /// A bell that posts `message` to `window`.
    pub fn new(window: HWND, message: u32) -> Bell { Bell { window: window.0 as isize, message } }

    fn ring(self) {
        // When the window is gone there is nobody left to tell.
        let _ = unsafe { PostMessageW(Some(HWND(self.window as *mut c_void)), self.message, WPARAM(0), LPARAM(0)) };
    }
}

/// One start of the helper. It writes into a file of its own: after a change of the place an older helper may still be under
/// way, and its answer must not replace the newer one. Whoever lets go of this last removes the file, if it is still there.
struct Attempt { file: PathBuf, /** Empty as long as the helper runs. */ good: OnceLock<bool> }

impl Drop for Attempt {
    fn drop(&mut self) { let _ = fs::remove_file(&self.file); }
}

/// An answer that has just come. Nobody knows yet whether it is of any use: say so with [`News::keep`].
pub struct Fresh { pub text: String, when: SystemTime, attempt: Arc<Attempt> }

impl Fresh {
    pub fn age(&self) -> Option<Duration> { since(self.when) }
}

/// One address, its last good answer, and when to ask again. Nothing here waits for the network or needs a timer of its own.
pub struct News {
    file: PathBuf,
    address: String,
    done: Bell,
    online: Bell,
    /// Under way, or ended and not settled yet.
    attempt: Option<Arc<Attempt>>,
    /// Number of the last attempt; gives its file a name.
    count: u32,
    /// When the last good answer came.
    got: Option<SystemTime>,
    tried: Option<SystemTime>,
    failures: usize,
    /// Stretches the waiting by up to a fifth, so that after a breakdown not all computers ask in the same second.
    shift: f32,
    watch: Option<Watch>,
}

impl News {
    /// News from `address`, kept in `file`. After every attempt `done` rings: then call [`News::settle`]. When the network
    /// is back after a failure `online` rings: then call [`News::nudge`].
    pub fn new(file: PathBuf, address: &str, done: Bell, online: Bell) -> News {
        sweep(&file);
        let mut news = News { file, address: String::new(), done, online, attempt: None, count: 0, got: None, tried: None, failures: 0, shift: chance(), watch: None };
        news.turn_to(address);
        news
    }

    /// Asks another address from now on, for example after a change of the place.
    pub fn turn_to(&mut self, address: &str) {
        if self.address == address { return; }
        self.address = address.into();
        // An answer still on its way belongs to the old address: nobody waits for it any more.
        (self.attempt, self.tried, self.failures) = (None, None, 0);
        self.got = read(&self.file, address).map(|(_, when)| when);
    }

    /// The last good answer, from the disk: one line for [`zone::read`], then the text. It is not kept here: take what you need and let it go.
    pub fn text(&self) -> Option<String> { read(&self.file, &self.address).map(|(text, _)| text) }

    /// How old the last good answer is.
    pub fn age(&self) -> Option<Duration> { self.got.and_then(since) }

    /// The answer on the disk is of no use: ask as if there were none.
    pub fn reject(&mut self) { self.got = None; }

    /// Whether a new answer is on its way.
    pub fn busy(&self) -> bool { self.attempt.is_some() }

    /// When to call [`News::tick`] again; None means that no timer is needed, because nobody is there to see the lake and nothing is under
    /// way. Costs nothing. Ask again after every other call and whenever the lake appears or disappears.
    pub fn due(&self, wanted: bool) -> Option<Duration> {
        if self.attempt.is_some() { return Some(LONGEST); }
        wanted.then(|| wait(self.age(), self.failures, self.tried.and_then(since), self.shift))
    }

    /// Fetches if it is time and the weather is `wanted`: somebody is there who sees the lake or may uncover it.
    pub fn tick(&mut self, wanted: bool) { if self.due(wanted) == Some(Duration::ZERO) { self.fetch(); } }

    /// Fetches now, however fresh the last answer is, unless it is already on its way.
    pub fn fetch(&mut self) { self.begin(helper); }

    /// As if a helper had just brought this answer.
    #[cfg(test)]
    pub fn pretend(&mut self, text: &str) {
        let attempt = Attempt { file: self.file.with_extension("99"), good: true.into() };
        conf::store(&attempt.file, &format!("{}\n0 3600\n{text}", self.address)).unwrap();
        self.attempt = Some(attempt.into());
    }

    /// Tests bring a helper that needs no network.
    fn begin(&mut self, helper: fn(&Path, &str) -> io::Result<()>) {
        if self.attempt.is_some() { return; }
        self.count += 1;
        let attempt = Arc::new(Attempt { file: self.file.with_extension(self.count.to_string()), good: OnceLock::new() });
        (self.attempt, self.tried) = (Some(attempt.clone()), Some(SystemTime::now()));
        let (work, address, done) = (attempt.clone(), self.address.clone(), self.done);
        // This thread only waits for the helper. Starting a program takes about 20 KB of stack, but a virus scanner that looks on
        // may take more; what is not used costs no memory.
        let thread = thread::Builder::new().stack_size(256 << 10).spawn(move || {
            let _ = work.good.set(helper(&work.file, &address).is_ok());
            done.ring();
        });
        if thread.is_err() { let _ = attempt.good.set(false); done.ring(); }
    }

    /// After `done` has rung: the new answer, if there is one.
    pub fn settle(&mut self) -> Option<Fresh> {
        // The bell may have been that of an attempt nobody waits for any more.
        let attempt = self.attempt.take_if(|attempt| attempt.good.get().is_some())?;
        (self.tried, self.shift) = (Some(SystemTime::now()), chance());
        if attempt.good.get() == Some(&true) && let Some((text, when)) = read(&attempt.file, &self.address) { return Some(Fresh { text, when, attempt }); }
        self.fail();
        None
    }

    /// What became of a new answer: a `good` one takes the place of the last one, any other counts as a failure.
    pub fn keep(&mut self, fresh: Fresh, good: bool) {
        if !good { return self.fail(); }
        // If the disk does not want it, the next start has an older one.
        let _ = fs::rename(&fresh.attempt.file, &self.file);
        (self.got, self.failures, self.watch) = (Some(fresh.when), 0, None);
    }

    fn fail(&mut self) {
        self.failures += 1;
        // Only somebody who waits for the network has to listen to it.
        if self.watch.is_none() { self.watch = Watch::new(self.online); }
    }

    /// The network is back or the computer woke up: past failures do not count any more. An answer that is fresh enough stays.
    pub fn nudge(&mut self) { self.failures = 0; }
}

/// Removes what helpers have left beside `file` that did not come to their end. Their files are called like it, but end with a number.
fn sweep(file: &Path) {
    let (Some(folder), Some(name)) = (file.parent(), file.file_stem().and_then(|name| name.to_str())) else { return };
    for entry in fs::read_dir(folder).into_iter().flatten().flatten() {
        let found = entry.file_name();
        let end = found.to_str().and_then(|found| found.strip_prefix(name)?.strip_prefix('.'));
        let number = |part: &str| !part.is_empty() && part.bytes().all(|sign| sign.is_ascii_digit());
        // The second number is that of a helper that was still writing.
        if end.is_some_and(|end| end.split('.').all(number)) { let _ = fs::remove_file(entry.path()); }
    }
}

/// What [`write`] has put into a file, and when, if it belongs to the address: one line for [`zone::read`], then the answer.
pub fn read(file: &Path, address: &str) -> Option<(String, SystemTime)> {
    let when = fs::metadata(file).ok()?.modified().ok()?;
    let all = fs::read_to_string(file).ok()?;
    let (first, text) = all.split_once('\n')?;
    (first == address).then(|| (text.into(), when))
}

/// Keeps an answer of the weather service in a file. One that ends in the middle must not take the place of a good one.
pub fn write(file: &Path, address: &str, answer: &str) -> io::Result<()> {
    if !whole(answer) { return Err(io::ErrorKind::InvalidData.into()); }
    conf::store(file, &format!("{address}\n{}\n{answer}", zone::line(answer, conf::now())))
}

/// Time until the next attempt.
fn wait(age: Option<Duration>, failures: usize, tried: Option<Duration>, shift: f32) -> Duration {
    let fresh = age.map_or(Duration::ZERO, |age| HOUR.saturating_sub(age));
    let pause = match failures { 0 => PAUSE, n => PATIENCE[n.min(PATIENCE.len()) - 1].mul_f32(1. + shift / 5.) };
    fresh.max(tried.map_or(Duration::ZERO, |tried| pause.saturating_sub(tried)))
}

/// Time since `then`. None when that lies in the future because somebody has set the clock: better ask once more than never.
fn since(then: SystemTime) -> Option<Duration> { SystemTime::now().duration_since(then).ok() }

/// Something between 0 and 1. Hash maps start with a random number, that is all the chance needed here.
fn chance() -> f32 { (RandomState::new().build_hasher().finish() >> 40) as f32 / (1 << 24) as f32 }

/// Gets to know of every helper; the lake sees to it that none outlives it, see `crew`.
pub static STARTED: OnceLock<fn(&Child)> = OnceLock::new();

/// Has `address` fetched into `file` by a second start of this program and waits for its end.
fn helper(file: &Path, address: &str) -> io::Result<()> {
    let child = Command::new(env::current_exe()?).arg("--fetch").arg(file).arg(address)
        .stdin(Stdio::null()).stdout(Stdio::null()).stderr(Stdio::null())
        .creation_flags((CREATE_NO_WINDOW | BELOW_NORMAL_PRIORITY_CLASS).0).spawn()?;
    if let Some(tell) = STARTED.get() { tell(&child); }
    finish(child, LONGEST)
}

/// Waits until `child` has done its work, but not longer than `limit`: then it is stopped.
fn finish(mut child: Child, limit: Duration) -> io::Result<()> {
    if unsafe { WaitForSingleObject(HANDLE(child.as_raw_handle()), limit.as_millis() as u32) } != WAIT_OBJECT_0 { child.kill()?; }
    if child.wait()?.success() { Ok(()) } else { Err(io::ErrorKind::Other.into()) }
}

/// The helper's side. Call this first in `main`: true means that this start was only for fetching and is done.
pub fn serve() -> bool {
    let mut args = env::args_os().skip(1);
    if args.next().is_none_or(|first| first != "--fetch") { return false; }
    let (Some(file), Some(address)) = (args.next(), args.next().and_then(|a| a.into_string().ok())) else { std::process::exit(2) };
    if get(&address).and_then(|answer| write(Path::new(&file), &address, &answer)).is_err() { std::process::exit(1); }
    true
}

/// Whether this looks like complete JSON; both weather services answer with an object or a list.
fn whole(text: &str) -> bool { matches!((text.trim_start().chars().next(), text.trim_end().chars().last()), (Some('{'), Some('}')) | (Some('['), Some(']'))) }

/// A WinHTTP handle.
struct Net(*mut c_void);

impl Net {
    fn new(handle: *mut c_void) -> windows::core::Result<Net> { if handle.is_null() { Err(Error::from_thread()) } else { Ok(Net(handle)) } }
}

impl Drop for Net {
    fn drop(&mut self) { let _ = unsafe { WinHttpCloseHandle(self.0) }; }
}

/// The text behind an https address. Blocks for up to about a minute and leaves the network parts of Windows in the process:
/// meant for the helper and for the settings program, not for the lake.
pub fn get(address: &str) -> io::Result<String> {
    let (host, path) = address.strip_prefix("https://").and_then(|rest| rest.split_at_checked(rest.find('/')?)).ok_or(io::ErrorKind::InvalidInput)?;
    unsafe {
        let session = Net::new(WinHttpOpen(w!("Seewetter"), WINHTTP_ACCESS_TYPE_AUTOMATIC_PROXY, None, None, 0))?;
        WinHttpSetTimeouts(session.0, 10_000, 10_000, 10_000, 15_000)?;
        // Only gzip: Windows cannot read the deflate of open-meteo.com and gives up. Without gzip the answer is just longer.
        let _ = WinHttpSetOption(Some(session.0), WINHTTP_OPTION_DECOMPRESSION, Some(&GZIP.to_ne_bytes()));
        let connection = Net::new(WinHttpConnect(session.0, &HSTRING::from(host), 443, 0))?;
        let request = Net::new(WinHttpOpenRequest(connection.0, w!("GET"), &HSTRING::from(path), None, None, null_mut(), WINHTTP_FLAG_SECURE))?;
        WinHttpSendRequest(request.0, None, None, 0, 0, 0)?;
        WinHttpReceiveResponse(request.0, null_mut())?;
        let (mut status, mut size) = (0u32, size_of::<u32>() as u32);
        WinHttpQueryHeaders(request.0, WINHTTP_QUERY_STATUS_CODE | WINHTTP_QUERY_FLAG_NUMBER, PCWSTR::null(), Some(&mut status as *mut _ as _), &mut size, null_mut())?;
        if status != 200 { return Err(io::Error::other(format!("HTTP {status}"))); }
        let (mut all, mut part) = (Vec::new(), [0u8; 8192]);
        loop {
            let mut read = 0;
            WinHttpReadData(request.0, part.as_mut_ptr() as _, part.len() as u32, &mut read)?;
            if read == 0 { break; }
            all.extend_from_slice(&part[..read as usize]);
            if all.len() > MOST { return Err(io::ErrorKind::FileTooLarge.into()); }
        }
        String::from_utf8(all).map_err(|_| io::ErrorKind::InvalidData.into())
    }
}

/// Rings when Windows can reach the internet again.
struct Watch { handle: HANDLE, bell: *mut Bell }

impl Watch {
    fn new(online: Bell) -> Option<Watch> {
        unsafe extern "system" fn changed(bell: *const c_void, hint: NL_NETWORK_CONNECTIVITY_HINT) {
            if hint.ConnectivityLevel == NetworkConnectivityLevelHintInternetAccess { unsafe { *(bell as *const Bell) }.ring(); }
        }
        let mut watch = Watch { handle: HANDLE::default(), bell: Box::into_raw(Box::new(online)) };
        let answer = unsafe { NotifyNetworkConnectivityHintChange(Some(changed), Some(watch.bell as _), 0, &mut watch.handle) };
        answer.is_ok().then_some(watch)
    }
}

impl Drop for Watch {
    fn drop(&mut self) {
        unsafe {
            // Comes back only when no call is under way any more, so the bell can go afterwards.
            if !self.handle.is_invalid() { let _ = CancelMibChangeNotify2(self.handle); }
            drop(Box::from_raw(self.bell));
        }
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    const S: Duration = Duration::from_secs(1);

    #[test]
    fn waits_as_long_as_it_should() {
        assert_eq!(wait(None, 0, None, 0.), Duration::ZERO);
        assert_eq!(wait(Some(20 * 60 * S), 0, None, 0.), 40 * 60 * S);
        assert_eq!(wait(Some(HOUR), 0, None, 0.), Duration::ZERO);
        // After failures, whatever the age says.
        assert_eq!([1, 2, 3, 4, 9].map(|n| wait(Some(2 * HOUR), n, Some(Duration::ZERO), 0.).as_secs()), [60, 300, 900, 3600, 3600]);
        assert_eq!(wait(None, 2, Some(200 * S), 1.).as_secs(), 160);
        // The network flickers: not more than one attempt in a quarter of a minute.
        assert_eq!(wait(None, 0, Some(5 * S), 0.), 10 * S);
        // A failure does not make a fresh answer old.
        assert_eq!(wait(Some(10 * 60 * S), 1, Some(300 * S), 0.), 50 * 60 * S);
    }

    /// News in a folder of their own, with bells nobody hears.
    fn news(test: &str, address: &str) -> (PathBuf, News) {
        let folder = env::temp_dir().join(format!("seewetter-news-{test}-{}", std::process::id()));
        let bell = Bell { window: 0, message: 0 };
        (folder.clone(), News::new(folder.join("forecast.json"), address, bell, bell))
    }

    /// Instead of the helper: answers after as many milliseconds as the address ends with.
    fn stand_in(file: &Path, address: &str) -> io::Result<()> {
        thread::sleep(Duration::from_millis(address.rsplit('/').next().unwrap().parse().unwrap()));
        conf::store(file, &format!("{address}\n{{}}"))
    }

    /// Waits until the current attempt has ended.
    fn settled(news: &mut News) -> Option<String> {
        while news.attempt.as_ref().is_some_and(|a| a.good.get().is_none()) { thread::sleep(S / 200); }
        let fresh = news.settle()?;
        let text = fresh.text.clone();
        news.keep(fresh, true);
        Some(text)
    }

    #[test]
    fn an_answer_the_lake_refuses_is_a_failure() {
        let (folder, mut news) = news("refused", "https://a/0");
        news.begin(stand_in);
        assert!(settled(&mut news).is_some());
        let kept = fs::read_to_string(&news.file).unwrap();
        news.begin(|file, address| conf::store(file, &format!("{address}\n{{\"other\":1}}")));
        while news.attempt.as_ref().unwrap().good.get().is_none() { thread::sleep(S / 200); }
        let fresh = news.settle().unwrap();
        assert!(fresh.text.contains("other") && !news.busy());
        news.keep(fresh, false);
        assert_eq!((news.failures, fs::read_to_string(&news.file).unwrap()), (1, kept));
        // One that is no good itself is as if it were not there, but no reason to ask without a pause.
        news.reject();
        assert!(news.due(true).unwrap() > 55 * S);
        thread::sleep(S / 10);
        assert_eq!(fs::read_dir(&folder).unwrap().count(), 1);
        fs::remove_dir_all(folder).unwrap();
    }

    #[test]
    fn a_start_removes_what_was_left() {
        let (folder, _) = news("left", "https://a/");
        fs::create_dir_all(&folder).unwrap();
        for name in ["forecast.json", "forecast.1", "forecast.12", "forecast.3.4711", "forecast.1a", "forecast", "forecast.", "settings.ini", "settings.ini.12"] { fs::write(folder.join(name), "x").unwrap(); }
        let _ = news("left", "https://a/");
        let mut left: Vec<_> = fs::read_dir(&folder).unwrap().map(|entry| entry.unwrap().file_name().into_string().unwrap()).collect();
        left.sort();
        // Windows takes the point at the end away.
        assert_eq!(left, ["forecast", "forecast.1a", "forecast.json", "settings.ini", "settings.ini.12"]);
        fs::remove_dir_all(folder).unwrap();
    }

    #[test]
    fn a_late_answer_for_the_old_place_does_no_harm() {
        // The old one comes after the new one, before it, or after it but before somebody has looked.
        for (old, new, look) in [("https://old/400", "https://new/50", 0), ("https://old/50", "https://new/300", 0), ("https://old/150", "https://new/50", 400)] {
            let (folder, mut news) = news("race", old);
            news.begin(stand_in);
            news.turn_to(new);
            news.begin(stand_in);
            // The bell of the old one means nothing.
            assert!(news.settle().is_none() && news.failures == 0);
            thread::sleep(Duration::from_millis(look));
            assert_eq!(settled(&mut news).as_deref(), Some("{}"));
            thread::sleep(S / 2);
            assert!(news.settle().is_none() && news.text().is_some() && news.due(true).unwrap() > 3590 * S);
            // Nothing is left of the old one.
            assert_eq!(fs::read_dir(&folder).unwrap().count(), 1);
            fs::remove_dir_all(folder).unwrap();
        }
    }

    #[test]
    fn a_failure_leaves_the_last_answer() {
        let (folder, mut news) = news("failure", "https://a/0");
        news.begin(stand_in);
        assert!(settled(&mut news).is_some());
        // No answer, half an attempt, and the late answer of a helper from an earlier start of the lake.
        let helpers: [fn(&Path, &str) -> io::Result<()>; 3] = [|_, _| Err(io::ErrorKind::Other.into()), |_, _| Ok(()), |file, _| conf::store(file, "https://b/0\n{}")];
        for (i, helper) in helpers.into_iter().enumerate() {
            news.begin(helper);
            assert!(settled(&mut news).is_none() && news.failures == i + 1 && news.text().is_some());
        }
        thread::sleep(S / 10);
        assert_eq!(fs::read_dir(&folder).unwrap().count(), 1);
        fs::remove_dir_all(folder).unwrap();
    }

    #[test]
    fn no_timer_while_nobody_is_there() {
        let (folder, mut news) = news("covered", "https://a/100");
        assert_eq!((news.due(false), news.due(true)), (None, Some(Duration::ZERO)));
        news.tick(false);
        assert!(news.attempt.is_none());
        // Under way: the bell will ring, whether somebody is there or not.
        news.begin(stand_in);
        assert_eq!((news.due(false), news.due(true)), (Some(LONGEST), Some(LONGEST)));
        settled(&mut news);
        assert!(news.due(false).is_none() && news.due(true).unwrap() > 3590 * S);
        fs::remove_dir_all(folder).unwrap();
    }

    #[test]
    fn an_answer_belongs_to_its_address() {
        let (folder, mut news) = news("address", "https://b/");
        let file = folder.join("forecast.json");
        conf::store(&file, "https://a/\n{\"x\":\n1}").unwrap();
        news.turn_to("https://a/");
        assert_eq!(news.text().as_deref(), Some("{\"x\":\n1}"));
        assert!(news.age().unwrap() < 5 * S && news.due(true).unwrap() > 3500 * S);
        news.turn_to("https://b/");
        assert!(news.text().is_none() && news.age().is_none() && news.due(true) == Some(Duration::ZERO));
        // Written in the future: the clock has been set back.
        fs::File::options().write(true).open(&file).unwrap().set_modified(SystemTime::now() + 5 * HOUR).unwrap();
        news.turn_to("https://a/");
        assert!(news.text().is_some() && news.due(true) == Some(Duration::ZERO));
        fs::write(&file, b"\xff\xfe\0").unwrap();
        assert!(news.text().is_none());
        fs::remove_dir_all(folder).unwrap();
    }

    #[test]
    fn knows_half_an_answer() {
        assert!(whole("{\"a\":1}\n") && whole(" [1]"));
        assert!(!whole("") && !whole("{\"a\":") && !whole("<html></html>"));
    }

    #[test]
    fn a_helper_that_hangs_is_stopped() {
        let ping = |times| Command::new("ping").args(["-n", times, "127.0.0.1"]).stdout(Stdio::null()).creation_flags(CREATE_NO_WINDOW.0).spawn().unwrap();
        let start = std::time::Instant::now();
        assert!(finish(ping("20"), S / 5).is_err() && start.elapsed() < 3 * S);
        assert!(finish(ping("1"), 10 * S).is_ok());
    }

    #[test]
    fn refuses_addresses_without_tls() {
        assert!(get("http://api.open-meteo.com/v1/forecast").is_err() && get("https://nothing").is_err() && get("").is_err());
    }

    #[test]
    fn chance_differs() { let all: Vec<f32> = (0..20).map(|_| chance()).collect(); assert!(all.iter().all(|c| (0. ..1.).contains(c)) && all.iter().any(|c| *c != all[0])); }
}
