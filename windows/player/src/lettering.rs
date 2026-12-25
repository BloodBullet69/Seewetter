//! Smooth writing at full resolution, in grey steps so that it fits on any background.

use crate::plan::{Align, Area, Line};
use std::{ffi::c_void, mem::size_of, slice, sync::OnceLock};
use windows::{Win32::{Foundation::*, Graphics::Gdi::*}, core::*};

/// GDI only knows whole sizes and whole places, and its own smoothing bends letters to the pixel grid and makes them bold.
/// So a line is written in plain black and white eight times as large; the share of white is the cover.
/// Eight, because then the eight bits of a byte are just the width of a pixel.
const FINE: i32 = 8;

/// A picture in memory, 32 bits per pixel with premultiplied alpha, empty at first; what UpdateLayeredWindow wants.
pub struct Sheet { dc: HDC, bitmap: HBITMAP, before: HGDIOBJ, bits: *mut c_void, width: i32, height: i32 }

impl Sheet {
    /// An empty sheet, or nothing if Windows has no room for it.
    pub fn new(width: i32, height: i32) -> Option<Sheet> { Sheet::with(width, height, 32) }

    fn with(width: i32, height: i32, depth: u16) -> Option<Sheet> {
        #[repr(C)]
        struct Info { head: BITMAPINFOHEADER, black_and_white: [u32; 2] }
        let head = BITMAPINFOHEADER {
            biSize: size_of::<BITMAPINFOHEADER>() as u32, biWidth: width, biHeight: -height, biPlanes: 1, biBitCount: depth, ..Default::default()
        };
        let info = Info { head, black_and_white: [0, 0xffffff] };
        if width <= 0 || height <= 0 { return None; }
        unsafe {
            let mut bits = std::ptr::null_mut();
            let bitmap = CreateDIBSection(None, &info as *const Info as _, DIB_RGB_COLORS, &mut bits, None, 0).ok()?;
            let dc = CreateCompatibleDC(None);
            let before = SelectObject(dc, bitmap.into());
            Some(Sheet { dc, bitmap, before, bits, width, height })
        }
    }

    /// For Windows functions that read the sheet.
    pub fn dc(&self) -> HDC { self.dc }
    /// Width and height in pixels.
    pub fn size(&self) -> (i32, i32) { (self.width, self.height) }
    /// The pixels as 0xAARRGGBB, row by row from the top.
    pub fn pixels(&mut self) -> &mut [u32] {
        // The bits belong to the bitmap and live as long as the sheet; GDI has to have finished with them.
        unsafe { let _ = GdiFlush(); slice::from_raw_parts_mut(self.bits as *mut u32, (self.width * self.height) as usize) }
    }

    /// Lays a written line over what is there. `origin` is the corner of the sheet inside the block, in screen pixels.
    pub fn lay(&mut self, ink: &Ink, origin: (i32, i32), colour: u32) {
        let ((width, height), (left, top)) = (self.size(), (ink.place.left - origin.0, ink.place.top - origin.1));
        let pixels = self.pixels();
        for (y, row) in (top..).zip(ink.cover.chunks_exact(ink.place.width() as usize)) {
            for (x, &cover) in (left..).zip(row) {
                if cover == 0 || x < 0 || x >= width || y < 0 || y >= height { continue; }
                let pixel = &mut pixels[(y * width + x) as usize];
                *pixel = over(colour, cover as u32, *pixel);
            }
        }
    }
}

/// A written line without its colour: how much of each pixel the letters cover. Slow to make, quick to colour again.
pub struct Ink { /** Screen pixels, counted from the corner of the block. */ pub place: Area, pub level: u8, cover: Vec<u8> }

impl Ink {
    /// Nothing if there is nothing to write.
    pub fn new(line: &Line, scale: i32) -> Option<Ink> {
        if line.text.is_empty() { return None; }
        let place = area(line, scale);
        // One byte per pixel of the sheet; Windows wants rows of whole four bytes.
        let stride = (place.width() as usize).next_multiple_of(4);
        let mask = Sheet::with(stride as i32 * FINE, place.height() * FINE, 1)?;
        let pen = Pen::new(line.size * scale as f32)?;
        let text: Vec<u16> = line.text.encode_utf16().collect();
        let x = ((start(line, scale) - place.left as f32) * FINE as f32).round() as i32;
        let y = (baseline(line, scale) - place.top) * FINE;
        let bits = unsafe {
            let before = SelectObject(mask.dc, pen.font.into());
            SetTextColor(mask.dc, COLORREF(0xffffff));
            SetBkMode(mask.dc, TRANSPARENT);
            SetTextAlign(mask.dc, TA_BASELINE);
            let _ = TextOutW(mask.dc, x, y, &text);
            SelectObject(mask.dc, before);
            let _ = GdiFlush();
            slice::from_raw_parts(mask.bits as *const u8, stride * (place.height() * FINE) as usize)
        };
        let mut cover = Vec::with_capacity((place.width() * place.height()) as usize);
        for eight in bits.chunks_exact(stride * FINE as usize) {
            cover.extend((0..place.width() as usize).map(|column| {
                let white: u32 = eight.iter().skip(column).step_by(stride).map(|bits| bits.count_ones()).sum();
                ((white * 255 + 32) / 64) as u8
            }));
        }
        Some(Ink { place, level: line.level, cover })
    }
}

