//! The lake itself: lake.dll, which draws the picture and knows what to write. What its functions do and how they answer
//! stands in ../lake/lake.h. Nothing the library answers is trusted blindly, as it may be older or newer than this program.

use crate::{plan::*, zone::Offset};
use std::{ffi::c_void, marker::PhantomData, mem::transmute, path::Path, slice};
use windows::{Win32::{Foundation::HMODULE, System::{Diagnostics::Debug::*, LibraryLoader::*}}, core::{HSTRING, PCSTR}};

/// Lists the functions once: name, what goes in, what comes out.
macro_rules! calls {
    ($($name:ident($($in:ty),*) $(-> $out:ty)?;)*) => {
        #[derive(Clone, Copy)]
        struct Calls { $($name: unsafe extern "C" fn($($in),*) $(-> $out)?),* }
        impl Calls {
            /// None if one of them is missing.
            fn of(library: HMODULE) -> Option<Calls> {
                // SAFETY: the signatures are those of lake.h.
                unsafe { Some(Calls { $($name: transmute::<unsafe extern "system" fn() -> isize, unsafe extern "C" fn($($in),*) $(-> $out)?>(GetProcAddress(library, PCSTR(concat!("lake_", stringify!($name), "\0").as_ptr()))?)),* }) }
            }
        }
    };
}

calls! {
    open(i32, i32) -> i32;
    close();
    settings(*const u8, i32) -> i32;
    forecast(*const u8, i32, i64, *const Offset, i32) -> i32;
    calm(*const i32, i32);
    draw(i64, i64) -> i32;
    levels() -> *const u8;
    colours(*mut u32);
    blocks(i64, *mut u8, i32) -> i32;
    tip(i64, *mut u8, i32) -> i32;
    address(f64, f64, *mut u8, i32) -> i32;
    collect();
}

const FAILED: i32 = -2;
const UNCHANGED: i32 = -1;
/// So many bytes any answer may have.
const MOST: usize = 1 << 20;

/// The open lake. Belongs to the thread that opened it.
pub struct Lake { calls: Calls, _here: PhantomData<*const c_void> }

impl Lake {
    /// Loads the library and opens the lake; None if it is missing or does not fit.
    pub fn open(library: &Path) -> Option<Lake> {
        unsafe {
            // Otherwise Windows shows a message of its own for a damaged file.
            let _ = SetThreadErrorMode(SEM_FAILCRITICALERRORS, None);
            // Just this file, and what it needs from Windows, but from nowhere else. It is never unloaded: its own threads may still be
            // about.
            let library = LoadLibraryExW(&HSTRING::from(library), None, LOAD_LIBRARY_SEARCH_SYSTEM32).ok()?;
            Lake::with(Calls::of(library)?)
        }
    }

    fn with(calls: Calls) -> Option<Lake> {
        if unsafe { (calls.open)(LAKE_WIDTH, LAKE_HEIGHT) } < 0 { return None; }
        let lake = Lake { calls, _here: PhantomData };
        (!unsafe { (calls.levels)() }.is_null()).then_some(lake)
    }

    /// Settings as lines "key = value".
    pub fn settings(&self, text: &str) -> bool { unsafe { (self.calls.settings)(text.as_ptr(), text.len() as i32) >= 0 } }

    /// The answer of the weather service, fetched at that time; an empty one forgets the weather. False if the lake cannot use it.
    pub fn forecast(&self, answer: &str, fetched: i64, offsets: &[Offset]) -> bool {
        // Such a pair is two numbers one after the other, as in the interface.
        const { assert!(size_of::<Offset>() == 16) };
        unsafe { (self.calls.forecast)(answer.as_ptr(), answer.len() as i32, fetched, offsets.as_ptr(), offsets.len() as i32) >= 0 }
    }

    /// Where writing stands, in pixels of the lake.
    pub fn calm(&self, areas: &[Area]) {
        let sides: Vec<i32> = areas.iter().flat_map(|a| [a.left, a.top, a.right, a.bottom]).collect();
        unsafe { (self.calls.calm)(sides.as_ptr(), areas.len() as i32) }
    }

