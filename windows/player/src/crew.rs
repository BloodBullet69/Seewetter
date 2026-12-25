//! The helpers that this program has started (see `news`): none of them outlives it, however it comes to its end.

use std::{os::windows::io::AsRawHandle, process::Child, sync::OnceLock, thread, time::Duration};
use windows::Win32::{Foundation::HANDLE, System::JobObjects::*};

/// A job of Windows: whatever is in it ends when its last handle goes, as at the end of the program that holds it.
struct Crew(HANDLE);

// SAFETY: every thread may use the handle.
unsafe impl Send for Crew {}
unsafe impl Sync for Crew {}

static CREW: OnceLock<Option<Crew>> = OnceLock::new();

impl Crew {
    fn new() -> Option<Crew> {
        unsafe {
            let crew = Crew(CreateJobObjectW(None, None).ok()?);
            let mut rules = JOBOBJECT_EXTENDED_LIMIT_INFORMATION::default();
            rules.BasicLimitInformation.LimitFlags = JOB_OBJECT_LIMIT_KILL_ON_JOB_CLOSE;
            SetInformationJobObject(crew.0, JobObjectExtendedLimitInformation, &raw const rules as _, size_of_val(&rules) as u32).ok()?;
            Some(crew)
        }
    }

    fn take(&self, child: &Child) { let _ = unsafe { AssignProcessToJobObject(self.0, HANDLE(child.as_raw_handle())) }; }

    /// How many are still at work.
    fn count(&self) -> u32 {
        let mut now = JOBOBJECT_BASIC_ACCOUNTING_INFORMATION::default();
        let _ = unsafe { QueryInformationJobObject(Some(self.0), JobObjectBasicAccountingInformation, &raw mut now as _, size_of_val(&now) as u32, None) };
        now.ActiveProcesses
    }

    /// Stops all of them. Takes some milliseconds, and nothing if there are none.
    fn stop(&self) {
        let _ = unsafe { TerminateJobObject(self.0, 1) };
        for _ in 0..100 { if self.count() == 0 { break; } thread::sleep(Duration::from_millis(5)); }
    }
}

/// One more helper.
pub fn take(child: &Child) { if let Some(crew) = CREW.get_or_init(Crew::new) { crew.take(child); } }

/// For the end of the program: no helper goes on after this, so that nobody holds our files any more.
pub fn stop() { if let Some(Some(crew)) = CREW.get() { crew.stop(); } }

#[cfg(test)]
mod tests {
    use super::*;
    use std::{os::windows::process::CommandExt, process::{Command, Stdio}, time::Instant};
    use windows::Win32::{Foundation::CloseHandle, System::Threading::CREATE_NO_WINDOW};

    #[test]
    fn helpers_end_with_the_program() {
        let crew = Crew::new().unwrap();
        let ping = || Command::new("ping").args(["-n", "20", "127.0.0.1"]).stdout(Stdio::null()).creation_flags(CREATE_NO_WINDOW.0).spawn().unwrap();
        let mut all = [ping(), ping()];
        for child in &all { crew.take(child); }
        assert_eq!(crew.count(), 2);
        crew.stop();
        assert_eq!(crew.count(), 0);
        for child in &mut all { assert!(!child.wait().unwrap().success()); }
        // When the handle goes, as at the end of any program.
        let mut last = ping();
        crew.take(&last);
        let _ = unsafe { CloseHandle(crew.0) };
        let start = Instant::now();
        last.wait().unwrap();
        assert!(start.elapsed() < Duration::from_secs(5));
    }
}
