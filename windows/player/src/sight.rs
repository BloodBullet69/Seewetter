//! How much of the desktop can be seen on every monitor, and whether the lake has to move there.
//!
//! Windows tells us when windows come, go or move; only then, and now and then for safety, is the desktop looked at.
//! Everything happens on the thread of the notified window, which has to fetch messages.

use crate::{desk::late, plan::Area};
use std::{cell::{Cell, RefCell}, ffi::c_void, mem::transmute};
use windows::{
    Win32::{
        Foundation::*,
        Graphics::{Dwm::*, Gdi::*},
        System::{Power::*, RemoteDesktop::*, SystemInformation::GetTickCount64, Threading::GetCurrentProcessId},
        UI::{Accessibility::*, Shell::*, WindowsAndMessaging::*},
    },
    core::*,
};

/// Below this share of the work area the lake stops, after [`HOLD`].
const STOP: f32 = 0.04;
/// From this share on it moves again, at once.
const RUN: f32 = 0.06;
/// So long the desktop has to stay covered, in ms.
const HOLD: u64 = 500;
/// Events within this time are answered together, in ms, while the lake moves and nothing is urgent.
const GATHER: u32 = 100;
/// The same while it rests. Also the time to a second look after an urgent one, as an event may come before its window is really gone.
const SETTLE: u32 = 30;
/// Only one event within this time is answered at once, in ms.
const CALM: u64 = 150;
/// Looking without any event, in ms, while the lake moves and while it is covered.
const SLOW: u32 = 1000;
const SLOWER: u32 = 5000;
/// A resting picture of this age is due for a new one, in ms. With [`SLOWER`] that makes about one a minute.
const STALE: u64 = 55_000;
/// Looking under the battery saver, only for that picture, in ms.
const MINUTE: u32 = 60_000;
/// Windows narrower or lower than this cannot matter.
const TINY: i32 = 64;

/// The timer of [`Sight`] on the notified window; the caller must not use this number nor the next two itself.
pub const TIMER: usize = 0x5EE;
/// The wparam of the message that asks for one present picture where the lake rests, so that no old one ever flashes up.
/// It comes about once a minute, and at once if the last is older; never while a game runs, the session is locked, the display off or the PC asleep.
/// The other messages, about news, have 0 there.
pub const PICTURE: usize = 1;
/// Posted like a timer for an event that cannot wait. (Not told by lparam: Windows would call that as a function.)
const EAGER: usize = TIMER + 1;
/// The timer that brings [`FRONT`] back.
const LISTEN: usize = TIMER + 2;

/// Why the lake moves or rests on a monitor.
#[derive(Clone, Copy, Debug, PartialEq, Eq)]
pub enum Why { Seen, Covered, FullScreen, Saver, Remote, Locked, DisplayOff, Asleep }

/// One monitor as of the last look. Areas are in real pixels of the whole desktop.
#[derive(Clone, Copy, Debug, PartialEq)]
pub struct View { pub screen: Area, pub work: Area, /** Visible part of the work area, 0 to 1. */ pub share: f32, pub why: Why }

impl View {
    /// Whether the lake moves on this monitor.
    pub fn runs(&self) -> bool { self.why == Why::Seen }
}

/// What the owner can choose.
#[derive(Clone, Copy, Debug, PartialEq, Eq)]
pub struct Rules { /** A full-screen game stops the lake on all monitors; a film or browser always only on its own. */ pub full_screen: bool, /** So does the battery saver. */ pub saver: bool }

impl Default for Rules { fn default() -> Self { Self { full_screen: true, saver: true } } }

/// Pixels of `work` that no window covers. `rest` is only a buffer.
fn free(work: Area, windows: &[Area], rest: &mut Vec<Area>) -> i64 {
    rest.clear();
    if work.width() > 0 && work.height() > 0 { rest.push(work); }
    for window in windows {
        // Pieces added on the way are already clear of this window; looking backwards never meets them.
        for i in (0..rest.len()).rev() {
            let a = rest[i];
            let (left, top) = (a.left.max(window.left), a.top.max(window.top));
            let (right, bottom) = (a.right.min(window.right), a.bottom.min(window.bottom));
            if left >= right || top >= bottom { continue; }
            rest.swap_remove(i);
            if a.top < top { rest.push(Area { bottom: top, ..a }); }
            if bottom < a.bottom { rest.push(Area { top: bottom, ..a }); }
            if a.left < left { rest.push(Area { left: a.left, top, right: left, bottom }); }
            if right < a.right { rest.push(Area { left: right, top, right: a.right, bottom }); }
        }
        if rest.is_empty() { return 0; }
    }
    rest.iter().map(|a| a.width() as i64 * a.height() as i64).sum()
}

