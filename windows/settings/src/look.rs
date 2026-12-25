//! The window wears the four colours the lake has at the moment, as the app does: ground, writing and controls all come from the
//! same picture. By day the ground is the brightest of them, in the dark it is the meadow, which then runs into the window.
//!
//! Lakes differ much, from noon to fog. So no colour is trusted to be readable: each is changed until it is.

/// Colours as 0x00RRGGBB.
#[derive(Clone, Copy, Debug, Default, PartialEq, Eq)]
pub struct Look {
    pub dark: bool,
    pub ground: u32,
    /// Fill of a control, and of one under the pointer.
    pub panel: u32,
    pub field: u32,
    pub ink: u32,
    /// Writing that steps back.
    pub soft: u32,
    /// What is chosen or switched on, and what stands on it.
    pub glow: u32,
    pub on_glow: u32,
    /// Edges a control is recognized by.
    pub edge: u32,
    /// The dotted lines, which only divide.
    pub dots: u32,
}

/// Writing needs this contrast at least, edges and signs that one.
const WRITING: f32 = 4.5;
const SIGN: f32 = 3.0;

impl Look {
    /// From the colours of the lake, darkest first.
    pub fn of(four: [u32; 4], dark: bool) -> Look { if dark { Look::night(four) } else { Look::day(four) } }

    /// From the colours that Windows names by number: ground 5, writing 8, chosen 13 with 14 on it.
    pub fn plain(colour: impl Fn(i32) -> u32) -> Look {
        let (ground, ink) = (colour(5), colour(8));
        Look { dark: light_of(ground) < 0.2, ground, panel: ground, field: ground, ink, soft: ink, glow: colour(13), on_glow: colour(14), edge: ink, dots: ink }
    }

    fn night([dark, mid, light, glow]: [u32; 4]) -> Look {
        let ground = until(dark, 0, |c| light_of(c) <= 0.05);
        let panel = until(mix(ground, mid, 0.2), 0, |c| light_of(c) <= 0.05);
        let field = until(mix(ground, mid, 0.38), 0, |c| light_of(c) <= 0.085);
        let white = 0xffffff;
        let ink = until(mix(glow, white, 0.6), white, |c| contrast(c, field) >= 7.);
        Look {
            dark: true, ground, panel, field, ink,
            soft: until(mix(light, ink, 0.45), white, |c| contrast(c, field) >= WRITING),
            glow: until(glow, white, |c| contrast(c, ground) >= 7.), on_glow: ground,
            edge: until(mix(light, field, 0.25), white, |c| contrast(c, panel) >= SIGN),
            dots: mix(light, ground, 0.55),
        }
    }

    fn day([dark, mid, light, glow]: [u32; 4]) -> Look {
        let (black, white) = (0, 0xffffff);
        let ground = until(mix(glow, white, 0.62), white, |c| light_of(c) >= 0.86);
        let panel = until(mix(ground, light, 0.16), white, |c| light_of(c) >= 0.72);
        let field = until(mix(ground, light, 0.32), white, |c| light_of(c) >= 0.62);
        let ink = until(dark, black, |c| contrast(c, field) >= 7.);
        Look {
            dark: false, ground, panel, field, ink,
            soft: until(mix(dark, mid, 0.4), black, |c| contrast(c, field) >= WRITING),
            glow: until(mid, black, |c| contrast(c, ground) >= WRITING), on_glow: white,
            edge: until(mix(mid, light, 0.3), black, |c| contrast(c, panel) >= SIGN),
            dots: mix(mid, ground, 0.55),
        }
    }
}

/// So much of `b` in `a`.
fn mix(a: u32, b: u32, share: f32) -> u32 {
    let part = |shift: u32| { let (a, b) = ((a >> shift & 255) as f32, (b >> shift & 255) as f32); ((a + (b - a) * share).round() as u32) << shift };
    part(16) | part(8) | part(0)
}

/// Goes towards `end` in small steps until it is `good`.
fn until(colour: u32, end: u32, good: impl Fn(u32) -> bool) -> u32 {
    (0..=25).map(|step| mix(colour, end, step as f32 / 25.)).find(|c| good(*c)).unwrap_or(end)
}

/// How bright a colour is to the eye, 0 to 1.
fn light_of(colour: u32) -> f32 {
    let part = |shift: u32| { let c = (colour >> shift & 255) as f32 / 255.; if c <= 0.04045 { c / 12.92 } else { ((c + 0.055) / 1.055).powf(2.4) } };
    0.2126 * part(16) + 0.7152 * part(8) + 0.0722 * part(0)
}

pub fn contrast(a: u32, b: u32) -> f32 {
    let (a, b) = (light_of(a) + 0.05, light_of(b) + 0.05);
    a.max(b) / a.min(b)
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn everything_can_be_read_whatever_the_lake_does() {
        // Noon, sunset, night, fog, and lakes that never are.
        let lakes = [[0x0b3042, 0x1777a9, 0x78c6c9, 0xfcf0d8], [0x281d29, 0xa43333, 0xf29b40, 0xfee39c], [0x0a1530, 0x24406f, 0x6f86b0, 0xf0e0b0], [0x4a5a66, 0x8296a0, 0xb0bfc4, 0xe4e8e4],
            [0; 4], [0xffffff; 4], [0xffffff, 0xaaaaaa, 0x555555, 0], [0xff0000, 0x00ff00, 0x0000ff, 0xffff00]];
        for four in lakes {
            for dark in [true, false] {
                let look = Look::of(four, dark);
                for ground in [look.ground, look.panel, look.field] {
                    assert!(contrast(look.ink, ground) >= 6.9, "{look:x?}");
                    assert!(contrast(look.soft, ground) >= 4.4, "{look:x?}");
                }
                assert!(contrast(look.on_glow, look.glow) >= 4.4, "{look:x?}");
                for ground in [look.ground, look.panel] { assert!(contrast(look.edge, ground) >= 2.9, "{look:x?}"); }
                assert_eq!(light_of(look.ground) < 0.2, dark);
            }
        }
    }

    #[test]
    fn mixes() {
        assert_eq!([mix(0, 0xffffff, 0.), mix(0, 0xffffff, 1.), mix(0x204060, 0x406080, 0.5)], [0, 0xffffff, 0x305070]);
        assert!((contrast(0, 0xffffff) - 21.).abs() < 0.01 && contrast(5, 5) == 1.);
    }
}
