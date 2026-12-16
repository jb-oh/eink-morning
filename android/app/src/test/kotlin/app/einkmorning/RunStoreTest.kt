package app.einkmorning

import android.content.SharedPreferences
import java.io.File
import java.lang.reflect.Proxy
import java.time.Instant
import java.time.ZonedDateTime
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class RunStoreTest {
    @Test fun missingSlotReturnsNoAttemptEvenWithLegacyPreferences() {
        val prefs = inMemoryPreferences()
        val store = RunStore(prefs, File("unused-run.log"))
        assertNull(store.attempt())
        prefs.edit().putInt("hour", 7).putInt("minute", 0).putString("attempt_date", "2026-12-15")
            .putLong("finished_at", 1).putInt("retries", 3).putBoolean("needs_retry", true).commit()
        assertNull(store.attempt())
    }

    @Test fun attemptPersistsSlotAsEpochMillisAndOverwritesPreviousAttempt() {
        val prefs = inMemoryPreferences()
        val store = RunStore(prefs, File("unused-run.log"))
        val slot = Instant.parse("2026-12-15T03:20:00Z")
        val failed = AttemptState(slot, slot.plusMillis(1234), 2, true)
        store.saveAttempt(failed)
        assertEquals(slot.toEpochMilli(), prefs.getLong("attempt_slot", -1))
        assertEquals(failed, RunStore(prefs, File("unused-run.log")).attempt())

        val success = failed.copy(slot = slot.plusSeconds(6 * 3600), finishedAt = slot.plusSeconds(6 * 3600 + 10),
            retriesUsed = 0, needsRetry = false)
        store.saveAttempt(success)
        assertEquals(success, store.attempt())
    }

    @Test fun epochSlotIsPresentRatherThanTreatedAsMissing() {
        val store = RunStore(inMemoryPreferences(), File("unused-run.log"))
        val attempt = AttemptState(Instant.EPOCH, Instant.EPOCH.plusSeconds(10), 0, true)
        store.saveAttempt(attempt)
        assertEquals(attempt, store.attempt())
    }

    @Test fun successfulRunSchedulesNextFixedSlot() {
        val store = RunStore(inMemoryPreferences(), File("unused-run.log"))
        val completed = ZonedDateTime.parse("2026-12-15T17:41:00+09:00[Asia/Seoul]")
        val success = AttemptState(currentSlot(completed, REFRESH_SLOTS), completed.toInstant(), 0, false)
        store.saveAttempt(success)
        assertEquals(success, store.attempt())

        val now = completed.plusMinutes(2)
        val next = nextTriggerTime(now, REFRESH_SLOTS, store.attempt())

        assertEquals(NextTrigger(completed.withHour(18).withMinute(20).toInstant()), next)
    }
}

/** Only the preference operations used by RunStore are needed for this JVM regression. */
private fun inMemoryPreferences(): SharedPreferences {
    val values = mutableMapOf<String, Any?>()
    val editor = Proxy.newProxyInstance(
        SharedPreferences.Editor::class.java.classLoader, arrayOf(SharedPreferences.Editor::class.java),
    ) { proxy, method, args ->
        when (method.name) {
            "putString", "putInt", "putLong", "putBoolean" -> {
                values[args[0] as String] = args[1]
                proxy
            }
            "remove" -> {
                values.remove(args[0] as String)
                proxy
            }
            "commit" -> true
            else -> error("Unexpected editor operation: ${method.name}")
        }
    } as SharedPreferences.Editor
    return Proxy.newProxyInstance(
        SharedPreferences::class.java.classLoader, arrayOf(SharedPreferences::class.java),
    ) { _, method, args ->
        when (method.name) {
            "edit" -> editor
            "contains" -> values.containsKey(args[0] as String)
            "getString", "getInt", "getLong", "getBoolean" -> values[args[0] as String] ?: args[1]
            else -> error("Unexpected preference operation: ${method.name}")
        }
    } as SharedPreferences
}
