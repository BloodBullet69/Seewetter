//! The settings: a small text file that a person can read and change, shared by the lake and the settings program.
//!
//! Whatever is missing or makes no sense has its usual value; whatever is unknown stays in the file untouched. Both
//! programs write only through [`Settings::edit`], so neither overwrites what the other one has just changed.

use crate::plan::Ground;
use std::{env, fs, io::{self, ErrorKind, Read, Write}, mem, os::windows::fs::OpenOptionsExt, path::{self, Path, PathBuf}, process, time::SystemTime};
use windows::{
    Win32::{
        Foundation::{CloseHandle, HANDLE}, Storage::FileSystem::{FILE_SHARE_DELETE, FILE_SHARE_READ},
        System::{Com::CoTaskMemFree, Threading::{CreateMutexW, ReleaseMutex, WaitForSingleObject}},
        UI::Shell::{FOLDERID_LocalAppData, KF_FLAG_DONT_VERIFY, SHGetKnownFolderPath},
    },
    core::w,
};

/// The folder of the program's files. Exists after the first [`store`]. For tests the variable SEEWETTER_HOME names another one.
pub fn folder() -> PathBuf {
    let chosen = env::var_os("SEEWETTER_HOME").filter(|path| !path.is_empty()).and_then(|path| path::absolute(path).ok());
    // Should Windows not know, there are no files: nothing can be written below this. Never into the folder we happen to be started in.
    chosen.or_else(|| Some(local()?.join("Seewetter"))).unwrap_or_else(|| NOWHERE.into())
}

/// A folder that no file can be in.
const NOWHERE: &str = r"\\.\NUL";

/// Where Windows keeps the files of programs for this user on this computer.
fn local() -> Option<PathBuf> {
    unsafe {
        let path = SHGetKnownFolderPath(&FOLDERID_LocalAppData, KF_FLAG_DONT_VERIFY, None).ok()?;
        let text = path.to_string();
        CoTaskMemFree(Some(path.0 as _));
        text.ok().map(PathBuf::from)
    }
}

/// Milliseconds since 1970, as the clock of the computer says.
pub fn now() -> i64 { SystemTime::now().duration_since(SystemTime::UNIX_EPOCH).map_or(0, |time| time.as_millis() as i64) }

/// Puts `text` into a file such that everybody sees either the old or the new file, even if the power fails.
pub fn store(path: &Path, text: &str) -> io::Result<()> {
    if let Some(folder) = path.parent() { fs::create_dir_all(folder)?; }
    // The number keeps two programs apart that write at the same time.
    let mut beside = path.as_os_str().to_owned();
    beside.push(format!(".{}", process::id()));
    let done = fs::File::create(&beside).and_then(|mut file| { file.write_all(text.as_bytes())?; file.sync_all() }).and_then(|()| fs::rename(&beside, path));
    if done.is_err() { let _ = fs::remove_file(&beside); }
    done
}

/// A value of the settings as it stands in the file.
pub trait Word {
    fn show(&self) -> String;
    /// Takes the value over if it makes sense.
    fn take(&mut self, text: &str);
}

impl Word for String {
    // A line break would start a line of its own.
    fn show(&self) -> String { self.chars().map(|c| if c.is_control() { ' ' } else { c }).collect::<String>().trim().into() }
    fn take(&mut self, text: &str) { *self = text.into(); }
}

impl Word for bool {
    fn show(&self) -> String { if *self { "yes" } else { "no" }.into() }
    fn take(&mut self, text: &str) {
        match text.to_ascii_lowercase().as_str() { "yes" | "true" | "on" | "1" => *self = true, "no" | "false" | "off" | "0" => *self = false, _ => {} }
    }
}

/// Nothing chosen is an empty value.
impl Word for Option<bool> {
    fn show(&self) -> String { self.map_or(String::new(), |chosen| chosen.show()) }
    fn take(&mut self, text: &str) {
        // What makes sense gives the same from either side.
        let (mut one, mut other) = (true, false);
        one.take(text);
        other.take(text);
        if one == other { *self = Some(one); }
    }
}