    /// Draws the picture for this moment, moved on by a `steady` clock. Returns whether it is another one now, or None if that failed.
    pub fn draw(&self, now: i64, steady: i64) -> Option<bool> { match unsafe { (self.calls.draw)(now, steady) } { UNCHANGED => Some(false), rows if rows >= 0 => Some(true), _ => None } }

    /// The picture as it is now.
    pub fn levels(&self) -> &[u8] {
        // SAFETY: not null when the lake was opened, and the library promises that it stays where it is.
        unsafe { slice::from_raw_parts((self.calls.levels)(), (LAKE_WIDTH * LAKE_HEIGHT) as usize) }
    }

    pub fn palette(&self) -> Palette {
        let mut palette = [0xffffff; 5];
        unsafe { (self.calls.colours)(palette.as_mut_ptr()) }
        palette.map(|colour| colour & 0xffffff)
    }

    /// The writing, each block with its number, if it has changed since the last time and makes sense.
    pub fn blocks(&self, now: i64) -> Option<Vec<(i32, Block)>> { blocks(&ask(|out, room| unsafe { (self.calls.blocks)(now, out, room) })?) }

    /// The line for the icon, if it has changed since the last time.
    pub fn tip(&self, now: i64) -> Option<String> { String::from_utf8(ask(|out, room| unsafe { (self.calls.tip)(now, out, room) })?).ok() }

    /// Where to ask for the weather of a place.
    pub fn address(&self, latitude: f64, longitude: f64) -> Option<String> { String::from_utf8(ask(|out, room| unsafe { (self.calls.address)(latitude, longitude, out, room) })?).ok() }

    /// Tidies the memory of the library.
    pub fn collect(&self) { unsafe { (self.calls.collect)() } }
}

impl Drop for Lake {
    fn drop(&mut self) { unsafe { (self.calls.close)() } }
}

/// Has an answer of unknown length written, with more room if it was too little. None if there is none, or no new one.
fn ask(call: impl Fn(*mut u8, i32) -> i32) -> Option<Vec<u8>> {
    // Enough for a line, so that what is missing can never be mistaken for FAILED.
    let mut out = vec![0; 256];
    for _ in 0..3 {
        let got = call(out.as_mut_ptr(), out.len() as i32);
        let size = got.unsigned_abs() as usize;
        if got == FAILED || got == 0 || size > MOST { return None; }
        if got > 0 { out.truncate(size); return (out.len() == size).then_some(out); }
        out.resize(size.max(out.len()), 0);
    }
    None
}

/// The blocks from the bytes of the library; None if anything about them is wrong.
fn blocks(bytes: &[u8]) -> Option<Vec<(i32, Block)>> {
    let mut reader = Reader(bytes);
    (0..reader.count(8)?).map(|_| {
        let what = reader.int()?;
        let (width, height) = (reader.count(LAKE_WIDTH)?, reader.count(LAKE_HEIGHT)?);
        let (across, down) = (reader.count(LAKE_WIDTH)?, reader.count(LAKE_HEIGHT)?);
        let levels = reader.bytes((across * down) as usize)?.to_vec();
        let lines = (0..reader.count(1000)?).map(|_| {
            let (x, baseline, size, level) = (reader.float()?, reader.float()?, reader.float()?, reader.count(4)? as u8);
            let align = [Align::Left, Align::Centre, Align::Right][reader.count(2)? as usize];
            let length = reader.count(1000)? as usize;
            let text = str::from_utf8(reader.bytes(length)?).ok()?.into();
            Some(Line { text, x, baseline, size, level, align })
        }).collect::<Option<_>>()?;
        Some((what, Block { width, height, tile: Tile { width: across, height: down, levels }, lines, at: (0, 0) }))
    }).collect()
}

struct Reader<'a>(&'a [u8]);

