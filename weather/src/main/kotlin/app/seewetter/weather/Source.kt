package app.seewetter.weather

/** The weather services to choose from. All of them are asked through Open-Meteo, in one go. */
enum class Source(internal val services: List<String>) {
    /** Whatever suits the place best; in Germany that is the DWD. */
    AUTO(emptyList()),
    DWD(listOf("icon_seamless")),
    ECMWF(listOf("ecmwf_ifs")),
    MET_OFFICE(listOf("ukmo_seamless")),

    /**
     * The mean of the temperatures, and rain when most of them see it. Held against two months of measurements at 14
     * stations of the DWD, this was closer than any of the three alone: see docs/weather-sources.md.
     */
    TOGETHER(listOf("icon_seamless", "ecmwf_ifs", "ukmo_seamless"));

    internal companion object {
        /** Asked along with the others, since not every service tells how far one can see or how strong the sun is. */
        const val SPARE = "best_match"
    }
}