/// Degrees on the globe; NaN is an unknown place and an empty value.
impl Word for f64 {
    fn show(&self) -> String { if self.is_nan() { String::new() } else { self.to_string() } }
    fn take(&mut self, text: &str) { *self = text.replace(',', ".").parse().ok().filter(|v: &f64| v.is_finite()).unwrap_or(f64::NAN); }
}

/// Percent.
impl Word for u8 {
    fn show(&self) -> String { self.to_string() }
    fn take(&mut self, text: &str) { if let Ok(number) = text.parse::<i64>() { *self = number.clamp(0, 100) as u8; } }
}

/// A choice between names; the first one is the usual value.
macro_rules! choice {
    ($(#[$about:meta])* $name:ident { $first:ident = $word:literal $(, $other:ident = $others:literal)* }) => {
        $(#[$about])*
        #[derive(Clone, Copy, Debug, Default, PartialEq, Eq)]
        pub enum $name { #[default] $first $(, $other)* }
        impl Word for $name {
            fn show(&self) -> String { match self { Self::$first => $word $(, Self::$other => $others)* }.into() }
            fn take(&mut self, text: &str) { match text.to_ascii_lowercase().as_str() { $word => *self = Self::$first, $($others => *self = Self::$other,)* _ => {} } }
        }
    };
}

choice!(/** Unit of temperatures. `Auto` goes by the regional format of Windows, here and below; see `words`. */ Degrees { Auto = "auto", Celsius = "celsius", Fahrenheit = "fahrenheit" });
choice!(/** Unit of rain. */ RainUnit { Auto = "auto", Litres = "litres", Millimetres = "millimetres", Inches = "inches" });
choice!(/** Unit of wind. */ WindUnit { Auto = "auto", Kmh = "km/h", Ms = "m/s", Mph = "mph" });
choice!(/** How hours are written. */ Clock { Auto = "auto", Full = "24", Half = "12" });
choice!(/** What the strip with the hours covers. */ Strip { Twelve = "12 hours", Twenty = "20 hours", Day = "day", Off = "off" });
choice!(/** The point of the screen that a block keeps its distance to. */ Anchor {
    TopLeft = "top left", Top = "top", TopRight = "top right", Left = "left", Centre = "centre", Right = "right",
    BottomLeft = "bottom left", Bottom = "bottom", BottomRight = "bottom right"
});

impl Anchor {
    const ALL: [Anchor; 9] = [Anchor::TopLeft, Anchor::Top, Anchor::TopRight, Anchor::Left, Anchor::Centre, Anchor::Right, Anchor::BottomLeft, Anchor::Bottom, Anchor::BottomRight];

    /// Where the anchor is in something of this size.
    fn within(self, size: (i32, i32)) -> (i32, i32) { let n = self as i32; (size.0 * (n % 3) / 2, size.1 * (n / 3) / 2) }
}

/// Where a block stands: its own anchor point is `x` to the right of and `y` below the same point of the screen, in scene
/// pixels. So it keeps its corner on screens of every size.
#[derive(Clone, Copy, Debug, PartialEq, Eq)]
pub struct Spot { pub anchor: Anchor, pub x: i32, pub y: i32 }

impl Spot {
    /// Upper left corner of a block of size `block` on a screen, always completely on it and beside the taskbar if it fits.
    pub fn corner(&self, screen: &Ground, block: (i32, i32)) -> (i32, i32) {
        let (there, here, taken) = (self.anchor.within((screen.width, screen.height)), self.anchor.within(block), screen.taken);
        let keep = |at: i32, first: i32, last: i32| at.clamp(first, last.max(first));
        (
            keep(there.0.saturating_add(self.x).saturating_sub(here.0), taken.left, screen.width - taken.right - block.0),
            keep(there.1.saturating_add(self.y).saturating_sub(here.1), taken.top, screen.height - taken.bottom - block.1),
        )
    }

    /// The spot for a block that somebody has put to `corner`: anchored to the third of the screen its centre is in.
    #[allow(dead_code)] // For the settings program.
    pub fn at(corner: (i32, i32), screen: &Ground, block: (i32, i32)) -> Spot {
        let screen = (screen.width, screen.height);
        let third = |from: i32, size: i32, all: i32| ((from + size / 2) * 3 / all.max(1)).clamp(0, 2) as usize;
        let anchor = Anchor::ALL[third(corner.1, block.1, screen.1) * 3 + third(corner.0, block.0, screen.0)];
        let (there, here) = (anchor.within(screen), anchor.within(block));
        Spot { anchor, x: corner.0 + here.0 - there.0, y: corner.1 + here.1 - there.1 }
    }
}

impl Word for Spot {
    fn show(&self) -> String { format!("{} {} {}", self.anchor.show(), self.x, self.y) }
    fn take(&mut self, text: &str) {
        let parts: Vec<&str> = text.split_whitespace().collect();
        let [name @ .., x, y] = &parts[..] else { return };
        let (Ok(x), Ok(y)) = (x.parse(), y.parse()) else { return };
        if let Some(&anchor) = Anchor::ALL.iter().find(|a| a.show().eq_ignore_ascii_case(&name.join(" "))) { *self = Spot { anchor, x, y }; }
    }
}

/// Where the weather is.
#[derive(Clone, Debug, PartialEq)]
pub struct Place { pub name: String, pub region: String, pub latitude: f64, pub longitude: f64 }

impl Place {
    const NOWHERE: Place = Place { name: String::new(), region: String::new(), latitude: f64::NAN, longitude: f64::NAN };

    fn exists(&self) -> bool { (-90. ..=90.).contains(&self.latitude) && (-180. ..=180.).contains(&self.longitude) }
}

/// What a screen shows. `name` is whatever the caller tells screens apart by, for example the device path.
#[derive(Clone, Debug, PartialEq, Eq)]
pub struct Screen { pub name: String, pub lake: bool, pub blocks: bool }

/// What stands in the file about a screen; None where somebody has written only half of it.
#[derive(Clone, Debug, PartialEq)]
struct Choice { name: String, lake: Option<bool>, blocks: Option<bool> }

/// The name of a screen as it can stand in the file. Virtual screens may have none.
fn named(name: &str) -> String { match name.to_string().show() { name if name.is_empty() => "unnamed".into(), name => name } }

/// All settings.
#[derive(Clone, Debug, PartialEq)]
pub struct Conf {
    /// None until somebody has chosen one.
    pub place: Option<Place>,
    /// A code like "de", or "auto".
    pub language: String,
    pub degrees: Degrees,
    pub rain: RainUnit,
    pub wind: WindUnit,
    pub clock: Clock,
    /// How often animals turn up, 0 to 100.
    pub animals: u8,
    /// Where the temperature stands, with place and weather.
    pub temperature: Spot,
    /// Where the hours stand.
    pub hours: Spot,
    pub strip: Strip,
    /// Pause while a game or a film fills the screen.
    pub pause_games: bool,
    /// Pause while Windows saves battery.
    pub pause_battery: bool,
    /// Paused by hand, until somebody goes on.
    pub paused: bool,
    /// Start with Windows. This is only the wish; what holds is `tray::autostart`.
    pub autostart: bool,
    /// The screens somebody has made a choice for; ask [`Conf::screen`].
    screens: Vec<Choice>,
}

impl Default for Conf {
    fn default() -> Conf {
        Conf {
            place: None, language: "auto".into(), degrees: Degrees::Auto, rain: RainUnit::Auto, wind: WindUnit::Auto, clock: Clock::Auto, animals: 40,
            temperature: Spot { anchor: Anchor::TopRight, x: -8, y: 17 }, hours: Spot { anchor: Anchor::BottomRight, x: -8, y: -13 }, strip: Strip::Twelve,
            pause_games: true, pause_battery: true, paused: false, autostart: false, screens: vec![],
        }
    }
}

impl Conf {
    /// What the screen `name` shows. Where nobody has chosen anything it has the lake, and the blocks if it is the main one.
    pub fn screen(&self, name: &str, main: bool) -> Screen {
        let name = named(name);
        let choice = self.screens.iter().find(|s| s.name == name);
        Screen { lake: choice.and_then(|s| s.lake).unwrap_or(true), blocks: choice.and_then(|s| s.blocks).unwrap_or(main), name }
    }

    /// Remembers what a screen shows.
    #[allow(dead_code)] // For the settings program.
    pub fn set_screen(&mut self, screen: Screen) {
        let choice = Choice { name: named(&screen.name), lake: Some(screen.lake), blocks: Some(screen.blocks) };
        match self.screens.iter_mut().find(|s| s.name == choice.name) { Some(old) => *old = choice, None => self.screens.push(choice) }
    }

    /// The settings in a text.
    pub fn read(text: &str) -> Conf {
        let mut conf = Conf::default();
        let mut section = "";
        for line in text.trim_start_matches('\u{feff}').lines() {
            match part(line) {
                Part::Section(name) => {
                    section = name;
                    if let Some(name) = name.strip_prefix(SCREEN) && !conf.screens.iter().any(|s| s.name == name) {
                        conf.screens.push(Choice { name: name.into(), lake: None, blocks: None });
                    }
                }
                Part::Value(key, value) => conf.each(|s, k, word| if s == section && k == key { word.take(value) }),
                Part::Other => {}
            }
        }
        conf.place = conf.place.filter(Place::exists);
        conf
    }

    /// `text` with these settings in it. Everything else stays: remarks, unknown keys, the order. So do lines whose value is
    /// not another one now: somebody may have mistyped it and wants to find it again.
    pub fn write(&self, text: &str) -> String {
        let mut lines: Vec<String> = text.trim_start_matches('\u{feff}').lines().map(String::from).collect();
        let (mut old, mut had) = (Conf::read(text), vec![]);
        // A place is one thing: no part of a mistyped one may end up in the next.
        let moved = old.place != self.place;
        old.each(|section, key, word| had.push((section.to_string(), key.to_string(), word.show())));
        self.clone().each(|section, key, word| {
            let value = word.show();
            let same = !(moved && section == "place") && had.iter().any(|(s, k, v)| s == section && k == key && *v == value);
            put(&mut lines, section, key, &value, same);
        });
        lines.join("\n") + "\n"
    }

    /// Shows every value with its section and key: the one list of what stands in the file.
    fn each(&mut self, mut see: impl FnMut(&str, &str, &mut dyn Word)) {
        let place = self.place.get_or_insert(Place::NOWHERE);
        see("place", "name", &mut place.name);
        see("place", "region", &mut place.region);
        see("place", "latitude", &mut place.latitude);
        see("place", "longitude", &mut place.longitude);
        see("words", "language", &mut self.language);
        see("words", "temperature", &mut self.degrees);
        see("words", "rain", &mut self.rain);
        see("words", "wind", &mut self.wind);
        see("words", "clock", &mut self.clock);
        see("lake", "animals", &mut self.animals);
        see("lake", "hours", &mut self.strip);
        see("spots", "temperature", &mut self.temperature);
        see("spots", "hours", &mut self.hours);
        see("pause", "for games", &mut self.pause_games);
        see("pause", "to save battery", &mut self.pause_battery);
        see("pause", "now", &mut self.paused);
        see("windows", "start with windows", &mut self.autostart);
        for screen in &mut self.screens {
            let section = format!("{SCREEN}{}", screen.name);
            see(&section, "lake", &mut screen.lake);
            see(&section, "blocks", &mut screen.blocks);
        }
    }
}

/// Sections of screens begin with this.
const SCREEN: &str = "screen ";

/// What a line of the file is.
enum Part<'a> { Section(&'a str), Value(&'a str, &'a str), Other }

fn part(line: &str) -> Part<'_> {
    let line = line.trim();
    if let Some(name) = line.strip_prefix('[').and_then(|l| l.strip_suffix(']')) { return Part::Section(name.trim()); }
    match line.split_once('=') { Some((key, value)) if !line.starts_with([';', '#']) => Part::Value(key.trim(), value.trim()), _ => Part::Other }
}

