//! Opens the settings: the program for them if it lies beside this one, otherwise the file in the editor of the user.

use std::{env, path::{Path, PathBuf}, process::Command};
use windows::Win32::System::SystemInformation::GetSystemWindowsDirectoryW;

/// The settings program, if there is one.
pub fn program() -> Option<PathBuf> { Some(env::current_exe().ok()?.with_file_name("seewetter-settings.exe")).filter(|path| path.is_file()) }

/// What opens a file as if by a double click. Doing so in the lake itself would bring megabytes of Windows into it for good.
pub fn editor(file: &Path) -> Option<Command> {
    let mut command = Command::new(windows()?.join("explorer.exe"));
    command.arg(file);
    Some(command)
}

/// The folder of Windows, as Windows itself says.
fn windows() -> Option<PathBuf> {
    let mut path = [0; 260];
    let length = unsafe { GetSystemWindowsDirectoryW(Some(&mut path)) } as usize;
    (1..path.len()).contains(&length).then(|| String::from_utf16_lossy(&path[..length]).into())
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn finds_what_opens_files() {
        assert!(Path::new(editor(Path::new("C:/x.ini")).unwrap().get_program()).is_file());
        assert!(program().is_none());
    }
}
