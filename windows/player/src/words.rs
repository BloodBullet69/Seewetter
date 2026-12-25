//! The few words the player says itself, in the languages of the app, and what "auto" in the settings means on this computer.

use crate::{conf::*, tray::Texts};
use windows::{Win32::Globalization::*, core::PWSTR};

/// Everything in one language. In the menu an `&` marks the letter that chooses an entry.
pub struct Words { pub code: &'static str, open: &'static str, pause: &'static str, resume: &'static str, quit: &'static str, pub unknown: &'static str, pub offline: &'static str, pub broken: &'static str, pub failed: &'static str, pub unwritten: &'static str }

/// English comes first: it is taken where nothing else fits.
const ALL: [Words; 8] = [
    Words {
        code: "en", open: "&Settings…", pause: "&Pause", resume: "&Resume", quit: "&Quit",
        unknown: "No place found. Is it spelled correctly?", offline: "The search needs an internet connection.",
        broken: "Seewetter cannot run because lake.dll is missing or damaged. Please install Seewetter again.",
        failed: "Seewetter could not start. Please restart Windows and try again.", unwritten: "The settings could not be saved.",
    },
    Words {
        code: "de", open: "&Einstellungen…", pause: "&Pause", resume: "&Weiter", quit: "&Beenden",
        unknown: "Keinen Ort gefunden. Ist er richtig geschrieben?", offline: "Die Suche braucht eine Internetverbindung.",
        broken: "Seewetter kann nicht laufen, weil lake.dll fehlt oder beschädigt ist. Bitte Seewetter neu installieren.",
        failed: "Seewetter konnte nicht starten. Bitte Windows neu starten und es noch einmal versuchen.", unwritten: "Die Einstellungen konnten nicht gespeichert werden.",
    },
    Words {
        code: "es", open: "&Ajustes…", pause: "&Pausar", resume: "&Reanudar", quit: "&Salir",
        unknown: "No se ha encontrado ningún lugar. ¿Está bien escrito?", offline: "La búsqueda necesita conexión a internet.",
        broken: "Seewetter no puede funcionar porque falta lake.dll o está dañado. Vuelve a instalar Seewetter.",
        failed: "No se ha podido iniciar Seewetter. Reinicia Windows y vuelve a intentarlo.", unwritten: "No se han podido guardar los ajustes.",
    },
    Words {
        code: "fr", open: "P&aramètres…", pause: "&Pause", resume: "&Reprendre", quit: "&Quitter",
        unknown: "Aucun lieu trouvé. Le nom est-il bien écrit\u{a0}?", offline: "La recherche nécessite une connexion internet.",
        broken: "Seewetter ne peut pas fonctionner, car lake.dll est absent ou endommagé. Veuillez réinstaller Seewetter.",
        failed: "Seewetter n’a pas pu démarrer. Veuillez redémarrer Windows, puis réessayer.", unwritten: "Impossible d’enregistrer les paramètres.",
    },
    Words {
        code: "it", open: "&Impostazioni…", pause: "&Pausa", resume: "&Riprendi", quit: "&Esci",
        unknown: "Nessun luogo trovato. È scritto correttamente?", offline: "La ricerca richiede una connessione a Internet.",
        broken: "Seewetter non può funzionare perché lake.dll manca o è danneggiato. Reinstalla Seewetter.",
        failed: "Impossibile avviare Seewetter. Riavvia Windows e riprova.", unwritten: "Impossibile salvare le impostazioni.",
    },
    Words {
        code: "nl", open: "&Instellingen…", pause: "&Pauzeren", resume: "&Hervatten", quit: "&Afsluiten",
        unknown: "Geen plaats gevonden. Is het goed gespeld?", offline: "Zoeken kan alleen met internet.",
        broken: "Seewetter kan niet werken, omdat lake.dll ontbreekt of beschadigd is. Installeer Seewetter opnieuw.",
        failed: "Seewetter kon niet starten. Start Windows opnieuw en probeer het nog eens.", unwritten: "De instellingen konden niet worden opgeslagen.",
    },
    Words {
        code: "pl", open: "&Ustawienia…", pause: "&Wstrzymaj", resume: "&Wznów", quit: "&Zakończ",
        unknown: "Nie znaleziono miejsca. Czy nazwa jest dobrze napisana?", offline: "Wyszukiwanie wymaga internetu.",
        broken: "Seewetter nie może działać, bo brakuje pliku lake.dll lub jest on uszkodzony. Zainstaluj Seewetter ponownie.",
        failed: "Nie udało się uruchomić Seewetter. Uruchom ponownie Windows i spróbuj jeszcze raz.", unwritten: "Nie udało się zapisać ustawień.",
    },
    Words {
        code: "pt", open: "&Configurações…", pause: "&Pausar", resume: "&Retomar", quit: "&Sair",
        unknown: "Nenhum local encontrado. Está escrito certo?", offline: "A busca precisa de conexão com a internet.",
        broken: "O Seewetter não pode funcionar porque o lake.dll está ausente ou danificado. Instale o Seewetter novamente.",
        failed: "Não foi possível iniciar o Seewetter. Reinicie o Windows e tente novamente.", unwritten: "Não foi possível salvar as configurações.",
    },
];

