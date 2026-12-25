//! Places that fit what somebody types.

use crate::{conf::Place, news, place};
use std::io;

/// Shorter names find everything and nothing.
const LETTERS: usize = 2;
/// So many places are shown at most.
const MOST: usize = 6;

/// What to do with what was typed.
#[derive(Clone, Copy, Debug, PartialEq, Eq)]
pub enum Wish { /** Too short to look for. */ Nothing, /** A postcode, which the service does not know in most countries. */ Number, Search }

pub fn wish(typed: &str) -> Wish {
    let typed = typed.trim();
    if typed.chars().count() < LETTERS { Wish::Nothing } else if typed.chars().all(|c| c.is_ascii_digit() || c.is_whitespace()) { Wish::Number } else { Wish::Search }
}

/// The places for a name, told in this language, the likeliest first. Waits for the network.
pub fn find(typed: &str, language: &str) -> io::Result<Vec<Place>> {
    // Asks for a few more, as some of them look the same to people.
    let mut found = place::places(&fetch(&place::address(typed.trim(), language, MOST * 2))?);
    found.truncate(MOST);
    Ok(found)
}

/// The text behind an address.
pub fn fetch(address: &str) -> io::Result<String> {
    #[cfg(feature = "fake")]
    if std::env::var_os("SEEWETTER_ALONE").is_some() { return Err(io::ErrorKind::NotConnected.into()); }
    news::get(address)
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn knows_what_can_be_looked_for() {
        assert_eq!([" ", "K", " K ", "28195", "28 195", "Ulm", "Øy", "3. Bezirk"].map(wish), [Wish::Nothing, Wish::Nothing, Wish::Nothing, Wish::Number, Wish::Number, Wish::Search, Wish::Search, Wish::Search]);
    }
}
