//! What the parts agree on, and the settings program with them. Nothing here talks to Windows.

use std::time::Duration;

/// Colours of the picture as 0x00RRGGBB; the level of a pixel is the index. The fifth is plain white.
pub type Palette = [u32; 5];

/// The level that lets the lake shine through in a [`Tile`]. (Any level without a colour does.)
#[allow(dead_code)]
pub const CLEAR: u8 = 255;

/// The lake is drawn once for all screens, in scene pixels.
pub const LAKE_WIDTH: i32 = 512;
pub const LAKE_HEIGHT: i32 = 288;

/// A new picture comes this often, in ms; the lake counts its time in such steps too.
pub const STEP: i64 = 200;
pub const MINUTE: i64 = 60_000;
/// The lake tidies its memory after so many pictures.
pub const TIDY: u32 = 10;
/// So long the picture of a new place waits for a forecast that is on its way: better than one with invented or old weather, which then
/// changes before everybody's eyes.
pub const ARRIVAL: Duration = Duration::from_millis(1500);

/// The moment a picture is drawn for: a timer comes a little early or late, but the lake moves in even steps.
pub fn moment(now: i64) -> i64 { (now + STEP / 2).div_euclid(STEP) * STEP }

/// A rectangle in whatever unit the text says; right and bottom are the first ones outside.
#[derive(Clone, Copy, Debug, Default, PartialEq, Eq)]
pub struct Area { pub left: i32, pub top: i32, pub right: i32, pub bottom: i32 }

impl Area {
    pub fn width(&self) -> i32 { self.right - self.left }
    pub fn height(&self) -> i32 { self.bottom - self.top }
}

/// How the lake lies on a screen, all but `scale` in scene pixels.
#[derive(Clone, Copy, Debug, PartialEq, Eq)]
pub struct Fit {
    /// Screen pixels per scene pixel.
    pub scale: i32,
    /// The scene pixel in the upper left corner of the screen.
    pub left: i32,
    /// The same downwards.
    pub top: i32,
    /// How much of the lake is to be seen; the last column and row may be cut off by the edge of the screen.
    pub width: i32,
    /// The same downwards.
    pub height: i32,
}

/// The smallest whole scale that leaves no gap: the middle of the lake across, its bottom at the bottom.
pub fn fit(width: i32, height: i32) -> Fit {
    let up = |a: i32, b: i32| (a + b - 1) / b;
    let scale = up(width, LAKE_WIDTH).max(up(height, LAKE_HEIGHT)).max(1);
    // Whole scene pixels in the corner, so that lake and blocks share one grid.
    let (width, height) = (up(width, scale), up(height, scale));
    Fit { scale, left: (LAKE_WIDTH - width) / 2, top: LAKE_HEIGHT - height, width, height }
}

/// A screen in scene pixels, and how much of each side belongs to the taskbar.
#[derive(Clone, Copy, Debug, PartialEq, Eq)]
pub struct Ground { pub width: i32, pub height: i32, pub taken: Area }

/// What the taskbar leaves of a screen that is `whole`; `work` is what Windows calls free. Both are in screen pixels.
pub fn ground(fit: &Fit, whole: Area, work: Area) -> Ground {
    let up = |pixels: i32| (pixels.max(0) + fit.scale - 1) / fit.scale;
    let taken = Area { left: up(work.left - whole.left), top: up(work.top - whole.top), right: up(whole.right - work.right), bottom: up(whole.bottom - work.bottom) };
    Ground { width: fit.width, height: fit.height, taken }
}

/// Pixel art that belongs to a block: digits, bars.
#[derive(Clone, Default)]
pub struct Tile { pub width: i32, pub height: i32, pub levels: Vec<u8> }

#[derive(Clone, Copy, Debug, PartialEq, Eq)]
pub enum Align { Left, Centre, Right }

/// A line of smooth writing. Position and size are in scene pixels of the block, with fractions.
#[derive(Clone, Debug, PartialEq)]
pub struct Line { pub text: String, pub x: f32, pub baseline: f32, pub size: f32, pub level: u8, pub align: Align }

/// Something that is shown on top of the lake and can be moved: the temperature with place and weather, or the hours.
#[derive(Clone, Default)]
pub struct Block { pub width: i32, pub height: i32, pub tile: Tile, pub lines: Vec<Line>, /** Upper left corner on the screen in scene pixels of that screen. */ pub at: (i32, i32) }
