//! How far the clocks of a place are ahead of UTC, also after the next change to summer or winter time.
//!
//! Windows knows the zones of the world through its library ICU, which takes megabytes. So the short-lived helper of `news`
//! works out the few pairs that matter and writes them in front of the answer of the weather service.

use crate::json;
use std::mem::transmute;
use windows::{Win32::{Foundation::HMODULE, System::{LibraryLoader::*, Time::*}}, core::{PCSTR, PCWSTR, s, w}};

/// From this moment on (milliseconds since 1970) the place is so many seconds ahead of UTC.
pub type Offset = (i64, i64);

const DAY: i64 = 24 * 60 * 60 * 1000;
/// The forecast reaches from three days ago to three days ahead, and may have to do for a while without a network.
const BEFORE: i64 = 10 * DAY;
const AFTER: i64 = 60 * DAY;

/// The offsets for an answer of the weather service as one line, empty if it does not say where it is.
pub fn line(answer: &str, now: i64) -> String {
    let all = json::values(answer).unwrap_or_default();
    let value = |key: &str| all.iter().find(|(way, _)| way == key).map(|(_, value)| value.as_str());
    // Without ICU, or for a zone too new for it, the offset of today has to do.
    let offsets = value("timezone").and_then(|zone| offsets(zone, now - BEFORE, now + AFTER)).or_else(|| Some(vec![(now - BEFORE, value("utc_offset_seconds")?.parse().ok()?)]));
    offsets.unwrap_or_default().iter().map(|(from, ahead)| format!("{from} {ahead}")).collect::<Vec<_>>().join(" ")
}

/// Reads such a line; empty if anything about it is wrong.
pub fn read(line: &str) -> Vec<Offset> {
    let numbers: Option<Vec<i64>> = line.split_whitespace().map(|number| number.parse().ok()).collect();
    numbers.filter(|all| all.len() % 2 == 0).map_or(vec![], |all| all.as_chunks().0.iter().map(|&[from, ahead]| (from, ahead)).collect())
}

/// The offset of this computer at the moment: for a lake without a place.
pub fn here() -> Offset {
    let mut zone = DYNAMIC_TIME_ZONE_INFORMATION::default();
    // 1 and 2 stand for standard and summer time, 0 for a zone that knows no difference.
    let extra = match unsafe { GetDynamicTimeZoneInformation(&mut zone) } { 1 => zone.StandardBias, 2 => zone.DaylightBias, _ => 0 };
    (0, -60 * (zone.Bias + extra) as i64)
}

