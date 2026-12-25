package java.text

import java.util.Locale

/** Only the decimal sign is asked for, and of the languages of the app only English has a point. */
class DecimalFormatSymbols private constructor(val decimalSeparator: Char) {
    companion object {
        fun getInstance(locale: Locale) = DecimalFormatSymbols(if (locale.language == "en") '.' else ',')
    }
}