/// Sets one value: wherever it already stands (unless that is to `stay`), otherwise at the end of its section, otherwise in
/// a new section.
fn put(lines: &mut Vec<String>, section: &str, key: &str, value: &str, stay: bool) {
    let new = format!("{key} = {value}").trim_end().to_string();
    let (mut inside, mut found, mut end) = (false, false, None);
    for (i, line) in lines.iter_mut().enumerate() {
        match part(line) {
            Part::Section(name) => inside = name == section,
            // Goes on afterwards: if somebody has written it twice, the last one counts.
            Part::Value(k, _) if inside && k == key => { if !stay { line.clone_from(&new); } found = true; }
            _ => {}
        }
        if inside && !line.trim().is_empty() { end = Some(i + 1); }
    }
    match end {
        _ if found => {}
        Some(at) => lines.insert(at, new),
        None => { if !lines.is_empty() { lines.push(String::new()); } lines.extend([format!("[{section}]"), new]); }
    }
}

/// The settings file and what was last read from it.
pub struct Settings {
    path: PathBuf,
    seen: Option<SystemTime>,
    /// [`Settings::edit`] has come across changes of somebody else, and [`Settings::refresh`] has not reported them yet.
    others: bool,
    missed: bool,
    pub now: Conf,
}

/// The text of a file. Old editors do not write UTF-8; what they do write is at least right for western Europe this way.
fn letters(bytes: Vec<u8>) -> String { bytes.utf8_chunks().flat_map(|part| part.valid().chars().chain(part.invalid().iter().map(|byte| *byte as char))).collect() }

