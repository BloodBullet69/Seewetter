//! Brings everything together: when the lake moves, what it is told, and what is seen on the desktop.
//!
//! There is one thread with one message loop, and nothing ever looks whether there might be something to do: timers run
//! only while somebody waits for them. Windows and the parts of the program report what has happened, see [`What`].

use crate::{
    conf::{self, Conf, Settings}, crew, desk::Desk, lake::Lake, news::{self, Bell, Fresh, News}, plan::*, sight::{self, Rules, Sight, View, Why}, tray::{self, Event, Tray}, window, words::Home, zone,
};
use std::{cell::{Cell, RefCell}, collections::VecDeque, env, process::Command, thread, time::{Duration, Instant}};
use windows::{
    Win32::{Foundation::*, Storage::FileSystem::*, System::{LibraryLoader::GetModuleHandleW, SystemInformation::GetTickCount64, Threading::INFINITE}, UI::WindowsAndMessaging::*},
    core::{HSTRING, PCWSTR, w},
};

/// By so many ms Windows may put off a picture to wake up only once for several programs.
const SPARE: u32 = 8;
/// So many pictures in a row may fail, then something is broken for good.
const PATIENCE: u32 = 10;
/// The settings are taken over at most once in this time, in ms: often enough for a block to follow the mouse that drags it.
const EVEN: u32 = 50;
/// If somebody is still writing the settings, they are read so much later, in ms.
const WRITTEN: u32 = 200;

/// What the icon says as long as there is no weather.
const NAME: &str = "Seewetter";

/// Timers on our own window. (Those of `sight` have the numbers from [`sight::TIMER`] on.)
const PICTURE: usize = 1;
const FETCH: usize = 2;
const FILE: usize = 3;
const PLACE: usize = 4;
/// The message of `sight`.
const SEEN: u32 = WM_APP + 1;

/// Something has happened.
#[derive(Clone, Copy, Debug, PartialEq, Eq)]
enum What {
    Tray(Event),
    /// Another part of the desktop can be seen, or the computer was locked and the like.
    Seen,
    /// A resting picture is a minute old.
    Aged,
    /// One of the timers.
    Timer(usize),
    /// Something in the folder of the settings has been written.
    Written,
    /// Another regional format has been set in Windows.
    Region,
}

/// What the lake does.
#[derive(Clone, Copy, Debug, PartialEq, Eq)]
enum Pace {
    /// A picture every [`STEP`].
    Moves,
    /// It could be seen but is not to move: a present picture every minute, by our own timer.
    Still,
    /// Nobody can see it. Still there is a present picture every minute, whenever `sight` asks, so that no old one ever flashes up.
    Rests,
    /// Nothing at all: locked, asleep, display off, or a game is running.
    Nothing,
}

/// What the lake should do, and whether its weather is to be kept fresh: also while windows cover it, for whoever closes them after hours
/// should not see the numbers change. That is one short fetch in an hour. While nobody is there, there is none.
fn pace(views: &[View], lakes: &[Area], paused: bool) -> (Pace, bool) {
    if views.iter().any(|v| matches!(v.why, Why::Locked | Why::DisplayOff | Why::Asleep | Why::FullScreen)) { return (Pace::Nothing, false); }
    let any = |why: Why| views.iter().any(|v| v.why == why && lakes.contains(&v.screen));
    // A remote session without a wallpaper still shows our windows.
    let still = any(Why::Remote) || paused && any(Why::Seen);
    let pace = if views.is_empty() { Pace::Nothing } else if still { Pace::Still } else if any(Why::Seen) { Pace::Moves } else { Pace::Rests };
    (pace, views.iter().any(|v| lakes.contains(&v.screen)))
}

/// How long to wait from `now` until `next`, which is at most a `step` away. Every timer is set anew by the clock, so nothing adds
/// up, and pictures the computer was too busy for are left out. If somebody sets the clock back, the lake does not stop.
fn until(next: i64, now: i64, step: i64) -> u32 { (next - now).clamp(USER_TIMER_MINIMUM as i64, step + step / 2) as u32 }

/// The clock the lake moves by. It goes in step with the time of day, but not along when somebody sets that.
#[derive(Default)]
struct Steady { /** How far the time of day has been set since the start, in whole [`STEP`]s. */ set: i64, /** The time of day at the last look. */ now: i64, /** The same by the clock that only runs. */ runs: i64 }