impl Words {
    pub fn menu(&self) -> Texts { Texts { open: self.open.into(), pause: self.pause.into(), resume: self.resume.into(), quit: self.quit.into() } }
}

/// What is usual on this computer, from the regional format of Windows.
#[derive(Clone, Debug, PartialEq)]
pub struct Home { /** Languages the user wants to read, the dearest first, like "de-AT". */ languages: Vec<String>, /** Like "AT". */ country: String, /** The system of the USA. */ inches: bool, /** Twelve hours and am or pm. */ half: bool }

/// Countries that measure temperatures in Fahrenheit; the same ones as in the app.
const FAHRENHEIT: [&str; 13] = ["US", "BS", "BZ", "KY", "PW", "LR", "MH", "FM", "PR", "GU", "VI", "AS", "MP"];

impl Home {
    pub fn read() -> Home {
        let time = told(LOCALE_SSHORTTIME);
        // What stands between apostrophes is no sign: "HH 'h' mm" is a clock with 24 hours.
        let half = time.split('\'').step_by(2).any(|part| part.contains('h'));
        Home { languages: languages(), country: told(LOCALE_SISO3166CTRYNAME), inches: told(LOCALE_IMEASURE) == "1", half }
    }

    /// The words in the language of the settings; "auto" or something unknown is the language of Windows.
    pub fn words(&self, conf: &Conf) -> &'static Words {
        let known = |wish: &str| ALL.iter().find(|words| wish.split(['-', '_']).next().is_some_and(|code| code.eq_ignore_ascii_case(words.code)));
        known(&conf.language).or_else(|| self.languages.iter().find_map(|language| known(language))).unwrap_or(&ALL[0])
    }

    /// The settings as the lake wants to know them, with nothing left open. The rules are those of the app: German goes with
    /// litres, kilometres and Celsius everywhere, otherwise the country decides.
    pub fn settle(&self, conf: &Conf) -> String {
        let language = self.words(conf).code;
        let german = language == "de";
        let degrees = match conf.degrees { Degrees::Auto if !german && FAHRENHEIT.contains(&self.country.as_str()) => Degrees::Fahrenheit, Degrees::Auto => Degrees::Celsius, chosen => chosen };
        let rain = match conf.rain { RainUnit::Auto if german => RainUnit::Litres, RainUnit::Auto if self.inches => RainUnit::Inches, RainUnit::Auto => RainUnit::Millimetres, chosen => chosen };
        let wind = match conf.wind { WindUnit::Auto if !german && (self.inches || self.country == "GB") => WindUnit::Mph, WindUnit::Auto => WindUnit::Kmh, chosen => chosen };
        let clock = match conf.clock { Clock::Auto if self.half => Clock::Half, Clock::Auto => Clock::Full, chosen => chosen };
        let place = conf.place.as_ref().map_or(String::new(), |place| place.name.show());
        let lines = [("language", language.into()), ("degrees", degrees.show()), ("rain", rain.show()), ("wind", wind.show()), ("clock", clock.show()), ("strip", conf.strip.show()), ("animals", conf.animals.show()), ("place", place)];
        lines.map(|(key, value)| format!("{key} = {value}\n")).concat()
    }
}