/// What stands in a file, and when it was written. Fails while somebody is still writing it, so half a file is never seen.
fn whole(path: &Path) -> io::Result<(Vec<u8>, SystemTime)> {
    let mut file = fs::File::options().read(true).share_mode((FILE_SHARE_READ | FILE_SHARE_DELETE).0).open(path)?;
    let mut bytes = vec![];
    file.read_to_end(&mut bytes)?;
    Ok((bytes, file.metadata()?.modified()?))
}

impl Settings {
    /// The settings of this user; usual values if there is no file yet.
    pub fn open() -> Settings { Settings::of(folder().join("settings.ini")) }

    /// Where the file is, or will be.
    pub fn path(&self) -> &Path { &self.path }

    /// The settings in another file.
    pub fn of(path: PathBuf) -> Settings {
        let mut settings = Settings { path, seen: None, others: false, missed: false, now: Conf::default() };
        settings.refresh();
        settings
    }

    /// Looks whether somebody else has changed anything: then `now` has to be applied. Costs next to nothing if not. The settings
    /// program tells when it has written (`tray::tell`); for people with an editor, call this every now and then too.
    pub fn refresh(&mut self) -> bool {
        self.missed = false;
        let Ok(when) = fs::metadata(&self.path).and_then(|m| m.modified()) else { return false };
        if self.seen == Some(when) { return mem::take(&mut self.others); }
        // Not readable at the moment: keep what we have and look again.
        let Ok((bytes, when)) = whole(&self.path) else { self.missed = true; return false };
        self.seen = Some(when);
        let conf = Conf::read(&letters(bytes));
        let changed = mem::take(&mut self.others) || conf != self.now;
        self.now = conf;
        changed
    }

