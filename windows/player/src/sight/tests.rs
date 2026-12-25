//! Tests of [`super`]: pure ones, and ignored ones with real windows far outside of every monitor.

use super::*;

// Declared here so that the program itself needs no further features of the windows crate.
#[link(name = "kernel32")]
unsafe extern "system" {
    fn QueryPerformanceCounter(t: *mut i64) -> BOOL;
    fn QueryPerformanceFrequency(f: *mut i64) -> BOOL;
    fn QueryProcessCycleTime(process: HANDLE, cycles: *mut u64) -> BOOL;
    fn GetCurrentThreadId() -> u32;
}

const WORK: Area = Area { left: -100, top: -50, right: 100, bottom: 50 };
fn a(left: i32, top: i32, right: i32, bottom: i32) -> Area { Area { left, top, right, bottom } }
fn left(windows: &[Area]) -> i64 { free(WORK, windows, &mut vec![]) }

#[test]
fn subtracts_exactly() {
    assert_eq!(left(&[]), 20000);
    assert_eq!(left(&[WORK]), 0);
    assert_eq!(left(&[a(-108, -58, 108, 58)]), 0);
    assert_eq!(left(&[a(-100, -50, 0, 50), a(0, -50, 100, 50)]), 0);
    assert_eq!(left(&[a(-10, -10, 10, 10)]), 19600);
    assert_eq!(left(&[a(-10, -10, 10, 10), a(0, 0, 20, 20)]), 19600 - 300);
    assert_eq!(left(&[a(-10, -10, 10, 10); 5]), 19600);
    assert_eq!(left(&[a(5, 5, 5, 40), a(9, 9, 3, 3), a(100, 0, 200, 50), a(-300, -300, -100, 300)]), 20000);
    assert_eq!(free(Area::default(), &[WORK], &mut vec![]), 0);
}

#[test]
fn agrees_with_counting_pixels() {
    let mut seed = 7u32;
    let mut next = |n: i32| { seed = seed.wrapping_mul(1664525).wrapping_add(1013904223); (seed >> 8) as i32 % n };
    for round in 0..300 {
        let windows: Vec<Area> = (0..round % 40).map(|_| { let (x, y) = (next(260) - 130, next(140) - 70); a(x, y, x + next(70), y + next(50)) }).collect();
        let open = (WORK.top..WORK.bottom).flat_map(|y| (WORK.left..WORK.right).map(move |x| (x, y)))
            .filter(|&(x, y)| !windows.iter().any(|w| x >= w.left && x < w.right && y >= w.top && y < w.bottom)).count();
        assert_eq!(left(&windows), open as i64, "round {round}");
    }
}

#[test]
fn gate_waits_before_stopping_and_starts_at_once() {
    let mut g = Gate::new(1.0);
    g.pass(0.03, 1000); assert!(g.runs); assert_eq!(g.wait(1200), Some(300));
    g.pass(0.05, 1300); assert!(g.runs); assert_eq!(g.wait(1300), None);
    g.pass(0.0, 1400); g.pass(0.0, 1899); assert!(g.runs);
    g.pass(0.0, 1900); assert!(!g.runs); assert_eq!(g.wait(1900), None);
    g.pass(0.05, 2000); assert!(!g.runs);
    g.pass(0.06, 2001); assert!(g.runs);
    assert!(!Gate::new(0.0).runs);
}

#[test]
fn knows_full_screen_from_maximised() {
    let (screen, work) = (a(0, 0, 2560, 1440), a(0, 0, 2560, 1392));
    let (bar, bare) = ([(screen, work)], [(screen, screen)]);
    let (game, titled, frameless) = (WS_POPUP.0, WS_OVERLAPPEDWINDOW.0, (WS_POPUP | WS_THICKFRAME | WS_MAXIMIZE).0);
    let larger = a(-10, -40, 2570, 1450);
    for (area, screens) in [(screen, &bar), (screen, &bare), (larger, &bare)] { assert_eq!(fills(game, area, screens), Some(true)); }
    // Nothing maximised covers a taskbar, so there the style does not matter.
    assert_eq!(fills(titled, screen, &bar), Some(true), "a game that keeps its title style");
    for style in [game, titled, frameless] { assert_eq!(fills(style, work, &bar), None, "leaves the taskbar"); }
    for style in [titled, frameless] { assert_eq!(fills(style, larger, &bare), Some(false), "probably maximised"); }
    let second = a(-1920, 0, 0, 1080);
    assert_eq!(fills(game, second, &[bar[0], (second, second)]), Some(true), "on the second monitor");
}

