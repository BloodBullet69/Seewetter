//! Puts the manifest into the program. It says that we know the DPI of every screen; without it Windows would lie about
//! sizes and blur the picture. A manifest holds from the very start, before any window of any part of the program exists.
//!
//! The linker takes compiled resources (.res) as they are, so no resource compiler is needed for this one entry.

const MANIFEST: &str = r#"<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<assembly xmlns="urn:schemas-microsoft-com:asm.v1" manifestVersion="1.0">
  <application xmlns="urn:schemas-microsoft-com:asm.v3"><windowsSettings>
    <dpiAwareness xmlns="http://schemas.microsoft.com/SMI/2016/WindowsSettings">PerMonitorV2</dpiAwareness>
  </windowsSettings></application>
</assembly>
"#;

/// An entry of a .res file. Type and name are numbers, which 0xffff in front says.
fn entry(kind: u16, name: u16, data: &[u8]) -> Vec<u8> {
    let mut out = vec![];
    for number in [data.len() as u32, 32, 0xffff | (kind as u32) << 16, 0xffff | (name as u32) << 16, 0, 0, 0, 0] { out.extend(number.to_le_bytes()); }
    out.extend(data);
    out.resize(out.len().next_multiple_of(4), 0);
    out
}

fn main() {
    let file = std::env::var("OUT_DIR").unwrap() + "/manifest.res";
    // The empty first entry marks the format; 24 is the type "manifest", 1 the one that belongs to the program.
    std::fs::write(&file, [entry(0, 0, &[]), entry(24, 1, MANIFEST.as_bytes())].concat()).unwrap();
    println!("cargo:rustc-link-arg={file}");
    // Windows takes its own libraries only from its own folder, not from ours, where others may have put something. This stands here
    // and not in .cargo/config.toml, so that it holds however the program is built.
    println!("cargo:rustc-link-arg=-Xlink=-dependentloadflag:0x800");
    println!("cargo:rerun-if-changed=build.rs");
}
