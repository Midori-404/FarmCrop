package com.farmcrop.app.farm

import com.farmcrop.app.data.Spot
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

/** One GPS reading. accuracy: the real position is probably within this many meters. */
data class Reading(
    val latitude: Double,
    val longitude: Double,
    val accuracy: Float,
    val altitude: Double? = null,
    val satellites: Int = 0,
    val fake: Boolean = false,
    /** SystemClock.elapsedRealtime() of the reading. */
    val at: Long = 0,
)

enum class Signal(val label: String) { GOOD("🟢 Good signal"), FAIR("🟡 Fair signal"), WEAK("🔴 Weak signal") }

fun signal(accuracy: Float): Signal = when {
    accuracy <= 15 -> Signal.GOOD
    accuracy <= 40 -> Signal.FAIR
    else -> Signal.WEAK
}

fun best(readings: List<Reading>): Reading? = readings.minByOrNull { it.accuracy }

/** For saving a spot: exact readings weigh more. */
fun average(readings: List<Reading>): Reading? {
    val best = best(readings) ?: return null
    val weights = readings.map { 1.0 / it.accuracy.coerceAtLeast(1f).toDouble().pow(2) }
    fun mean(value: (Reading) -> Double) = readings.indices.sumOf { value(readings[it]) * weights[it] } / weights.sum()
    return best.copy(latitude = mean { it.latitude }, longitude = mean { it.longitude }, fake = readings.any { it.fake })
}

private const val EARTH_RADIUS_METERS = 6_371_000.0

fun distanceMeters(fromLat: Double, fromLon: Double, toLat: Double, toLon: Double): Double {
    val a = sin(Math.toRadians(toLat - fromLat) / 2).pow(2) +
        cos(Math.toRadians(fromLat)) * cos(Math.toRadians(toLat)) * sin(Math.toRadians(toLon - fromLon) / 2).pow(2)
    return 2 * EARTH_RADIUS_METERS * atan2(sqrt(a), sqrt(1 - a))
}

/** Compass arrow, with north up. */
fun arrow(fromLat: Double, fromLon: Double, toLat: Double, toLon: Double): String {
    val dLon = Math.toRadians(toLon - fromLon)
    val lat1 = Math.toRadians(fromLat)
    val lat2 = Math.toRadians(toLat)
    val degrees = Math.toDegrees(atan2(sin(dLon) * cos(lat2), cos(lat1) * sin(lat2) - sin(lat1) * cos(lat2) * cos(dLon)))
    return listOf("↑ N", "↗ NE", "→ E", "↘ SE", "↓ S", "↙ SW", "← W", "↖ NW")[((degrees + 360) / 45).roundToInt() % 8]
}

enum class Where { INSIDE, UNCERTAIN, OUTSIDE }

/** meters = how far outside the spot's edge; 0 when inside. */
data class SpotMatch(val spot: Spot, val meters: Double, val where: Where)

fun match(reading: Reading, spot: Spot): SpotMatch {
    val outside = distanceMeters(reading.latitude, reading.longitude, spot.latitude, spot.longitude) - spot.radiusMeters
    val where = when {
        outside <= 0 -> Where.INSIDE
        // The accuracy circle still touches the spot, so the worker gets the benefit of the doubt.
        outside <= reading.accuracy -> Where.UNCERTAIN
        else -> Where.OUTSIDE
    }
    return SpotMatch(spot, outside.coerceAtLeast(0.0), where)
}

fun nearest(reading: Reading, spots: List<Spot>): SpotMatch? = spots.filter { it.active }.map { match(reading, it) }.minByOrNull { it.meters }

/** Why the owner should look at this record; null when all is well. No saved spots = nothing to compare with. */
fun flags(reading: Reading?, match: SpotMatch?): String? = when {
    reading == null -> listOf("No GPS signal")
    else -> listOfNotNull(
        "Fake GPS".takeIf { reading.fake },
        "Weak GPS".takeIf { signal(reading.accuracy) == Signal.WEAK },
        "Not at a farm spot".takeIf { match?.where == Where.OUTSIDE },
    )
}.joinToString("; ").ifEmpty { null }
