//! Only for measuring, see Cargo.toml: a line for every picture, in the file that SEEWETTER_TRACE names.

use crate::plan::Palette;
use std::{env, fs::File, io::Write, time::{Instant, SystemTime}};

#[derive(Default)]
pub struct Trace { file: Option<File>, levels: Vec<u8>, palette: Palette, begun: Option<Instant>, line: String }

impl Trace {
    pub fn open() -> Trace { Trace { file: env::var_os("SEEWETTER_TRACE").and_then(|path| File::create(path).ok()), ..Default::default() } }

    pub fn begin(&mut self) { self.begun = Some(Instant::now()); }

    /// The picture for the moment `now` is on its way to the screen.
    pub fn shown(&mut self, now: i64, steady: i64, levels: &[u8], palette: &Palette) {
        if self.file.is_none() { return; }
        let changed = if self.levels.is_empty() { levels.len() } else { self.levels.iter().zip(levels).filter(|(a, b)| a != b).count() };
        let clock = SystemTime::now().duration_since(SystemTime::UNIX_EPOCH).map_or(0.0, |time| time.as_secs_f64() * 1e3);
        self.line = format!("{clock:.1} {now} {steady} {changed} {}", (self.palette != *palette) as i32);
        self.levels.clear();
        self.levels.extend(levels);
        self.palette = *palette;
    }

    /// All that belongs to this picture is done, also writing and tidying.
    pub fn end(&mut self) {
        let took = self.begun.take().map_or(0.0, |begun| begun.elapsed().as_secs_f64() * 1e3);
        if let Some(file) = &mut self.file { let _ = writeln!(file, "{} {took:.3}", self.line); }
    }
}