impl Steady {
    /// The steady time for the picture of `now`, while the clock that only runs says `runs`.
    fn at(&mut self, now: i64, runs: i64) -> i64 {
        if self.now != 0 { self.set += moment((now - self.now) - (runs - self.runs)); }
        (self.now, self.runs) = (now, runs);
        moment(now) - self.set
    }
}

thread_local! {
    static PLAYER: RefCell<Option<Player>> = const { RefCell::new(None) };
    static SIGHT: RefCell<Option<Sight>> = const { RefCell::new(None) };
    /// What has happened and is not answered yet.
    static EVENTS: RefCell<VecDeque<What>> = const { RefCell::new(VecDeque::new()) };
    /// `sight` was busy when a message came.
    static MISSED: Cell<bool> = const { Cell::new(false) };
    /// The program is to end; false if the lake is broken.
    static END: Cell<Option<bool>> = const { Cell::new(None) };
}

/// Ends the program as soon as we are back in our own message loop. (The usual message for that would get lost in the loop of an open
/// menu.)
fn end(good: bool) {
    END.set(Some(good));
    // Back from the menu, if there is one.
    let _ = unsafe { EndMenu() };
}

/// Reports something and has it answered: at once, or by whoever is just answering something else. While Windows works for us it may
/// already call our windows with the next message.
fn report(what: What) {
    EVENTS.with_borrow_mut(|events| events.push_back(what));
    answer();
}

fn answer() {
    PLAYER.with(|player| {
        let Ok(mut player) = player.try_borrow_mut() else { return };
        let Some(player) = &mut *player else { return };
        loop {
            while let Some(what) = EVENTS.with_borrow_mut(VecDeque::pop_front) { player.hear(what); }
            if player.pace != Pace::Nothing && player.desk.stale() { player.check(); }
            if EVENTS.with_borrow(VecDeque::is_empty) { return; }
        }
    })
}

/// Our own window: never seen, hears for `sight` and has the timers.
unsafe extern "system" fn hear(window: HWND, message: u32, w: WPARAM, l: LPARAM) -> LRESULT {
    match message {
        SEEN => report(if w.0 == sight::PICTURE { What::Aged } else { What::Seen }),
        WM_TIMER if w.0 <= PLACE => report(What::Timer(w.0)),
        _ => {
            SIGHT.with(|sight| {
                let Ok(mut place) = sight.try_borrow_mut() else { return MISSED.set(true) };
                let Some(sight) = &mut *place else { return };
                sight.handle(message, w, l);
                // It may have been the news that the display is on again. A new one asks for all of that itself.
                if MISSED.take() { let rules = sight.rules(); drop(place.take()); *place = Some(Sight::new(window, SEEN, rules)); }
            });
            // Windows says there in words what has been set.
            if message == WM_SETTINGCHANGE && l.0 != 0 && unsafe { PCWSTR(l.0 as _).as_wide() == w!("intl").as_wide() } { report(What::Region); }
        }
    }
    unsafe { DefWindowProcW(window, message, w, l) }
}

/// Tells when something in the folder of the settings is written, for people who change them with an editor.
struct Folder(HANDLE);

impl Folder {
    fn watch(settings: &Settings) -> Option<Folder> {
        let folder = settings.path().parent()?;
        let _ = std::fs::create_dir_all(folder);
        unsafe { FindFirstChangeNotificationW(&HSTRING::from(folder), false, FILE_NOTIFY_CHANGE_LAST_WRITE | FILE_NOTIFY_CHANGE_FILE_NAME) }.ok().map(Folder)
    }
}

impl Drop for Folder { fn drop(&mut self) { unsafe { let _ = FindCloseChangeNotification(self.0); } } }