/// Keeps the lake from stopping and starting at the threshold or when something only flits by.
#[derive(Clone, Copy, Default)]
struct Gate { runs: bool, low: Option<u64> }

impl Gate {
    fn new(share: f32) -> Self { Self { runs: share >= STOP, low: None } }
    fn pass(&mut self, share: f32, now: u64) {
        if share >= STOP || !self.runs { self.low = None; self.runs |= share >= RUN; return; }
        let since = *self.low.get_or_insert(now);
        if now - since >= HOLD { *self = Self::default(); }
    }
    /// Time until the next look can stop the lake.
    fn wait(&self, now: u64) -> Option<u32> { self.low.map(|since| (since + HOLD).saturating_sub(now).max(10) as u32) }
}

/// What a walk over all windows finds.
#[derive(Default)]
struct Found { /** What hides the desktop. */ windows: Vec<Area>, /** One of them is a full-screen game. */ game: bool, /** One could be, but may just as well be maximised. */ doubt: bool }

/// Watches the desktop for one window: posts `message` to it whenever [`Sight::now`] says something new, and for each [`PICTURE`].
pub struct Sight {
    window: HWND, message: u32, rules: Rules, screens: fn(&mut Vec<(Area, Area)>),
    views: Vec<View>, gates: Vec<Gate>, areas: Vec<(Area, Area)>, found: Found, shares: Vec<f32>, rest: Vec<Area>,
    quiet: Vec<Hook>, loud: Vec<Hook>, front: Option<RECT>, power: Vec<HPOWERNOTIFY>,
    told: bool, locked: bool, away: bool, dark: bool, asleep: bool, saver: bool, /** When the resting picture was last new. */ drawn: Option<u64>,
}

impl Sight {
    /// Starts watching. `window` has to be a top-level window of this thread; its procedure passes everything to [`Sight::handle`].
    /// The first message says that [`Sight::now`] is filled; that is nearly always so already on return.
    /// The program has to be aware of the DPI of each monitor (version 2), or Windows mixes real and scaled pixels.
    pub fn new(window: HWND, message: u32, rules: Rules) -> Self { Self::with(window, message, rules, screens) }

    fn with(window: HWND, message: u32, rules: Rules, screens: fn(&mut Vec<(Area, Area)>)) -> Self {
        // Windows answers both at once with the present state.
        let power = [&DISPLAY, &SAVER].iter().filter_map(|id| unsafe { RegisterPowerSettingNotification(HANDLE(window.0), *id, DEVICE_NOTIFY_WINDOW_HANDLE).ok() }).collect();
        let mut sight = Self {
            window, message, rules, screens, views: vec![], gates: vec![], areas: vec![], found: Found::default(), shares: vec![], rest: vec![],
            quiet: vec![], loud: vec![], front: None, power, told: false, locked: false, away: false, dark: false, asleep: false, saver: false, drawn: None,
        };
        sight.look(false);
        sight
    }

    /// All monitors as of the last look.
    pub fn now(&self) -> &[View] { &self.views }

    /// The choices it goes by.
    pub fn rules(&self) -> Rules { self.rules }

    /// Other choices of the owner, valid at once.
    pub fn set(&mut self, rules: Rules) { self.rules = rules; self.look(false); }

