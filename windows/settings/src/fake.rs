//! Only for looking at the window and measuring it, never shipped: plays a script instead of a person, and takes pictures.
//!
//!   seewetter-settings --play "wear dark; wait 500; key Tab; shot C:/look/a.ppm; quit"
//!
//! With SEEWETTER_MONITOR="1920 1080 60 1.25" there is another main monitor: width, height, height of the taskbar, scale. For the scale of
//! the window itself there is SLINT_SCALE_FACTOR.
//!
//! With SEEWETTER_ALONE there is no network.
//!
//! The words: wear dark|light, wait <ms>, size <width> <height> (screen pixels), key [shift+]<name>, type <text>, at <x> <y>, press,
//! release (the pointer; places count from the corner in units of the window), dpi <number>, about, front, shot <file>, tell, quit.

use crate::{frame::{self, Monitor}, plan::Area, window::Settings};
use slint::{ComponentHandle, LogicalPosition, PhysicalSize, Timer, TimerMode, platform::{Key, PointerEventButton, WindowEvent}, winit_030::winit::window::WindowAttributes};
use std::{cell::Cell, env, rc::Rc, time::{Duration, Instant}};
use windows::Win32::{Foundation::*, UI::WindowsAndMessaging::*};

/// Never takes the keyboard from anybody.
pub fn attributes(attributes: WindowAttributes) -> WindowAttributes { if env::args().any(|arg| arg == "--play") { attributes.with_active(false) } else { attributes } }

pub fn monitor() -> Option<Monitor> {
    let all: Vec<f32> = env::var("SEEWETTER_MONITOR").ok()?.split(' ').filter_map(|n| n.parse().ok()).collect();
    let &[width, height, bar, scale] = &all[..] else { return None };
    let whole = Area { left: 0, top: 0, right: width as i32, bottom: height as i32 };
    Some(Monitor { whole, work: Area { bottom: whole.bottom - bar as i32, ..whole }, scale })
}

pub fn play(app: &Settings) -> Option<Timer> {
    let script = env::args().skip_while(|arg| arg != "--play").nth(1)?;
    let steps: Vec<String> = script.split(';').map(|step| step.trim().to_string()).filter(|step| !step.is_empty()).collect();
    let (timer, app, at, next, pointer) = (Timer::default(), app.as_weak(), Rc::new(Cell::new(0)), Rc::new(Cell::new(Instant::now())), Rc::new(Cell::new(LogicalPosition::default())));
    timer.start(TimerMode::Repeated, Duration::from_millis(20), move || {
        let (Some(app), Some(step)) = (app.upgrade(), steps.get(at.get())) else { return };
        if Instant::now() < next.get() { return; }
        at.set(at.get() + 1);
        let (what, rest) = step.split_once(' ').unwrap_or((step, ""));
        let numbers: Vec<f32> = rest.split(' ').filter_map(|n| n.parse().ok()).collect();
        let window = app.window();
        match what {
            "wear" => app.invoke_wear(rest == "dark"),
            "wait" => next.set(Instant::now() + Duration::from_millis(numbers[0] as u64)),
            "size" => window.set_size(PhysicalSize::new(numbers[0] as u32, numbers[1] as u32)),
            "key" => {
                let (shift, name) = rest.strip_prefix("shift+").map_or((false, rest), |name| (true, name));
                let key: slint::SharedString = match name { "Tab" => Key::Tab, "Left" => Key::LeftArrow, "Right" => Key::RightArrow, "Up" => Key::UpArrow, "Down" => Key::DownArrow, "Return" => Key::Return, "Space" => Key::Space, _ => Key::Escape }.into();
                // Backwards is a key of its own here.
                let key = if shift && name == "Tab" { Key::Backtab.into() } else { key };
                if shift { window.dispatch_event(WindowEvent::KeyPressed { text: Key::Shift.into() }); }
                window.dispatch_event(WindowEvent::KeyPressed { text: key.clone() });
                window.dispatch_event(WindowEvent::KeyReleased { text: key });
                if shift { window.dispatch_event(WindowEvent::KeyReleased { text: Key::Shift.into() }); }
            }
            "type" => for letter in rest.chars() { let text: slint::SharedString = letter.into(); window.dispatch_event(WindowEvent::KeyPressed { text: text.clone() }); window.dispatch_event(WindowEvent::KeyReleased { text }); },
            "at" => { pointer.set(LogicalPosition::new(numbers[0], numbers[1])); window.dispatch_event(WindowEvent::PointerMoved { position: pointer.get() }); }
            "press" => window.dispatch_event(WindowEvent::PointerPressed { position: pointer.get(), button: PointerEventButton::Left }),
            "release" => window.dispatch_event(WindowEvent::PointerReleased { position: pointer.get(), button: PointerEventButton::Left }),
            "dpi" => if let Some(handle) = frame::handle(&app) {
                let (dpi, mut area) = (numbers[0] as usize, RECT::default());
                unsafe { let _ = GetWindowRect(handle, &mut area); SendMessageW(handle, WM_DPICHANGED, Some(WPARAM(dpi | dpi << 16)), Some(LPARAM(&area as *const RECT as isize))); }
            },
            "about" => app.set_telling(true),
            "front" => window.dispatch_event(WindowEvent::WindowActiveChanged(true)),
            "shot" => {
                let shot = window.take_snapshot().unwrap();
                let mut out = format!("P6 {} {} 255\n", shot.width(), shot.height()).into_bytes();
                for p in shot.as_slice() { out.extend([p.r, p.g, p.b]); }
                std::fs::write(rest, out).unwrap();
            }
            "tell" => {
                if let Some(handle) = frame::handle(&app) { let mut area = RECT::default(); unsafe { let _ = GetWindowRect(handle, &mut area); } println!("window {} {} {} {}", area.left, area.top, area.right, area.bottom); }
                let (a, b) = (app.get_temperature(), app.get_strip());
                println!("scale {} size {:?} lake {}x{} temperature {} {} {} hours {} {} {} place {:?} state {:?} note {:?}", window.scale_factor(), window.size(), app.get_lake_width(), app.get_lake_height(), a.x, a.y, a.spot, b.x, b.y, b.spot, app.get_place(), app.get_state(), app.get_search_note());
            }
            "quit" => { let _ = slint::quit_event_loop(); }
            _ => panic!("what is {what}?"),
        }
    });
    Some(timer)
}
