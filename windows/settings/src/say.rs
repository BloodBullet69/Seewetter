//! Everything the window says, in the languages of the app and as far as possible in its words. What the player says too comes from
//! its own `words`.

use crate::window::Say;

/// The order in which the languages stand below.
const LANGUAGES: [&str; 8] = ["en", "de", "es", "fr", "it", "nl", "pl", "pt"];
/// How each language calls itself, in the order of the list to choose from.
pub const NAMES: [(&str, &str); 8] = [("de", "Deutsch"), ("en", "English"), ("es", "Español"), ("fr", "Français"), ("it", "Italiano"), ("nl", "Nederlands"), ("pl", "Polski"), ("pt", "Português")];

/// One text in all languages.
struct Text([&'static str; 8]);

impl Text {
    /// In this language; English for one that is not there.
    fn to(&self, language: &str) -> &'static str { self.0[LANGUAGES.iter().position(|l| *l == language).unwrap_or(0)] }
}

macro_rules! texts {
    ($($name:ident: $en:literal, $de:literal, $es:literal, $fr:literal, $it:literal, $nl:literal, $pl:literal, $pt:literal;)*) => {
        $(const $name: Text = Text([$en, $de, $es, $fr, $it, $nl, $pl, $pt]);)*
        #[cfg(test)]
        const ALL: &[(&str, Text)] = &[$((stringify!($name), $name)),*];
    };
}

texts! {
    DESKTOP: "Your desktop", "Dein Desktop", "Tu escritorio", "Ton bureau", "Il tuo desktop", "Je bureaublad", "Twój pulpit", "Sua área de trabalho";
    MOVE: "Move with the arrow keys", "Mit den Pfeiltasten verschieben", "Mover con las teclas de flecha", "Déplacer avec les touches fléchées", "Sposta con i tasti freccia", "Verplaatsen met de pijltjestoetsen", "Przesuń klawiszami strzałek", "Mover com as teclas de seta";
    PLACE: "Place", "Ort", "Lugar", "Lieu", "Luogo", "Plaats", "Miejsce", "Local";
    PLACE_NAME: "Name of the place", "Name des Ortes", "Nombre del lugar", "Nom du lieu", "Nome del luogo", "Naam van de plaats", "Nazwa miejsca", "Nome do local";
    FOUND: "Places found", "Gefundene Orte", "Lugares encontrados", "Lieux trouvés", "Luoghi trovati", "Plaatsen gevonden", "Znalezione miejsca", "Locais encontrados";
    NO_NUMBERS: "Please enter a name, for example “Bremen”. The search does not know postcodes.", "Bitte den Namen eingeben, zum Beispiel „Bremen“. Postleitzahlen kennt die Suche nicht.",
        "Escribe un nombre, por ejemplo “Bremen”. La búsqueda no reconoce códigos postales.", "Saisis un nom, par exemple «\u{a0}Brest\u{a0}». La recherche ne connaît pas les codes postaux.",
        "Scrivi un nome, per esempio “Brema”. La ricerca non conosce i CAP.", "Typ een naam, bijvoorbeeld “Bremen”. De zoekfunctie kent geen postcodes.",
        "Wpisz nazwę, na przykład „Brema”. Wyszukiwarka nie zna kodów pocztowych.", "Digite um nome, por exemplo “Bremen”. A busca não reconhece códigos postais.";
    HOURS: "Hours", "Stunden", "Horas", "Heures", "Ore", "Uren", "Godziny", "Horas";
    TWELVE: "12 hours", "12 Stunden", "12 horas", "12 heures", "12 ore", "12 uur", "12 godzin", "12 horas";
    TWENTY: "20 hours", "20 Stunden", "20 horas", "20 heures", "20 ore", "20 uur", "20 godzin", "20 horas";
    DAY: "Whole day", "Ganzer Tag", "Todo el día", "La journée", "Tutto il giorno", "Hele dag", "Cały dzień", "Dia todo";
    OFF: "Off", "Aus", "No", "Masqué", "Off", "Uit", "Wył.", "Ocultar";
    STRIP: "Hour strip", "Stundenleiste", "Barra de horas", "Frise horaire", "Striscia oraria", "Urenbalk", "Pasek godzin", "Barra das horas";
    UNITS: "Units", "Einheiten", "Unidades", "Unités", "Unità", "Eenheden", "Jednostki", "Unidades";
    TEMPERATURE: "Temperature", "Temperatur", "Temperatura", "Température", "Temperatura", "Temperatuur", "Temperatura", "Temperatura";
    TIME: "Time", "Uhrzeit", "Hora", "Heure", "Orario", "Tijd", "Format godziny", "Horário";
    ANIMALS: "Animals and more", "Tiere und mehr", "Animales y más", "Animaux, etc.", "Animali e altro", "Dieren en meer", "Zwierzęta i inne", "Animais e mais";
    NEVER: "Never", "Nie", "Nunca", "Jamais", "Mai", "Nooit", "Nigdy", "Nunca";
    RARELY: "Rarely", "Selten", "Rara vez", "Rarement", "Di rado", "Zelden", "Rzadko", "Raramente";
    NORMAL: "Normal", "Normal", "Normal", "Normal", "Normale", "Normaal", "Standard", "Normal";
    OFTEN: "Often", "Oft", "A menudo", "Souvent", "Spesso", "Vaak", "Często", "Muitas vezes";
    VERY_OFTEN: "Very often", "Sehr oft", "Muy a menudo", "Très souvent", "Molto spesso", "Heel vaak", "Bardzo często", "Quase sempre";
    GAMES: "Pause during games", "Bei Spielen pausieren", "Pausar durante los juegos", "Pause pendant les jeux", "Pausa durante i giochi", "Pauzeren tijdens games", "Pauza podczas gier", "Pausar durante os jogos";
    AUTOSTART: "Start with Windows", "Mit Windows starten", "Iniciar con Windows", "Démarrer avec Windows", "Avvia con Windows", "Starten met Windows", "Uruchamiaj z Windows", "Iniciar com o Windows";
    BLOCKED: "Switched off in the settings of Windows.", "In den Windows-Einstellungen ausgeschaltet.", "Desactivado en la configuración de Windows.", "Désactivé dans les paramètres de Windows.",
        "Disattivato nelle impostazioni di Windows.", "Uitgezet in de instellingen van Windows.", "Wyłączone w ustawieniach systemu Windows.", "Desativado nas configurações do Windows.";
    BLOCKED_OPEN: "Open setting", "Einstellung öffnen", "Abrir ajuste", "Ouvrir le réglage", "Apri l’impostazione", "Instelling openen", "Otwórz ustawienie", "Abrir configuração";
    LANGUAGE: "Language", "Sprache", "Idioma", "Langue", "Lingua", "Taal", "Język", "Idioma";
    AS_WINDOWS: "Same as Windows", "Wie Windows", "El de Windows", "Comme Windows", "Come Windows", "Zoals Windows", "Jak w Windows", "Igual ao do Windows";
    UNDO: "Undo", "Rückgängig", "Deshacer", "Annuler", "Annulla", "Ongedaan", "Cofnij", "Desfazer";
    RESET: "Reset", "Zurücksetzen", "Restablecer", "Réinitialiser", "Ripristina", "Resetten", "Zresetuj", "Redefinir";
    ABOUT: "About Seewetter", "Über Seewetter", "Acerca de Seewetter", "À propos de Seewetter", "Informazioni", "Over Seewetter", "O Seewetter", "Sobre o Seewetter";
    BACK: "Back", "Zurück", "Atrás", "Retour", "Indietro", "Terug", "Wstecz", "Voltar";
    FREE: "Seewetter %, free software under the MIT license.", "Seewetter %, freie Software unter der MIT-Lizenz.", "Seewetter %, software libre bajo la licencia MIT.", "Seewetter %, logiciel libre sous licence MIT.",
        "Seewetter %, software libero con licenza MIT.", "Seewetter %, vrije software onder de MIT-licentie.", "Seewetter %, wolne oprogramowanie na licencji MIT.", "Seewetter %, software livre sob a licença MIT.";
    LICENCES: "Licenses", "Lizenzen", "Licencias", "Licences", "Licenze", "Licenties", "Licencje", "Licenças";
    DESIGN: "Design inspired by “Pixel weather” by Aaditya Chowdhury", "Gestaltung inspiriert von „Pixel weather“ von Aaditya Chowdhury", "Diseño inspirado en “Pixel weather” de Aaditya Chowdhury",
        "Design inspiré de «\u{a0}Pixel weather\u{a0}» d’Aaditya Chowdhury", "Design ispirato a “Pixel weather” di Aaditya Chowdhury", "Ontwerp geïnspireerd op “Pixel weather” van Aaditya Chowdhury",
        "Wygląd inspirowany projektem „Pixel weather” (autor: Aaditya Chowdhury)", "Design inspirado em “Pixel weather” de Aaditya Chowdhury";
    THANKS: "Thank you!", "Danke!", "¡Gracias!", "Merci\u{a0}!", "Grazie!", "Bedankt!", "Dziękujemy!", "Obrigado!";
    POST: "Original post on X", "Originalbeitrag auf X", "Publicación original en X", "Publication originale sur X", "Post originale su X", "Originele post op X", "Oryginalny wpis na X", "Post original no X";
    DATA: "Weather data by Open-Meteo.com (CC BY 4.0) with data from DWD, ECMWF, the Met Office (CC BY-SA 4.0) and others. Place names from GeoNames (CC BY 4.0).",
        "Wetterdaten von Open-Meteo.com (CC BY 4.0) mit Daten von DWD, ECMWF, Met Office (CC BY-SA 4.0) und anderen. Ortsnamen von GeoNames (CC BY 4.0).",
        "Datos meteorológicos de Open-Meteo.com (CC BY 4.0) con datos de DWD, ECMWF, Met Office (CC BY-SA 4.0) y otros. Nombres de lugares de GeoNames (CC BY 4.0).",
        "Données météo d’Open-Meteo.com (CC BY 4.0) avec des données du DWD, de l’ECMWF, du Met Office (CC BY-SA 4.0) et d’autres. Noms de lieux de GeoNames (CC BY 4.0).",
        "Dati meteo di Open-Meteo.com (CC BY 4.0) con dati di DWD, ECMWF, Met Office (CC BY-SA 4.0) e altri. Nomi dei luoghi di GeoNames (CC BY 4.0).",
        "Weergegevens van Open-Meteo.com (CC BY 4.0) met gegevens van DWD, ECMWF, Met Office (CC BY-SA 4.0) en anderen. Plaatsnamen van GeoNames (CC BY 4.0).",
        "Dane pogodowe z Open-Meteo.com (CC BY 4.0), oparte na danych DWD, ECMWF, Met Office (CC BY-SA 4.0) i innych. Nazwy miejscowości z GeoNames (CC BY 4.0).",
        "Dados do tempo de Open-Meteo.com (CC BY 4.0), com dados do DWD, do ECMWF, do Met Office (CC BY-SA 4.0) e de outros. Nomes de lugares de GeoNames (CC BY 4.0).";
    RUNS: "Runs on your desktop", "Läuft auf deinem Desktop", "Activo en tu escritorio", "Actif sur ton bureau", "Attivo sul tuo desktop", "Actief op je bureaublad", "Działa na pulpicie", "Ativo na sua área de trabalho";
    RESTS: "Paused", "Pausiert", "En pausa", "En pause", "In pausa", "Gepauzeerd", "Wstrzymano", "Em pausa";
    ENDED: "Switched off", "Ausgeschaltet", "Desactivado", "Désactivé", "Disattivato", "Uitgezet", "Wyłączone", "Desativado";
    START: "Start", "Starten", "Iniciar", "Démarrer", "Avvia", "Starten", "Uruchom", "Iniciar";
    STOP: "Stop", "Beenden", "Parar", "Arrêter", "Ferma", "Stoppen", "Zatrzymaj", "Parar";
    NO_START: "Seewetter could not be started. Please install it again.", "Seewetter konnte nicht gestartet werden. Bitte neu installieren.", "No se ha podido iniciar Seewetter. Vuelve a instalarlo.",
        "Impossible de démarrer Seewetter. Réinstalle-le.", "Impossibile avviare Seewetter. Reinstallalo.", "Seewetter kon niet worden gestart. Installeer het opnieuw.",
        "Nie udało się uruchomić Seewetter. Zainstaluj ponownie.", "Não foi possível iniciar o Seewetter. Instale novamente.";
}

/// Where something stands on the screen, for those who cannot see it: the nine points of `conf::Anchor` in their order.
const SPOTS: [Text; 9] = [
    Text(["top left", "oben links", "arriba a la izquierda", "en haut à gauche", "in alto a sinistra", "linksboven", "u góry po lewej", "em cima à esquerda"]),
    Text(["top", "oben", "arriba", "en haut", "in alto", "boven", "u góry", "em cima"]),
    Text(["top right", "oben rechts", "arriba a la derecha", "en haut à droite", "in alto a destra", "rechtsboven", "u góry po prawej", "em cima à direita"]),
    Text(["left", "links", "a la izquierda", "à gauche", "a sinistra", "links", "po lewej", "à esquerda"]),
    Text(["centre", "in der Mitte", "en el centro", "au centre", "al centro", "in het midden", "na środku", "no centro"]),
    Text(["right", "rechts", "a la derecha", "à droite", "a destra", "rechts", "po prawej", "à direita"]),
    Text(["bottom left", "unten links", "abajo a la izquierda", "en bas à gauche", "in basso a sinistra", "linksonder", "na dole po lewej", "embaixo à esquerda"]),
    Text(["bottom", "unten", "abajo", "en bas", "in basso", "onder", "na dole", "embaixo"]),
    Text(["bottom right", "unten rechts", "abajo a la derecha", "en bas à droite", "in basso a destra", "rechtsonder", "na dole po prawej", "embaixo à direita"]),
];

pub fn say(l: &str) -> Say {
    let t = |text: Text| text.to(l).into();
    Say {
        desktop: t(DESKTOP), move_hint: t(MOVE), place: t(PLACE), place_name: t(PLACE_NAME), hours: t(HOURS), strip: t(STRIP), units: t(UNITS), temperature: t(TEMPERATURE), time: t(TIME), animals: t(ANIMALS),
        games: t(GAMES), autostart: t(AUTOSTART), blocked: t(BLOCKED), blocked_open: t(BLOCKED_OPEN), language: t(LANGUAGE), undo: t(UNDO), reset: t(RESET), about: t(ABOUT), back: t(BACK),
        free: FREE.to(l).replace('%', env!("CARGO_PKG_VERSION")).into(), licences: t(LICENCES), design: t(DESIGN), thanks: t(THANKS), post: t(POST), data: t(DATA),
    }
}

/// The hours that can be chosen, the whole day only for those who have it already: its large sign on the desktop is hard to understand.
pub fn hours(l: &str, day: bool) -> Vec<&'static str> { [Some(TWELVE), Some(TWENTY), day.then_some(DAY), Some(OFF)].into_iter().flatten().map(|text| text.to(l)).collect() }

/// How lively the lake is, in the words and steps of the app.
pub fn animals(l: &str, percent: u8) -> &'static str { match percent { 0 => NEVER, 1..=30 => RARELY, 31..=50 => NORMAL, 51..=75 => OFTEN, _ => VERY_OFTEN }.to(l) }

/// Not chosen, then the languages by their own names.
pub fn languages(l: &str) -> Vec<&'static str> { std::iter::once(AS_WINDOWS.to(l)).chain(NAMES.map(|(_, name)| name)).collect() }

/// Three in the afternoon, both ways.
pub fn clocks(l: &str) -> [&'static str; 2] { [if l == "de" { "15 Uhr" } else { "15:00" }, "3 pm"] }

pub fn spot(l: &str, anchor: usize) -> &'static str { SPOTS[anchor.min(8)].to(l) }
pub fn found(l: &str, count: usize) -> String { format!("{}: {count}", FOUND.to(l)) }
pub fn no_numbers(l: &str) -> &'static str { NO_NUMBERS.to(l) }
pub fn no_start(l: &str) -> &'static str { NO_START.to(l) }
/// What the lake does, and what the button beside it does about that.
pub fn runs(l: &str) -> (&'static str, &'static str) { (RUNS.to(l), STOP.to(l)) }
pub fn rests(l: &str) -> &'static str { RESTS.to(l) }
pub fn ended(l: &str) -> (&'static str, &'static str) { (ENDED.to(l), START.to(l)) }

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn every_language_says_everything() {
        for (name, Text(all)) in ALL {
            for (text, language) in all.iter().zip(LANGUAGES) { assert!(!text.is_empty() && *text == text.trim(), "{name} {language}"); }
            assert_eq!(all.iter().filter(|text| text.contains('%')).count() % 8, 0, "{name}");
        }
        for (code, _) in NAMES { assert!(LANGUAGES.contains(&code)); }
        assert_eq!(say("xx").place, "Place");
        assert!(say("pl").free.contains(env!("CARGO_PKG_VERSION")));
    }

    #[test]
    fn the_words_of_the_app_are_the_same_here() {
        // Name there, text here.
        let words = [("place", PLACE), ("place_name", PLACE_NAME), ("no_postcodes", NO_NUMBERS), ("hours", HOURS), ("hours_12", TWELVE), ("hours_20", TWENTY), ("whole_day", DAY), ("off", OFF), ("strip", STRIP), ("units", UNITS),
            ("temperature", TEMPERATURE), ("time", TIME), ("animals_and_more", ANIMALS), ("never", NEVER), ("rare", RARELY), ("normal", NORMAL), ("often", OFTEN), ("very_often", VERY_OFTEN), ("language", LANGUAGE), ("undo", UNDO),
            ("design_by", DESIGN), ("open_setting", BLOCKED_OPEN)];
        for (i, language) in LANGUAGES.iter().enumerate() {
            let folder = if i == 0 { "values".into() } else { format!("values-{language}") };
            let file = std::fs::read_to_string(format!("{}/../../app/src/main/res/{folder}/strings.xml", env!("CARGO_MANIFEST_DIR"))).unwrap();
            for (name, text) in &words {
                let start = format!("<string name=\"{name}\">");
                let there = file.split_once(&start).unwrap().1.split_once("</string>").unwrap().0.replace("\\u00A0", "\u{a0}").replace("\\'", "'");
                assert_eq!(text.0[i], there, "{name} {language}");
            }
            let about = file.split_once("<string name=\"about\">").unwrap().1.split_once("\\n").unwrap().0;
            assert_eq!(DATA.0[i], about);
        }
    }

    #[test]
    fn animals_as_in_the_app() { assert_eq!([0, 10, 30, 40, 50, 60, 75, 80, 100].map(|p| animals("en", p)), ["Never", "Rarely", "Rarely", "Normal", "Normal", "Often", "Often", "Very often", "Very often"]); }
}
