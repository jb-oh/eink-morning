package app.einkmorning

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.app.admin.DevicePolicyManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.BitmapFactory
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.wifi.WifiManager
import android.os.Environment
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.PowerManager
import android.os.SystemClock
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.time.Instant
import java.time.LocalDate
import java.time.ZonedDateTime
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.coroutines.resume
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONObject

private class RunFailure(val result: String) : IOException()

class RefreshService : Service() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private val handler = Handler(Looper.getMainLooper())
    private val fileGuard = Any()
    private var job: Job? = null
    private var wakeLock: PowerManager.WakeLock? = null
    private var cpuLock: PowerManager.WakeLock? = null
    @Volatile private var connection: HttpURLConnection? = null
    @Volatile private var finished = false
    @Volatile private var metaDate = ""
    @Volatile private var phase = "no_network"
    private var screenWasInteractive = true
    private var wifiNote = ""
    private var running = false
    private var retriesUsed = 0
    private var slot: Instant = Instant.EPOCH
    private var deadline = 0L
    private val store by lazy { RunStore(this) }
    private val watchdog = Runnable {
        finishRun(phase, "실행 시간 초과")
        job?.cancel()
        // Disconnect away from the main thread, including a blocked HTTP read.
        val pending = connection
        CoroutineScope(Dispatchers.IO).launch { pending?.disconnect() }
    }

    override fun onCreate() {
        super.onCreate()
        getSystemService(NotificationManager::class.java).createNotificationChannel(
            NotificationChannel(CHANNEL, "대시보드 갱신", NotificationManager.IMPORTANCE_LOW),
        )
    }

    @Suppress("DEPRECATION")
    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (running) return START_NOT_STICKY
        running = true
        val open = PendingIntent.getActivity(this, 0, Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        startForeground(1, Notification.Builder(this, CHANNEL)
            .setSmallIcon(R.drawable.ic_dashboard).setContentTitle("아침 대시보드")
            .setContentText("대시보드를 갱신하고 있습니다").setContentIntent(open).setOngoing(true).build())
        deadline = SystemClock.elapsedRealtime() + 110_000
        handler.postDelayed(watchdog, 110_000)
        job = scope.launch {
            try {
                val power = getSystemService(PowerManager::class.java)
                screenWasInteractive = power.isInteractive
                // A screen wake lock does not keep the CPU running while the device dozes (Android 10
                // PowerManagerService), and Onyx rejects the wakeup. Only a partial lock keeps the run alive.
                cpuLock = power.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "einkmorning:run").apply {
                    setReferenceCounted(false)
                    acquire(120_000)
                }
                releaseHandoff()
                wakeLock = power.newWakeLock(
                    PowerManager.SCREEN_BRIGHT_WAKE_LOCK or PowerManager.ACQUIRE_CAUSES_WAKEUP,
                    "einkmorning:refresh",
                ).apply {
                    setReferenceCounted(false)
                    acquire(120_000)
                }
                val now = ZonedDateTime.now()
                slot = currentSlot(now, REFRESH_SLOTS)
                val previous = store.attempt()
                retriesUsed = maxOf(
                    intent?.getIntExtra("retry_number", 0)?.coerceIn(0, 3) ?: 0,
                    previous?.takeIf { it.slot == slot }?.retriesUsed ?: 0,
                )
                // Pre-arm recovery before any suspension so a killed process still has an alarm.
                store.saveAttempt(AttemptState(slot, now.toInstant(), retriesUsed, true))
                AlarmScheduler(this@RefreshService).schedule()
                val wifi = applicationContext.getSystemService(WifiManager::class.java)
                if (!wifi.isWifiEnabled) {
                    wifiNote = "Wi-Fi 켜기 요청"
                    wifiNote = if (wifi.setWifiEnabled(true)) "Wi-Fi 켜기 요청 수락" else "Wi-Fi 켜기 요청 거부"
                }
                val network = awaitValidatedNetwork() ?: throw RunFailure("no_network")
                phase = "http_error"
                val changed = withContext(Dispatchers.IO) { downloadAndReplace(network) }
                finishRun(when {
                    !isPublishedToday(metaDate, Instant.now()) -> "stale"
                    changed -> "updated"
                    else -> "unchanged"
                }, if (changed) "이미지 교체 완료" else "동일한 이미지")
            } catch (failure: RunFailure) {
                finishRun(failure.result, "갱신 실패")
            } catch (_: CancellationException) {
                finishRun(phase, "실행 중단")
            } catch (_: Exception) {
                // Never persist exception messages: URLs and platform errors may contain private data.
                finishRun(phase, "갱신 실패")
            } finally {
                if (!finished) finishRun(phase, "실행 중단")
            }
        }
        return START_NOT_STICKY
    }

    private fun finishRun(result: String, note: String) {
        synchronized(fileGuard) {
            if (finished) return
            finished = true
        }
        handler.removeCallbacks(watchdog)
        val shouldLock = !screenWasInteractive
        val redraw = shouldLock && result == "updated"
        // Bookkeeping and cleanup run exactly once, after the optional screen step.
        val complete = { screenNote: String ->
            try {
                val now = ZonedDateTime.now()
                store.saveAttempt(AttemptState(slot, now.toInstant(), retriesUsed,
                    result != "updated" && result != "unchanged"))
                AlarmScheduler(this).schedule()
                store.record(now.toInstant(), result, metaDate,
                    listOf(note, wifiNote, screenNote).filter { it.isNotEmpty() }.joinToString("; "))
            } finally {
                releaseWakeLock()
                stopForeground(STOP_FOREGROUND_REMOVE)
                stopSelf()
            }
        }
        if (redraw) {
            // The adb redraw does network IO, so it runs on its own thread; the partial wake lock is held until complete.
            Thread({
                var screenNote = ""
                try {
                    Thread.sleep(2_000)
                    val outcome = AdbRedraw.redraw(applicationContext)
                    store.saveRedrawResult(outcome)
                    screenNote = if (outcome == RedrawResult.Ok) "화면 다시 그림" else {
                        "다시 그리기 실패: ${outcome.key}; ${lockScreen()}"
                    }
                } catch (_: Exception) {
                    screenNote = "다시 그리기 실패: failed"
                } finally {
                    handler.post { complete(screenNote) }
                }
            }, "redraw-run").start()
        } else if (shouldLock) {
            handler.postDelayed({ complete(lockScreen()) }, 2_000)
        } else {
            complete("")
        }
    }

    private fun lockScreen(): String {
        val policy = getSystemService(DevicePolicyManager::class.java)
        return try {
            if (policy.isAdminActive(DashboardAdminReceiver.component(this))) {
                policy.lockNow()
                "잠금 완료"
            } else {
                "기기 관리자 비활성: 자동 절전 대기"
            }
        } catch (_: SecurityException) {
            "잠금 권한 없음: 자동 절전 대기"
        }
    }

    private fun releaseWakeLock() {
        val held = wakeLock
        wakeLock = null
        runCatching { if (held?.isHeld == true) held.release() }
        val cpu = cpuLock
        cpuLock = null
        runCatching { if (cpu?.isHeld == true) cpu.release() }
        releaseHandoff()
    }

    private suspend fun awaitValidatedNetwork(): Network? {
        val manager = getSystemService(ConnectivityManager::class.java)
        var registered: ConnectivityManager.NetworkCallback? = null
        try {
            return withTimeoutOrNull(60_000) {
                suspendCancellableCoroutine { continuation ->
                    val delivered = AtomicBoolean(false)
                    fun deliver(network: Network, capabilities: NetworkCapabilities?) {
                        if (capabilities?.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED) == true &&
                            capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) &&
                            delivered.compareAndSet(false, true)) {
                            continuation.resume(network)
                        }
                    }
                    val callback = object : ConnectivityManager.NetworkCallback() {
                        override fun onCapabilitiesChanged(network: Network, capabilities: NetworkCapabilities) {
                            deliver(network, capabilities)
                        }
                    }
                    manager.registerDefaultNetworkCallback(callback)
                    registered = callback
                    manager.activeNetwork?.let { deliver(it, manager.getNetworkCapabilities(it)) }
                }
            }
        } finally {
            registered?.let { manager.unregisterNetworkCallback(it) }
        }
    }

    private suspend fun downloadAndReplace(network: Network): Boolean {
        val meta = getBytes(network, "meta.json", 64 * 1024)
        try {
            // Only a parsed ISO date is persisted, never arbitrary server content.
            metaDate = LocalDate.parse(JSONObject(meta.toString(Charsets.UTF_8)).getString("date")).toString()
        } catch (_: Exception) {
            throw RunFailure("http_error")
        }
        val image = getBytes(network, "dashboard.png", MAX_IMAGE_BYTES - 1)
        validateImage(image)
        phase = "write_error"
        if (checkSelfPermission(Manifest.permission.WRITE_EXTERNAL_STORAGE) != PackageManager.PERMISSION_GRANTED) {
            throw RunFailure("write_error")
        }
        val folder = File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_PICTURES), "dashboard")
        val target = File(folder, "dashboard.png")
        val temporary = File(folder, ".dashboard.tmp")
        try {
            if (!folder.isDirectory && !folder.mkdirs()) throw RunFailure("write_error")
            if (target.exists() && target.length() == image.size.toLong() && target.readBytes().contentEquals(image)) {
                return false
            }
            currentCoroutineContext().ensureActive()
            temporary.outputStream().use { output ->
                output.write(image)
                output.fd.sync()
            }
            currentCoroutineContext().ensureActive()
            // Validate the bytes on disk, then rename on the same filesystem. Never delete the old target.
            if (temporary.length() != image.size.toLong()) throw RunFailure("write_error")
            validateImage(temporary.readBytes())
            synchronized(fileGuard) {
                if (finished || SystemClock.elapsedRealtime() >= deadline) throw RunFailure("write_error")
                if (!temporary.renameTo(target)) throw RunFailure("write_error")
            }
            return true
        } catch (failure: RunFailure) {
            throw failure
        } catch (_: IOException) {
            throw RunFailure("write_error")
        } catch (_: SecurityException) {
            throw RunFailure("write_error")
        } finally {
            temporary.delete()
        }
    }

    private fun validateImage(bytes: ByteArray) {
        val pngSignature = byteArrayOf(0x89.toByte(), 0x50, 0x4e, 0x47, 0x0d, 0x0a, 0x1a, 0x0a)
        if (bytes.size >= MAX_IMAGE_BYTES || !bytes.take(8).toByteArray().contentEquals(pngSignature)) {
            throw RunFailure("invalid_image")
        }
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        if (bounds.outWidth != 1072 || bounds.outHeight != 1448 || bounds.outMimeType != "image/png") {
            throw RunFailure("invalid_image")
        }
    }

    private suspend fun getBytes(network: Network, name: String, limit: Int): ByteArray {
        currentCoroutineContext().ensureActive()
        val remaining = (deadline - SystemClock.elapsedRealtime()).coerceAtMost(20_000).toInt()
        if (remaining <= 0) throw RunFailure("http_error")
        val http = network.openConnection(URL("${BuildConfig.DASHBOARD_BASE_URL}$name?t=${Instant.now().toEpochMilli()}"))
            as HttpURLConnection
        connection = http
        try {
            http.connectTimeout = remaining
            http.readTimeout = remaining
            http.useCaches = false
            http.instanceFollowRedirects = false
            http.setRequestProperty("Cache-Control", "no-cache")
            if (http.responseCode != HttpURLConnection.HTTP_OK) throw RunFailure("http_error")
            if (http.contentLengthLong > limit) throw RunFailure(if (name.endsWith("png")) "invalid_image" else "http_error")
            return http.inputStream.use { input ->
                val output = ByteArrayOutputStream()
                val buffer = ByteArray(8192)
                while (true) {
                    currentCoroutineContext().ensureActive()
                    if (SystemClock.elapsedRealtime() >= deadline) throw RunFailure("http_error")
                    val count = input.read(buffer)
                    if (count < 0) break
                    if (output.size() + count > limit) {
                        throw RunFailure(if (name.endsWith("png")) "invalid_image" else "http_error")
                    }
                    output.write(buffer, 0, count)
                }
                output.toByteArray()
            }
        } finally {
            http.disconnect()
            connection = null
        }
    }

    override fun onDestroy() {
        handler.removeCallbacks(watchdog)
        scope.cancel()
        if (running && !finished) finishRun(phase, "실행 중단")
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    companion object {
        private const val CHANNEL = "dashboard_refresh"
        private const val MAX_IMAGE_BYTES = 5 * 1024 * 1024
        private var handoff: PowerManager.WakeLock? = null

        /** Called from the alarm receiver; released once the service holds its own lock or finishes. */
        @Synchronized
        fun holdCpuForHandoff(context: Context) {
            val lock = handoff ?: context.applicationContext.getSystemService(PowerManager::class.java)
                .newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "einkmorning:handoff")
                .apply { setReferenceCounted(false) }
                .also { handoff = it }
            lock.acquire(30_000)
        }

        @Synchronized
        private fun releaseHandoff() {
            runCatching { if (handoff?.isHeld == true) handoff?.release() }
        }
    }
}
