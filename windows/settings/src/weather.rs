//! The weather for the small picture: what the lake on the desktop has stored. Only if there is nothing for the place, and nobody
//! else fetches it, it is fetched here and stored in the same way, so that the lake has it too.

use crate::{conf, news, search, zone};
use std::{fs, path::{Path, PathBuf}, sync::mpsc::{Receiver, TryRecvError, channel}, thread, time::{Duration, Instant, SystemTime}};

/// So long the lake on the desktop gets for fetching it itself.
const PATIENCE: Duration = Duration::from_secs(4);
/// After a failure it is tried again so much later.
const AGAIN: Duration = Duration::from_secs(60);

/// An answer of the weather service, when it came, and how far the clocks there are ahead of UTC.
#[derive(Clone, Debug, PartialEq)]
pub struct Answer { pub text: String, pub fetched: i64, pub offsets: Vec<zone::Offset> }

pub struct Weather {
    file: PathBuf,
    address: Option<String>,
    /// The file as it was last read.
    seen: Option<SystemTime>,
    /// There is an answer for this address.
    good: bool,
    since: Instant,
    under_way: Option<Receiver<()>>,
    tried: Option<Instant>,
}

impl Weather {
    pub fn new() -> Weather { Weather { file: conf::folder().join("forecast.json"), address: None, seen: None, good: false, since: Instant::now(), under_way: None, tried: None } }

    /// Another place. True if it really is another one: then the old weather is over.
    pub fn turn_to(&mut self, address: Option<String>) -> bool {
        if address == self.address { return false; }
        *self = Weather { file: self.file.clone(), address, ..Weather::new() };
        true
    }

    /// The answer if there is a new one. Costs next to nothing if not. `others` says that the lake runs and fetches by itself.
    pub fn look(&mut self, others: bool) -> Option<Answer> {
        let address = self.address.as_ref()?;
        let when = fs::metadata(&self.file).and_then(|m| m.modified()).ok();
        if when.is_some() && when != self.seen {
            self.seen = when;
            if let Some(answer) = read(&self.file, address) { self.good = true; return Some(answer); }
        }
        if self.under_way.as_ref().is_some_and(|done| matches!(done.try_recv(), Err(TryRecvError::Empty))) { return None; }
        self.under_way = None;
        let wait = if others { PATIENCE } else { Duration::ZERO };
        if !self.good && self.since.elapsed() >= wait && self.tried.is_none_or(|then| then.elapsed() > AGAIN) { self.fetch(address.clone()); }
        None
    }

    fn fetch(&mut self, address: String) {
        let ((done, under_way), file) = (channel(), self.file.clone());
        (self.under_way, self.tried) = (Some(under_way), Some(Instant::now()));
        thread::spawn(move || {
            let _ = search::fetch(&address).and_then(|answer| news::write(&file, &address, &answer));
            let _ = done.send(());
        });
    }
}

/// The stored answer, if it is for this address.
fn read(file: &Path, address: &str) -> Option<Answer> {
    let (all, when) = news::read(file, address)?;
    let (offsets, text) = all.split_once('\n')?;
    Some(Answer { text: text.into(), fetched: when.duration_since(SystemTime::UNIX_EPOCH).ok()?.as_millis() as i64, offsets: zone::read(offsets) })
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn reads_what_the_lake_has_stored() {
        let folder = std::env::temp_dir().join(format!("seewetter-weather-{}", std::process::id()));
        let file = folder.join("forecast.json");
        conf::store(&file, "https://here/\n5 3600\n{\"a\":1}").unwrap();
        let mut weather = Weather { file: file.clone(), ..Weather::new() };
        assert!(weather.look(true).is_none());
        assert!(weather.turn_to(Some("https://here/".into())) && !weather.turn_to(Some("https://here/".into())));
        let answer = weather.look(true).unwrap();
        assert_eq!((answer.text.as_str(), &answer.offsets[..]), ("{\"a\":1}", &[(5, 3600)][..]));
        assert!((conf::now() - answer.fetched).abs() < 60_000 && weather.look(true).is_none());
        // For another place it is nothing, but no reason to fetch while the lake may still do so.
        assert!(weather.turn_to(Some("https://there/".into())) && weather.look(true).is_none() && weather.under_way.is_none());
        fs::write(&file, "https://there/").unwrap();
        assert!(weather.look(true).is_none());
        fs::remove_dir_all(folder).unwrap();
    }
}
