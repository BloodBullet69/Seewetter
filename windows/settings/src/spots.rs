//! Where the writing may stand, and what it catches on when somebody moves it. All in scene pixels of the main screen.

use crate::plan::{Area, Ground};

/// Air between the writing and the side of the screen, as at its usual places.
const SIDE: i32 = 8;
/// The same at the top and at the bottom.
const TOP: i32 = 17;
const BOTTOM: i32 = 13;
/// Nearer to the edge of the screen nothing can come, or it would look cut off. The taskbar is no such edge.
const LEAST: i32 = 3;
/// Between two pieces of writing.
const AIR: i32 = 4;

/// Three lines in one direction: for each the place of a corner whose block stands well there, and where to show the line.
type Lines = [(i32, i32); 3];

/// A place, and the lines that explain why it is just there: a column and a row of the screen.
#[derive(Clone, Copy, Debug, Default, PartialEq, Eq)]
pub struct Caught { pub at: (i32, i32), pub column: Option<i32>, pub row: Option<i32> }

impl Ground {
    /// Where the corner of something of this size may be.
    fn room(&self, size: (i32, i32)) -> Area {
        let (left, top) = (self.taken.left + LEAST, self.taken.top + LEAST);
        Area { left, top, right: (self.width - self.taken.right - LEAST - size.0).max(left), bottom: (self.height - self.taken.bottom - 1 - size.1).max(top) }
    }

    /// The nearest place that is completely on the screen and not on the taskbar.
    pub fn keep(&self, at: (i32, i32), size: (i32, i32)) -> (i32, i32) {
        let room = self.room(size);
        (at.0.clamp(room.left, room.right), at.1.clamp(room.top, room.bottom))
    }

    /// Lines on which something of this size stands well, across and down.
    fn lines(&self, size: (i32, i32)) -> (Lines, Lines) {
        let (across, down) = (self.width - self.taken.right, self.height - self.taken.bottom);
        // The usual distance at the bottom leaves room for a taskbar already.
        let foot = (self.height - BOTTOM).min(down - 1);
        (
            [(self.taken.left + SIDE, self.taken.left + SIDE), ((self.width - size.0) / 2, self.width / 2), (across - SIDE - size.0, across - SIDE)],
            [(self.taken.top + TOP, self.taken.top + TOP), ((self.height - size.1) / 2, self.height / 2), (foot - size.1, foot)],
        )
    }

    /// The place for something that is held at `at`: on a line if one is not further than `reach`.
    pub fn catch(&self, at: (i32, i32), size: (i32, i32), reach: i32) -> Caught {
        let at = self.keep(at, size);
        let (across, down) = self.lines(size);
        let near = |lines: Lines, at: i32| lines.into_iter().filter(|line| (line.0 - at).abs() <= reach).min_by_key(|line| (line.0 - at).abs());
        let (column, row) = (near(across, at.0), near(down, at.1));
        // On a small screen a line may be where nothing can stand.
        let kept = self.keep((column.map_or(at.0, |c| c.0), row.map_or(at.1, |r| r.0)), size);
        Caught { at: kept, column: column.filter(|c| c.0 == kept.0).map(|c| c.1), row: row.filter(|r| r.0 == kept.1).map(|r| r.1) }
    }

    /// One step with a key. It never passes a line but stops there first.
    pub fn step(&self, at: (i32, i32), size: (i32, i32), by: (i32, i32)) -> Caught {
        let stop = |lines: Lines, from: i32, by: i32| {
            let to = from + by;
            lines.iter().map(|line| line.0).filter(|line| (from < *line && *line < to) || (to < *line && *line < from)).min_by_key(|line| (line - from).abs()).unwrap_or(to)
        };
        let (across, down) = self.lines(size);
        self.catch((stop(across, at.0, by.0), stop(down, at.1, by.1)), size, 0)
    }

