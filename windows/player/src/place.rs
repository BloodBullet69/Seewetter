//! Looks places up by their name, with the search of Open-Meteo as in the app.

use crate::{conf::Place, json, news};
use std::io;

/// The best match for a name, told in this language; None if there is no such place.
#[allow(dead_code)] // The settings program shows several.
pub fn find(name: &str, language: &str) -> io::Result<Option<Place>> {
    if name.trim().is_empty() { return Ok(None); }
    news::get(&address(name.trim(), language, 1)).map(|answer| places(&answer).into_iter().next())
}

/// Where to ask for up to `count` places of this name.
pub fn address(name: &str, language: &str, count: usize) -> String {
    let name: String = name.bytes().map(|byte| if byte.is_ascii_alphanumeric() { (byte as char).to_string() } else { format!("%{byte:02X}") }).collect();
    format!("https://geocoding-api.open-meteo.com/v1/search?name={name}&language={language}&count={count}")
}

/// Every place of the answer that is complete, the likeliest first. Without a match the answer has no results at all.
pub fn places(answer: &str) -> Vec<Place> {
    let all = json::values(answer).unwrap_or_default();
    let mut found: Vec<Place> = vec![];
    for i in 0.. {
        let start = format!("results.{i}.");
        if !all.iter().any(|(way, _)| way.starts_with(&start)) { break; }
        let value = |key: &str| all.iter().find(|(way, _)| way.strip_prefix(&start) == Some(key)).map(|(_, value)| value.as_str());
        let number = |key: &str| value(key)?.parse::<f64>().ok();
        let (Some(name), Some(latitude), Some(longitude)) = (value("name"), number("latitude"), number("longitude")) else { continue };
        let region = [value("admin1"), value("country")].into_iter().flatten().filter(|part| !part.is_empty()).collect::<Vec<_>>().join(", ");
        // Nobody could tell them apart.
        if found.iter().any(|p| p.name == name && p.region == region) { continue; }
        found.push(Place { name: name.into(), region, latitude, longitude });
    }
    found
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn reads_all_places() {
        let answer = r#"{"results":[{"id":1,"name":"Köln","latitude":50.93333,"longitude":6.95,"country":"Deutschland","admin1":"Nordrhein-Westfalen"},{"name":"half"},{"name":"Köln","latitude":50.9,"longitude":6.9,"country":"Deutschland","admin1":"Nordrhein-Westfalen"},{"name":"Monaco","latitude":43.7,"longitude":7.4}],"generationtime_ms":0.5}"#;
        let place = |name: &str, region: &str, latitude, longitude| Place { name: name.into(), region: region.into(), latitude, longitude };
        assert_eq!(places(answer), [place("Köln", "Nordrhein-Westfalen, Deutschland", 50.93333, 6.95), place("Monaco", "", 43.7, 7.4)]);
        for nothing in ["", "{}", "[]", "<html>", "{\"generationtime_ms\":0.5}", "{\"results\":[]}", "{\"results\":[{\"name\":\"x\"}]}"] { assert!(places(nothing).is_empty()); }
    }

    #[test]
    fn any_name_fits_into_an_address() {
        assert_eq!(address("Bad Tölz &c", "de", 1), "https://geocoding-api.open-meteo.com/v1/search?name=Bad%20T%C3%B6lz%20%26c&language=de&count=1");
    }
}