    /// Whether the last [`Settings::refresh`] came while somebody was writing: then try again soon.
    #[allow(dead_code)] // Only the lake follows the file.
    pub fn missed(&self) -> bool { self.missed }

    /// Changes something and writes it down. Starts from what is in the file at this moment; if that is news from somebody else,
    /// the next [`Settings::refresh`] says so.
    pub fn edit(&mut self, change: impl FnOnce(&mut Conf)) -> io::Result<()> {
        let _turn = Turn::take();
        // Only a missing file may be replaced by a new one: a locked one still has somebody's settings in it.
        let text = match whole(&self.path) { Ok((bytes, _)) => letters(bytes), Err(e) if e.kind() == ErrorKind::NotFound => String::new(), Err(e) => return Err(e) };
        let mut conf = Conf::read(&text);
        self.others |= conf != self.now;
        change(&mut conf);
        let new = conf.write(&text);
        // What cannot be written, like a line break in a name, should not look different after the next start.
        self.now = Conf::read(&new);
        if new != text { store(&self.path, &new)?; }
        self.seen = fs::metadata(&self.path).and_then(|m| m.modified()).ok();
        Ok(())
    }
}

/// Only one program at a time reads, changes and writes the file.
struct Turn(HANDLE);

impl Turn {
    fn take() -> Option<Turn> {
        let mutex = unsafe { CreateMutexW(None, false, w!("Local\\SeewetterSettings")) }.ok()?;
        // Writing takes milliseconds. Should the other program hang, a lost change is better than a second one that hangs.
        unsafe { WaitForSingleObject(mutex, 2000) };
        Some(Turn(mutex))
    }
}

