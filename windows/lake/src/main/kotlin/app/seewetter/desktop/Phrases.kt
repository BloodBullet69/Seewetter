package app.seewetter.desktop

import app.seewetter.scene.Word

/**
 * What the writing on the desktop says, in the languages of the app. The words are those of its strings.xml, which a test
 * makes sure of; German comes with the words themselves.
 */
internal object Phrases {
    val words = listOf(Word.NOW) + Word.entries.filter { it in Word.THUNDERSTORM..Word.EASTER }

    /** In the order of [words]. */
    private val translated = mapOf(
        "en" to "now|Thunderstorms|Blizzard|Heavy snow|Snow|Sleet|Light snow|Storm and rain|Showers|Heavy rain|Rain|Light rain|Drizzle|Storm|Fog|Sunrise|Sunset|Haze|Overcast|Windy|Cloudy|Clear|Clear night|Mostly sunny|Sunny|New Year|Halloween|St Nicholas|Christmas Eve|Christmas|New Year’s Eve|Easter",
        "es" to "ahora|Tormentas|Ventisca|Nevadas intensas|Nieve|Aguanieve|Nieve débil|Lluvia y vendaval|Chubascos|Lluvia intensa|Lluvia|Lluvia débil|Llovizna|Vendaval|Niebla|Amanecer|Atardecer|Neblina|Cubierto|Ventoso|Nublado|Despejado|Noche despejada|Poco nuboso|Soleado|Año Nuevo|Halloween|San Nicolás|Nochebuena|Navidad|Nochevieja|Pascua",
        "fr" to "actuel|Orages|Tempête de neige|Neige forte|Neige|Neige fondue|Neige faible|Tempête et pluie|Averses|Pluie forte|Pluie|Pluie faible|Bruine|Tempête|Brouillard|Lever du soleil|Coucher du soleil|Brume|Couvert|Venteux|Nuageux|Dégagé|Nuit claire|Peu nuageux|Ensoleillé|Nouvel An|Halloween|Saint-Nicolas|Veille de Noël|Noël|Saint-Sylvestre|Pâques",
        "it" to "ora|Temporali|Bufera di neve|Neve forte|Neve|Pioggia mista a neve|Neve debole|Burrasca e pioggia|Rovesci|Pioggia forte|Pioggia|Pioggia debole|Pioviggine|Burrasca|Nebbia|Alba|Tramonto|Foschia|Coperto|Ventoso|Nuvoloso|Sereno|Notte serena|Poco nuvoloso|Soleggiato|Capodanno|Halloween|San Nicola|Vigilia|Natale|San Silvestro|Pasqua",
        "nl" to "nu|Onweer|Sneeuwstorm|Zware sneeuwval|Sneeuw|Natte sneeuw|Lichte sneeuw|Storm en regen|Buien|Zware regen|Regen|Lichte regen|Motregen|Storm|Mist|Zonsopkomst|Zonsondergang|Nevel|Bewolkt|Winderig|Half bewolkt|Helder|Heldere nacht|Vrij zonnig|Zonnig|Nieuwjaar|Halloween|Sint-Nicolaas|Kerstavond|Kerstmis|Oudjaar|Pasen",
        "pl" to "teraz|Burze|Zawieja śnieżna|Intensywny śnieg|Śnieg|Deszcz ze śniegiem|Słaby śnieg|Wichura i deszcz|Przelotny deszcz|Silny deszcz|Deszcz|Słaby deszcz|Mżawka|Wichura|Mgła|Wschód słońca|Zachód słońca|Zamglenie|Pochmurno|Wietrznie|Dość pochmurno|Bezchmurnie|Pogodna noc|Pogodnie|Słonecznie|Nowy Rok|Halloween|Mikołajki|Wigilia|Boże Narodzenie|Sylwester|Wielkanoc",
        "pt" to "agora|Trovoadas|Nevasca|Neve forte|Neve|Chuva com neve|Neve fraca|Vendaval e chuva|Pancadas de chuva|Chuva forte|Chuva|Chuva fraca|Chuvisco|Vendaval|Nevoeiro|Nascer do sol|Pôr do sol|Névoa|Encoberto|Ventoso|Nublado|Céu limpo|Noite limpa|Poucas nuvens|Ensolarado|Ano-Novo|Halloween|São Nicolau|Véspera de Natal|Natal|Réveillon|Páscoa",
    )

    val languages = translated.keys + "de"

    /** Unknown languages get English, as in the app. */
    fun of(language: String): Map<Word, String> = if (language == "de") words.associateWith { it.german } else words.zip((translated[language] ?: translated.getValue("en")).split('|')).toMap()
}
