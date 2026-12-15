package app.einkmorning

import android.content.SharedPreferences
import java.io.File
import java.lang.reflect.Proxy
import java.time.LocalTime
import java.time.ZonedDateTime
import org.junit.Assert.assertEquals
import org.junit.Test

class RunStoreTest {
    @Test fun changingTimeAfterTodaysSuccessfulRunSchedulesToday() {
        val store = RunStore(inMemoryPreferences(), File("unused-run.log"))
        val completed = ZonedDateTime.parse("2026-12-15T17:41:00+09:00[Asia/Seoul]")
        val success = AttemptState(completed.toLocalDate(), completed.toInstant(), 0, false)
        store.saveAttempt(success)
        assertEquals(success, store.attempt())

        val now = completed.plusMinutes(2)
        store.setTime(LocalTime.of(17, 50))
        val next = nextTriggerTime(now, store.configuredTime(), store.attempt())

        assertEquals(NextTrigger(completed.withMinute(50).toInstant()), next)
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
            "getString", "getInt", "getLong", "getBoolean" -> values[args[0] as String] ?: args[1]
            else -> error("Unexpected preference operation: ${method.name}")
        }
    } as SharedPreferences
}