impl Drop for Turn {
    fn drop(&mut self) { unsafe { let _ = ReleaseMutex(self.0); let _ = CloseHandle(self.0); } }
}

#[cfg(test)]
mod tests {
    use super::*;
    use crate::plan::Area;

    fn some() -> Conf {
        let mut conf = Conf {
            place: Some(Place { name: "Święta = [Wieś]; #1".into(), region: "Île-de-France".into(), latitude: 52.52, longitude: -13.42 }), language: "pl".into(), degrees: Degrees::Fahrenheit, rain: RainUnit::Inches,
            wind: WindUnit::Ms, clock: Clock::Half, animals: 77, temperature: Spot { anchor: Anchor::Centre, x: -3, y: 0 }, hours: Spot { anchor: Anchor::BottomLeft, x: 12, y: -40 }, strip: Strip::Day,
            pause_games: false, pause_battery: false, paused: true, autostart: true, screens: vec![],
        };
        conf.set_screen(Screen { name: r"\\?\DISPLAY#GSM7706#5&22&0&UID4353#{e6f07b5f-ee97}".into(), lake: false, blocks: true });
        conf.set_screen(Screen { name: "2".into(), lake: true, blocks: false });
        conf
    }

    #[test]
    fn everything_comes_back() {
        for conf in [Conf::default(), some()] { let text = conf.write(""); assert_eq!(Conf::read(&text), conf, "{text}"); assert_eq!(conf.write(&text), text); }
    }

    #[test]
    fn missing_and_broken_values_are_the_usual_ones() {
        let usual = Conf::default();
        for text in ["", "\0\0\0\0\0\0", "[", "]", "[]", "=", "[place", "latitude = 5", "[place]\nlatitude = 91\nlongitude = 3", "[place]\nlatitude = nan\nlongitude = inf", "[place]\nname = Rom\nlatitude = 41.9",
            "[lake]\nanimals = many\nhours = 13 hours", "[spots]\nhours = top\ntemperature = 3 4", "[spots]\nhours = nowhere 1 2\ntemperature = top 1 99999999999", "[words]\nclock\nwind == mph", "[pause]\nnow = perhaps", "; [lake]\n;animals = 3"] {
            assert_eq!(Conf::read(text), usual, "{text:?}");
        }
        assert_eq!(Conf::read("[lake]\nanimals = 400").animals, 100);
        assert_eq!(Conf::read("[lake]\nanimals = -5").animals, 0);
        assert_eq!(Conf::read("[spots]\nhours = Top  left  3 -4").hours, Spot { anchor: Anchor::TopLeft, x: 3, y: -4 });
        // One bad line does not spoil the others.
        let conf = Conf::read("\u{feff}[place]\r\nname = Köln\r\nlatitude = 50,94\r\nlongitude = 6.96\r\n[words]\r\nwind = parsec\r\nCLOCK = 12\r\nclock = 24\r\nrain = INCHES\r\n");
        assert_eq!((conf.place.unwrap().latitude, conf.wind, conf.clock, conf.rain), (50.94, WindUnit::Auto, Clock::Full, RainUnit::Inches));
    }

    #[test]
    fn unknown_things_and_remarks_stay() {
        let text = "; mine\n[lake]\nboats = 3\nanimals = 10\n\n[future]\nthing = 1\nanimals = 99\n";
        let mut conf = Conf::read(text);
        assert_eq!(conf.animals, 10);
        conf.animals = 20;
        let new = conf.write(text);
        assert!(new.starts_with("; mine\n[lake]\nboats = 3\nanimals = 20\nhours = 12 hours\n\n[future]\nthing = 1\nanimals = 99\n"), "{new}");
        assert_eq!(Conf::read(&new), conf);
    }