// From here on with real windows, but far outside of every monitor: nobody sees them.
// cargo test --release -- --ignored --nocapture --test-threads=1

const FAR: Area = Area { left: -30000, top: -30000, right: -28000, bottom: -29000 };
fn far(out: &mut Vec<(Area, Area)>) { out.clear(); out.push((FAR, Area { bottom: FAR.bottom - 48, ..FAR })); }

unsafe extern "system" fn plain(h: HWND, m: u32, w: WPARAM, l: LPARAM) -> LRESULT { unsafe { DefWindowProcW(h, m, w, l) } }

fn window(extra: WINDOW_EX_STYLE, style: WINDOW_STYLE, r: Area) -> HWND { of_class(w!("SeewetterTest"), extra, style, r) }
fn of_class(name: PCWSTR, extra: WINDOW_EX_STYLE, style: WINDOW_STYLE, r: Area) -> HWND { unsafe {
    // As in the program; otherwise Windows mixes real and scaled pixels.
    let _ = windows::Win32::UI::HiDpi::SetProcessDpiAwarenessContext(windows::Win32::UI::HiDpi::DPI_AWARENESS_CONTEXT_PER_MONITOR_AWARE_V2);
    let class = WNDCLASSW { lpfnWndProc: Some(plain), lpszClassName: name, ..Default::default() };
    RegisterClassW(&class);
    CreateWindowExW(extra | WS_EX_NOACTIVATE | WS_EX_TOOLWINDOW, name, w!(""), style, r.left, r.top, r.width(), r.height(), None, None, None, None).unwrap()
} }

fn covered(h: HWND) -> i64 {
    let mut found = Found::default();
    assert!(unsafe { cover(h, 0, &[], &mut found) });
    let whole = free(FAR, &[], &mut vec![]);
    whole - free(FAR, &found.windows, &mut vec![])
}

