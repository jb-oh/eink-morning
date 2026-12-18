package app.einkmorning

import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZonedDateTime
import java.time.format.DateTimeParseException

// Refresh 20 minutes after each publish slot so the Mac has time to finish publishing.
val REFRESH_SLOTS = listOf(LocalTime.of(0, 20), LocalTime.of(6, 20), LocalTime.of(12, 20), LocalTime.of(18, 20))

data class AttemptState(
    val slot: Instant,
    val finishedAt: Instant,
    val retriesUsed: Int,
    val needsRetry: Boolean,
)

data class NextTrigger(val time: Instant, val retryNumber: Int = 0)

fun currentSlot(now: ZonedDateTime, slots: List<LocalTime>): Instant {
    val today = now.toLocalDate()
    return listOf(today.minusDays(1), today).flatMap { date ->
        slots.map { date.atTime(it).atZone(now.zone).toInstant() }
    }.filter { !it.isAfter(now.toInstant()) }.max()
}

/** Local time controls the alarm; the publisher's date always uses Seoul. */
fun nextTriggerTime(now: ZonedDateTime, slots: List<LocalTime>, attempt: AttemptState?): NextTrigger {
    val current = currentSlot(now, slots)
    val today = now.toLocalDate()
    val next = listOf(today, today.plusDays(1)).flatMap { date ->
        slots.map { date.atTime(it).atZone(now.zone).toInstant() }
    }.filter { it.isAfter(now.toInstant()) }.min()
    // The device was off at the last slot (alarms are lost on shutdown), so catch up instead of waiting for the next one.
    if (attempt != null && attempt.slot.isBefore(current)) {
        val catchUp = now.toInstant().plus(Duration.ofMinutes(1))
        if (catchUp.isBefore(next)) return NextTrigger(catchUp)
    }
    if (attempt != null && attempt.slot == current && attempt.needsRetry && attempt.retriesUsed < 3) {
        val retry = attempt.finishedAt.plus(Duration.ofMinutes(30))
        val candidate = maxOf(retry, now.toInstant().plusSeconds(1))
        if (candidate.isBefore(next)) return NextTrigger(candidate, attempt.retriesUsed + 1)
    }
    return NextTrigger(next)
}

fun isPublishedToday(date: String?, now: Instant): Boolean = try {
    date != null && LocalDate.parse(date) == now.atZone(ZoneId.of("Asia/Seoul")).toLocalDate()
} catch (_: DateTimeParseException) {
    false
}