/// Shows the lake until somebody ends the program. False if the lake is broken.
pub fn run(settings: Settings, lake: Lake) -> windows::core::Result<bool> {
    unsafe {
        let home = Home::read();
        let tray = Tray::new(home.words(&settings.now).menu(), NAME, settings.now.paused, |event| report(What::Tray(event)))?;
        let module: HINSTANCE = GetModuleHandleW(None)?.into();
        RegisterClassW(&WNDCLASSW { lpfnWndProc: Some(hear), hInstance: module, lpszClassName: w!("SeewetterWatch"), ..Default::default() });
        let window = CreateWindowExW(WS_EX_TOOLWINDOW | WS_EX_NOACTIVATE, w!("SeewetterWatch"), None, WS_POPUP, 0, 0, 0, 0, None, None, Some(module), None)?;
        let mut folder = Folder::watch(&settings);
        let _ = news::STARTED.set(crew::take);
        let mut player = Player::new(window, settings, home, lake, Desk::new()?, Some(tray));
        player.apply();
        let sight = Sight::new(window, SEEN, player.rules);
        PLAYER.set(Some(player));
        SIGHT.set(Some(sight));
        report(What::Seen);

        let mut message = MSG::default();
        loop {
            let some = PeekMessageW(&mut message, None, 0, 0, PM_REMOVE).as_bool();
            if some && message.message == WM_QUIT { break; }
            if some { DispatchMessageW(&message); }
            // Some messages only wake us up.
            answer();
            if END.get().is_some() { break; }
            // To wait is safe only when there was nothing left, as Windows counts just what is new since the last look. (Its other way
            // of waiting would not rest while something lies there for Explorer, whose input we share.)
            if some { continue; }
            let handles = folder.as_ref().map(|folder| [folder.0]);
            let woken = MsgWaitForMultipleObjectsEx(handles.as_ref().map(|all| &all[..]), INFINITE, QS_ALLINPUT, Default::default());
            if handles.is_some() && woken == WAIT_OBJECT_0 {
                // If the folder is gone, it would report that for ever.
                if folder.as_ref().is_some_and(|folder| FindNextChangeNotification(folder.0).is_err()) { folder = None; }
                report(What::Written);
            }
        }
        drop(SIGHT.take());
        // First of all the desktop, then the lake and the icon.
        drop(PLAYER.take());
        let _ = DestroyWindow(window);
        crew::stop();
        Ok(END.get() != Some(false))
    }
}

struct Player {
    desk: Desk,
    lake: Lake,
    tray: Option<Tray>,
    news: Option<News>,
    window: HWND,
    settings: Settings,
    home: Home,
    views: Vec<View>,
    pace: Pace,
    /// The weather is to be kept fresh.
    fresh: bool,
    /// The settings that hold, and since when.
    holds: Option<Conf>,
    since: Option<Instant>,
    /// What the lake has last been told of them.
    told: String,
    address: Option<String>,
    /// The weather of a place is on its way. Until then there is no picture at all, or still the one of the old place.
    waits: bool,
    rules: Rules,
    calm: Vec<Area>,
    /// The writing, each block with its number, not yet at its place.
    blocks: Vec<(i32, Block)>,
    palette: Palette,
    /// The desktop has a picture.
    shown: bool,
    /// The minute the lake was last asked for writing; None if there is a reason to ask again.
    asked: Option<i64>,
    /// Pictures since the lake has last tidied its memory.
    untidy: u32,
    failures: u32,
    steady: Steady,
    #[cfg(feature = "fake")]
    trace: crate::trace::Trace,
}

impl Player {
    fn new(window: HWND, settings: Settings, home: Home, lake: Lake, desk: Desk, tray: Option<Tray>) -> Player {
        Player {
            desk, lake, tray, news: None, window, settings, home, views: vec![], pace: Pace::Nothing, fresh: false, holds: None, since: None, told: String::new(), address: None, waits: false, rules: Rules::default(), calm: vec![],
            blocks: vec![], palette: [0; 5], shown: false, asked: None, untidy: 0, failures: 0, steady: Steady::default(),
            #[cfg(feature = "fake")]
            trace: crate::trace::Trace::open(),
        }
    }

    fn hear(&mut self, what: What) {
        match what {
            What::Seen => { SIGHT.with_borrow(|sight| if let Some(sight) = sight { self.views = sight.now().to_vec(); }); self.turn(); }
            // One may still have been on its way when the lake stopped.
            What::Timer(PICTURE) => if matches!(self.pace, Pace::Moves | Pace::Still) { self.picture(); self.arm(); },
            What::Aged => if matches!(self.pace, Pace::Rests | Pace::Still) { self.picture(); },
            What::Timer(FETCH) => self.fetch(),
            What::Timer(PLACE) => if self.waits { self.arrive(None); self.freshen(); },
            What::Written | What::Timer(_) => self.reread(),
            What::Region => { self.home = Home::read(); self.apply(); }
            What::Tray(Event::Changed) => self.reread(),
            What::Tray(Event::Open) => self.open(),
            What::Tray(Event::Pause) => {
                let paused = !self.settings.now.paused;
                // It counts even if it cannot be written down.
                if self.settings.edit(|conf| conf.paused = paused).is_err() { self.settings.now.paused = paused; }
                self.settings.refresh();
                self.apply();
            }
            What::Tray(Event::News) => {
                let fresh = self.news.as_mut().and_then(News::settle);
                if !self.waits { if fresh.is_some_and(|fresh| self.take(fresh)) { self.freshen(); } }
                // The bell of an older attempt means nothing.
                else if self.news.as_ref().is_none_or(|news| !news.busy()) { self.arrive(fresh); self.freshen(); }
                self.fetch();
            }
            What::Tray(Event::Online | Event::Woke) => { if let Some(news) = &mut self.news { news.nudge(); } self.fetch(); }
            What::Tray(Event::Quit) => end(true),
        }
    }