#[test]
#[ignore = "opens windows"]
fn filters() { unsafe {
    let r = a(-29900, -29900, -29500, -29600);
    let all = 400 * 300;
    let h = window(WINDOW_EX_STYLE(0), WS_POPUP, r);
    assert_eq!(covered(h), 0, "hidden");
    let _ = ShowWindow(h, SW_SHOWNOACTIVATE);
    assert_eq!(covered(h), all, "plain");
    let on = TRUE;
    DwmSetWindowAttribute(h, DWMWA_CLOAK, (&raw const on).cast(), 4).unwrap();
    assert_eq!(covered(h), 0, "cloaked");
    let _ = DestroyWindow(h);

    let h = window(WS_EX_LAYERED, WS_POPUP | WS_VISIBLE, r);
    assert_eq!(covered(h), 0, "layered, never set");
    for (key, alpha, flags, want) in [(0, 255, LWA_ALPHA, all), (0, 254, LWA_ALPHA, 0), (0, 0, LWA_ALPHA, 0), (5, 255, LWA_COLORKEY, 0), (5, 255, LWA_ALPHA | LWA_COLORKEY, 0)] {
        SetLayeredWindowAttributes(h, COLORREF(key), alpha, flags).unwrap();
        assert_eq!(covered(h), want, "layered {alpha} {flags:?}");
    }
    SetWindowLongW(h, GWL_EXSTYLE, GetWindowLongW(h, GWL_EXSTYLE) | WS_EX_TRANSPARENT.0 as i32);
    SetLayeredWindowAttributes(h, COLORREF(0), 255, LWA_ALPHA).unwrap();
    assert_eq!(covered(h), 0, "click-through");
    let _ = DestroyWindow(h);

    let h = window(WINDOW_EX_STYLE(0), WS_POPUP | WS_VISIBLE, r);
    SetWindowRgn(h, Some(CreateRectRgn(10, 10, 110, 60)), false);
    assert_eq!(covered(h), 5000, "simple region");
    let (ring, hole) = (CreateRectRgn(0, 0, 400, 300), CreateRectRgn(100, 100, 200, 200));
    CombineRgn(Some(ring), Some(ring), Some(hole), RGN_DIFF);
    SetWindowRgn(h, Some(ring), false);
    assert_eq!(covered(h), all - 10000, "ring");
    SetWindowRgn(h, Some(CreateRoundRectRgn(0, 0, 401, 301, 20, 20)), false);
    assert!((all - 200..all).contains(&covered(h)), "rounded {}", covered(h));
    SetWindowRgn(h, Some(CreateEllipticRgn(0, 0, 400, 300)), false);
    assert_eq!(covered(h), 0, "too ragged");
    let _ = DestroyWindow(h);

    // The sizing frame of a normal window is invisible left, right and below.
    let h = window(WINDOW_EX_STYLE(0), WS_OVERLAPPEDWINDOW, r);
    let _ = ShowWindow(h, SW_SHOWNOACTIVATE);
    println!("400 x 300 with sizing frame hides {} of {all}, {:?}", covered(h), bounds(h));
    assert!(covered(h) < all && covered(h) > all * 9 / 10);
    let _ = ShowWindow(h, SW_SHOWMINNOACTIVE);
    assert_eq!(covered(h), 0, "minimised");
    let _ = DestroyWindow(h);

    let mut areas = vec![]; far(&mut areas);
    let game = |class, extra| {
        let h = of_class(class, extra, WS_POPUP | WS_VISIBLE, FAR);
        let mut found = Found::default(); cover(h, 0, &areas, &mut found);
        let _ = DestroyWindow(h); found.game
    };
    assert!(game(w!("SeewetterTest"), WINDOW_EX_STYLE(0)), "a game, though not in front");
    for class in FILMS { assert!(!game(class, WINDOW_EX_STYLE(0)), "a film"); }
    assert!(!game(w!("SeewetterTest"), WS_EX_LAYERED), "an overlay one can look through");
    let mut found = Found::default();
    assert!(!cover(GetShellWindow(), 0, &[(Area::default(), Area::default())], &mut found), "the desktop ends the search");
    assert!(!found.game && found.windows.is_empty(), "the desktop itself");
} }

fn ticks() -> i64 { let mut t = 0; unsafe { let _ = QueryPerformanceCounter(&mut t); } t }

thread_local! { static SIGHT: std::cell::RefCell<Option<Sight>> = const { std::cell::RefCell::new(None) }; static LOOKS: Cell<u32> = const { Cell::new(0) }; static PICTURES: Cell<u32> = const { Cell::new(0) }; static HEARD: Cell<u32> = const { Cell::new(0) }; }
const NEWS: u32 = WM_APP + 1;

unsafe extern "system" fn proc(h: HWND, m: u32, w: WPARAM, l: LPARAM) -> LRESULT {
    SIGHT.with_borrow_mut(|s| match s {
        Some(s) => { if m == WM_TIMER { LOOKS.set(LOOKS.get() + 1); } s.handle(m, w, l); if HEARD.get() != 0 { listen_to(HEARD.get()); } }
        None => if m == WM_POWERBROADCAST { println!("power state came inside new()"); }
    });
    unsafe { DefWindowProcW(h, m, w, l) }
}

/// Runs the message loop for so long or until the first news; gives the time of the news.
fn pump(ms: u64, until_news: bool) -> Option<i64> { unsafe {
    let end = GetTickCount64() + ms;
    let mut news = None;
    loop {
        let mut m = MSG::default();
        while PeekMessageW(&mut m, None, 0, 0, PM_REMOVE).as_bool() {
            if m.message == NEWS && m.wParam.0 == PICTURE { PICTURES.set(PICTURES.get() + 1); }
            else if m.message == NEWS { news = Some(ticks()); if until_news { return news; } }
            DispatchMessageW(&m);
        }
        let now = GetTickCount64();
        if now >= end { return news; }
        MsgWaitForMultipleObjects(None, false, (end - now) as u32, QS_ALLINPUT);
    }
} }