impl Drop for Sheet {
    fn drop(&mut self) {
        unsafe { SelectObject(self.dc, self.before); let _ = DeleteDC(self.dc); let _ = DeleteObject(self.bitmap.into()); }
    }
}

/// Lays a colour with the given cover (0..=255) over a premultiplied pixel.
fn over(colour: u32, cover: u32, below: u32) -> u32 {
    let channel = |shift: u32, top: u32| ((top * cover + (below >> shift & 255) * (255 - cover) + 127) / 255) << shift;
    channel(24, 255) | channel(16, colour >> 16 & 255) | channel(8, colour >> 8 & 255) | channel(0, colour & 255)
}

/// Width of a text in pixels at the given size in pixels.
pub fn measure(text: &str, pixels: f32) -> f32 { Pen::new(pixels).map_or(0.0, |pen| pen.width(text)) }

/// The screen pixels a line can touch, counted from the corner of its block.
fn area(line: &Line, scale: i32) -> Area {
    let pixels = line.size * scale as f32;
    let (above, below, width) = Pen::new(pixels).map_or((0, 0, 0.0), |pen| { let (a, b) = pen.reach(); (a, b, pen.width(&line.text)) });
    // Some letters, j for instance, lean out of their own width.
    let (from, spare) = (start(line, scale), pixels / 4.0 + 1.0);
    let base = baseline(line, scale);
    Area { left: (from - spare).floor() as i32, top: base - above, right: (from + width + spare).ceil() as i32, bottom: base + below }
}

/// Where the first letter begins, in screen pixels of the block.
fn start(line: &Line, scale: i32) -> f32 {
    let x = line.x * scale as f32;
    let width = || measure(&line.text, line.size * scale as f32);
    match line.align { Align::Left => x, Align::Centre => x - width() / 2.0, Align::Right => x - width() }
}

/// On a whole pixel, so that the feet of the letters stay sharp.
fn baseline(line: &Line, scale: i32) -> i32 { (line.baseline * scale as f32).round() as i32 }

/// The font in one size, [`FINE`] times as large.
struct Pen { dc: HDC, font: HFONT, before: HGDIOBJ }

impl Pen {
    fn new(pixels: f32) -> Option<Pen> {
        // Windows 10 does not have the newer font and would silently take Arial instead.
        static NEWER: OnceLock<bool> = OnceLock::new();
        let newer = *NEWER.get_or_init(|| Pen::with(w!("Segoe UI Variable Text"), 32.0).is_some_and(|pen| pen.name().starts_with("Segoe UI V")));
        Pen::with(if newer { w!("Segoe UI Variable Text") } else { w!("Segoe UI") }, pixels)
    }

    fn with(name: PCWSTR, pixels: f32) -> Option<Pen> {
        let height = -((pixels * FINE as f32).round() as i32);
        if height >= 0 { return None; }
        unsafe {
            let font = CreateFontW(height, 0, 0, 0, FW_NORMAL.0 as i32, 0, 0, 0, DEFAULT_CHARSET, OUT_DEFAULT_PRECIS, CLIP_DEFAULT_PRECIS, NONANTIALIASED_QUALITY, 0, name);
            if font.is_invalid() { return None; }
            let dc = CreateCompatibleDC(None);
            let before = SelectObject(dc, font.into());
            Some(Pen { dc, font, before })
        }
    }

    fn name(&self) -> String {
        let mut name = [0; 64];
        let length = unsafe { GetTextFaceW(self.dc, Some(&mut name)) };
        String::from_utf16_lossy(&name[..length.max(0) as usize])
    }

    fn width(&self, text: &str) -> f32 {
        let (text, mut size): (Vec<u16>, _) = (text.encode_utf16().collect(), SIZE::default());
        unsafe { let _ = GetTextExtentPoint32W(self.dc, &text, &mut size); }
        size.cx as f32 / FINE as f32
    }

    /// Whole pixels above and below the baseline.
    fn reach(&self) -> (i32, i32) {
        let mut sizes = TEXTMETRICW::default();
        unsafe { let _ = GetTextMetricsW(self.dc, &mut sizes); }
        ((sizes.tmAscent + FINE - 1) / FINE, (sizes.tmDescent + FINE - 1) / FINE)
    }
}

impl Drop for Pen {
    fn drop(&mut self) { unsafe { SelectObject(self.dc, self.before); let _ = DeleteDC(self.dc); let _ = DeleteObject(self.font.into()); } }
}