    /// Goes by what can be seen and what is wanted: moves, rests or stops.
    fn turn(&mut self) {
        let conf = &self.settings.now;
        let lakes: Vec<Area> = self.desk.screens().filter(|s| conf.screen(&s.name, s.primary).lake).map(|s| s.area).collect();
        let before = self.pace;
        (self.pace, self.fresh) = pace(&self.views, &lakes, conf.paused);
        let late = match (before, self.pace) {
            (_, Pace::Nothing) => false,
            // Now the desktop may be asked again what became of it, for example after unlocking.
            (Pace::Nothing, _) => { if self.desk.check() { self.renew(); } true }
            (Pace::Moves, _) | (_, Pace::Rests) => false,
            _ => before != self.pace,
        };
        // What was hidden shows the present before anything else happens.
        if late { self.picture(); }
        // Other settings may have come meanwhile.
        if before == Pace::Nothing && self.shown && self.place() { self.asked = None; }
        if before == Pace::Moves && self.pace != Pace::Moves { self.tidy(); }
        // A timer that runs stays as it is: set anew again and again, it would never go off.
        if before != self.pace { self.arm(); }
        self.fetch();
    }

    /// Sets the timer for the next picture.
    fn arm(&self) {
        let now = conf::now();
        let (wait, spare) = match self.pace {
            Pace::Moves => (until(moment(now) + STEP, now, STEP), SPARE),
            Pace::Still => (until((now / MINUTE + 1) * MINUTE, now, MINUTE), 1000),
            _ => { unsafe { let _ = KillTimer(Some(self.window), PICTURE); } return }
        };
        unsafe { SetCoalescableTimer(Some(self.window), PICTURE, wait, None, spare); }
    }

    /// Draws and shows the present picture, and once a minute what is written on it.
    fn picture(&mut self) {
        if self.waits && !self.shown { return; }
        #[cfg(feature = "fake")]
        self.trace.begin();
        let first = !self.shown;
        // Words about something new come first, for the sky keeps calm where they stand. Those of a new minute come after the picture,
        // as nothing that moves should wait for them.
        if first || self.asked.is_none() { self.write(conf::now()); }
        let now = conf::now();
        let steady = self.steady.at(now, unsafe { GetTickCount64() } as i64);
        let now = moment(now);
        let Some(changed) = self.lake.draw(now, steady) else {
            self.failures += 1;
            // A clean desktop is better than a lake that stands still.
            if self.failures >= PATIENCE { end(false); }
            return;
        };
        self.failures = 0;
        let palette = self.lake.palette();
        let other = palette != self.palette;
        self.palette = palette;
        if other { self.place(); }
        if changed || other || first { self.desk.lake(self.lake.levels(), &palette); self.shown = true; }
        #[cfg(feature = "fake")]
        self.trace.shown(now, steady, self.lake.levels(), &palette);
        if self.asked != Some(now / MINUTE) {
            self.write(now);
            self.look_around();
        }
        self.untidy += 1;
        if self.untidy >= TIDY || self.pace != Pace::Moves { self.tidy(); }
        #[cfg(feature = "fake")]
        self.trace.end();
    }

    fn tidy(&mut self) {
        self.lake.collect();
        self.untidy = 0;
    }

    /// Asks for the writing and shows it if there is something new.
    fn write(&mut self, now: i64) {
        self.asked = Some(now / MINUTE);
        let mut placed = self.shown;
        // Hours that stand in the sky look different, and the lake learns only from the first answer where they are: then ask again.
        for _ in 0..2 {
            let Some(blocks) = self.lake.blocks(now) else { break };
            self.blocks = blocks;
            // New writing, settings or weather leave megabytes behind in the library.
            self.untidy = TIDY;
            placed = true;
            if !self.place() { break; }
        }
        if !placed { self.place(); }
        if let (Some(tray), Some(tip)) = (&self.tray, self.lake.tip(now)) { tray.say(&tip); }
    }