    /// For the window procedure: every message may be passed, those that do not matter cost nothing.
    pub fn handle(&mut self, message: u32, wparam: WPARAM, lparam: LPARAM) {
        match message {
            WM_TIMER if wparam.0 == TIMER || wparam.0 == EAGER => return self.look(wparam.0 == EAGER),
            WM_TIMER if wparam.0 == LISTEN => {
                unsafe { let _ = KillTimer(Some(self.window), LISTEN); }
                if self.loud.is_empty() { return; }
                follow();
                if front() == self.front { return; }
                return self.look(true);
            }
            WM_DISPLAYCHANGE => {}
            // The wallpaper matters to a remote session.
            WM_SETTINGCHANGE if wparam.0 == SPI_SETWORKAREA.0 as usize || wparam.0 == SPI_SETDESKWALLPAPER.0 as usize => {}
            WM_WTSSESSION_CHANGE => match wparam.0 as u32 {
                WTS_SESSION_LOCK => self.locked = true,
                // Who unlocks is there, even if the message of the connection got lost.
                WTS_SESSION_UNLOCK => (self.locked, self.away) = (false, false),
                WTS_CONSOLE_DISCONNECT | WTS_REMOTE_DISCONNECT => self.away = true,
                WTS_CONSOLE_CONNECT | WTS_REMOTE_CONNECT => self.away = false,
                _ => return,
            },
            WM_POWERBROADCAST => match wparam.0 as u32 {
                PBT_APMSUSPEND => self.asleep = true,
                PBT_APMRESUMEAUTOMATIC | PBT_APMRESUMESUSPEND => self.asleep = false,
                PBT_POWERSETTINGCHANGE if lparam.0 != 0 => {
                    // SAFETY: for this event Windows passes a valid setting whose data here is one u32.
                    let (id, value) = unsafe { let s = lparam.0 as *const POWERBROADCAST_SETTING; ((*s).PowerSetting, (&raw const (*s).Data).cast::<u32>().read_unaligned()) };
                    if id == DISPLAY { self.dark = value == 0; } else if id == SAVER { self.saver = value != 0; } else { return; }
                }
                _ => return,
            },
            _ => return,
        }
        self.look(false);
    }

    /// Why nothing at all needs to run, whatever the windows do.
    fn halt(&self) -> Option<Why> {
        if self.asleep { Some(Why::Asleep) }
        else if self.dark { Some(Why::DisplayOff) }
        else if self.locked || self.away { Some(Why::Locked) }
        else if bare_remote() { Some(Why::Remote) }
        else if self.saver && self.rules.saver { Some(Why::Saver) }
        else { None }
    }

    fn look(&mut self, eager: bool) {
        // Early after signing in this may fail and is tried again. From then on Windows tells changes, but not the present state.
        if !self.told && hear_of_session(self.window).is_ok() {
            self.told = true;
            (self.locked, self.away) = session().unwrap_or_default();
        }
        let (now, halt) = (unsafe { GetTickCount64() }, self.halt());
        (self.screens)(&mut self.areas);
        // Monitors that stay where they are keep their gate.
        let known = self.views.len() == self.areas.len() && self.views.iter().zip(&self.areas).all(|(v, a)| v.screen == a.0);
        if halt.is_none() {
            if self.quiet.is_empty() { self.quiet = hooks(&QUIET); }
            if !self.loud.is_empty() { follow(); }
            self.front = front();
        } else {
            self.quiet.clear();
        }
        // Under the battery saver only the picture of the minute needs to know.
        if halt.is_none() || halt == Some(Why::Saver) {
            // A window raised during the walk can be missed. So nothing starts before a second walk agrees.
            if !self.gather() || self.starts() && !self.gather() {
                unsafe { SetTimer(Some(self.window), TIMER, SETTLE, None); }
                return;
            }
        } else if !known {
            self.shares.clear();
            self.shares.resize(self.areas.len(), 0.0);
        }
        let full = self.found.game && self.rules.full_screen;
        let mut views = Vec::with_capacity(self.areas.len());
        if !known { self.gates.clear(); }
        for (i, &(screen, work)) in self.areas.iter().enumerate() {
            let share = self.shares[i];
            if !known { self.gates.push(Gate::new(share)); }
            if halt.is_none() { self.gates[i].pass(share, now); }
            let why = halt.unwrap_or(if full { Why::FullScreen } else if self.gates[i].runs { Why::Seen } else { Why::Covered });
            views.push(View { screen, work, share, why });
        }
        let news = !known || views.iter().zip(&self.views).any(|(a, b)| a.why != b.why || a.work != b.work);
        self.views = views;
        // Under the battery saver the resting lake can even be seen.
        let shown = !self.found.game && self.views.iter().any(|v| matches!(v.why, Why::Covered | Why::Saver));
        let due = shown && self.drawn.is_none_or(|then| now - then >= STALE);
        if due || self.views.iter().all(View::runs) { self.drawn = Some(now); }

        // While the lake moves everywhere nothing is urgent, and the slow timer does.
        let rests = halt.is_none() && self.views.iter().any(|v| !v.runs());
        let fresh = rests && self.loud.is_empty();
        if fresh { self.loud = hooks(&LOUD); follow(); }
        if !rests { self.loud.clear(); FRONT.take(); }
        WATCH.set(Watch { window: self.window, rests, pending: eager, last: if eager { now } else { WATCH.get().last } });
        unsafe {
            if halt == Some(Why::Saver) { SetCoalescableTimer(Some(self.window), TIMER, MINUTE, None, MINUTE / 4); }
            else if halt.is_some() { let _ = KillTimer(Some(self.window), TIMER); }
            else if eager || fresh { SetTimer(Some(self.window), TIMER, SETTLE, None); }
            else if let Some(ms) = self.gates.iter().filter_map(|g| g.wait(now)).min() { SetTimer(Some(self.window), TIMER, ms, None); }
            else {
                let ms = if self.views.iter().any(View::runs) { SLOW } else { SLOWER };
                SetCoalescableTimer(Some(self.window), TIMER, ms, None, ms / 4);
            }
            if news { let _ = PostMessageW(Some(self.window), self.message, WPARAM(0), LPARAM(0)); }
            if due { let _ = PostMessageW(Some(self.window), self.message, WPARAM(PICTURE), LPARAM(0)); }
        }
    }