impl<'a> Reader<'a> {
    fn int(&mut self) -> Option<i32> { let (first, rest) = self.0.split_first_chunk()?; self.0 = rest; Some(i32::from_le_bytes(*first)) }
    /// A number from 0 to `most`.
    fn count(&mut self, most: i32) -> Option<i32> { self.int().filter(|n| (0..=most).contains(n)) }
    /// A place or size in scene pixels; far more than the lake has would only take memory.
    fn float(&mut self) -> Option<f32> { self.int().map(|bits| f32::from_bits(bits as u32)).filter(|n| n.abs() < LAKE_WIDTH as f32 * 2.0) }
    /// So many bytes, and past those that fill up the last four.
    fn bytes(&mut self, count: usize) -> Option<&'a [u8]> { let (all, rest) = self.0.split_at_checked(count.next_multiple_of(4))?; self.0 = rest; Some(&all[..count]) }
}

#[cfg(test)]
pub mod tests {
    use super::*;
    use std::cell::{Cell, RefCell};

    thread_local! {
        /// What the pretended library was asked, in this order.
        pub static ASKED: RefCell<Vec<String>> = const { RefCell::new(vec![]) };
        /// What it answers when it is to draw.
        pub static DRAWS: Cell<i32> = const { Cell::new(0) };
        /// The writing; empty means nothing new. Once told, it is not new any more.
        pub static WRITING: RefCell<Vec<u8>> = const { RefCell::new(vec![]) };
        static COLOURS: Cell<u32> = const { Cell::new(0) };
    }
    static PICTURE: [u8; (LAKE_WIDTH * LAKE_HEIGHT) as usize] = [1; (LAKE_WIDTH * LAKE_HEIGHT) as usize];

    fn note(what: impl Into<String>) { ASKED.with_borrow_mut(|asked| asked.push(what.into())); }
    unsafe fn words(text: *const u8, length: i32) -> String { String::from_utf8_lossy(unsafe { slice::from_raw_parts(text, length as usize) }).into() }
    unsafe fn answer(all: &[u8], out: *mut u8, room: i32) -> i32 {
        if all.len() as i32 > room { return -(all.len() as i32); }
        unsafe { std::ptr::copy_nonoverlapping(all.as_ptr(), out, all.len()); }
        all.len() as i32
    }

    unsafe extern "C" fn open(_: i32, _: i32) -> i32 { 0 }
    unsafe extern "C" fn close() { note("close") }
    unsafe extern "C" fn settings(text: *const u8, length: i32) -> i32 { note("settings ".to_string() + &unsafe { words(text, length) }); 0 }
    unsafe extern "C" fn forecast(text: *const u8, length: i32, _: i64, offsets: *const Offset, pairs: i32) -> i32 {
        note(format!("forecast {} {:?}", unsafe { words(text, length) }, unsafe { slice::from_raw_parts(offsets, pairs as usize) }));
        if length > 0 && unsafe { *text } != b'{' { FAILED } else { 0 }
    }
    unsafe extern "C" fn calm(sides: *const i32, count: i32) { note(format!("calm {:?}", unsafe { slice::from_raw_parts(sides, 4 * count as usize) })) }
    unsafe extern "C" fn draw(now: i64, steady: i64) -> i32 { assert_eq!((now % 200, steady % 200), (0, 0)); note("draw"); COLOURS.set(COLOURS.get() + 1); DRAWS.get() }
    unsafe extern "C" fn levels() -> *const u8 { PICTURE.as_ptr() }
    unsafe extern "C" fn colours(four: *mut u32) { for i in 0..4 { unsafe { *four.add(i) = 0xff00_0000 | COLOURS.get() } } }
    unsafe extern "C" fn writing(_: i64, out: *mut u8, room: i32) -> i32 {
        note("blocks");
        WRITING.with_borrow_mut(|all| { let got = unsafe { answer(all, out, room) }; if got > 0 { all.clear(); } got })
    }
    unsafe extern "C" fn tip(_: i64, out: *mut u8, room: i32) -> i32 { unsafe { answer("Seeblick 7°".as_bytes(), out, room) } }
    unsafe extern "C" fn address(latitude: f64, _: f64, out: *mut u8, room: i32) -> i32 { unsafe { answer(format!("https://seewetter.invalid/{latitude}?{}", "x".repeat(300)).as_bytes(), out, room) } }
    unsafe extern "C" fn collect() { note("collect") }