    #[test]
    fn values_written_twice_can_be_changed() {
        let text = "[lake]\nanimals = 1\n[pause]\n[lake]\nanimals = 2\nanimals = x\n";
        let mut conf = Conf::read(text);
        assert_eq!(conf.animals, 2);
        conf.animals = 3;
        assert_eq!(Conf::read(&conf.write(text)), conf);
    }

    #[test]
    fn half_a_file_never_panics() {
        let text = some().write("; remark\n");
        for end in 0..text.len() { let conf = Conf::read(&String::from_utf8_lossy(&text.as_bytes()[..end])); conf.write(&text[..text.floor_char_boundary(end)]); }
        // Noise too.
        let mut n = 1u32;
        for _ in 0..2000 { let noise: Vec<u8> = (0..60).map(|_| { n = n.wrapping_mul(1664525).wrapping_add(1013904223); b"[]=;\n \r9-.,aplce\xff\0"[(n >> 24) as usize % 18] }).collect(); let text = String::from_utf8_lossy(&noise); let conf = Conf::read(&text); assert_eq!(Conf::read(&conf.write(&text)), conf, "{text:?}"); }
    }

    #[test]
    fn a_typing_error_can_still_be_corrected() {
        let hand = "[place]\nname = Rom\nregion = Latium\nlatitude = 41.9 N\nlongitude = 12,5\n\n[lake]\nanimals = twenty\n";
        let mut conf = Conf::read(hand);
        assert!(conf.place.is_none());
        conf.paused = true;
        let new = conf.write(hand);
        assert!(new.starts_with(&hand.replace("twenty", "twenty\nhours = 12 hours")) && Conf::read(&new) == conf, "{new}");
        // Chosen anew: nothing of the mistyped place is left, although a missing region looks the same before and after.
        conf.place = Some(Place { name: "Monaco".into(), region: String::new(), latitude: 43.7, longitude: 7.4 });
        assert_eq!(Conf::read(&conf.write(&new)), conf);
        conf.place = None;
        assert!(Conf::read(&conf.write(&Conf { place: some().place, ..conf.clone() }.write(&new))).place.is_none());
    }

    #[test]
    fn half_a_choice_and_screens_without_a_name() {
        // Only one of the two values: the other one still depends on whether it is the main screen.
        let hand = "[screen A]\nlake = no\n";
        let conf = Conf::read(&Conf::read(hand).write(hand));
        assert_eq!([true, false].map(|main| conf.screen("A", main)), [true, false].map(|blocks| Screen { name: "A".into(), lake: false, blocks }));
        // Names no file can hold: the choice comes back, and the file does not grow.
        for name in ["", "  ", " a\nb "] {
            let mut conf = Conf::default();
            conf.set_screen(Screen { name: name.into(), lake: false, blocks: true });
            let text = conf.write("");
            let mut again = Conf::read(&text);
            let screen = again.screen(name, false);
            assert!(!screen.lake && screen.blocks);
            again.set_screen(screen);
            assert_eq!(again.write(&text), text);
        }
    }

    #[test]
    fn line_breaks_in_names_do_no_harm() {
        let conf = Conf { place: Some(Place { name: "A\n[pause]\nnow = yes".into(), region: String::new(), latitude: 1., longitude: 2. }), ..Conf::default() };
        assert!(!Conf::read(&conf.write("")).paused);
    }

    #[test]
    fn spots_keep_their_corner() {
        let screen = |width, height| Ground { width, height, taken: Area::default() };
        let (small, large, block) = (&screen(512, 288), &screen(480, 270), (60, 40));
        assert_eq!(Spot { anchor: Anchor::TopRight, x: -9, y: 9 }.corner(small, block), (443, 9));
        assert_eq!(Spot { anchor: Anchor::BottomRight, x: -9, y: -13 }.corner(large, block), (411, 217));
        for corner in [(0, 0), (443, 9), (200, 100), (452, 248), (3, 130), (227, 247)] {
            let spot = Spot::at(corner, small, block);
            assert_eq!(spot.corner(small, block), corner, "{spot:?}");
            let (x, y) = spot.corner(large, block);
            assert!(x >= 0 && y >= 0 && x + block.0 <= large.width && y + block.1 <= large.height);
        }
        assert_eq!(Spot { anchor: Anchor::Top, x: i32::MAX, y: i32::MIN }.corner(small, block), (452, 0));
        assert_eq!(Spot { anchor: Anchor::Top, x: 0, y: 0 }.corner(&screen(10, 10), block), (0, 0));
        // A high taskbar pushes it up, a lower one than its distance does nothing; one at the left or at the top counts as well.
        let bar = |taken| Spot { anchor: Anchor::BottomRight, x: -9, y: -13 }.corner(&Ground { taken, ..*small }, block);
        assert_eq!([10, 13, 15].map(|bottom| bar(Area { bottom, ..Area::default() })), [(443, 235), (443, 235), (443, 233)]);
        assert_eq!(Spot { anchor: Anchor::TopLeft, x: 3, y: 3 }.corner(&Ground { taken: Area { left: 12, top: 9, right: 0, bottom: 0 }, ..*small }, block), (12, 9));
    }