    /// Puts the writing where the settings want it, in the present colours, and tells the lake where the sky is to keep calm. Returns
    /// whether that is somewhere else now.
    fn place(&mut self) -> bool {
        let (conf, mut calm) = (&self.settings.now, None);
        let all: Vec<Vec<Block>> = self.desk.screens().map(|screen| {
            let choice = conf.screen(&screen.name, screen.primary);
            if !choice.lake || !choice.blocks { return vec![]; }
            let blocks: Vec<Block> = self.blocks.iter().filter_map(|(what, block)| {
                let spot = match what { 0 => conf.temperature, 1 => conf.hours, _ => return None };
                Some(Block { at: spot.corner(&screen.ground, (block.width, block.height)), ..block.clone() })
            }).collect();
            // The lake is the same everywhere; the main screen comes first and decides.
            calm.get_or_insert_with(|| blocks.iter().map(|b| {
                let (left, top) = (screen.fit.left + b.at.0, screen.fit.top + b.at.1);
                Area { left, top, right: left + b.width, bottom: top + b.height }
            }).collect::<Vec<_>>());
            blocks
        }).collect();
        let calm = calm.unwrap_or_default();
        let moved = calm != self.calm;
        if moved { self.lake.calm(&calm); self.calm = calm; self.untidy = TIDY; }
        self.desk.blocks(&all, &self.palette);
        moved
    }

    /// Now and then for safety: whether the desktop is still as it was, and the settings.
    fn look_around(&mut self) {
        self.check();
        self.reread();
    }

    fn check(&mut self) {
        if self.desk.check() { self.renew(); self.picture(); }
        // With other screens, or without a desktop, there may be more to see, or less.
        self.turn();
    }

    /// The desktop has been built anew or has lost its picture.
    fn renew(&mut self) {
        self.shown = false;
        self.choose();
    }

    fn choose(&mut self) {
        let conf = &self.settings.now;
        self.desk.choose(|screen| conf.screen(&screen.name, screen.primary).lake);
    }

    /// Something has changed that a picture at rest should show soon, or the first one can come. A moving one has it with the next
    /// picture.
    fn freshen(&mut self) { if matches!(self.pace, Pace::Rests | Pace::Still) || self.pace == Pace::Moves && !self.shown { self.picture(); } }

    /// Takes over what is new in the file of the settings, if there is anything.
    fn reread(&mut self) {
        let wait = self.since.map_or(0, |since| EVEN.saturating_sub(since.elapsed().as_millis() as u32));
        if wait == 0 { self.settings.refresh(); }
        unsafe {
            if wait > 0 { SetTimer(Some(self.window), FILE, wait, None); return; }
            if self.settings.missed() { SetTimer(Some(self.window), FILE, WRITTEN, None); return; }
            let _ = KillTimer(Some(self.window), FILE);
        }
        let new = &self.settings.now;
        let Some(old) = &self.holds else { return };
        if old == new { return; }
        self.since = Some(Instant::now());
        let mut moved = old.clone();
        (moved.temperature, moved.hours) = (new.temperature, new.hours);
        if *new != moved { return self.apply(); }
        // Somebody is just dragging a block: nothing else has to be done, and nothing else may cost anything.
        self.holds = Some(new.clone());
        if self.shown && self.pace != Pace::Nothing && self.place() { self.write(conf::now()); }
    }

    /// Makes the settings hold, whatever of them has changed.
    fn apply(&mut self) {
        let conf: Conf = self.settings.now.clone();
        let old = self.holds.replace(conf.clone());
        if let Some(tray) = &self.tray { tray.set_texts(self.home.words(&conf).menu()); tray.set_paused(conf.paused); }
        let address = conf.place.as_ref().and_then(|place| self.lake.address(place.latitude, place.longitude));
        if old.is_none() || address != self.address { self.travel(address); }
        // The name of a new place must not stand beside the weather of the old one.
        if !self.waits { self.tell(); }
        self.asked = None;
        let rules = Rules { full_screen: conf.pause_games, saver: conf.pause_battery };
        if rules != self.rules { self.rules = rules; SIGHT.with_borrow_mut(|sight| if let Some(sight) = sight { sight.set(rules); }); }
        // Also at every start, as the program may have been moved.
        if self.tray.is_some() && old.is_none_or(|old| old.autostart != conf.autostart) { let _ = env::current_exe().and_then(|program| tray::start_with_windows(&program, conf.autostart)); }
        self.choose();
        // Not while the display is off: nobody knows how long Windows lets us wait then.
        if self.shown && self.pace != Pace::Nothing { self.place(); }
        self.turn();
        self.freshen();
    }