    /// A lake without a library.
    pub fn pretended() -> Lake { Lake::with(Calls { open, close, settings, forecast, calm, draw, levels, colours, blocks: writing, tip, address, collect }).unwrap() }

    /// A block as the library writes it: 2 x 3 pixels and one line.
    pub fn written(what: i32, text: &str) -> Vec<u8> {
        let mut out: Vec<u8> = [1, what, 20, 10, 2, 3].iter().flat_map(|n: &i32| n.to_le_bytes()).collect();
        out.extend([0, 1, 2, 3, 255, 0, 9, 9]);
        out.extend(1i32.to_le_bytes());
        for number in [10.5f32, 8.0, 6.0] { out.extend(number.to_le_bytes()); }
        for number in [3, 2, text.len() as i32] { out.extend(number.to_le_bytes()); }
        out.extend(text.as_bytes());
        out.resize(out.len().next_multiple_of(4), 0);
        out
    }

    #[test]
    fn reads_the_blocks() {
        let all = blocks(&written(1, "7 °")).unwrap();
        let (what, block) = &all[0];
        assert_eq!((*what, block.width, block.height, &block.tile.levels[..]), (1, 20, 10, &[0, 1, 2, 3, 255, 0][..]));
        assert_eq!(block.lines, [Line { text: "7 °".into(), x: 10.5, baseline: 8.0, size: 6.0, level: 3, align: Align::Right }]);
        assert_eq!(blocks(&[0; 4]).unwrap().len(), 0);
    }

    #[test]
    fn refuses_nonsense() {
        let good = written(0, "Seeblick");
        for end in 0..good.len() { assert!(blocks(&good[..end]).is_none(), "{end}"); }
        // Any four bytes replaced: nothing may panic or take much memory.
        for at in (0..good.len()).step_by(4) {
            for bad in [-1, i32::MAX, i32::MIN, 100_000, f32::NAN.to_bits() as i32, f32::INFINITY.to_bits() as i32] {
                let mut bytes = good.clone();
                bytes[at..at + 4].copy_from_slice(&i32::to_le_bytes(bad));
                if let Some(all) = blocks(&bytes) { assert!(all.iter().flat_map(|(_, b)| &b.lines).all(|line| line.x.is_finite() && line.size.is_finite())); }
            }
        }
        let mut bytes = good.clone();
        let text = bytes.len() - 8;
        bytes[text] = 0xff;
        assert!(blocks(&bytes).is_none(), "no UTF-8");
    }

    #[test]
    fn asks_again_with_more_room() {
        let lake = pretended();
        assert!(lake.address(47.5, 9.0).unwrap().starts_with("https://seewetter.invalid/47.5?xxx"));
        assert_eq!(lake.tip(0).unwrap(), "Seeblick 7°");
        assert!(lake.blocks(0).is_none());
        // Failed, nothing new, more than there is room for, never enough, far too much.
        for wrong in [-2, 0, 5000, -5000, i32::MIN, i32::MAX] { assert!(ask(|_, _| wrong).is_none(), "{wrong}"); }
    }

    #[test]
    fn a_missing_or_wrong_library_is_none() {
        assert!(Lake::open(Path::new("C:/nowhere/lake.dll")).is_none());
        // A program, and a library of Windows without any of the functions.
        assert!(Lake::open(&std::env::current_exe().unwrap()).is_none());
        assert!(Lake::open(&Path::new(&std::env::var_os("SystemRoot").unwrap()).join("System32/version.dll")).is_none());
        let damaged = std::env::temp_dir().join(format!("seewetter-lake-{}.dll", std::process::id()));
        std::fs::write(&damaged, "MZ no library").unwrap();
        assert!(Lake::open(&damaged).is_none());
        std::fs::remove_file(damaged).unwrap();
    }
}
