//! The desktop in small: the picture of the lake as the main screen shows it, with a hint of icons and taskbar, and the writing on it.
//!
//! Every picture is made here in the pixels of the screen and shown as it is. The window library steps through a picture that it
//! enlarges itself in fractions, and rows of pixels would come out uneven.

use crate::{lettering::{Ink, Sheet}, plan::*};

/// Room around the writing for its frame, in screen pixels at a scale of 100 %.
pub const EDGE: f32 = 5.;

/// Screen pixels of the small picture for each scene pixel.
#[derive(Clone, Copy, Debug, PartialEq)]
pub struct Zoom(pub f32);

impl Zoom {
    /// The largest one that fits into so many pixels. Whole and half steps keep the pattern of the lake even; only where not even
    /// one to one has room it is any fraction.
    pub fn fit(scene: (i32, i32), room: (f32, f32)) -> Zoom {
        let most = (room.0 / scene.0 as f32).min(room.1 / scene.1 as f32);
        Zoom(if most >= 1. { (most * 2.).floor() / 2. } else { most.max(0.2) })
    }

    pub fn of(&self, scene: i32) -> i32 { (scene as f32 * self.0).round() as i32 }

    /// The scene pixel at a screen pixel.
    pub fn back(&self, screen: f32) -> i32 { (screen / self.0).round() as i32 }
}

/// For each pixel of the larger row the pixels of the smaller one that it covers, and how much of 256 of it.
fn shares(from: i32, to: i32) -> Vec<Vec<(usize, u32)>> {
    let step = from as f64 / to as f64;
    (0..to).map(|i| {
        let (start, end) = (i as f64 * step, (i + 1) as f64 * step);
        let mut all: Vec<(usize, u32)> = (start as i32..(end.ceil() as i32).min(from)).filter_map(|at| {
            let share = (end.min((at + 1) as f64) - start.max(at as f64)) / step;
            let share = (share * 256.).round() as u32;
            (share > 0).then_some((at as usize, share))
        }).collect();
        // Rounding must not make anything brighter or darker.
        let sum: u32 = all.iter().map(|part| part.1).sum();
        if let Some(largest) = all.iter_mut().max_by_key(|part| part.1) { largest.1 = largest.1 + 256 - sum; }
        all
    }).collect()
}

/// Enlarges `rows` of colours 0xAARRGGBB (premultiplied) evenly. Colours are mixed as light, so that a fine pattern stays as bright.
fn enlarge(colours: &[u32], from: (i32, i32), to: (i32, i32), mut put: impl FnMut(usize, [u8; 4])) {
    let (across, down) = (shares(from.0, to.0), shares(from.1, to.1));
    let light: Vec<u32> = (0..256u32).map(|c| c * c).collect();
    let mut at = 0;
    for rows in &down {
        for columns in &across {
            // Most pixels lie within one.
            if let ([(y, _)], [(x, _)]) = (&rows[..], &columns[..]) {
                let [a, r, g, b] = colours[y * from.0 as usize + x].to_be_bytes();
                put(at, [r, g, b, a]);
            } else {
                let mut sum = [0u32; 4];
                for (y, part) in rows {
                    for (x, share) in columns {
                        let [a, r, g, b] = colours[y * from.0 as usize + x].to_be_bytes();
                        let weight = part * share / 256;
                        for (sum, c) in sum.iter_mut().zip([r, g, b, a]) { *sum += light[c as usize] * weight / 256; }
                    }
                }
                put(at, sum.map(|c| (c as f32).sqrt().round().min(255.) as u8));
            }
            at += 1;
        }
    }
}

/// The part of the lake that the main screen shows, `out` in red, green, blue.
pub fn picture(levels: &[u8], palette: &Palette, fit: &Fit, ground: &Ground, zoom: Zoom, out: &mut [[u8; 3]]) {
    let size = (fit.width, fit.height);
    let mut colours: Vec<u32> = Vec::with_capacity((size.0 * size.1) as usize);
    for y in fit.top..fit.top + size.1 {
        let start = (y * LAKE_WIDTH + fit.left) as usize;
        colours.extend(levels[start..start + size.0 as usize].iter().map(|level| palette[(*level).min(4) as usize]));
    }
    furnish(&mut colours, palette, ground);
    enlarge(&colours, size, (zoom.of(size.0), zoom.of(size.1)), |at, [r, g, b, _]| if let Some(out) = out.get_mut(at) { *out = [r, g, b]; });
}

