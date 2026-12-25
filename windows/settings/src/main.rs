//! The settings of Seewetter for Windows: the desktop in small, on which the writing can be moved, and the few things that can be
//! chosen. Everything counts at once; the lake on the desktop hears of it.
//!
//! Its own program, so that nothing of it stays in memory when the window is closed. What it shares with the player it takes from
//! there.
#![cfg_attr(not(test), windows_subsystem = "windows")]
#![deny(unsafe_op_in_unsafe_fn)]

mod background;
#[cfg(feature = "fake")]
mod fake;
mod frame;
mod keep;
mod look;
mod say;
mod search;
mod small;
mod spots;
mod weather;
mod window;

macro_rules! of_the_player { ($($name:ident = $file:literal;)*) => { $(#[allow(dead_code)] #[path = $file] mod $name;)* }; }
of_the_player! {
    conf = "../../player/src/conf.rs";
    crew = "../../player/src/crew.rs";
    json = "../../player/src/json.rs";
    lake = "../../player/src/lake.rs";
    lettering = "../../player/src/lettering.rs";
    news = "../../player/src/news.rs";
    opener = "../../player/src/window.rs";
    place = "../../player/src/place.rs";
    plan = "../../player/src/plan.rs";
    tray = "../../player/src/tray.rs";
    words = "../../player/src/words.rs";
    zone = "../../player/src/zone.rs";
}

use windows::Win32::System::LibraryLoader::{LOAD_LIBRARY_SEARCH_SYSTEM32, SetDefaultDllDirectories};

fn main() {
    // Whatever Windows still loads for us comes from its own folder, as with the libraries it has loaded already; see build.rs.
    let _ = unsafe { SetDefaultDllDirectories(LOAD_LIBRARY_SEARCH_SYSTEM32) };
    let Some(_only) = frame::Only::claim() else { return };
    // Without a window there is nobody to tell.
    let _ = window::run();
}
