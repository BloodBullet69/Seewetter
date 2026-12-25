//! The icon beside the clock with its menu, the one window that hears everything meant for the whole program, the start with
//! Windows, and that the program runs only once.

use std::{cell::{Cell, RefCell}, ffi::c_void, io, mem::size_of, path::Path, thread::sleep, time::{Duration, Instant}};
use windows::{
    Win32::{
        Foundation::*,
        System::{LibraryLoader::*, Power::RegisterSuspendResumeNotification, Registry::*, Threading::{CreateMutexW, OpenProcess, PROCESS_SYNCHRONIZE, WaitForSingleObject}},
        UI::{HiDpi::*, Input::Ime::ImmDisableIME, Shell::*, WindowsAndMessaging::*},
    },
    core::{HSTRING, PCSTR, PCWSTR, w},
};

/// Messages to the window. Fixed numbers, because other programs may send the first two; see README.md.
const OPEN: u32 = WM_APP + 1;
const CHANGED: u32 = WM_APP + 2;
/// For the bells of `news`: an attempt has ended.
pub const NEWS: u32 = WM_APP + 3;
/// For the bells of `news`: the network is back.
pub const ONLINE: u32 = WM_APP + 4;
const ICON: u32 = WM_APP + 5;
/// Number of the timer that asks a busy taskbar again.
const RETRY: usize = 0x5ee;

/// Class of the window; nobody else has it, so this is how other programs find it.
const CLASS: PCWSTR = w!("Seewetter.Control");
/// Enter or Space on the icon. Missing in the bindings.
const NIN_KEYSELECT: u32 = NIN_SELECT | NINF_KEY;
/// A second click or the second message of the Enter key within this time is the same wish.
const ONCE: Duration = Duration::from_millis(600);

/// What the program is asked to do, or told.
#[derive(Clone, Copy, Debug, PartialEq, Eq)]
pub enum Event {
    /// Open the settings: chosen in the menu, by a click on the icon, or by starting the program again.
    Open,
    /// Pause or go on.
    Pause,
    /// End the program. Also when Windows shuts down or an update wants it.
    Quit,
    /// The settings program has written the file.
    Changed,
    /// An attempt to fetch news has ended.
    News,
    /// The network is back.
    Online,
    /// The computer woke up. Some computers say it twice.
    Woke,
}

/// The words of the menu in the language of the user. An `&` marks the letter that chooses the entry.
#[derive(Clone, Debug, Default)]
pub struct Texts { pub open: String, pub pause: String, pub resume: String, pub quit: String }

/// Icon and window. Both go when this goes.
pub struct Tray { state: Box<State> }

struct State {
    window: Cell<HWND>,
    /// "The taskbar is new": after a restart of the Explorer, and when the scale of the main screen has changed.
    taskbar: u32,
    on: Box<dyn Fn(Event)>,
    texts: RefCell<Texts>,
    tip: RefCell<String>,
    paused: Cell<bool>,
    icon: Cell<HICON>,
    clicked: Cell<Option<Instant>>,
    tries: Cell<u32>,
}

impl Tray {
    /// Shows the icon. `on` is called in the message loop of this thread; it may call everything here, but must not drop the
    /// tray. Make this before any other window of the program.
    pub fn new(texts: Texts, tip: &str, paused: bool, on: impl Fn(Event) + 'static) -> windows::core::Result<Tray> {
        let state = Box::new(State {
            window: Default::default(), taskbar: unsafe { RegisterWindowMessageW(w!("TaskbarCreated")) }, on: Box::new(on), texts: texts.into(), tip: RefCell::new(tip.into()),
            paused: paused.into(), icon: Default::default(), clicked: None.into(), tries: 0.into(),
        });
        unsafe {
            // Nobody types here. Otherwise the first menu may bring in all the parts for writing Chinese and the like, up to 3 MB.
            let _ = ImmDisableIME(u32::MAX);
            let module: HINSTANCE = GetModuleHandleW(None)?.into();
            RegisterClassW(&WNDCLASSW { lpfnWndProc: Some(hear), hInstance: module, lpszClassName: CLASS, ..Default::default() });
            // Never visible, but no message-only window: those do not hear of a new taskbar or of waking up.
            let window = CreateWindowExW(WS_EX_TOOLWINDOW | WS_EX_NOACTIVATE, CLASS, w!("Seewetter"), WS_POPUP, 0, 0, 0, 0, None, None, Some(module), None)?;
            state.window.set(window);
            // Laptops that never sleep deeply tell only those who ask. Holds until the program ends.
            let _ = RegisterSuspendResumeNotification(HANDLE(window.0), DEVICE_NOTIFY_WINDOW_HANDLE);
            SetWindowLongPtrW(window, GWLP_USERDATA, &*state as *const State as isize);
        }
        state.show();
        Ok(Tray { state })
    }

