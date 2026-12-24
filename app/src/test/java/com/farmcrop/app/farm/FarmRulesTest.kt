package com.farmcrop.app.farm

import com.farmcrop.app.data.Punch
import com.farmcrop.app.data.PunchType
import com.farmcrop.app.data.ReviewStatus
import com.farmcrop.app.data.Settings
import com.farmcrop.app.data.Spot
import com.farmcrop.app.data.instant
import com.farmcrop.app.isNewer
import com.farmcrop.app.ui.amount
import com.farmcrop.app.ui.centavos
import com.farmcrop.app.ui.peso
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Duration
import java.time.LocalDate

class FarmRulesTest {
    private fun punch(type: PunchType, at: String, day: String, status: ReviewStatus = ReviewStatus.OK) =
        Punch(workerId = "ana", type = type, timestamp = at, workDate = day, status = status)

    @Test
    fun inAndOutTakeTurns() {
        val came = punch(PunchType.IN, "2026-01-05T07:00:00+08:00", "2026-01-05")
        val left = punch(PunchType.OUT, "2026-01-05T12:00:00+08:00", "2026-01-05")
        assertEquals(NextPunch(PunchType.IN, "2026-01-05"), nextPunch(null, instant("2026-01-05T07:00:00+08:00")))
        assertEquals(PunchType.OUT, nextPunch(came, instant("2026-01-05T12:00:00+08:00")).type)
        assertEquals(PunchType.IN, nextPunch(left, instant("2026-01-05T13:00:00+08:00")).type)
        assertEquals(left, lastPunch(listOf(left, came), "ana"))
        assertEquals(came, lastPunch(listOf(left.copy(status = ReviewStatus.REJECTED), came), "ana"))
        assertNull(lastPunch(listOf(came), "ben"))
    }

    @Test
    fun timeOutPastMidnightBelongsToTheDayBefore() {
        val came = punch(PunchType.IN, "2026-01-05T12:00:00Z", "2026-01-05") // 8 PM in the Philippines
        assertEquals(NextPunch(PunchType.OUT, "2026-01-05"), nextPunch(came, instant("2026-01-06T04:00:00+08:00")))
        // Forgotten time-out: the next day starts with IN again.
        assertEquals(NextPunch(PunchType.IN, "2026-01-06"), nextPunch(came, instant("2026-01-06T12:01:00+08:00")))
    }

    private val house = Spot(name = "Farmhouse", latitude = 14.0, longitude = 121.0, radiusMeters = 30f)

    /** 0.001° north is 111 m. */
    private fun reading(north: Double, accuracy: Float) = Reading(14.0 + north, 121.0, accuracy)

    @Test
    fun distanceAndDirection() {
        assertEquals(111.2, distanceMeters(14.0, 121.0, 14.001, 121.0), 0.1)
        assertEquals("↑ N", arrow(14.0, 121.0, 14.001, 121.0))
        assertEquals("↗ NE", arrow(14.0, 121.0, 14.001, 121.001))
        assertEquals("→ E", arrow(14.0, 121.0, 14.0, 121.001))
        assertEquals("↓ S", arrow(14.0, 121.0, 13.999, 121.0))
        assertEquals("← W", arrow(14.0, 121.0, 14.0, 120.999))
        assertEquals("↖ NW", arrow(14.0, 121.0, 14.001, 120.999))
    }

    @Test
    fun spotsAllowForTheAccuracy() {
        assertEquals(Where.INSIDE, match(reading(0.0002, 10f), house).where)
        // 111 m away, 81 m outside the edge
        assertEquals(Where.UNCERTAIN, match(reading(0.001, 82f), house).where)
        val far = match(reading(0.001, 10f), house)
        assertEquals(Where.OUTSIDE, far.where)
        assertEquals(81.2, far.meters, 0.1)
        val field = Spot(name = "Field", latitude = 14.001, longitude = 121.0)
        assertEquals("Field", nearest(reading(0.0009, 5f), listOf(house, field))?.spot?.name)
        assertEquals("Farmhouse", nearest(reading(0.0009, 5f), listOf(house, field.copy(active = false)))?.spot?.name)
        assertNull(nearest(reading(0.0, 5f), emptyList()))
    }