    /// Finds out what can be seen of every monitor and whether a game runs; false if the windows would not hold still.
    fn gather(&mut self) -> bool {
        // A window that vanishes under our feet breaks the walk.
        if !unsafe { walk(&self.areas, &mut self.found) || walk(&self.areas, &mut self.found) } { return false; }
        self.shares.clear();
        for &(_, work) in &self.areas {
            let whole = work.width() as i64 * work.height() as i64;
            self.shares.push(free(work, &self.found.windows, &mut self.rest) as f32 / whole.max(1) as f32);
        }
        // Windows knows games that own the screen, whatever their window looks like. But asking costs more than the walk.
        if self.found.doubt && !self.found.game { self.found.game = unsafe { SHQueryUserNotificationState() } == Ok(QUNS_RUNNING_D3D_FULL_SCREEN); }
        true
    }

    /// Whether what was found would let the lake start somewhere.
    fn starts(&self) -> bool {
        !(self.found.game && self.rules.full_screen) && self.views.iter().zip(&self.shares).any(|(v, &share)| !v.runs() && share >= STOP)
    }
}

impl Drop for Sight {
    fn drop(&mut self) {
        WATCH.set(Watch::NONE);
        no_more_of_session(self.window);
        // At the end of the thread it may be gone already, together with its hook.
        let _ = FRONT.try_with(|f| f.take());
        unsafe {
            let _ = KillTimer(Some(self.window), TIMER);
            let _ = KillTimer(Some(self.window), LISTEN);
            for &p in &self.power { let _ = UnregisterPowerSettingNotification(p); }
        }
    }
}

/// Display of this session on, off or dimmed; battery saver on or off.
const DISPLAY: GUID = GUID::from_u128(0x2b84c20e_ad23_4ddf_93db_05ffbd7efca5);
const SAVER: GUID = GUID::from_u128(0xe00958c0_c213_4ace_ac77_fecced2eeea5);

/// What the hooks need to know; they get nothing passed but the event.
#[derive(Clone, Copy)]
struct Watch { window: HWND, /** The lake rests somewhere: events are urgent. */ rests: bool, /** A look is on its way. */ pending: bool, /** The last urgent look. */ last: u64 }

impl Watch { const NONE: Self = Self { window: HWND(std::ptr::null_mut()), rests: false, pending: false, last: 0 }; }

thread_local! {
    static WATCH: Cell<Watch> = const { Cell::new(Watch::NONE) };
    /// Hears the thread in front move its window. Windows also reports every step of the mouse there,
    /// and a dragged window hundreds of places, so the first event of any kind takes the hook away for a moment.
    static FRONT: RefCell<Option<(u32, Hook)>> = const { RefCell::new(None) };
}

fn follow() {
    let thread = unsafe { GetWindowThreadProcessId(GetForegroundWindow(), None) };
    if FRONT.with_borrow(|f| f.as_ref().is_some_and(|f| f.0 == thread)) { return; }
    FRONT.set((thread != 0).then(|| (thread, Hook::new(EVENT_OBJECT_LOCATIONCHANGE, EVENT_OBJECT_LOCATIONCHANGE, thread))));
}

