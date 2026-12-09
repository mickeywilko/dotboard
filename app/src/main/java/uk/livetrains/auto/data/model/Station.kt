package uk.livetrains.auto.data.model

/** A GB National Rail station. [crs] is the 3-letter CRS code, always upper case. */
data class Station(
    val crs: String,
    val name: String,
    val lat: Double,
    val lon: Double,
)
