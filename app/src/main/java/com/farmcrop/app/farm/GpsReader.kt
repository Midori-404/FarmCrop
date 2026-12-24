package com.farmcrop.app.farm

import android.annotation.SuppressLint
import android.content.Context
import android.location.GnssStatus
import android.location.LocationManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import androidx.core.location.LocationListenerCompat
import androidx.core.location.LocationManagerCompat
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.withTimeoutOrNull

/** Android's own GPS, no Google services. */
class GpsReader(context: Context) {
    private val manager = context.getSystemService(Context.LOCATION_SERVICE) as LocationManager

    val isOn: Boolean get() = LocationManagerCompat.isLocationEnabled(manager)

    /** The readings of the last 10 seconds, so that someone who walks is not placed where they were. Nothing arrives when the GPS is off or not allowed. */
    @SuppressLint("MissingPermission")
    fun readings(): Flow<List<Reading>> = callbackFlow {
        val all = mutableListOf<Reading>()
        var satellites = 0
        val status = object : GnssStatus.Callback() {
            override fun onSatelliteStatusChanged(status: GnssStatus) {
                satellites = (0 until status.satelliteCount).count { status.usedInFix(it) }
            }
        }
        val listener = LocationListenerCompat { location ->
            @Suppress("DEPRECATION")
            val fake = if (Build.VERSION.SDK_INT >= 31) location.isMock else location.isFromMockProvider
            val now = SystemClock.elapsedRealtime()
            all.removeAll { it.at < now - 10_000 }
            all += Reading(
                location.latitude, location.longitude, if (location.hasAccuracy()) location.accuracy else 999f,
                if (location.hasAltitude()) location.altitude else null, satellites, fake, now,
            )
            trySend(all.toList())
        }
        try {
            manager.registerGnssStatusCallback(status, Handler(Looper.getMainLooper()))
            manager.requestLocationUpdates(LocationManager.GPS_PROVIDER, 500L, 0f, listener, Looper.getMainLooper())
        } catch (_: SecurityException) {
            // Location not allowed: the record is flagged "No GPS signal".
        } catch (_: IllegalArgumentException) {
            // This phone has no GPS.
        }
        awaitClose {
            manager.removeUpdates(listener)
            manager.unregisterGnssStatusCallback(status)
        }
    }

    /** Reads for 5 to 10 seconds, and up to 30 while the signal is weak. */
    suspend fun collect(onReading: (Reading) -> Unit = {}): List<Reading> {
        var latest = emptyList<Reading>()
        var firstAt = 0L
        withTimeoutOrNull(30_000) {
            readings().onEach {
                if (latest.isEmpty()) firstAt = SystemClock.elapsedRealtime()
                latest = it
                onReading(best(it)!!)
            }.first { isEnough(best(it)!!.accuracy, SystemClock.elapsedRealtime() - firstAt) }
        }
        return latest
    }
}

fun isEnough(accuracy: Float, millis: Long): Boolean = when (signal(accuracy)) {
    Signal.GOOD -> millis >= 5_000
    Signal.FAIR -> millis >= 10_000
    Signal.WEAK -> millis >= 30_000
}