/// Sleeps until something comes, and answers it.
fn step(ms: u32) { unsafe {
    MsgWaitForMultipleObjects(None, false, ms, QS_ALLINPUT);
    let mut m = MSG::default();
    while PeekMessageW(&mut m, None, 0, 0, PM_REMOVE).as_bool() { DispatchMessageW(&m); }
} }

fn cycles() -> u64 { let mut c = 0; unsafe { let _ = QueryProcessCycleTime(HANDLE(-1isize as *mut c_void), &mut c); } c }
/// The movements of the other thread are only heard while it is in front, which the test must not bring about.
/// Every look follows the real thread in front again; so this is repeated after each while HEARD is set.
fn listen_to(thread: u32) { HEARD.set(thread); FRONT.set(Some((thread, Hook::new(EVENT_OBJECT_LOCATIONCHANGE, EVENT_OBJECT_LOCATIONCHANGE, thread)))); }
fn why() -> Why { SIGHT.with_borrow(|s| s.as_ref().unwrap().now()[0].why) }
fn share() -> f32 { SIGHT.with_borrow(|s| s.as_ref().unwrap().now()[0].share) }

/// The other program in the test below: does what it is told and says when.
#[test]
#[ignore = "only started by the test live"]
fn other() {
    if std::env::var("SIGHT_OTHER").is_err() { return; }
    let large = || window(WINDOW_EX_STYLE(0), WS_OVERLAPPEDWINDOW, Area { left: FAR.left - 10, top: FAR.top - 10, right: FAR.right + 10, bottom: FAR.bottom + 10 });
    let mut h = large();
    let mut game = HWND::default();
    let aside = window(WINDOW_EX_STYLE(0), WS_POPUP | WS_VISIBLE, a(-29900, -29900, -29800, -29800));
    println!("thread {}", unsafe { GetCurrentThreadId() });
    for line in std::io::stdin().lines() { unsafe {
        println!("at {}", ticks());
        match line.unwrap().as_str() {
            "show" => { let _ = ShowWindow(h, SW_SHOWNOACTIVATE); }
            "close" => { let _ = DestroyWindow(h); }
            "open" => { h = large(); let _ = ShowWindow(h, SW_SHOWNOACTIVATE); }
            "hide" => { let _ = ShowWindow(h, SW_HIDE); }
            "minimise" => { let _ = ShowWindow(h, SW_SHOWMINNOACTIVE); }
            "cloak" => cloak(h, true),
            "uncloak" => { cloak(h, false); let _ = ShowWindow(h, SW_SHOWNOACTIVATE); }
            "aside" => { let _ = SetWindowPos(h, None, 3000 + FAR.left, FAR.top, 0, 0, SWP_NOSIZE | SWP_NOACTIVATE | SWP_NOZORDER); }
            "back" => { if !IsWindow(Some(h)).as_bool() { h = large(); let _ = ShowWindow(h, SW_SHOWNOACTIVATE); } cloak(h, false); let _ = SetWindowPos(h, None, FAR.left - 10, FAR.top - 10, 0, 0, SWP_NOSIZE | SWP_NOACTIVATE | SWP_NOZORDER); }
            "wander" => for i in 0..3000 {
                let _ = SetWindowPos(aside, None, -29900 + i % 500, -29900, 0, 0, SWP_NOSIZE | SWP_NOACTIVATE | SWP_NOZORDER);
                std::thread::sleep(std::time::Duration::from_millis(1));
            },
            // As browsers do: windows inside of windows go all the time.
            "churn" => { std::thread::spawn(|| {
                let p = window(WINDOW_EX_STYLE(0), WS_POPUP, a(-29000, -29000, -28900, -28900));
                for _ in 0..4000 {
                    let c = CreateWindowExW(WINDOW_EX_STYLE(0), w!("SeewetterTest"), None, WS_CHILD, 0, 0, 90, 90, Some(p), None, None, None).unwrap();
                    std::thread::sleep(std::time::Duration::from_millis(3));
                    let _ = DestroyWindow(c);
                }
            }); }
            // The small one and the one that covers everything take turns on top.
            "raise" => for _ in 0..1500 {
                for w in [aside, h] { let _ = SetWindowPos(w, Some(HWND_TOP), 0, 0, 0, 0, SWP_NOMOVE | SWP_NOSIZE | SWP_NOACTIVATE); }
                std::thread::sleep(std::time::Duration::from_millis(1));
            },
            "game" => { game = of_class(w!("SeewetterGame"), WINDOW_EX_STYLE(0), WS_POPUP | WS_VISIBLE, OTHER); }
            "film" => { game = of_class(w!("mpv"), WINDOW_EX_STYLE(0), WS_POPUP | WS_VISIBLE, OTHER); }
            "over" => { let _ = DestroyWindow(game); }
            "die" => std::process::abort(),
            _ => return,
        }
        let mut m = MSG::default();
        while PeekMessageW(&mut m, None, 0, 0, PM_REMOVE).as_bool() { DispatchMessageW(&m); }
    } }
}