    @Test
    fun flagsSayWhyTheOwnerShouldLook() {
        fun check(r: Reading?) = flags(r, r?.let { match(it, house) })
        assertNull(check(reading(0.0, 10f)))
        assertEquals("No GPS signal", check(null))
        assertEquals("Weak GPS", check(reading(0.0, 41f)))
        assertEquals("Not at a farm spot", check(reading(0.001, 10f)))
        assertEquals("Fake GPS; Weak GPS; Not at a farm spot", check(reading(0.01, 50f).copy(fake = true)))
        assertNull("No spots saved yet", flags(reading(0.01, 10f), null))
    }

    @Test
    fun bestAndAverageReading() {
        val readings = listOf(reading(0.0, 30f), reading(0.0001, 5f), reading(0.0, 20f))
        assertEquals(5f, best(readings)!!.accuracy)
        assertNull(best(emptyList()))
        assertEquals("Exact readings weigh more", 14.0001, average(readings)!!.latitude, 0.00001)
        assertEquals(listOf(Signal.GOOD, Signal.FAIR, Signal.WEAK), listOf(15f, 40f, 40.1f).map { signal(it) })
        assertFalse(isEnough(10f, 4_999))
        assertTrue(isEnough(10f, 5_000))
        assertFalse(isEnough(30f, 9_999))
        assertFalse(isEnough(60f, 29_000))
        assertTrue("A weak signal is used after 30 seconds", isEnough(60f, 30_000))
    }

    @Test
    fun randomChecksStayInWorkHoursAndApart() {
        val settings = Settings(checksPerDay = 3)
        for (day in 0L..400L) {
            val date = LocalDate.of(2026, 1, 1).plusDays(day)
            val times = checkTimes(date, 12345, settings)
            assertEquals(times, checkTimes(date, 12345, settings))
            assertEquals(3, times.size)
            assertTrue(times.first() >= instant("${date}T07:00:00+08:00"))
            assertTrue("The time to answer also fits", times.last() <= instant("${date}T16:50:00+08:00"))
            times.zipWithNext { a, b -> assertTrue(Duration.between(a, b) >= Duration.ofMinutes(30)) }
        }
        assertTrue(checkTimes(LocalDate.of(2026, 1, 1), 1, settings) != checkTimes(LocalDate.of(2026, 1, 1), 2, settings))
        assertTrue(checkTimes(LocalDate.of(2026, 1, 1), 1, settings.copy(checksPerDay = 0)).isEmpty())
        val evening = instant("2026-01-01T20:00:00+08:00")
        assertEquals(checkTimes(LocalDate.of(2026, 1, 2), 1, settings).first(), nextCheck(evening, 1, settings))
    }

    @Test
    fun photosShrinkButNeverGrow() {
        assertEquals(640 to 480, fitInside(4000, 3000))
        assertEquals(300 to 400, fitInside(300, 400))
    }

    @Test
    fun moneyAndNumbers() {
        assertEquals(123450L, centavos("1,234.5"))
        assertEquals(115L, centavos("1.15"))
        listOf("", "abc", "-5", "1.234").forEach { assertNull(centavos(it)) }
        assertEquals("₱1,234.05", peso(123405))
        assertEquals("2.5", amount(2.5))
        assertEquals("100", amount(100.0))
    }

    @Test
    fun updateIsOfferedOnlyForNewerVersions() {
        assertTrue(isNewer("v1.10.0", "v1.9.9"))
        assertTrue(isNewer("v0.3.0", "0.2.0"))
        assertFalse(isNewer("v0.2.0", "v0.2.0"))
        assertFalse(isNewer("v0.2.0", "v0.10.0"))
        assertFalse(isNewer("v9.0.0", "0.1.0-dev"))
    }
}