    /// The window that hears for the whole program: ring here.
    pub fn window(&self) -> HWND { self.state.window.get() }

    /// What the icon says when the mouse rests on it and to screen readers: place, temperature and weather.
    pub fn say(&self, tip: &str) {
        if *self.state.tip.borrow() == tip { return; }
        self.state.tip.replace(tip.into());
        self.state.show();
    }

    /// Whether the menu offers to pause or to go on.
    pub fn set_paused(&self, paused: bool) { self.state.paused.set(paused); }

    /// Another language.
    pub fn set_texts(&self, texts: Texts) { self.state.texts.replace(texts); }
}

impl Drop for Tray {
    fn drop(&mut self) {
        unsafe {
            let _ = Shell_NotifyIconW(NIM_DELETE, &self.state.data());
            SetWindowLongPtrW(self.window(), GWLP_USERDATA, 0);
            let _ = DestroyWindow(self.window());
            if !self.state.icon.get().is_invalid() { let _ = DestroyIcon(self.state.icon.get()); }
        }
    }
}

impl State {
    /// The icon as Windows wants to be told about it.
    fn data(&self) -> NOTIFYICONDATAW {
        let mut data = NOTIFYICONDATAW {
            cbSize: size_of::<NOTIFYICONDATAW>() as u32, hWnd: self.window.get(), uID: 1, uFlags: NIF_MESSAGE | NIF_ICON | NIF_TIP | NIF_SHOWTIP,
            uCallbackMessage: ICON, hIcon: self.icon.get(), Anonymous: NOTIFYICONDATAW_0 { uVersion: NOTIFYICON_VERSION_4 }, ..Default::default()
        };
        // Room for 127 units and a zero; a letter of two units must not be cut in half.
        let mut at = 0;
        for letter in self.tip.borrow().chars() {
            if at + letter.len_utf16() > 127 { break; }
            at += letter.encode_utf16(&mut data.szTip[at..]).len();
        }
        data
    }

    /// Brings the icon up to date, or beside the clock if it is not there.
    fn show(&self) {
        if self.icon.get().is_invalid() { self.icon.set(icon(size()).unwrap_or_default()); }
        let data = self.data();
        let there = put(|what| unsafe { Shell_NotifyIconW(what, &data) }.as_bool());
        // Right after logging in the taskbar may be too busy to answer: ask again for a while.
        if there { self.tries.set(0); } else if self.tries.get() < 12 { self.tries.set(self.tries.get() + 1); unsafe { SetTimer(Some(self.window.get()), RETRY, 5000, None) }; }
    }

    /// Draws the icon anew: the taskbar may have another scale now.
    fn renew(&self) {
        let old = self.icon.take();
        self.show();
        if !old.is_invalid() { let _ = unsafe { DestroyIcon(old) }; }
    }

    /// What happens at the icon.
    fn touched(&self, event: u32, at: POINT) {
        match event {
            NIN_SELECT | NIN_KEYSELECT => {
                if self.clicked.replace(Some(Instant::now())).is_none_or(|then| then.elapsed() > ONCE) { (self.on)(Event::Open); }
            }
            WM_CONTEXTMENU => if let Some(event) = self.menu(at) { (self.on)(event); },
            _ => {}
        }
    }

