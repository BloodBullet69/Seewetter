//! The program that shows the lake on the desktop: how to start it, also with Windows.

use crate::tray::{self, CURRENT, NAME};
use std::{env, ffi::c_void, io, os::windows::process::CommandExt, path::PathBuf, process::{Command, Stdio}};
use windows::{Win32::{Foundation::ERROR_SUCCESS, System::{Registry::*, Threading::CREATE_NO_WINDOW}}, core::HSTRING};

/// The program lies beside this one.
fn program() -> io::Result<PathBuf> { Ok(env::current_exe()?.with_file_name("seewetter.exe")) }

pub fn start() -> io::Result<()> {
    // It goes on when this window is long gone, so nothing may tie the two together.
    Command::new(program()?).arg("--quiet").stdin(Stdio::null()).stdout(Stdio::null()).stderr(Stdio::null()).creation_flags(CREATE_NO_WINDOW.0).spawn().map(|_| ())
}

/// Lets the lake start with Windows, or not. While it runs it does this itself.
pub fn set_autostart(on: bool) -> io::Result<()> { tray::start_with_windows(&program()?, on) }

/// Whether somebody has switched the start off in Windows itself. Only there it can be taken back.
pub fn autostart_blocked() -> bool { blocked(CURRENT) }

fn blocked(root: &str) -> bool {
    let (mut first, mut size) = ([0u8; 64], 64u32);
    let key = HSTRING::from(format!(r"{root}\Explorer\StartupApproved\Run"));
    let answer = unsafe { RegGetValueW(HKEY_CURRENT_USER, &key, NAME, RRF_RT_REG_BINARY, None, Some(first.as_mut_ptr() as *mut c_void), Some(&mut size)) };
    answer == ERROR_SUCCESS && first[0] & 1 == 1
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn hears_that_windows_does_not_want_it() {
        // A key of our own.
        const ROOT: &str = r"Software\SeewetterSettingsTest";
        assert!(!blocked(ROOT));
        for (first, expected) in [(2u8, false), (3, true)] {
            assert!(unsafe { RegSetKeyValueW(HKEY_CURRENT_USER, &HSTRING::from(format!(r"{ROOT}\Explorer\StartupApproved\Run")), NAME, REG_BINARY.0, Some([first, 0, 0, 0].as_ptr() as _), 4) }.is_ok());
            assert_eq!(blocked(ROOT), expected);
        }
        assert!(unsafe { RegDeleteTreeW(HKEY_CURRENT_USER, &HSTRING::from(ROOT)) }.is_ok());
    }
}