    /// The nearest place to `at` that does not cover the `other` writing; with `by` only further on in that direction. None if there is
    /// no room.
    pub fn beside(&self, at: (i32, i32), size: (i32, i32), other: Area, by: (i32, i32)) -> Option<(i32, i32)> {
        if !covers(at, size, other) { return Some(at); }
        let sides = [((-1, 0), (other.left - AIR - size.0, at.1)), ((1, 0), (other.right + AIR, at.1)), ((0, -1), (at.0, other.top - AIR - size.1)), ((0, 1), (at.0, other.bottom + AIR))];
        sides.into_iter().filter(|(way, _)| by == (0, 0) || *way == (by.0.signum(), by.1.signum())).map(|(_, to)| to)
            .filter(|to| self.keep(*to, size) == *to).min_by_key(|to| (to.0 - at.0).abs() + (to.1 - at.1).abs())
    }
}

fn covers(at: (i32, i32), size: (i32, i32), other: Area) -> bool {
    at.0 < other.right + AIR && other.left - AIR < at.0 + size.0 && at.1 < other.bottom + AIR && other.top - AIR < at.1 + size.1
}

#[cfg(test)]
mod tests {
    use super::*;

    const HOME: Ground = Ground { width: 512, height: 288, taken: Area { left: 0, top: 0, right: 0, bottom: 10 } };
    const SIZE: (i32, i32) = (60, 50);

    #[test]
    fn nothing_leaves_the_screen_or_stands_on_the_taskbar() {
        for at in [(-500, -500), (900, 900), (i32::MIN / 2, i32::MAX / 2), (200, 100)] {
            for reach in [0, 5, 1000] {
                let (x, y) = HOME.catch(at, SIZE, reach).at;
                assert!(x >= 3 && y >= 3 && x + SIZE.0 <= 509 && y + SIZE.1 <= 277, "{at:?} {reach}: {x} {y}");
            }
        }
        // Larger than the screen: at least its beginning can be seen.
        assert_eq!(HOME.keep((50, 50), (900, 900)), (3, 3));
        // A taskbar at the left.
        assert_eq!(Ground { taken: Area { left: 12, ..Default::default() }, ..HOME }.keep((0, 0), SIZE), (15, 3));
    }

    #[test]
    fn catches_on_sides_corners_and_the_middle() {
        assert_eq!(HOME.catch((440, 14), SIZE, 5), Caught { at: (444, 17), column: Some(504), row: Some(17) });
        assert_eq!(HOME.catch((12, 222), SIZE, 5), Caught { at: (8, 225), column: Some(8), row: Some(275) });
        assert_eq!(HOME.catch((222, 60), SIZE, 5), Caught { at: (226, 60), column: Some(256), row: None });
        assert_eq!(HOME.catch((100, 60), SIZE, 5), Caught { at: (100, 60), column: None, row: None });
        // Both usual places are on lines.
        let usual = crate::conf::Conf::default();
        for spot in [usual.temperature, usual.hours] { let at = spot.corner(&HOME, SIZE); let caught = HOME.catch(at, SIZE, 0); assert!(caught.at == at && caught.column.is_some() && caught.row.is_some()); }
        // A high taskbar moves the lowest line up.
        let high = Ground { taken: Area { bottom: 20, ..Default::default() }, ..HOME };
        assert_eq!(high.catch((100, 215), SIZE, 5).at, (100, 217));
    }

    #[test]
    fn keys_stop_at_every_line() {
        assert_eq!(HOME.step((220, 60), SIZE, (16, 0)).at, (226, 60));
        assert_eq!(HOME.step((226, 60), SIZE, (16, 0)).at, (242, 60));
        assert_eq!(HOME.step((230, 60), SIZE, (-16, 0)), Caught { at: (226, 60), column: Some(256), row: None });
        assert_eq!(HOME.step((4, 5), SIZE, (0, -4)).at, (4, 3));
    }

    #[test]
    fn writing_does_not_cover_writing() {
        let other = Area { left: 200, top: 100, right: 300, bottom: 150 };
        assert_eq!(HOME.beside((10, 10), SIZE, other, (0, 0)), Some((10, 10)));
        assert_eq!(HOME.beside((150, 110), SIZE, other, (0, 0)), Some((136, 110)));
        assert_eq!(HOME.beside((230, 60), SIZE, other, (0, 0)), Some((230, 46)));
        // With the keys it goes on behind the other one.
        assert_eq!(HOME.beside((140, 110), SIZE, other, (4, 0)), Some((304, 110)));
        assert_eq!(HOME.beside((230, 60), SIZE, Area { left: 200, top: 100, right: 300, bottom: 270 }, (0, 4)), None);
    }
}
