//! Seewetter for Windows: the lake behind the desktop icons.
//!
//!   seewetter                    shows the lake; opens the settings if it runs already or has no place yet
//!   seewetter --quiet            shows the lake and opens nothing: for the start with Windows and for other programs
//!   seewetter --place <name>     looks a place up and takes its weather from now on
//!   seewetter --quit             ends the lake that runs
#![cfg_attr(not(test), windows_subsystem = "windows")]
#![deny(unsafe_op_in_unsafe_fn)]

mod conf;
mod crew;
mod desk;
mod json;
mod lake;
mod lettering;
mod news;
mod place;
mod plan;
mod player;
mod sight;
#[cfg(feature = "fake")]
mod trace;
mod tray;
mod window;
mod words;
mod zone;

use std::{env, io::Write, os::windows::io::AsRawHandle, process::{Command, ExitCode}};
use windows::{Win32::{System::{Console::*, LibraryLoader::{LOAD_LIBRARY_SEARCH_SYSTEM32, SetDefaultDllDirectories}}, UI::WindowsAndMessaging::*}, core::{HSTRING, w}};

fn main() -> ExitCode {
    // Whatever Windows still loads for us comes from its own folder, as with the libraries it has loaded already; see build.rs.
    let _ = unsafe { SetDefaultDllDirectories(LOAD_LIBRARY_SEARCH_SYSTEM32) };
    if news::serve() { return ExitCode::SUCCESS; }
    let args: Vec<String> = env::args_os().skip(1).map(|arg| arg.to_string_lossy().into()).collect();
    let done = match args.first().map(String::as_str) {
        Some("--place") => choose(&args[1..].join(" ")),
        Some("--quit") => tray::quit(),
        first => show(first == Some("--quiet")),
    };
    if done { ExitCode::SUCCESS } else { ExitCode::FAILURE }
}

/// Shows the lake until it is ended.
fn show(quiet: bool) -> bool {
    let only = tray::Only::claim();
    let settings = conf::Settings::open();
    // Without a place there is no weather. We have just been started by the user, so the window may come to the front.
    let opened = !quiet && (only.is_none() || settings.now.place.is_none()) && window::program().is_some_and(|program| Command::new(program).spawn().is_ok());
    if only.is_none() {
        if !quiet && !opened { tray::ask(); }
        return true;
    }
    let words = words::Home::read().words(&settings.now);
    let lake = env::current_exe().ok().and_then(|program| lake::Lake::open(&program.with_file_name("lake.dll")));
    let trouble = match lake.map(|lake| player::run(settings, lake)) { Some(Ok(true)) => None, Some(Err(_)) => Some(words.failed), _ => Some(words.broken) };
    if let Some(text) = trouble { say(text, true); }
    trouble.is_none()
}

/// Takes the place of this name into the settings and tells the lake if it runs.
fn choose(name: &str) -> bool {
    let mut settings = conf::Settings::open();
    let words = words::Home::read().words(&settings.now);
    let place = match place::find(name, words.code) {
        Ok(Some(place)) => place,
        Ok(None) => { say(words.unknown, true); return false }
        Err(_) => { say(words.offline, true); return false }
    };
    let found = [place.name.as_str(), &place.region].into_iter().filter(|part| !part.is_empty()).collect::<Vec<_>>().join(", ");
    if settings.edit(|conf| conf.place = Some(place)).is_err() { say(words.unwritten, true); return false; }
    tray::tell(tray::Tell::Changed);
    say(&found, false);
    true
}

/// Writes to whoever started us from a console. Without one, only trouble is worth a window.
fn say(text: &str, trouble: bool) {
    unsafe {
        let _ = AttachConsole(ATTACH_PARENT_PROCESS);
        let mut out = std::io::stdout();
        // Whoever started us may be gone already.
        if !out.as_raw_handle().is_null() { let _ = writeln!(out, "{text}"); }
        else if trouble { MessageBoxW(None, &HSTRING::from(text), w!("Seewetter"), MB_ICONERROR | MB_SETFOREGROUND); }
    }
}