#[cfg(test)]
mod tests {
    use super::*;

    fn line(text: &str, size: f32, align: Align) -> Line { Line { text: text.into(), x: 100.0, baseline: 40.0, size, level: 4, align } }
    /// The outermost pixels with ink, on a sheet of 200 by 60.
    fn ink(line: &Line) -> (Vec<u32>, Area) {
        let mut sheet = Sheet::new(200, 60).unwrap();
        sheet.lay(&Ink::new(line, 1).unwrap(), (0, 0), 0xffffff);
        let pixels = sheet.pixels().to_vec();
        let mut found = Area { left: 200, top: 60, right: 0, bottom: 0 };
        for (i, _) in pixels.iter().enumerate().filter(|(_, p)| *p >> 24 > 20) {
            let (x, y) = (i as i32 % 200, i as i32 / 200);
            found = Area { left: found.left.min(x), top: found.top.min(y), right: found.right.max(x + 1), bottom: found.bottom.max(y + 1) };
        }
        (pixels, found)
    }

    #[test]
    fn sizes_have_fractions() {
        let widths: Vec<f32> = [30.0, 30.25, 30.5, 30.75, 31.0].map(|s| measure("Starker Regen in Tübingen", s)).to_vec();
        assert!(widths.windows(2).all(|w| w[1] > w[0]), "{widths:?}");
        assert!((measure("Regen", 64.0) / measure("Regen", 32.0) - 2.0).abs() < 0.02);
        assert_eq!(measure("", 32.0), 0.0);
        assert_eq!(measure("Regen", 0.0), 0.0);
    }

    #[test]
    fn writes_white_and_grey_without_colours() {
        let (pixels, _) = ink(&line("Hm", 30.0, Align::Left));
        assert!(pixels.iter().all(|p| { let a = p >> 24; *p == a * 0x01010101 }));
        assert!(pixels.contains(&0xffffffff));
        assert!(pixels.iter().filter(|p| (1..255).contains(&(*p >> 24))).count() > 20);
        assert!(pixels.iter().collect::<std::collections::HashSet<_>>().len() > 40);
    }

    #[test]
    fn stands_on_the_baseline() {
        assert_eq!(ink(&line("H", 30.0, Align::Left)).1.bottom, 40);
        assert!(ink(&line("g", 30.0, Align::Left)).1.bottom > 44);
        // Capitals are about 0.7 of the size.
        assert!((18..=23).contains(&(40 - ink(&line("H", 30.0, Align::Left)).1.top)));
    }

    #[test]
    fn aligns() {
        let (left, centre, right) = (ink(&line("HIH", 30.0, Align::Left)).1, ink(&line("HIH", 30.0, Align::Centre)).1, ink(&line("HIH", 30.0, Align::Right)).1);
        assert!((100..105).contains(&left.left) && (95..=100).contains(&right.right), "{left:?} {right:?}");
        assert!((centre.left + centre.right - 200).abs() <= 2, "{centre:?}");
    }

    #[test]
    fn knows_all_signs() {
        // A missing sign would be drawn as the same empty box for each.
        let shapes: Vec<_> = ["Ä", "Ö", "Ü", "ä", "ö", "ü", "ß", "\u{2212}", "-", "°", "\u{e000}"].iter().map(|t| ink(&line(t, 30.0, Align::Left)).0).collect();
        for (i, a) in shapes.iter().enumerate() { for b in &shapes[i + 1..] { assert!(a != b); } }
    }

    #[test]
    fn nothing_outside_the_area() {
        for text in ["jetzt", "ÄÖÜ gjpqy", "Donaudampfschifffahrtsgesellschaftskapitänsmütze", "\u{2212}12°"] {
            let line = line(text, 13.3, Align::Centre);
            let written = Ink::new(&line, 1).unwrap();
            let place = written.place;
            let mut sheet = Sheet::new(place.width() + 40, place.height() + 40).unwrap();
            sheet.lay(&written, (place.left - 20, place.top - 20), 0xffffff);
            let mut tight = Sheet::new(place.width(), place.height()).unwrap();
            tight.lay(&written, (place.left, place.top), 0xffffff);
            let ink = |sheet: &mut Sheet| sheet.pixels().iter().map(|p| (*p >> 24) as u64).sum::<u64>();
            assert_eq!(ink(&mut sheet), ink(&mut tight), "{text}");
            // The margin itself stays empty: the writing was not cut off.
            let (width, height) = tight.size();
            let pixels = tight.pixels();
            assert!((0..height).all(|y| pixels[(y * width) as usize] == 0 && pixels[(y * width + width - 1) as usize] == 0), "{text}");
        }
    }

    #[test]
    fn covers_what_is_below() {
        assert_eq!(over(0x336699, 255, 0xff102030), 0xff336699);
        assert_eq!(over(0x336699, 0, 0xff102030), 0xff102030);
        assert_eq!(over(0xffffff, 128, 0), 0x80808080);
    }
}