    #[test]
    fn half_a_file_is_not_read() {
        let path = env::temp_dir().join(format!("seewetter-half-{}", process::id())).join("settings.ini");
        store(&path, "[lake]\nanimals = 7\n").unwrap();
        let mut lake = Settings::of(path.clone());
        // An editor that empties the file first and then takes its time.
        let mut editor = fs::File::create(&path).unwrap();
        for part in ["", "[lake]\n", "animals = 80\n"] {
            editor.write_all(part.as_bytes()).unwrap();
            assert!(!lake.refresh() && lake.missed() && lake.now.animals == 7);
        }
        drop(editor);
        assert!(lake.refresh() && !lake.missed() && lake.now.animals == 80);
        // Somebody who only reads is in nobody's way, and neither are we.
        let reader = fs::File::open(&path).unwrap();
        lake.edit(|conf| conf.animals = 9).unwrap();
        drop(reader);
        assert_eq!(Settings::of(path.clone()).now.animals, 9);
        fs::remove_dir_all(path.parent().unwrap()).unwrap();
    }

    #[test]
    fn files_have_a_folder_or_none() {
        assert!(local().unwrap().is_dir());
        assert!(store(&Path::new(NOWHERE).join("settings.ini"), "x").is_err());
        assert!(Settings::of(Path::new(NOWHERE).join("settings.ini")).edit(|conf| conf.paused = true).is_err());
    }

    #[test]
    fn two_programs_share_the_file() {
        let path = env::temp_dir().join(format!("seewetter-{}", process::id())).join("settings.ini");
        let (mut lake, mut window) = (Settings::of(path.clone()), Settings::of(path.clone()));
        assert!(!lake.refresh() && !path.exists());
        window.edit(|c| c.animals = 5).unwrap();
        lake.edit(|c| c.paused = true).unwrap();
        assert_eq!((lake.now.animals, lake.now.paused), (5, true));
        assert!(window.refresh() && window.now == lake.now && !window.refresh());
        // The lake has come across the 5 without being told: it still gets to know that something has changed, once.
        assert!(lake.refresh() && !lake.refresh());
        lake.edit(|c| c.paused = false).unwrap();
        assert!(!lake.refresh() && window.refresh());
        // Many changes at once from two sides: none gets lost.
        let other = path.clone();
        let hand = std::thread::spawn(move || { let mut s = Settings::of(other); for i in 0..40 { s.edit(|c| c.set_screen(Screen { name: format!("a{i}"), lake: true, blocks: true })).unwrap(); } });
        for i in 0..40 { lake.edit(|c| c.set_screen(Screen { name: format!("b{i}"), lake: true, blocks: true })).unwrap(); }
        hand.join().unwrap();
        lake.refresh();
        assert_eq!(lake.now.screens.len(), 80);
        // Nothing is left beside the file.
        assert_eq!(fs::read_dir(path.parent().unwrap()).unwrap().count(), 1);
        // From an editor that does not know UTF-8.
        fs::write(&path, b"[place]\nname = K\xf6ln\nlatitude = 50.9\nlongitude = 6.9\n").unwrap();
        window.edit(|c| c.paused = true).unwrap();
        assert_eq!(Settings::of(path.clone()).now.place.unwrap().name, "Köln");
        fs::remove_dir_all(path.parent().unwrap()).unwrap();
    }
}