/// The offsets of an IANA zone: the one at `from`, then every change until `to`.
fn offsets(zone: &str, from: i64, to: i64) -> Option<Vec<Offset>> {
    const NEXT: i32 = 0;
    const ZONE_OFFSET: i32 = 15;
    const SUMMER_OFFSET: i32 = 16;
    type Status = *mut i32;
    unsafe {
        // Since Windows 10 1903; before that the same functions were in another file.
        let library: HMODULE = [w!("icu.dll"), w!("icuin.dll")].into_iter().find_map(|name: PCWSTR| LoadLibraryExW(name, None, LOAD_LIBRARY_SEARCH_SYSTEM32).ok())?;
        let find = |name: PCSTR| GetProcAddress(library, name);
        // SAFETY: these are the signatures in icu.h; both sides use the C convention.
        let canonical: unsafe extern "C" fn(*const u16, i32, *mut u16, i32, *mut i8, Status) -> i32 = transmute(find(s!("ucal_getCanonicalTimeZoneID"))?);
        let open: unsafe extern "C" fn(*const u16, i32, *const u8, i32, Status) -> *mut u8 = transmute(find(s!("ucal_open"))?);
        let close: unsafe extern "C" fn(*mut u8) = transmute(find(s!("ucal_close"))?);
        let set: unsafe extern "C" fn(*mut u8, f64, Status) = transmute(find(s!("ucal_setMillis"))?);
        let get: unsafe extern "C" fn(*const u8, i32, Status) -> i32 = transmute(find(s!("ucal_get"))?);
        let change: unsafe extern "C" fn(*const u8, i32, *mut f64, Status) -> i8 = transmute(find(s!("ucal_getTimeZoneTransitionDate"))?);

        let (name, mut status): (Vec<u16>, i32) = (zone.encode_utf16().collect(), 0);
        // For an unknown zone the calendar would silently take that of Greenwich.
        canonical(name.as_ptr(), name.len() as i32, [0; 128].as_mut_ptr(), 128, &mut 0, &mut status);
        if status > 0 { return None; }
        let calendar = open(name.as_ptr(), name.len() as i32, c"en".as_ptr().cast(), 0, &mut status);
        if status > 0 || calendar.is_null() { return None; }
        let (mut at, mut found): (f64, Vec<Offset>) = (from as f64, vec![]);
        // A year has two changes, or four where the clocks go back for Ramadan.
        for _ in 0..20 {
            set(calendar, at, &mut status);
            let ahead = ((get(calendar, ZONE_OFFSET, &mut status) + get(calendar, SUMMER_OFFSET, &mut status)) / 1000) as i64;
            if found.last().is_none_or(|last| last.1 != ahead) { found.push((at as i64, ahead)); }
            if change(calendar, NEXT, &mut at, &mut status) == 0 || status > 0 || at > to as f64 { break; }
        }
        close(calendar);
        (status <= 0).then_some(found)
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    /// 25 December 2026, noon in Greenwich.
    const CHRISTMAS: i64 = 1_798_200_000_000;

    #[test]
    fn knows_the_changes() {
        // Berlin goes to summer time on 28 March 2027 and back on 31 October, each time at one o'clock in Greenwich.
        assert_eq!(offsets("Europe/Berlin", CHRISTMAS, CHRISTMAS + 365 * DAY).unwrap(), [(CHRISTMAS, 3600), (1_806_195_600_000, 7200), (1_824_944_400_000, 3600)]);
        assert_eq!(offsets("Asia/Kathmandu", CHRISTMAS, CHRISTMAS + 365 * DAY).unwrap(), [(CHRISTMAS, 20_700)]);
        assert_eq!(offsets("Pacific/Kiritimati", CHRISTMAS, CHRISTMAS).unwrap(), [(CHRISTMAS, 14 * 3600)]);
        assert_eq!(offsets("Australia/Lord_Howe", CHRISTMAS, CHRISTMAS + 180 * DAY).unwrap().iter().map(|o| o.1).collect::<Vec<_>>(), [39_600, 37_800]);
        for zone in ["", "Europe/Nowhere", "Mars/Olympus", &"x".repeat(500)] { assert!(offsets(zone, CHRISTMAS, CHRISTMAS).is_none(), "{zone:.20}"); }
    }

    #[test]
    fn a_line_comes_back() {
        let from = CHRISTMAS - BEFORE;
        assert_eq!(read(&line(r#"{"utc_offset_seconds":3600,"timezone":"Europe/Berlin","hourly":{"time":[1,2]}}"#, CHRISTMAS)), [(from, 3600)]);
        assert_eq!(read(&line(r#"{"utc_offset_seconds":-12600,"timezone":"Mars/Olympus"}"#, CHRISTMAS)), [(from, -12600)]);
        for answer in ["", "{}", "[1]", r#"{"timezone":"Mars/Olympus"}"#, r#"{"utc_offset_seconds":"x"}"#] { assert_eq!(line(answer, CHRISTMAS), ""); }
        for bad in ["", "1", "1 2 3", "1 x", "{\"a\":1}"] { assert!(read(bad).is_empty()); }
    }

    #[test]
    fn this_computer_is_somewhere_on_earth() { assert!((-12 * 3600..=14 * 3600).contains(&here().1) && here().1 % 900 == 0); }
}