/// Where the window in front is.
fn front() -> Option<RECT> {
    let mut r = RECT::default();
    unsafe { GetWindowRect(GetForegroundWindow(), &mut r) }.ok().map(|_| r)
}

/// Ranges of events from all programs that come only when the user does something.
const QUIET: [(u32, u32); 3] = [(EVENT_SYSTEM_FOREGROUND, EVENT_SYSTEM_FOREGROUND), (EVENT_SYSTEM_MOVESIZESTART, EVENT_SYSTEM_MOVESIZEEND), (EVENT_SYSTEM_MINIMIZESTART, EVENT_SYSTEM_MINIMIZEEND)];
/// These come all the time, and only matter while the lake rests.
/// EVENT_OBJECT_SHOW is missing: browsers send it for every bit of a web page, and it can only hide the lake.
const LOUD: [(u32, u32); 3] = [(EVENT_OBJECT_DESTROY, EVENT_OBJECT_DESTROY), (EVENT_OBJECT_HIDE, EVENT_OBJECT_HIDE), (EVENT_OBJECT_CLOAKED, EVENT_OBJECT_CLOAKED)];

fn hooks(ranges: &[(u32, u32)]) -> Vec<Hook> { ranges.iter().map(|&(from, to)| Hook::new(from, to, 0)).collect() }

struct Hook(HWINEVENTHOOK);

impl Hook {
    fn new(from: u32, to: u32, thread: u32) -> Self {
        Self(unsafe { SetWinEventHook(from, to, None, Some(heard), 0, thread, WINEVENT_OUTOFCONTEXT | WINEVENT_SKIPOWNPROCESS) })
    }
}

impl Drop for Hook { fn drop(&mut self) { unsafe { let _ = UnhookWinEvent(self.0); } } }

/// Only asks for a look; looking here would be too often.
unsafe extern "system" fn heard(_: HWINEVENTHOOK, event: u32, window: HWND, object: i32, child: i32, _: u32, _: u32) {
    let watch = WATCH.get();
    if watch.window.is_invalid() { return; }
    unsafe {
        if event == EVENT_OBJECT_LOCATIONCHANGE {
            FRONT.take();
            SetTimer(Some(watch.window), LISTEN, GATHER, None);
        }
        if watch.pending || object != OBJID_WINDOW.0 || child != 0 { return; }
        // Buttons and the like are windows as well. A destroyed one no longer has a root and could have been anything.
        let root = GetAncestor(window, GA_ROOT);
        if !root.is_invalid() && root != window { return; }
        // Helpers and tooltips go all the time.
        if matches!(event, EVENT_OBJECT_DESTROY | EVENT_OBJECT_HIDE) && !root.is_invalid() && outer(window).is_none() { return; }
        if watch.rests && GetTickCount64() - watch.last >= CALM { let _ = PostMessageW(Some(watch.window), WM_TIMER, WPARAM(EAGER), LPARAM(0)); }
        else { SetTimer(Some(watch.window), TIMER, if watch.rests { SETTLE } else { GATHER }, None); }
    }
    WATCH.set(Watch { pending: true, ..watch });
}

/// Collects what hides the desktop, from top to bottom; false if the walk broke off.
/// EnumWindows would do the same for five times the cost, as it fetches the hundreds of hidden windows below as well.
unsafe fn walk(screens: &[(Area, Area)], found: &mut Found) -> bool {
    found.windows.clear();
    (found.game, found.doubt) = (false, false);
    unsafe {
        let own = GetCurrentProcessId();
        let Ok(mut window) = GetTopWindow(None) else { return true };
        // Limited because the order may change on the way.
        for _ in 0..10_000 {
            if !cover(window, own, screens, found) { return true; }
            // Without Explorer there is no desktop, and the walk is complete at the last window. If that one is gone, it is not.
            let Ok(next) = GetWindow(window, GW_HWNDNEXT) else { return IsWindow(Some(window)).as_bool() };
            window = next;
        }
    }
    false
}