    /// Shows the menu and waits for a choice; the lake moves on meanwhile.
    fn menu(&self, at: POINT) -> Option<Event> {
        let texts = self.texts.borrow().clone();
        let entries = [(Event::Open, &texts.open), (Event::Pause, if self.paused.get() { &texts.resume } else { &texts.pause }), (Event::Quit, &texts.quit)];
        unsafe {
            dark_menus();
            let menu = CreatePopupMenu().ok()?;
            for (i, (event, text)) in entries.iter().enumerate() {
                if *event == Event::Quit { let _ = AppendMenuW(menu, MF_SEPARATOR, 0, None); }
                let _ = AppendMenuW(menu, MF_STRING, i + 1, &HSTRING::from(text.as_str()));
            }
            // Bold: this is what a click on the icon does.
            let _ = SetMenuDefaultItem(menu, 1, 0);
            // Without the foreground the menu would not close when somebody clicks elsewhere, without the empty message not the
            // second time either. Both are old habits of Windows.
            let window = self.window.get();
            let _ = SetForegroundWindow(window);
            let side = if GetSystemMetrics(SM_MENUDROPALIGNMENT) == 0 { TPM_LEFTALIGN } else { TPM_RIGHTALIGN };
            let chosen = TrackPopupMenuEx(menu, (side | TPM_BOTTOMALIGN | TPM_RIGHTBUTTON | TPM_RETURNCMD).0, at.x, at.y, window, None).0;
            let _ = PostMessageW(Some(window), WM_NULL, WPARAM(0), LPARAM(0));
            let _ = DestroyMenu(menu);
            // Whoever came with the keyboard and changed their mind goes on where they were. Whoever clicked into another window
            // is there now and wants to stay.
            if chosen == 0 && GetForegroundWindow() == window { let _ = Shell_NotifyIconW(NIM_SETFOCUS, &self.data()); }
            entries.get((chosen as usize).wrapping_sub(1)).map(|entry| entry.0)
        }
    }
}

/// Brings the icon to the taskbar, which `tell` speaks to; false if it has to be tried again. The version comes every time: a
/// busy taskbar may add an icon and still answer too late, and an icon without the version is deaf to clicks.
fn put(tell: impl Fn(NOTIFY_ICON_MESSAGE) -> bool) -> bool { (tell(NIM_MODIFY) || tell(NIM_ADD)) && tell(NIM_SETVERSION) }

extern "system" fn hear(window: HWND, message: u32, w: WPARAM, l: LPARAM) -> LRESULT {
    // Alive as long as the window: `Tray` clears it before it lets go of either.
    let state = unsafe { (GetWindowLongPtrW(window, GWLP_USERDATA) as *const State).as_ref() };
    let Some(state) = state else { return unsafe { DefWindowProcW(window, message, w, l) } };
    let half = |all: usize, n: usize| (all >> (16 * n)) as u16;
    match message {
        ICON => state.touched(half(l.0 as usize, 0) as u32, POINT { x: half(w.0, 0) as i16 as i32, y: half(w.0, 1) as i16 as i32 }),
        OPEN => (state.on)(Event::Open),
        CHANGED => (state.on)(Event::Changed),
        NEWS => (state.on)(Event::News),
        ONLINE => (state.on)(Event::Online),
        WM_POWERBROADCAST if w.0 as u32 == PBT_APMRESUMEAUTOMATIC => (state.on)(Event::Woke),
        WM_CLOSE => (state.on)(Event::Quit),
        WM_ENDSESSION if w.0 != 0 => (state.on)(Event::Quit),
        WM_TIMER if w.0 == RETRY => { let _ = unsafe { KillTimer(Some(window), w.0) }; state.show(); }
        _ if message == state.taskbar => { state.tries.set(0); state.renew(); }
        _ => return unsafe { DefWindowProcW(window, message, w, l) },
    }
    LRESULT(if message == WM_POWERBROADCAST { 1 } else { 0 })
}

/// Lets the menu be dark when the programs of this user are. Windows has no official way for this; the function has had this
/// number since 2019 (Windows 10 1903), and if it should ever be gone the menu is light.
fn dark_menus() {
    const ALLOW_DARK: i32 = 1;
    unsafe {
        // Every program with a window has this library already.
        let Ok(theme) = GetModuleHandleW(w!("uxtheme.dll")) else { return };
        if let Some(set_preferred_app_mode) = GetProcAddress(theme, PCSTR(135 as _)) {
            let set: extern "system" fn(i32) -> i32 = std::mem::transmute(set_preferred_app_mode);
            set(ALLOW_DARK);
        }
    }
}

/// The colours of the picture on the icon of the app: firs, mountain, sky, sun.
const INK: [(u8, u32); 5] = [(b'.', 0), (b'#', 0xff281d29), (b'm', 0xff98424e), (b'o', 0xfff29b40), (b'y', 0xfffee39c)];

