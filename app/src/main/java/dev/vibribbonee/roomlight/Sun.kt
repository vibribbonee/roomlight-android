package dev.vibribbonee.roomlight

import kotlin.math.PI
import kotlin.math.asin
import kotlin.math.cos
import kotlin.math.sin

/** Whether the sun is down at a place, worked out on the phone. Good to a few minutes. */
class Sun(private val latitude: Double, private val longitude: Double) {
    /** @param since when it last rose or set. @param until when it does next. Both at most a day away. */
    data class Now(val down: Boolean, val since: Long, val until: Long)

    fun at(now: Long): Now {
        val down = down(now)
        return Now(down, change(now, -STEP, down), change(now, STEP, down))
    }

    /** Looks for the next change in steps, then closes in on it. */
    private fun change(from: Long, step: Long, down: Boolean): Long {
        var same = from
        repeat((DAY / STEP).toInt()) {
            var other = same + step
            if (down(other) != down) {
                while (kotlin.math.abs(other - same) > 1000) {
                    val middle = (same + other) / 2
                    if (down(middle) == down) same = middle else other = middle
                }
                return other
            }
            same = other
        }
        return same // near the poles it can stay up or down for months
    }

    private fun down(time: Long) = height(time) < -0.833 // the sun's edge at the horizon, seen through the air

    /** The sun's height in degrees (low-precision formula of the Astronomical Almanac). */
    private fun height(time: Long): Double {
        val days = (time - J2000) / DAY.toDouble()
        val anomaly = rad(357.528 + 0.9856003 * days)
        val lon = rad(280.460 + 0.9856474 * days + 1.915 * sin(anomaly) + 0.020 * sin(2 * anomaly))
        val tilt = rad(23.439 - 0.0000004 * days)
        val declination = asin(sin(tilt) * sin(lon))
        val ascension = kotlin.math.atan2(cos(tilt) * sin(lon), cos(lon))
        val sidereal = rad(280.46062 + 360.98564737 * days + longitude)
        val lat = rad(latitude)
        return asin(sin(lat) * sin(declination) + cos(lat) * cos(declination) * cos(sidereal - ascension)) * 180 / PI
    }

    private fun rad(degrees: Double) = degrees * PI / 180

    private companion object {
        const val DAY = 86_400_000L
        const val STEP = 600_000L
        const val J2000 = 946_728_000_000L // 2000-01-01 12:00 UTC
    }
}