/// Adds what the window hides; false at the desktop itself, as nothing below it matters. The cheap questions come first.
unsafe fn cover(window: HWND, own: u32, screens: &[(Area, Area)], found: &mut Found) -> bool {
    unsafe {
        let style = GetWindowLongW(window, GWL_STYLE) as u32;
        if style & WS_VISIBLE.0 == 0 || style & WS_MINIMIZE.0 != 0 { return true; }
        let extra = GetWindowLongW(window, GWL_EXSTYLE) as u32;
        if extra & WS_EX_TRANSPARENT.0 != 0 { return true; }
        let Some(outer) = outer(window) else { return true };

        let mut name = [0; 40];
        let len = GetClassNameW(window, &mut name) as usize;
        let is = |class: PCWSTR| name[..len] == *class.as_wide();
        // The desktop is whichever of these holds the icons; that differs between versions of Windows.
        if is(w!("Progman")) || is(w!("WorkerW")) { return FindWindowExW(Some(window), None, w!("SHELLDLL_DefView"), None).is_err(); }
        // For measuring on a PC that somebody uses: only windows made for that count.
        if cfg!(feature = "fake") && !is(w!("SeewetterCover")) { return true; }
        // Start, search, Alt+Tab and task view fill the screen with something mostly transparent, and only for a moment.
        if is(w!("Windows.UI.Core.CoreWindow")) || is(w!("XamlExplorerHostIslandWindow")) { return true; }

        let mut process = 0;
        GetWindowThreadProcessId(window, Some(&mut process));
        if process == own || extra & WS_EX_LAYERED.0 != 0 && !solid(window) { return true; }
        let mut cloaked = 0u32;
        let _ = DwmGetWindowAttribute(window, DWMWA_CLOAKED, (&raw mut cloaked).cast(), 4);
        if cloaked != 0 { return true; }

        let mut cut = RECT::default();
        if GetWindowRgnBox(window, &mut cut) != RGN_ERROR { shape(window, outer, &mut found.windows); }
        else if let Some(a) = bounds(window) {
            found.windows.push(a);
            if !FILMS.iter().any(|&class| is(class)) && let Some(sure) = fills(style, a, screens) { found.game |= sure; found.doubt |= !sure; }
        }
    }
    true
}

/// Window classes of browsers and players: Chromium (Chrome, Edge, Brave ...), Firefox, apps from the Store, VLC, mpv, MPC-HC, MPC-BE, Kodi.
/// In full screen they stop the lake on their own monitor only. Whatever is not known here counts as a game, that disturbs least.
const FILMS: [PCWSTR; 8] = [w!("Chrome_WidgetWin_1"), w!("MozillaWindowClass"), w!("ApplicationFrameWindow"), w!("Qt5QWindowIcon"), w!("mpv"), w!("MediaPlayerClassicW"), w!("MPC-BE"), w!("Kodi")];

/// Whether a window that leaves nothing of a monitor is surely in full screen, not just maximised; none if it leaves something.
fn fills(style: u32, a: Area, screens: &[(Area, Area)]) -> Option<bool> {
    let has = |s: WINDOW_STYLE| style & s.0 == s.0;
    // Maximised ones end at the taskbar. Where there is none, their title or sizing frame gives them away.
    let normal = has(WS_CAPTION) || has(WS_MAXIMIZE | WS_THICKFRAME);
    screens.iter().filter(|(s, _)| a.left <= s.left && a.top <= s.top && a.right >= s.right && a.bottom >= s.bottom).map(|(s, work)| !normal || work != s).max()
}

/// The place of a window with its invisible frame, if it is large enough to matter.
unsafe fn outer(window: HWND) -> Option<RECT> {
    let mut r = RECT::default();
    unsafe { GetWindowRect(window, &mut r) }.ok()?;
    (r.right - r.left >= TINY && r.bottom - r.top >= TINY).then_some(r)
}

/// A layered window hides something only if it is opaque as a whole; with an alpha per pixel nobody can tell.
unsafe fn solid(window: HWND) -> bool {
    let (mut alpha, mut flags) = (0, LAYERED_WINDOW_ATTRIBUTES_FLAGS(0));
    unsafe { GetLayeredWindowAttributes(window, None, Some(&mut alpha), Some(&mut flags)) }.is_ok() && flags == LWA_ALPHA && alpha == 255
}

/// What one sees of a window, without the invisible sizing frame around it.
unsafe fn bounds(window: HWND) -> Option<Area> {
    let mut r = RECT::default();
    unsafe { DwmGetWindowAttribute(window, DWMWA_EXTENDED_FRAME_BOUNDS, (&raw mut r).cast(), size_of::<RECT>() as u32) }.ok()?;
    Some(area(r))
}

