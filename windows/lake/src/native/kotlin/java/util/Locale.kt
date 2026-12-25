package java.util

class Locale(val language: String, val country: String = "") {
    override fun equals(other: Any?) = other is Locale && language == other.language && country == other.country
    override fun hashCode() = language.hashCode() * 31 + country.hashCode()

    companion object {
        val ROOT = Locale("")
        val GERMANY = Locale("de", "DE")
        val ENGLISH = Locale("en")
    }
}
