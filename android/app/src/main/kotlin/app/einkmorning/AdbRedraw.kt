package app.einkmorning

import android.content.Context
import dadb.AdbAuthException
import dadb.AdbConnectException
import dadb.AdbKeyPair
import dadb.AdbTimeoutException
import dadb.Dadb
import java.io.File
import java.net.InetSocketAddress
import java.net.Socket
import java.util.concurrent.atomic.AtomicReference

/** Outcome of a loopback adb call. `key` is what RunStore keeps. */
enum class RedrawResult(val key: String) {
    Ok("ok"), AdbOff("adb_off"), Unauthorized("unauthorized"), Failed("failed"),
}

/** Plain mapping helpers, kept free of Android and network so they can be unit tested. */
internal fun mapProbeFailure(error: Throwable): RedrawResult = when (error) {
    is java.net.ConnectException, is java.net.SocketTimeoutException -> RedrawResult.AdbOff
    else -> RedrawResult.Failed
}

/** Maps an error raised after the TCP connection to adbd was already open. */
internal fun mapAdbFailure(error: Throwable): RedrawResult {
    var current: Throwable? = error
    var depth = 0
    while (current != null && depth++ < 6) {
        // Waiting for the "allow debugging" dialog shows up as an auth error or a handshake timeout.
        if (current is AdbAuthException || current is AdbTimeoutException || current is AdbConnectException) {
            return RedrawResult.Unauthorized
        }
        current = current.cause
    }
    return RedrawResult.Failed
}

internal fun redrawLabel(stored: String): String = when (stored) {
    "ok" -> "사용 가능"
    "adb_off" -> "adb 꺼짐"
    "unauthorized" -> "허용 필요"
    "failed" -> "실패"
    else -> "확인 안 함"
}

object AdbRedraw {
    private const val HOST = "127.0.0.1"
    private const val PORT = 5555
    private const val TOTAL_MS = 15_000L
    private const val WAKE_AND_SLEEP = "input keyevent 224; sleep 2; input keyevent 223"

    /** Wakes the device and puts it back to sleep so Onyx redraws the sleep screen. Blocking, call off the main thread. */
    fun redraw(context: Context): RedrawResult = run(context, WAKE_AND_SLEEP)

    /** Runs a harmless command to check the key is authorized. Blocking, call off the main thread. */
    fun check(context: Context): RedrawResult = run(context, "echo ok")

    private fun run(context: Context, command: String): RedrawResult {
        val dir = context.applicationContext.filesDir
        val result = AtomicReference(RedrawResult.Failed)
        val open = AtomicReference<Dadb?>(null)
        val worker = Thread({
            result.set(try {
                connectAndRun(dir, command, open)
            } catch (_: Exception) {
                RedrawResult.Failed
            })
        }, "adb-redraw")
        worker.start()
        worker.join(TOTAL_MS)
        if (worker.isAlive) {
            // Closing the connection unblocks any pending read.
            runCatching { open.get()?.close() }
            worker.interrupt()
            return RedrawResult.Failed
        }
        return result.get()
    }

    private fun connectAndRun(dir: File, command: String, open: AtomicReference<Dadb?>): RedrawResult {
        try {
            Socket().use { it.connect(InetSocketAddress(HOST, PORT), 3_000) }
        } catch (error: Exception) {
            return mapProbeFailure(error)
        }
        return try {
            val keys = keyPair(dir)
            Dadb.create(HOST, PORT, keys, 3_000, 6_000).use { dadb ->
                open.set(dadb)
                // Never store or log shell output.
                val response = dadb.shell(command)
                if (response.exitCode == 0) RedrawResult.Ok else RedrawResult.Failed
            }
        } catch (error: Exception) {
            mapAdbFailure(error)
        }
    }

    private fun keyPair(dir: File): AdbKeyPair {
        val private = File(dir, "adbkey")
        val public = File(dir, "adbkey.pub")
        if (!private.exists() || !public.exists()) AdbKeyPair.generate(private, public)
        return AdbKeyPair.read(private, public)
    }
}