/// Icons at the left and a taskbar with a few things on it. Only as strong as it takes to see that this is the desktop.
fn furnish(colours: &mut [u32], palette: &Palette, ground: &Ground) {
    let mut lay = |left: i32, top: i32, width: i32, height: i32, colour: u32, share: u32| {
        for y in top.max(0)..(top + height).min(ground.height) {
            for x in left.max(0)..(left + width).min(ground.width) {
                let below = &mut colours[(y * ground.width + x) as usize];
                let part = |shift: u32| (((colour >> shift & 255) * share + (*below >> shift & 255) * (100 - share)) / 100) << shift;
                *below = part(16) | part(8) | part(0);
            }
        }
    };
    let (dark, light, glow) = (palette[0], palette[2], palette[3]);
    let taken = ground.taken;
    for i in 0..4 {
        let (x, y) = (taken.left + 8, taken.top + 8 + i * 20);
        // Corners left out make it an icon and no window.
        lay(x + 1, y, 8, 10, glow, 42);
        lay(x, y + 1, 1, 8, glow, 42);
        lay(x + 9, y + 1, 1, 8, glow, 42);
        lay(x - [1, 0, 2, 1][i as usize], y + 12, [12, 10, 14, 12][i as usize], 1, glow, 30);
    }
    for (left, top, width, height) in [(0, ground.height - taken.bottom, ground.width, taken.bottom), (0, 0, ground.width, taken.top), (0, 0, taken.left, ground.height), (ground.width - taken.right, 0, taken.right, ground.height)] {
        if width <= 0 || height <= 0 { continue; }
        lay(left, top, width, height, dark, 82);
        lay(left, top, width, height, light, 14);
        let (thick, wide) = (width.min(height), width > height);
        let side = (thick - 4).clamp(1, 6);
        for i in 0..6 {
            let along = (if wide { width } else { height }) / 2 - 3 * (side + 4) + i * (side + 4) + 2;
            let (x, y) = if wide { (left + along, top + (thick - side) / 2) } else { (left + (thick - side) / 2, top + along) };
            lay(x, y, side, side, if i == 0 { glow } else { light }, if i == 0 { 70 } else { 55 });
        }
    }
}

/// A block of writing with nothing behind it and `edge` pixels of air around it, in premultiplied red, green, blue and cover. The
/// writing is made for this size, not made smaller.
pub fn writing(block: &Block, palette: &Palette, zoom: Zoom, edge: i32) -> Option<(i32, i32, Vec<[u8; 4]>)> {
    let (width, height) = (zoom.of(block.width) + 2 * edge, zoom.of(block.height) + 2 * edge);
    let mut sheet = Sheet::new(width, height)?;
    let tile = &block.tile;
    if tile.width > 0 && tile.height > 0 {
        let colours: Vec<u32> = tile.levels.iter().map(|level| palette.get(*level as usize).map_or(0, |colour| 0xff000000 | colour)).collect();
        let size = (zoom.of(tile.width), zoom.of(tile.height));
        let pixels = sheet.pixels();
        enlarge(&colours, (tile.width, tile.height), size, |at, [r, g, b, a]| {
            let (x, y) = (at as i32 % size.0 + edge, at as i32 / size.0 + edge);
            if x < width && y < height { pixels[(y * width + x) as usize] = u32::from_be_bytes([a, r, g, b]); }
        });
    }
    for line in &block.lines {
        let line = Line { x: line.x * zoom.0, baseline: line.baseline * zoom.0, size: line.size * zoom.0, ..line.clone() };
        if let Some(ink) = Ink::new(&line, 1) { sheet.lay(&ink, (-edge, -edge), palette[(line.level as usize).min(4)]); }
    }
    Some((width, height, sheet.pixels().iter().map(|pixel| { let [a, r, g, b] = pixel.to_be_bytes(); [r, g, b, a] }).collect()))
}

/// The frame that says "this can be moved", as in the app: dashes in the brightest colour with the darkest between them, so that it
/// shows on any sky. `held` closes it.
pub fn frame(size: (i32, i32), thick: i32, palette: &Palette, held: bool) -> Vec<[u8; 4]> {
    let (width, height) = size;
    let (dash, gap) = (4 * thick, 3 * thick);
    let [bright, dark] = [palette[3], palette[0]].map(|c| { let [_, r, g, b] = c.to_be_bytes(); [r, g, b, 255] });
    (0..width * height).map(|i| {
        let (x, y) = (i % width, i / width);
        let (left, top, right, bottom) = (x < thick, y < thick, x >= width - thick, y >= height - thick);
        // Corners are left out: that is how pixels are round.
        if !(left || top || right || bottom) || (left || right) && (top || bottom) { return [0; 4]; }
        // The dashes begin in the middle of each side, so both ends look the same.
        let (along, all) = if top || bottom { (x, width) } else { (y, height) };
        if held || ((along - (all - dash) / 2).rem_euclid(dash + gap)) < dash { bright } else { let [r, g, b, _] = dark; [r / 2, g / 2, b / 2, 128] }
    }).collect()
}