fn cloak(h: HWND, on: bool) { let on = BOOL::from(on); unsafe { let _ = DwmSetWindowAttribute(h, DWMWA_CLOAK, (&raw const on).cast(), 4); } }

/// A window that gets everything a [`Sight`] needs to hear.
fn listener() -> HWND { unsafe {
    let class = WNDCLASSW { lpfnWndProc: Some(proc), lpszClassName: w!("SeewetterSight"), ..Default::default() };
    RegisterClassW(&class);
    CreateWindowExW(WINDOW_EX_STYLE(0), w!("SeewetterSight"), None, WS_POPUP, 0, 0, 0, 0, None, None, None, None).unwrap()
} }

/// Two monitors, both outside of the real ones.
const OTHER: Area = Area { left: -27000, right: -25000, ..FAR };
fn far_two(out: &mut Vec<(Area, Area)>) { far(out); out.push((OTHER, OTHER)); }

/// The state of the session at the start, the wallpaper of a remote session and the picture of the minute.
#[test]
#[ignore = "needs an unlocked session"]
fn messages() {
    let h = listener();
    let mut s = Sight::with(h, NEWS, Rules { full_screen: true, saver: true }, far);
    assert!(s.told);
    assert_eq!((s.locked, s.away), (false, false));
    s.saver = false;
    let whys = |s: &Sight| s.now()[0].why;
    // Pictures asked for since the last time.
    let pictures = || { PICTURES.set(0); pump(0, false); PICTURES.get() };
    s.look(false); pictures();

    // A look finds the monitors again.
    s.areas.clear(); s.handle(WM_SETTINGCHANGE, WPARAM(SPI_SETDESKWALLPAPER.0 as usize), LPARAM(0));
    assert_eq!(s.areas.len(), 1);
    s.areas.clear(); s.handle(WM_SETTINGCHANGE, WPARAM(SPI_SETMOUSE.0 as usize), LPARAM(0));
    assert!(s.areas.is_empty());

    let session = |s: &mut Sight, what: u32| s.handle(WM_WTSSESSION_CHANGE, WPARAM(what as usize), LPARAM(0));
    session(&mut s, WTS_CONSOLE_DISCONNECT); assert_eq!(whys(&s), Why::Locked);
    session(&mut s, WTS_SESSION_UNLOCK); assert_eq!(whys(&s), Why::Seen, "unlocked without news of the connection");

    s.drawn = None; s.look(false);
    assert_eq!(pictures(), 0, "a moving lake needs none");
    for (dark, locked, asleep, saver, want) in [(false, false, false, true, 1), (true, false, false, true, 0), (false, true, false, false, 0), (false, false, true, false, 0)] {
        (s.dark, s.locked, s.asleep, s.saver, s.drawn) = (dark, locked, asleep, saver, None);
        s.look(false);
        assert_eq!(pictures(), want, "{:?}", whys(&s));
        s.look(false);
        assert_eq!(pictures(), 0, "{:?}: only one a minute", whys(&s));
    }
    drop(s);
    unsafe { let _ = DestroyWindow(h); }
}