/// Windows cut to a shape hide what the shape covers. Very ragged ones count as open, that costs least.
unsafe fn shape(window: HWND, outer: RECT, windows: &mut Vec<Area>) {
    #[repr(C)]
    struct Data { head: RGNDATAHEADER, parts: [RECT; 64] }
    let mut data = Data { head: Default::default(), parts: [RECT::default(); 64] };
    unsafe {
        let region = CreateRectRgn(0, 0, 0, 0);
        GetWindowRgn(window, region);
        let done = GetRegionData(region, size_of::<Data>() as u32, Some((&raw mut data).cast()));
        let _ = DeleteObject(region.into());
        if done == 0 || data.head.nCount as usize > data.parts.len() { return; }
    }
    windows.extend(data.parts[..data.head.nCount as usize].iter().map(|r| Area { left: r.left + outer.left, top: r.top + outer.top, right: r.right + outer.left, bottom: r.bottom + outer.top }));
}

fn area(r: RECT) -> Area { Area { left: r.left, top: r.top, right: r.right, bottom: r.bottom } }

/// All monitors with their work areas.
fn screens(out: &mut Vec<(Area, Area)>) {
    unsafe extern "system" fn each(monitor: HMONITOR, _: HDC, _: *mut RECT, out: LPARAM) -> BOOL {
        let mut info = MONITORINFO { cbSize: size_of::<MONITORINFO>() as u32, ..Default::default() };
        unsafe { if GetMonitorInfoW(monitor, &mut info).as_bool() { (*(out.0 as *mut Vec<(Area, Area)>)).push((area(info.rcMonitor), area(info.rcWork))); } }
        TRUE
    }
    out.clear();
    unsafe { let _ = EnumDisplayMonitors(None, None, Some(each), LPARAM(out as *mut _ as isize)); }
}

const SESSIONS: PCWSTR = w!("wtsapi32.dll");

/// From now on `window` hears when this session is locked and the like.
fn hear_of_session(window: HWND) -> Result<()> {
    // SAFETY: here and below the signatures are those of wtsapi32.h.
    let hear: unsafe extern "system" fn(HWND, u32) -> BOOL = unsafe { transmute(late(SESSIONS, s!("WTSRegisterSessionNotification"))?) };
    unsafe { hear(window, NOTIFY_FOR_THIS_SESSION) }.ok()
}

fn no_more_of_session(window: HWND) {
    let Ok(end) = late(SESSIONS, s!("WTSUnRegisterSessionNotification")) else { return };
    let _ = unsafe { transmute::<unsafe extern "system" fn() -> isize, unsafe extern "system" fn(HWND) -> BOOL>(end)(window) };
}

/// Whether this session is locked, and whether it is without a screen, as after a change of user.
fn session() -> Result<(bool, bool)> {
    unsafe {
        let ask: unsafe extern "system" fn(isize, u32, WTS_INFO_CLASS, *mut PWSTR, *mut u32) -> BOOL = transmute(late(SESSIONS, s!("WTSQuerySessionInformationW"))?);
        let free: unsafe extern "system" fn(*mut c_void) = transmute(late(SESSIONS, s!("WTSFreeMemory"))?);
        let (mut data, mut size) = (PWSTR::null(), 0);
        ask(0, WTS_CURRENT_SESSION, WTSSessionInfoEx, &mut data, &mut size).ok()?;
        // SAFETY: for this question Windows returns such a structure, which has only one level.
        let info = (*data.0.cast::<WTSINFOEXW>()).Data.WTSInfoExLevel1;
        free(data.0.cast());
        Ok((info.SessionFlags == WTS_SESSIONSTATE_LOCK as i32, info.SessionState != WTSActive))
    }
}

/// A remote session that leaves out the wallpaper to save bandwidth should not get a moving one either.
fn bare_remote() -> bool {
    let mut path = [0u16; 260];
    unsafe { GetSystemMetrics(SM_REMOTESESSION) != 0 && SystemParametersInfoW(SPI_GETDESKWALLPAPER, path.len() as u32, Some(path.as_mut_ptr() as *mut c_void), Default::default()).is_ok() && path[0] == 0 }
}

#[cfg(test)]
mod tests;
