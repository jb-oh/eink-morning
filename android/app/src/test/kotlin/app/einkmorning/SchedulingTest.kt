package app.einkmorning

import java.time.Instant
import java.time.LocalTime
import java.time.ZonedDateTime
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SchedulingTest {
    private val time = LocalTime.of(7, 0)
    private fun local(value: String) = ZonedDateTime.parse("${value}+09:00[Asia/Seoul]")

    @Test fun beforeSevenSchedulesToday() {
        val now = local("2026-12-15T06:40:00")
        assertEquals(local("2026-12-15T07:00:00").toInstant(), nextTriggerTime(now, time, null).time)
    }

    @Test fun atOrAfterSevenSchedulesTomorrow() {
        for (hour in listOf("07:00:00", "07:01:00", "23:59:00")) {
            assertEquals(local("2026-12-16T07:00:00").toInstant(),
                nextTriggerTime(local("2026-12-15T$hour"), time, null).time)
        }
    }

    @Test fun failureRetriesThirtyMinutesLaterWithoutDriftingOnReschedule() {
        val run = local("2026-12-15T07:00:00")
        val state = AttemptState(run.toLocalDate(), run.toInstant(), 0, true)
        val expected = NextTrigger(local("2026-12-15T07:30:00").toInstant(), 1)
        assertEquals(expected, nextTriggerTime(run, time, state))
        assertEquals(expected, nextTriggerTime(run.plusMinutes(10), time, state))
    }

    @Test fun thirdRetryIsAllowedThenCapSchedulesTomorrow() {
        val now = local("2026-12-15T08:00:00")
        val state = AttemptState(now.toLocalDate(), now.toInstant(), 2, true)
        assertEquals(NextTrigger(now.plusMinutes(30).toInstant(), 3), nextTriggerTime(now, time, state))
        assertEquals(NextTrigger(local("2026-12-16T07:00:00").toInstant()),
            nextTriggerTime(now, time, state.copy(retriesUsed = 3)))
    }

    @Test fun staleDateRequestsRetry() {
        val now = local("2026-12-15T07:00:00")
        val state = AttemptState(now.toLocalDate(), now.toInstant(), 0,
            needsRetry = !isPublishedToday("2026-12-14", now.toInstant()))
        assertEquals(NextTrigger(now.plusMinutes(30).toInstant(), 1), nextTriggerTime(now, time, state))
    }

    @Test fun successSchedulesTomorrowAndOldAttemptDoesNotConsumeTodaysRetries() {
        val now = local("2026-12-15T06:00:00")
        val success = AttemptState(now.toLocalDate(), now.toInstant(), 0, false)
        assertEquals(local("2026-12-16T07:00:00").toInstant(), nextTriggerTime(now, time, success).time)
        assertEquals(local("2026-12-15T07:00:00").toInstant(),
            nextTriggerTime(now, time, success.copy(date = now.toLocalDate().minusDays(1), retriesUsed = 3)).time)
    }

    @Test fun overdueRetryRunsPromptlyAndNeverSpillsIntoNextDay() {
        val now = local("2026-12-15T09:00:00")
        val state = AttemptState(now.toLocalDate(), now.minusHours(2).toInstant(), 0, true)
        assertEquals(now.toInstant().plusSeconds(1), nextTriggerTime(now, time, state).time)
        val late = local("2026-12-15T23:50:00")
        assertEquals(local("2026-12-16T07:00:00").toInstant(),
            nextTriggerTime(late, time, state.copy(finishedAt = late.toInstant())).time)
    }

    @Test fun configuredTimeUsesDevicesLocalZone() {
        val now = ZonedDateTime.parse("2026-12-15T06:00:00-05:00[America/New_York]")
        assertEquals(now.withHour(8).withMinute(15).toInstant(),
            nextTriggerTime(now, LocalTime.of(8, 15), null).time)
    }

    @Test fun publicationDateUsesSeoulAcrossUtcMidnight() {
        val now = Instant.parse("2026-12-14T23:00:00Z")
        assertTrue(isPublishedToday("2026-12-15", now))
        assertFalse(isPublishedToday("2026-12-14", now))
        assertFalse(isPublishedToday("2026-12-16", now))
        assertFalse(isPublishedToday(null, now))
        assertFalse(isPublishedToday("2026-02-30", now))
        assertFalse(isPublishedToday("invalid", now))
    }
}
