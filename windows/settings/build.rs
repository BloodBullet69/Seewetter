//! Makes the window from its description, and puts manifest, icon and version into the program as compiled resources (.res), which
//! the linker takes as they are.

use std::{env, fs};

/// Every screen has its own scale, and the controls of Windows are those of today.
const MANIFEST: &str = r#"<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<assembly xmlns="urn:schemas-microsoft-com:asm.v1" manifestVersion="1.0">
  <compatibility xmlns="urn:schemas-microsoft-com:compatibility.v1"><application><supportedOS Id="{8e0f7a12-bfb3-4fe8-b9a5-48fd50a15a9a}"/></application></compatibility>
  <application xmlns="urn:schemas-microsoft-com:asm.v3"><windowsSettings>
    <dpiAwareness xmlns="http://schemas.microsoft.com/SMI/2016/WindowsSettings">PerMonitorV2</dpiAwareness>
    <activeCodePage xmlns="http://schemas.microsoft.com/SMI/2019/WindowsSettings">UTF-8</activeCodePage>
  </windowsSettings></application>
</assembly>
"#;

/// The drawing on the icon is that of the player, so it is read there.
const DRAWING: &str = "../player/src/tray.rs";
/// Kinds of resources.
const ICON: u16 = 3;
const ICONS: u16 = 14;
const MANIFEST_OF_PROGRAM: u16 = 24;

fn main() {
    let drawing = fs::read_to_string(DRAWING).unwrap();
    let mut resources = vec![entry(0, 0, &[]), entry(MANIFEST_OF_PROGRAM, 1, MANIFEST.as_bytes())];
    let icons: Vec<(usize, Vec<u8>)> = [16, 20, 24, 32, 40, 48, 64, 256].into_iter().map(|size| (size, icon(size, &drawing))).collect();
    // The list of all sizes, from which Windows takes the one that fits.
    let mut list: Vec<u8> = [0, 1, icons.len() as u16].iter().flat_map(|n| n.to_le_bytes()).collect();
    for (i, (size, bytes)) in icons.iter().enumerate() {
        list.extend([*size as u8, *size as u8, 16, 0, 1, 0, 4, 0]);
        list.extend((bytes.len() as u32).to_le_bytes());
        list.extend((i as u16 + 1).to_le_bytes());
        resources.push(entry(ICON, i as u16 + 1, bytes));
    }
    resources.push(entry(ICONS, 1, &list));
    let file = env::var("OUT_DIR").unwrap() + "/program.res";
    fs::write(&file, resources.concat()).unwrap();
    println!("cargo:rustc-link-arg-bins={file}");
    // The small toolchain knows no shell32, gdi32 and advapi32, but the linker can take them from Windows itself. This way it looks
    // there last; earlier it would find other things there too.
    println!("cargo:rustc-link-arg=-L{}\\System32", env::var("SystemRoot").unwrap());
    // Libraries of Windows come from there alone, not from the folder of the program, where others may have put something.
    println!("cargo:rustc-link-arg-bins=-Xlink=-dependentloadflag:0x800");
    for file in ["build.rs", DRAWING] { println!("cargo:rerun-if-changed={file}"); }

    let look = slint_build::CompilerConfiguration::new().with_style("fluent".into());
    slint_build::compile_with_config("ui/window.slint", look).unwrap();
}

/// An entry of a .res file. Type and name are numbers, which 0xffff in front says.
fn entry(kind: u16, name: u16, data: &[u8]) -> Vec<u8> {
    let mut out = vec![];
    for number in [data.len() as u32, 32, 0xffff | (kind as u32) << 16, 0xffff | (name as u32) << 16, 0, 0, 0, 0] { out.extend(number.to_le_bytes()); }
    out.extend(data);
    out.resize(out.len().next_multiple_of(4), 0);
    out
}

/// The icon in one size, as it stands in a file of icons: 16 colours and a mask, for that is all pixel art needs.
fn icon(size: usize, drawing: &str) -> Vec<u8> {
    // The colours: (b'm', 0xff98424e). The first one is nothing.
    let part = |name: &str| drawing.split_once(name).unwrap().1.split_once(" = [").unwrap().1.split_once("];").unwrap().0;
    let inks: Vec<(u8, u32)> = part("const INK").split("(b'").skip(1).map(|ink| (ink.as_bytes()[0], u32::from_str_radix(ink.split_once(", ").unwrap().1.split_once(')').unwrap().0.trim_start_matches("0x"), 16).unwrap())).collect();
    let arts: Vec<Vec<usize>> = part("const ART").split("b\"").skip(1).map(|art| art.split('"').next().unwrap().bytes().filter_map(|sign| inks.iter().position(|ink| ink.0 == sign)).collect()).collect();
    let side = |art: &[usize]| art.len().isqrt();
    for art in &arts { assert!(!art.is_empty() && side(art).pow(2) == art.len(), "the drawing of the icon has changed its form"); }
    // The one that fills the size best, in whole steps and in the middle.
    let art = arts.iter().max_by_key(|art| size / side(art) * side(art)).unwrap();
    let step = (size / side(art)).max(1);
    let edge = (size - side(art) * step) / 2;
    let ink = |x: usize, y: usize| match (x.checked_sub(edge).map(|x| x / step), y.checked_sub(edge).map(|y| y / step)) { (Some(x), Some(y)) if x < side(art) && y < side(art) => art[y * side(art) + x], _ => 0 };

    let mut out: Vec<u8> = [40, size as u32, 2 * size as u32, 1 | 4 << 16, 0, 0, 0, 0, 0, 0].iter().flat_map(|n| n.to_le_bytes()).collect();
    for i in 0..16 { out.extend((inks.get(i).map_or(0, |ink| ink.1) & 0xffffff).to_le_bytes()); }
    // Rows go from the lowest one up and fill whole four bytes.
    for (bits, what) in [(4, 0), (1, 1)] {
        for y in (0..size).rev() {
            let mut row = vec![0u8; (size * bits).div_ceil(32) * 4];
            for x in 0..size {
                let value = if what == 0 { ink(x, y) } else { (ink(x, y) == 0) as usize };
                row[x * bits / 8] |= (value << (8 - bits - x * bits % 8)) as u8;
            }
            out.extend(row);
        }
    }
    out
}
