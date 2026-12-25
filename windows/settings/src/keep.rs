//! Writes the settings on a thread of its own, so that the window never waits for a disk, tells the lake about it, and
//! notices when somebody else has changed them.

use crate::{conf::{Conf, Settings}, tray};
use std::{sync::{Arc, mpsc::{Receiver, RecvTimeoutError, Sender, channel}}, thread::{self, JoinHandle}, time::Duration};

/// A change of a few values. It is made to what is in the file at that moment, so the rest stays as others have left it.
pub type Change = Arc<dyn Fn(&mut Conf) + Send + Sync>;

/// What the window gets to know.
pub enum Told { /** Somebody else has changed the settings; now they are these. */ Other(Box<Conf>), /** Whether the last change could be written. */ Written(bool) }

pub struct Keeper { to: Option<Sender<Change>>, pub told: Receiver<Told>, thread: Option<JoinHandle<()>> }

impl Keeper {
    /// `wake` is called when there is something in `told`.
    pub fn new(mut settings: Settings, wake: impl Fn() + Send + 'static) -> Keeper {
        let (to, changes) = channel::<Change>();
        let (tell, told) = channel();
        let thread = thread::spawn(move || {
            let mut good = true;
            loop {
                match changes.recv_timeout(Duration::from_secs(1)) {
                    Ok(first) => {
                        // Whatever has come meanwhile is written at once.
                        let all: Vec<Change> = std::iter::once(first).chain(changes.try_iter()).collect();
                        let now = settings.edit(|conf| for change in &all { change(conf) }).is_ok();
                        if now { tray::tell(tray::Tell::Changed); }
                        if now != good { good = now; let _ = tell.send(Told::Written(good)); wake(); }
                    }
                    Err(RecvTimeoutError::Timeout) => {}
                    Err(RecvTimeoutError::Disconnected) => return,
                }
                if settings.refresh() { let _ = tell.send(Told::Other(settings.now.clone().into())); wake(); }
            }
        });
        Keeper { to: Some(to), told, thread: Some(thread) }
    }

    pub fn change(&self, change: Change) { if let Some(to) = &self.to { let _ = to.send(change); } }
}

/// What is still on its way gets written.
impl Drop for Keeper {
    fn drop(&mut self) {
        self.to = None;
        if let Some(thread) = self.thread.take() { let _ = thread.join(); }
    }
}

#[cfg(test)]
mod tests {
    use super::*;
    use std::{env, fs, process};

    #[test]
    fn writes_everything_and_hears_of_others() {
        let folder = env::temp_dir().join(format!("seewetter-keep-{}", process::id()));
        let path = folder.join("settings.ini");
        let keeper = Keeper::new(Settings::of(path.clone()), || {});
        for i in 0..=60 { keeper.change(Arc::new(move |conf| conf.animals = i)); }
        thread::sleep(Duration::from_millis(300));
        assert_eq!(Settings::of(path.clone()).now.animals, 60);
        Settings::of(path.clone()).edit(|conf| conf.paused = true).unwrap();
        match keeper.told.recv_timeout(Duration::from_secs(5)).unwrap() { Told::Other(conf) => assert!(conf.paused && conf.animals == 60), Told::Written(_) => panic!() }
        // Closing right after a change does not lose it.
        keeper.change(Arc::new(|conf| conf.animals = 7));
        drop(keeper);
        let now = Settings::of(path.clone()).now;
        assert!(now.animals == 7 && now.paused);
        // A folder in place of the file cannot be written.
        fs::remove_file(&path).unwrap();
        fs::create_dir(&path).unwrap();
        let keeper = Keeper::new(Settings::of(path.clone()), || {});
        keeper.change(Arc::new(|conf| conf.animals = 8));
        assert!(matches!(keeper.told.recv_timeout(Duration::from_secs(5)).unwrap(), Told::Written(false)));
        drop(keeper);
        fs::remove_dir_all(folder).unwrap();
    }
}