    /// Tells the lake the settings that concern it.
    fn tell(&mut self) {
        let told = self.home.settle(&self.settings.now);
        if told != self.told { self.lake.settings(&told); self.told = told; self.untidy = TIDY; self.asked = None; }
    }

    /// Another place: its weather, if it is still there from the last time, and fresh one.
    fn travel(&mut self, address: Option<String>) {
        match (&address, &mut self.news) {
            (Some(address), Some(news)) => news.turn_to(address),
            (Some(address), none) => {
                let hears = self.tray.as_ref().map_or(HWND::default(), Tray::window);
                *none = Some(News::new(self.settings.path().with_file_name("forecast.json"), address, Bell::new(hears, tray::NEWS), Bell::new(hears, tray::ONLINE)));
            }
            (None, news) => *news = None,
        }
        self.address = address;
        // Whoever has just chosen a place is waiting for it, even with a window in front of the lake.
        if let Some(news) = &mut self.news { news.tick(true); }
        self.waits = self.news.as_ref().is_some_and(News::busy);
        if self.waits { unsafe { SetTimer(Some(self.window), PLACE, ARRIVAL.as_millis() as u32, None); } } else { self.arrive(None); }
        if let Some(news) = &mut self.news { news.tick(true); }
    }

    /// From now on the lake is at the new place: with `fresh` weather, with that of the last time, or without any.
    fn arrive(&mut self, fresh: Option<Fresh>) {
        unsafe { let _ = KillTimer(Some(self.window), PLACE); }
        self.waits = false;
        self.tell();
        self.weather(None);
        if fresh.is_some_and(|fresh| self.take(fresh)) { return; }
        let Some((text, age)) = self.news.as_ref().and_then(|news| Some((news.text()?, news.age().unwrap_or_default()))) else { return };
        if !self.weather(Some((&text, age))) && let Some(news) = &mut self.news { news.reject(); }
    }

    /// Gives a new answer to the lake, and keeps it only if the lake can use it.
    fn take(&mut self, fresh: Fresh) -> bool {
        let good = self.weather(Some((&fresh.text, fresh.age().unwrap_or_default())));
        if let Some(news) = &mut self.news { news.keep(fresh, good); }
        good
    }

    /// Tells the lake the weather and how old it is; without any it goes by the clock of this computer. False if the lake cannot use it.
    fn weather(&mut self, text: Option<(&str, Duration)>) -> bool {
        self.asked = None;
        let Some((text, age)) = text else {
            if let Some(tray) = &self.tray { tray.say(NAME); }
            return self.lake.forecast("", 0, &[zone::here()]);
        };
        let (offsets, answer) = text.split_once('\n').unwrap_or(("", text));
        self.untidy = TIDY;
        self.lake.forecast(answer, conf::now() - age.as_millis() as i64, &zone::read(offsets))
    }

    /// Fetches the weather if it is time, and sets the timer for the next time.
    fn fetch(&mut self) {
        let due = self.news.as_mut().and_then(|news| { news.tick(self.fresh); news.due(self.fresh) });
        unsafe {
            match due {
                Some(wait) => { let wait = wait.max(Duration::from_secs(1)).as_millis() as u32; SetCoalescableTimer(Some(self.window), FETCH, wait, None, wait / 20); }
                None => { let _ = KillTimer(Some(self.window), FETCH); }
            }
        }
    }

    /// Opens the settings.
    fn open(&mut self) {
        let command = window::program().map(Command::new).or_else(|| {
            // For an editor there has to be a file, with everything in it that can be changed.
            let _ = self.settings.edit(|_| {});
            window::editor(self.settings.path())
        });
        // The click has made us the one who may come to the front; pass that on.
        let _ = unsafe { AllowSetForegroundWindow(ASFW_ANY) };
        // Starting a program can take a while, and this thread must not wait.
        if let Some(mut command) = command { thread::spawn(move || command.spawn()); }
    }
}

#[cfg(test)]
mod tests;