/// One fact about the regional format, as the user has set it.
fn told(what: u32) -> String {
    let mut text = [0; 85];
    let length = unsafe { GetLocaleInfoEx(None, what, Some(&mut text)) };
    String::from_utf16_lossy(&text[..(length as usize).saturating_sub(1)])
}

fn languages() -> Vec<String> {
    let (mut count, mut text, mut size) = (0, vec![0u16; 1024], 1024);
    if unsafe { GetUserPreferredUILanguages(MUI_LANGUAGE_NAME, &mut count, Some(PWSTR(text.as_mut_ptr())), &mut size) }.is_err() { return vec![]; }
    text.split(|unit| *unit == 0).take_while(|name| !name.is_empty()).map(String::from_utf16_lossy).collect()
}

#[cfg(test)]
mod tests {
    use super::*;

    fn home(language: &str, country: &str, inches: bool, half: bool) -> Home { Home { languages: vec!["xx-YY".into(), language.into()], country: country.into(), inches, half } }

    #[test]
    fn units_as_in_the_app() {
        let settle = |home: Home, conf: &Conf| home.settle(conf).lines().take(5).map(|line| line.split(" = ").nth(1).unwrap().to_string()).collect::<Vec<_>>().join(" ");
        let mut conf = Conf::default();
        assert_eq!(settle(home("de-DE", "DE", false, false), &conf), "de celsius litres km/h 24");
        assert_eq!(settle(home("en-US", "US", true, true), &conf), "en fahrenheit inches mph 12");
        assert_eq!(settle(home("en-GB", "GB", false, false), &conf), "en celsius millimetres mph 24");
        assert_eq!(settle(home("de-DE", "US", true, true), &conf), "de celsius litres km/h 12");
        assert_eq!(settle(home("pt-BR", "BR", false, false), &conf), "pt celsius millimetres km/h 24");
        assert_eq!(settle(home("ja-JP", "JP", false, false), &conf), "en celsius millimetres km/h 24");
        // Whatever has been chosen counts.
        (conf.language, conf.degrees, conf.rain, conf.wind, conf.clock) = ("FR".into(), Degrees::Celsius, RainUnit::Litres, WindUnit::Ms, Clock::Full);
        assert_eq!(settle(home("en-US", "US", true, true), &conf), "fr celsius litres m/s 24");
        for unknown in ["", "auto", "klingon"] { conf.language = unknown.into(); assert_eq!(home("it-IT", "IT", false, false).words(&conf).code, "it"); }
    }

    #[test]
    fn tells_the_lake_everything() {
        let mut conf = Conf::default();
        let home = home("de-DE", "DE", false, false);
        assert!(home.settle(&conf).ends_with("\nstrip = 12 hours\nanimals = 40\nplace = \n"));
        conf.place = Some(Place { name: "A\nlanguage = xx".into(), region: String::new(), latitude: 1., longitude: 2. });
        assert_eq!(home.settle(&conf).lines().count(), 8);
    }

    #[test]
    fn every_menu_has_its_letters() {
        for words in ALL {
            let letter = |text: &str| text.split_once('&').and_then(|(_, rest)| rest.chars().next()).unwrap().to_ascii_lowercase();
            for toggle in [words.pause, words.resume] {
                let all = [words.open, toggle, words.quit].map(letter);
                assert!(all[0] != all[1] && all[1] != all[2] && all[0] != all[2], "{}: {all:?}", words.code);
            }
        }
    }

    #[test]
    fn windows_answers() {
        let home = Home::read();
        assert!(!home.languages.is_empty() && home.country.len() == 2, "{home:?}");
    }
}