/// Mountain, sun and lake. One drawing for each usual size, because small pixel art cannot be scaled by halves.
const ART: [&[u8]; 3] = [
    b".oooooooooo.\
      oooooooyyyoo\
      ooomooyyyyyo\
      oommmoyyyyyo\
      oommmmyyyyyo\
      ommmmmmyyyoo\
      ommmmmmmoo#o\
      mm#mmmmmm###\
      m###mm#m####\
      mmmmmoyyyyoo\
      ommoomoyyyyo\
      .oooooyyyyo.",
    b".oooooooooooooo.\
      oooooooooyyyyooo\
      ooooomooyyyyyyoo\
      oooommoyyyyyyyyo\
      ooommmmyyyyyyyyo\
      oommmmmyyyyyyyyo\
      oommmmmmyyyyyyoo\
      ommmmmmmmyyyyo#o\
      ommmmmmmmmooo###\
      mm#mmmmmmmmm#m##\
      m###mmm#mmm#####\
      ################\
      mmmmmoomyyyyyyoo\
      ommoommoooyyyyyo\
      oommoooooyyyyyoo\
      .oooooooooyyyyo.",
    b".oooooooooooooooooo.\
      oooooooooooooooooooo\
      oooooooooooyyyyyoooo\
      oooooomoooyyyyyyyooo\
      ooooommmoyyyyyyyyyoo\
      oooommmmmyyyyyyyyyoo\
      ooommmmmmyyyyyyyyyoo\
      ooommmmmmmyyyyyyyooo\
      oommmmmmmmmyyyyyoo#o\
      ommmmmmmmmmmooooo##o\
      ommmmmmmmmmmmooo####\
      mm#mmmmmmmmmmmmmm##m\
      m###mmmmm#mmmmm#####\
      m###mmmm###mmm######\
      ####################\
      mmmmmmoommyyyyyyyyoo\
      ommmooommoooyyyyyyyo\
      oommmoooooyyyyyyyooo\
      oooooooooooyyyyyyyyo\
      .oooooooooooyyyyyyo.",
];

/// Width of the icon on the taskbar of the main screen, in pixels.
fn size() -> i32 {
    unsafe {
        let taskbar = FindWindowW(w!("Shell_TrayWnd"), None).unwrap_or_default();
        let dpi = match GetDpiForWindow(taskbar) { 0 => GetDpiForSystem(), dpi => dpi };
        GetSystemMetricsForDpi(SM_CXSMICON, dpi)
    }
}

/// The picture of the icon, `size` pixels wide, row by row: the drawing that fills it best, in whole steps and in the middle.
fn picture(size: usize) -> Vec<u32> {
    let side = |art: &[u8]| art.len().isqrt();
    let art = ART.into_iter().max_by_key(|art| size / side(art) * side(art)).unwrap_or(ART[0]);
    let (wide, step) = (side(art), (size / side(art)).max(1));
    let edge = size.saturating_sub(wide * step) / 2;
    let ink = |x: usize, y: usize| {
        let (x, y) = (x.checked_sub(edge)? / step, y.checked_sub(edge)? / step);
        let level = if x < wide { art.get(y * wide + x)? } else { return None };
        INK.iter().find(|(name, _)| name == level).map(|(_, colour)| *colour)
    };
    (0..size * size).map(|i| ink(i % size, i / size).unwrap_or(0)).collect()
}

/// The icon in this size.
fn icon(size: i32) -> windows::core::Result<HICON> {
    let side = size as usize;
    // An icon as it stands in a file: a header, the colours from the lowest row up, and an old mask that nobody looks at when
    // there is transparency, a bit for every pixel in rows of whole words.
    let mut words: Vec<u32> = vec![40, size as u32, size as u32 * 2, 1 | 32 << 16, 0, 0, 0, 0, 0, 0];
    for row in picture(side).chunks(side).rev() { words.extend_from_slice(row); }
    words.resize(words.len() + side * side.div_ceil(32), 0);
    let bytes = unsafe { std::slice::from_raw_parts(words.as_ptr() as *const u8, words.len() * 4) };
    unsafe { CreateIconFromResourceEx(bytes, true, 0x30000, size, size, LR_DEFAULTCOLOR) }
}

/// Says that this is the one running lake, until it goes.
pub struct Only(HANDLE);

impl Only {
    /// None if the program runs already in this session.
    pub fn claim() -> Option<Only> {
        let (mutex, error) = unsafe { (CreateMutexW(None, false, w!("Local\\Seewetter")), GetLastError()) };
        // No mutex at all: it belongs to a lake with higher rights, and that one runs too.
        mutex.ok().map(Only).filter(|_| error != ERROR_ALREADY_EXISTS)
    }
}