#[test]
#[ignore = "opens windows of another process"]
fn live() {
    use std::{io::{BufRead, Write}, process::*};
    let mut child = Command::new(std::env::current_exe().unwrap()).args(["--ignored", "--exact", "sight::tests::other", "--nocapture"])
        .env("SIGHT_OTHER", "1").stdin(Stdio::piped()).stdout(Stdio::piped()).spawn().unwrap();
    let mut tell = child.stdin.take().unwrap();
    let mut heard = std::io::BufReader::new(child.stdout.take().unwrap()).lines().map_while(std::result::Result::ok);
    // The test harness writes its own words in front of the first line.
    let mut number = |word: &str| loop { let l = heard.next().unwrap(); if let Some(i) = l.find(word) { return l[i + word.len()..].trim().parse::<i64>().unwrap(); } };
    let thread = number("thread ") as u32;

    let h = listener();
    let sight = Sight::with(h, NEWS, Rules { full_screen: false, saver: false }, far);
    SIGHT.set(Some(sight));
    pump(300, false);
    assert_eq!(why(), Why::Seen);
    let mut freq = 0; unsafe { let _ = QueryPerformanceFrequency(&mut freq); }

    for (gone, there) in [("hide", "show"), ("minimise", "show"), ("cloak", "uncloak"), ("close", "open"), ("aside", "back")] {
        let mut starts = vec![];
        for _ in 0..6 {
            writeln!(tell, "{there}").unwrap();
            let at = number("at ");
            let stop = pump(2500, true).unwrap_or_else(|| panic!("{there}: no stop, share {}", share()));
            assert_eq!(why(), Why::Covered);
            let stop = (stop - at) * 1000 / freq;
            assert!((500..1900).contains(&stop), "{there}: stopped after {stop} ms");
            pump(250, false);
            listen_to(thread);
            writeln!(tell, "{gone}").unwrap();
            let at = number("at ");
            let start = pump(6000, true).unwrap_or_else(|| panic!("{gone}: no start"));
            assert_eq!(why(), Why::Seen);
            HEARD.set(0);
            starts.push((start - at) as f64 * 1000.0 / freq as f64);
        }
        println!("{gone:9} seen again after ms: {:.1?}", starts);
    }

    // The same while another program is busy; news must not wait for the looks that causes.
    let mut waits = vec![];
    writeln!(tell, "close").unwrap(); number("at ");
    writeln!(tell, "churn").unwrap(); number("at ");
    for i in 0..10 {
        writeln!(tell, "{}", if i == 0 { "open" } else { "show" }).unwrap(); number("at ");
        pump(2500, true).expect("no stop"); pump(200 + i * 17, false);
        writeln!(tell, "minimise").unwrap();
        let at = number("at ");
        waits.push((pump(6000, true).expect("no start") - at) as f64 * 1000.0 / freq as f64);
    }
    waits.sort_by(f64::total_cmp);
    println!("beside a busy program seen again after ms: {waits:.0?}");
    assert!(waits[5] < 60.0);

    // Covered all the time, but the covering window keeps jumping to the top.
    writeln!(tell, "show").unwrap(); number("at ");
    pump(2500, true).expect("no stop"); pump(250, false);
    writeln!(tell, "raise").unwrap(); number("at ");
    let (mut screens, mut found, mut missed, mut wrong, end) = (vec![], Found::default(), 0, 0, ticks() + 2 * freq);
    far(&mut screens);
    while ticks() < end {
        if unsafe { walk(&screens, &mut found) } && free(FAR, &found.windows, &mut vec![]) > 0 { missed += 1; }
        SIGHT.with_borrow_mut(|s| s.as_mut().unwrap().look(false));
        if why() == Why::Seen { wrong += 1; SIGHT.with_borrow_mut(|s| { let s = s.as_mut().unwrap(); s.gates[0] = Gate::default(); s.views[0].why = Why::Covered; }); }
    }
    println!("raised again and again: {missed} walks missed it, {wrong} false starts");
    assert!(wrong <= missed / 10);
    pump(1500, false);
    writeln!(tell, "minimise").unwrap(); number("at ");
    pump(6000, false); assert_eq!(why(), Why::Seen);

    // Full screen on one of two monitors, never in front, as these windows do not take the focus.
    SIGHT.with_borrow_mut(|s| { let s = s.as_mut().unwrap(); s.screens = far_two; s.set(Rules { full_screen: true, saver: false }); });
    let both = || SIGHT.with_borrow(|s| s.as_ref().unwrap().now().iter().map(|v| v.why).collect::<Vec<_>>());
    for (what, want, pictures) in [("game", [Why::FullScreen; 2], 0), ("film", [Why::Seen, Why::Covered], 1)] {
        writeln!(tell, "{what}").unwrap(); number("at ");
        pump(2500, false); assert_eq!(both(), want, "{what}");
        PICTURES.set(0);
        SIGHT.with_borrow_mut(|s| { let s = s.as_mut().unwrap(); s.drawn = None; s.look(false); });
        pump(100, false); assert_eq!(PICTURES.get(), pictures, "{what}");
        writeln!(tell, "over").unwrap(); number("at ");
        pump(1500, false); assert_eq!(both(), [Why::Seen; 2], "{what} is over");
    }
    SIGHT.with_borrow_mut(|s| { let s = s.as_mut().unwrap(); s.screens = far; s.set(Rules { full_screen: false, saver: false }); });

    // The cost: nothing happens, then a window that moves a thousand times a second.
    for (what, moving) in [("quiet", false), ("moving, heard", true)] {
        if moving { listen_to(thread); writeln!(tell, "wander").unwrap(); number("at "); }
        LOOKS.set(0);
        let (c, t) = (cycles(), ticks());
        while ticks() - t < 4 * freq { step(1000); }
        HEARD.set(0);
        println!("{what}: {:.2} million cycles/s, {:.1} looks/s", (cycles() - c) as f64 / 4e6, LOOKS.get() as f64 / 4.0);
    }

    writeln!(tell, "show").unwrap(); number("at ");
    pump(2500, true); assert_eq!(why(), Why::Covered); pump(250, false);
    writeln!(tell, "die").unwrap();
    let at = number("at ");
    let start = pump(6000, true).expect("start after the end of the program");
    println!("program ended: seen again after {:.1} ms", (start - at) as f64 * 1000.0 / freq as f64);
    let _ = child.wait();

    // Messages about session and power, as Windows would send them.
    let say = |m: u32, w: u32| { SIGHT.with_borrow_mut(|s| s.as_mut().unwrap().handle(m, WPARAM(w as usize), LPARAM(0))); why() };
    assert_eq!(say(WM_WTSSESSION_CHANGE, WTS_SESSION_LOCK), Why::Locked);
    // What was already in the queue may still come.
    pump(100, false);
    LOOKS.set(0); let c = cycles(); pump(2000, false);
    println!("locked: {} looks, {:.3} million cycles/s", LOOKS.get(), (cycles() - c) as f64 / 2e6);
    assert_eq!(LOOKS.get(), 0);
    assert_eq!(say(WM_POWERBROADCAST, PBT_APMSUSPEND), Why::Asleep);
    assert_eq!(say(WM_POWERBROADCAST, PBT_APMRESUMEAUTOMATIC), Why::Locked);
    assert_eq!(say(WM_WTSSESSION_CHANGE, WTS_SESSION_UNLOCK), Why::Seen);
    let setting = |id: GUID, value: u8| {
        let mut s = POWERBROADCAST_SETTING { PowerSetting: id, DataLength: 4, Data: [value] };
        // Data is declared as one byte but followed by three more of padding, which are 0 here.
        unsafe { (&raw mut s.Data).cast::<u32>().write_unaligned(value as u32); }
        SIGHT.with_borrow_mut(|x| x.as_mut().unwrap().handle(WM_POWERBROADCAST, WPARAM(PBT_POWERSETTINGCHANGE as usize), LPARAM(&raw const s as isize))); why()
    };
    assert_eq!(setting(DISPLAY, 0), Why::DisplayOff);
    assert_eq!(setting(DISPLAY, 2), Why::Seen);
    assert_eq!(setting(SAVER, 1), Why::Seen);
    SIGHT.with_borrow_mut(|s| s.as_mut().unwrap().set(Rules::default()));
    assert_eq!(why(), Why::Saver);
    assert_eq!(setting(SAVER, 0), Why::Seen);
    SIGHT.take();
    unsafe { let _ = DestroyWindow(h); }
}
