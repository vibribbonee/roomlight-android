package dev.vibribbonee.roomlight

import java.time.Instant
import java.time.ZoneId

/** @param on whether it's time. @param since when that began. @param until when it changes. */
data class Period(val on: Boolean, val since: Long, val until: Long)

/** The hours the user picked, in minutes after midnight. They may pass midnight; the same time twice means all day. */
class Hours(private val from: Int, private val to: Int, private val zone: ZoneId = ZoneId.systemDefault()) {
    fun at(now: Long): Period {
        val today = Instant.ofEpochMilli(now).atZone(zone).toLocalDate()
        val changes = (-1L..2L).flatMap { day ->
            // "to" first, so "from" wins if they're the same.
            listOf(to to false, from to true).map { (minutes, on) ->
                val time = today.plusDays(day).atTime(minutes / 60, minutes % 60).atZone(zone)
                time.toInstant().toEpochMilli() to on
            }
        }
        val last = changes.filter { it.first <= now }.sortedBy { it.first }.last()
        return Period(last.second, last.first, changes.filter { it.first > now }.minOf { it.first })
    }
}
