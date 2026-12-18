package app.einkmorning

import java.time.Instant
import java.time.LocalTime
import java.time.ZonedDateTime
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SchedulingTest {
    private fun local(value: String) = ZonedDateTime.parse("${value}+09:00[Asia/Seoul]")

    @Test fun refreshSlotsAreTwentyMinutesAfterEachPublishSlot() {
        assertEquals(listOf(LocalTime.of(0, 20), LocalTime.of(6, 20), LocalTime.of(12, 20), LocalTime.of(18, 20)),
            REFRESH_SLOTS)
    }

    @Test fun beforeFirstSlotSchedulesToday() {
        val now = local("2026-12-15T00:10:00")
        assertEquals(NextTrigger(local("2026-12-15T00:20:00").toInstant()), nextTriggerTime(now, REFRESH_SLOTS, null))
    }

    @Test fun betweenSlotsSchedulesNextSlot() {
        for ((hour, nextHour) in listOf("01" to "06", "07" to "12", "13" to "18")) {
            val now = local("2026-12-15T$hour:00:00")
            assertEquals(NextTrigger(local("2026-12-15T$nextHour:20:00").toInstant()),
                nextTriggerTime(now, REFRESH_SLOTS, null))
        }
    }

    @Test fun afterLastSlotSchedulesTomorrow() {
        val now = local("2026-12-15T23:59:00")
        assertEquals(NextTrigger(local("2026-12-16T00:20:00").toInstant()), nextTriggerTime(now, REFRESH_SLOTS, null))
    }

    @Test fun exactSlotBoundarySchedulesFollowingSlot() {
        for (hour in listOf("00", "06", "12", "18")) {
            val now = local("2026-12-15T$hour:20:00")
            assertEquals(NextTrigger(now.plusHours(6).toInstant()), nextTriggerTime(now, REFRESH_SLOTS, null))
        }
    }

    @Test fun currentSlotBeforeFirstSlotIsYesterdaysLastSlot() {
        assertEquals(local("2026-12-14T18:20:00").toInstant(),
            currentSlot(local("2026-12-15T00:10:00"), REFRESH_SLOTS))
    }

    @Test fun currentSlotIncludesExactBoundaryAndTimesBetweenSlots() {
        for (hour in listOf("00", "06", "12", "18")) {
            val slot = local("2026-12-15T$hour:20:00")
            assertEquals(slot.toInstant(), currentSlot(slot, REFRESH_SLOTS))
            assertEquals(slot.toInstant(), currentSlot(slot.plusHours(5), REFRESH_SLOTS))
        }
    }

    @Test fun failureRetriesThirtyMinutesLaterWithoutDriftingOnReschedule() {
        val run = local("2026-12-15T06:20:00")
        val state = AttemptState(run.toInstant(), run.toInstant(), 0, true)
        val expected = NextTrigger(run.plusMinutes(30).toInstant(), 1)
        assertEquals(expected, nextTriggerTime(run, REFRESH_SLOTS, state))
        assertEquals(expected, nextTriggerTime(run.plusMinutes(10), REFRESH_SLOTS, state))
    }

    @Test fun thirdRetryIsAllowedThenCapSchedulesNextSlot() {
        val slot = local("2026-12-15T06:20:00")
        val now = slot.plusHours(1)
        val state = AttemptState(slot.toInstant(), now.toInstant(), 2, true)
        assertEquals(NextTrigger(now.plusMinutes(30).toInstant(), 3), nextTriggerTime(now, REFRESH_SLOTS, state))
        assertEquals(NextTrigger(slot.plusHours(6).toInstant()),
            nextTriggerTime(now, REFRESH_SLOTS, state.copy(retriesUsed = 3)))
    }

    @Test fun staleDateRequestsRetry() {
        val now = local("2026-12-15T06:20:00")
        val state = AttemptState(now.toInstant(), now.toInstant(), 0,
            needsRetry = !isPublishedToday("2026-12-14", now.toInstant()))
        assertEquals(NextTrigger(now.plusMinutes(30).toInstant(), 1), nextTriggerTime(now, REFRESH_SLOTS, state))
    }

    @Test fun successSchedulesNextSlot() {
        val now = local("2026-12-15T06:20:00")
        val success = AttemptState(now.toInstant(), now.toInstant(), 0, false)
        val next = NextTrigger(now.plusHours(6).toInstant())
        assertEquals(next, nextTriggerTime(now, REFRESH_SLOTS, success))
    }

    @Test fun slotsMissedWhilePoweredOffRunShortlyAfterBoot() {
        // Alarms are lost while the device is off, so the slots in between never ran.
        val slot = local("2026-12-17T18:20:00")
        val boot = local("2026-12-18T08:01:00")
        val expected = NextTrigger(boot.plusMinutes(1).toInstant())
        for (needsRetry in listOf(false, true)) {
            val state = AttemptState(slot.toInstant(), slot.toInstant(), 0, needsRetry)
            assertEquals(expected, nextTriggerTime(boot, REFRESH_SLOTS, state))
        }
    }

    @Test fun missedSlotCatchUpCannotReachOrCrossNextSlot() {
        val next = local("2026-12-18T12:20:00")
        val slot = local("2026-12-17T18:20:00")
        val state = AttemptState(slot.toInstant(), slot.toInstant(), 0, false)
        for (now in listOf(next.minusMinutes(1), next.minusSeconds(10))) {
            assertEquals(NextTrigger(next.toInstant()), nextTriggerTime(now, REFRESH_SLOTS, state))
        }
    }

    @Test fun overdueRetryRunsPromptly() {
        val slot = local("2026-12-15T06:20:00")
        val now = slot.plusHours(2)
        val state = AttemptState(slot.toInstant(), slot.toInstant(), 1, true)
        assertEquals(NextTrigger(now.toInstant().plusSeconds(1), 2), nextTriggerTime(now, REFRESH_SLOTS, state))
    }

    @Test fun overdueRetryCannotReachOrCrossNextSlot() {
        val next = local("2026-12-15T12:20:00")
        val slot = next.minusHours(6)
        val state = AttemptState(slot.toInstant(), slot.toInstant(), 0, true)
        for (now in listOf(next.minusSeconds(1), next.minusNanos(500_000_000))) {
            assertEquals(NextTrigger(next.toInstant()), nextTriggerTime(now, REFRESH_SLOTS, state))
        }
    }

    @Test fun retryAtOrBeyondNextSlotFallsBackToNextSlot() {
        val slot = local("2026-12-15T06:20:00")
        val next = slot.plusHours(6)
        for (now in listOf(next.minusMinutes(30), next.minusMinutes(10))) {
            val state = AttemptState(slot.toInstant(), now.toInstant(), 0, true)
            assertEquals(NextTrigger(next.toInstant()), nextTriggerTime(now, REFRESH_SLOTS, state))
        }
    }

    @Test fun sameSlotRetryCanCrossMidnight() {
        val now = local("2026-12-15T23:45:00")
        val slot = local("2026-12-15T18:20:00")
        val state = AttemptState(slot.toInstant(), now.toInstant(), 0, true)
        val expected = NextTrigger(local("2026-12-16T00:15:00").toInstant(), 1)
        assertEquals(expected, nextTriggerTime(now, REFRESH_SLOTS, state))
        assertEquals(expected, nextTriggerTime(now.plusMinutes(20), REFRESH_SLOTS, state))
    }

    @Test fun slotsUseDevicesLocalZone() {
        val now = ZonedDateTime.parse("2026-12-15T06:00:00-05:00[America/New_York]")
        assertEquals(now.withHour(0).withMinute(20).toInstant(), currentSlot(now, REFRESH_SLOTS))
        assertEquals(NextTrigger(now.withMinute(20).toInstant()), nextTriggerTime(now, REFRESH_SLOTS, null))
    }

    @Test fun slotsUseZoneOffsetOfTheirOwnDateAcrossDaylightSavingChange() {
        val now = ZonedDateTime.parse("2026-03-07T23:00:00-05:00[America/New_York]")
        val first = ZonedDateTime.parse("2026-03-08T00:20:00-05:00[America/New_York]")
        val second = ZonedDateTime.parse("2026-03-08T06:20:00-04:00[America/New_York]")
        assertEquals(NextTrigger(first.toInstant()), nextTriggerTime(now, REFRESH_SLOTS, null))
        assertEquals(NextTrigger(second.toInstant()), nextTriggerTime(first, REFRESH_SLOTS, null))
        assertEquals(first.toInstant(), currentSlot(second.minusMinutes(1), REFRESH_SLOTS))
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