impl Drop for Only {
    fn drop(&mut self) { let _ = unsafe { CloseHandle(self.0) }; }
}

/// What one program tells the running lake.
#[derive(Clone, Copy, Debug)]
pub enum Tell { /** Open the settings. */ Open, /** The settings file has been written. */ Changed }

/// Whether a lake runs.
#[allow(dead_code)] // For the settings program.
pub fn runs() -> bool { unsafe { FindWindowW(CLASS, None) }.is_ok() }

/// Asks the running lake to open the settings. It may only just have started.
pub fn ask() { for _ in 0..30 { if tell(Tell::Open) { break; } sleep(Duration::from_millis(100)); } }

/// Tells the running lake something; false if there is none.
pub fn tell(what: Tell) -> bool {
    unsafe {
        let Ok(window) = FindWindowW(CLASS, None) else { return false };
        // Only the program in front may bring another one to the front: pass this on, so that the settings do not open behind.
        let mut process = 0;
        GetWindowThreadProcessId(window, Some(&mut process));
        let _ = AllowSetForegroundWindow(process);
        PostMessageW(Some(window), match what { Tell::Open => OPEN, Tell::Changed => CHANGED }, WPARAM(0), LPARAM(0)).is_ok()
    }
}

/// Ends the running lake and waits until its files are free; false if it is still there after some seconds.
pub fn quit() -> bool {
    unsafe {
        let Ok(window) = FindWindowW(CLASS, None) else { return true };
        let mut process = 0;
        GetWindowThreadProcessId(window, Some(&mut process));
        let Ok(process) = OpenProcess(PROCESS_SYNCHRONIZE, false, process) else { return false };
        let ended = PostMessageW(Some(window), WM_CLOSE, WPARAM(0), LPARAM(0)).is_ok() && WaitForSingleObject(process, 5000) == WAIT_OBJECT_0;
        let _ = CloseHandle(process);
        ended
    }
}

/// Where Windows keeps what starts with it. When measuring, nothing there is touched.
pub const CURRENT: &str = if cfg!(feature = "fake") { r"Software\SeewetterTest" } else { r"Software\Microsoft\Windows\CurrentVersion" };
/// Name of our entry there.
pub const NAME: PCWSTR = w!("Seewetter");

/// Makes `program` start with Windows, or not. After it has been moved, the entry follows. One that somebody has switched
/// off in the Task Manager stays as it is: Windows remembers that elsewhere, and only the user can take it back there.
pub fn start_with_windows(program: &Path, on: bool) -> io::Result<()> { start_in(CURRENT, program, on) }

fn start_in(root: &str, program: &Path, on: bool) -> io::Result<()> {
    let key = format!(r"{root}\Run");
    let command = command(program);
    let there = entry(&key);
    if on && there.as_ref().is_some_and(|there| there.to_lowercase() == command.to_lowercase()) || !on && there.is_none() { return Ok(()); }
    let answer = if on {
        let command: Vec<u16> = command.encode_utf16().chain([0]).collect();
        unsafe { RegSetKeyValueW(HKEY_CURRENT_USER, &HSTRING::from(key), NAME, REG_SZ.0, Some(command.as_ptr() as *const c_void), command.len() as u32 * 2) }
    } else {
        unsafe { RegDeleteKeyValueW(HKEY_CURRENT_USER, &HSTRING::from(key), NAME) }
    };
    if answer == ERROR_SUCCESS { Ok(()) } else { Err(io::Error::from_raw_os_error(answer.0 as i32)) }
}

/// What Windows is to start. In quotes: a path with a space would otherwise be cut there, and something else might start.
fn command(program: &Path) -> String { format!("\"{}\" --quiet", program.display()) }