#[cfg(test)]
mod tests {
    use super::*;

    const PALETTE: Palette = [0x101010, 0x404040, 0x808080, 0xf0f0f0, 0xffffff];

    #[test]
    fn zooms_in_whole_and_half_steps() {
        let zoom = |width, height| Zoom::fit((512, 288), (width, height)).0;
        assert_eq!([zoom(512., 400.), zoom(767., 900.), zoom(768., 900.), zoom(4000., 600.), zoom(1200., 1200.)], [1., 1., 1.5, 2., 2.]);
        assert!((zoom(400., 400.) - 400. / 512.).abs() < 0.001 && zoom(1., 1.) > 0.);
        assert_eq!([Zoom(1.5).of(3), Zoom(2.).of(5), Zoom(1.5).back(4.5)], [5, 10, 3]);
    }

    #[test]
    fn shares_are_complete() {
        for (from, to) in [(512, 512), (512, 768), (512, 1024), (480, 1200), (512, 401), (3, 5), (1, 7)] {
            let all = shares(from, to);
            assert_eq!(all.len(), to as usize);
            assert!(all.iter().all(|parts| parts.iter().map(|p| p.1).sum::<u32>() == 256 && parts.iter().all(|p| p.0 < from as usize)), "{from} {to}");
        }
        // Whole steps never mix.
        assert!(shares(512, 1024).iter().enumerate().all(|(i, parts)| parts[..] == [(i / 2, 256)]));
    }

    #[test]
    fn a_fine_pattern_stays_as_bright() {
        // The pattern of two colours in turn, half as large again: all rows look the same, and the light is that of the two.
        let colours: Vec<u32> = (0..64).map(|i| if (i % 8 + i / 8) % 2 == 0 { 0xffffffff } else { 0xff000000 }).collect();
        let mut sum = 0f32;
        enlarge(&colours, (8, 8), (12, 12), |_, [r, g, b, a]| { assert!(r == g && g == b && a == 255); sum += (r as f32 / 255.).powi(2); });
        assert!((sum / 144. - 0.5).abs() < 0.01, "{sum}");
    }

    #[test]
    fn shows_what_the_main_screen_shows() {
        // Every scene pixel has the level of its column, 0 to 3.
        let levels: Vec<u8> = (0..LAKE_WIDTH * LAKE_HEIGHT).map(|i| (i % LAKE_WIDTH % 4) as u8).collect();
        for (width, height) in [(2560, 1440), (3840, 2160), (1920, 1200), (3440, 1440), (1080, 1920)] {
            let fit = fit(width, height);
            let ground = ground(&fit, Area { left: 0, top: 0, right: width, bottom: height }, Area { left: 0, top: 0, right: width, bottom: height - 48 });
            assert!(ground.taken.bottom * fit.scale >= 48 && (ground.taken.bottom - 1) * fit.scale < 48);
            for zoom in [1., 1.5, 2., 0.7] {
                let zoom = Zoom(zoom);
                let mut out = vec![[1, 2, 3]; (zoom.of(fit.width) * zoom.of(fit.height)) as usize];
                picture(&levels, &PALETTE, &fit, &ground, zoom, &mut out);
                assert!(!out.contains(&[1, 2, 3]));
                // Right of the icons nothing is laid over the lake.
                if zoom.0 == 2. { let x = 100; assert_eq!(out[(2 * x) as usize][0], [0x10, 0x40, 0x80, 0xf0][((fit.left + x) % 4) as usize], "{width}"); }
            }
        }
    }

    #[test]
    fn writes_and_frames() {
        let line = Line { text: "Seeblick".into(), x: 40., baseline: 18., size: 8., level: 3, align: Align::Right };
        let block = Block { width: 42, height: 20, tile: Tile { width: 2, height: 2, levels: vec![0, 1, CLEAR, 3] }, lines: vec![line], at: (0, 0) };
        for zoom in [1., 1.5, 2.] {
            let (width, height, pixels) = writing(&block, &PALETTE, Zoom(zoom), 4).unwrap();
            assert_eq!(pixels.len(), (width * height) as usize);
            assert_eq!(pixels[(4 * width + 4) as usize], [0x10, 0x10, 0x10, 255]);
            assert!(pixels.iter().all(|[r, _, _, a]| r <= a) && pixels.iter().filter(|p| p[3] > 0).count() > 40);
            for held in [true, false] {
                let frame = frame((width, height), 1, &PALETTE, held);
                assert!(frame.len() == pixels.len() && frame[0] == [0; 4] && frame[(width + 1) as usize] == [0; 4] && frame.contains(&[0xf0, 0xf0, 0xf0, 255]));
                assert_eq!(frame.iter().any(|p| p[3] == 128), !held);
            }
        }
    }
}
