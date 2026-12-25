//! Just enough JSON for the few values the player needs itself: the weather is read by the lake.

/// Every plain value with the way to it, like "results.0.name"; None if it is no JSON.
pub fn values(text: &str) -> Option<Vec<(String, String)>> {
    let mut reader = Reader { rest: text, found: vec![] };
    reader.value("", 20)?;
    reader.rest.trim_start().is_empty().then_some(reader.found)
}

struct Reader<'a> { rest: &'a str, found: Vec<(String, String)> }

impl Reader<'_> {
    /// Goes past this sign if it comes next.
    fn take(&mut self, sign: char) -> Option<()> { self.rest = self.rest.trim_start().strip_prefix(sign)?; Some(()) }

    /// `deep` lists may lie in each other, so that nobody can use up the stack.
    fn value(&mut self, way: &str, deep: u32) -> Option<()> {
        let (names, end) = match self.rest.trim_start().chars().next()? {
            '{' => (true, '}'),
            '[' => (false, ']'),
            first => {
                let value = if first == '"' { self.text()? } else {
                    let rest = self.rest.trim_start();
                    let (value, rest) = rest.split_at(rest.find(|c: char| c.is_whitespace() || ",]}".contains(c)).unwrap_or(rest.len()));
                    self.rest = rest;
                    value.into()
                };
                self.found.push((way.into(), value));
                return Some(());
            }
        };
        self.take(if names { '{' } else { '[' })?;
        for i in 0..usize::from(deep > 0) * usize::MAX {
            if self.take(end).is_some() { return Some(()); }
            if i > 0 { self.take(',')?; }
            let name = if names { let name = self.text()?; self.take(':')?; name } else { i.to_string() };
            self.value(&if way.is_empty() { name } else { format!("{way}.{name}") }, deep - 1)?;
        }
        None
    }

    fn text(&mut self) -> Option<String> {
        self.take('"')?;
        // Letters beyond the usual ones come as two halves, so all are gathered as Windows writes them.
        let (mut units, mut signs) = (vec![], self.rest.chars());
        loop {
            let sign = match signs.next()? {
                '"' => break,
                '\\' => match signs.next()? {
                    'u' => { units.push(u16::from_str_radix(signs.as_str().get(..4)?, 16).ok()?); signs.nth(3); continue; }
                    'n' => '\n', 't' => '\t', 'r' => '\r', 'b' => '\u{8}', 'f' => '\u{c}', other => other,
                },
                sign => sign,
            };
            units.extend_from_slice(sign.encode_utf16(&mut [0; 2]));
        }
        self.rest = signs.as_str();
        Some(String::from_utf16_lossy(&units))
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn finds_every_value() {
        let found = values(r#" {"a":[1, -2.5e3 ,null],"b":{"c":"x\"\u00e4\ud83d\udc1f\n","d":{}},"e":[],"f":true} "#).unwrap();
        let expected = [("a.0", "1"), ("a.1", "-2.5e3"), ("a.2", "null"), ("b.c", "x\"ä🐟\n"), ("f", "true")];
        assert_eq!(found, expected.map(|(way, value)| (way.to_string(), value.to_string())));
    }

    #[test]
    fn knows_what_is_no_json() {
        for text in ["", "{", "{\"a\"", "{\"a\":1", "{\"a\":1}}", "[1 2]", "[1,", "\"a", "\"\\u12", "\"\\u12ä4\"", "{a:1}", &"[".repeat(100_000)] { assert!(values(text).is_none(), "{:.20}", text); }
    }
}