/// What Windows starts for us now.
fn entry(key: &str) -> Option<String> {
    // Longer than any path.
    let mut text = vec![0u16; 1 << 15];
    let mut size = text.len() as u32 * 2;
    let answer = unsafe { RegGetValueW(HKEY_CURRENT_USER, &HSTRING::from(key), NAME, RRF_RT_REG_SZ, None, Some(text.as_mut_ptr() as *mut c_void), Some(&mut size)) };
    (answer == ERROR_SUCCESS).then(|| String::from_utf16_lossy(text.split(|unit| *unit == 0).next().unwrap_or_default()))
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn every_drawing_is_square_and_known() {
        for (art, side) in ART.iter().zip([12, 16, 20]) { assert_eq!(art.len(), side * side); assert!(art.iter().all(|level| INK.iter().any(|(name, _)| name == level))); }
    }

    #[test]
    fn the_icon_has_whole_pixels_in_every_size() {
        for (size, full) in [(16, true), (20, true), (24, true), (28, false), (32, true), (36, true), (40, true), (48, true), (64, true), (10, false)] {
            let all = picture(size);
            assert_eq!(all.len(), size * size);
            assert_eq!(all[size / 2] != 0, full || size == 10, "{size}");
            if size >= 12 { assert!(all.iter().filter(|c| **c != 0).count() * 100 / all.len() > 70, "{size}"); }
        }
        for size in [16, 20, 24, 32, 40] {
            let made = icon(size).unwrap();
            let mut info = ICONINFO::default();
            unsafe {
                use windows::Win32::Graphics::Gdi::*;
                GetIconInfo(made, &mut info).unwrap();
                let mut head = BITMAPINFO { bmiHeader: BITMAPINFOHEADER { biSize: 40, biWidth: size, biHeight: -size, biPlanes: 1, biBitCount: 32, ..Default::default() }, ..Default::default() };
                let mut seen = vec![0u32; (size * size) as usize];
                let dc = GetDC(None);
                GetDIBits(dc, info.hbmColor, 0, size as u32, Some(seen.as_mut_ptr() as _), &mut head, DIB_RGB_COLORS);
                ReleaseDC(None, dc);
                assert_eq!(seen, picture(size as usize), "{size}");
                let _ = (DeleteObject(info.hbmColor.into()), DeleteObject(info.hbmMask.into()), DestroyIcon(made));
            }
        }
    }

    fn state(tip: String, on: impl Fn(Event) + 'static) -> State {
        State { window: Default::default(), taskbar: u32::MAX, on: Box::new(on), texts: Default::default(), tip: tip.into(), paused: false.into(), icon: Default::default(), clicked: None.into(), tries: 0.into() }
    }

    #[test]
    fn a_long_tip_is_cut_between_letters() {
        let tip = state(format!("{}🐟🐟", "a".repeat(126)), |_| {}).data().szTip;
        assert_eq!((tip[125], tip[126], tip[127]), (97, 0, 0));
    }

    #[test]
    fn a_busy_taskbar_does_not_leave_a_deaf_icon() {
        // Which of its answers come too late, although it does what it is told.
        for late in [None, Some(NIM_ADD), Some(NIM_SETVERSION)] {
            let (there, version, busy) = (Cell::new(false), Cell::new(false), Cell::new(true));
            let taskbar = |what| {
                let done = match what { NIM_ADD => !there.replace(true), NIM_SETVERSION if Some(what) != late || !busy.get() => { version.set(there.get()); there.get() } _ => there.get() };
                done && !(busy.get() && Some(what) == late)
            };
            assert_eq!(put(taskbar), late.is_none());
            busy.set(false);
            assert!(put(taskbar) && there.get() && version.get());
        }
    }

    #[test]
    fn starts_with_windows_from_where_it_is() {
        // A key of our own.
        const ROOT: &str = r"Software\SeewetterTestUnit";
        const RUN: &str = r"Software\SeewetterTestUnit\Run";
        let program = Path::new(r"C:\new place\seewetter.exe");
        start_in(ROOT, program, false).unwrap();
        assert!(entry(RUN).is_none());
        for _ in 0..2 {
            start_in(ROOT, program, true).unwrap();
            assert_eq!(entry(RUN).unwrap(), "\"C:\\new place\\seewetter.exe\" --quiet");
        }
        // From before the program was moved: the entry follows, or goes.
        for on in [true, false] {
            let other: Vec<u16> = "\"C:\\old\\seewetter.exe\"\0".encode_utf16().collect();
            unsafe { assert!(RegSetKeyValueW(HKEY_CURRENT_USER, &HSTRING::from(RUN), NAME, REG_SZ.0, Some(other.as_ptr() as _), other.len() as u32 * 2).is_ok()); }
            start_in(ROOT, program, on).unwrap();
            assert_eq!(entry(RUN), on.then(|| command(program)));
        }
        unsafe { assert!(RegDeleteTreeW(HKEY_CURRENT_USER, &HSTRING::from(ROOT)).is_ok()); }
    }
}
