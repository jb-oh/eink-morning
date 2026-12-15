package app.einkmorning

import android.app.Activity
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.BitmapFactory
import android.graphics.Color
import android.os.BatteryManager
import android.os.Bundle
import android.os.Environment
import android.os.FileObserver
import android.util.TypedValue
import android.view.GestureDetector
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.TextView
import java.io.File
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class DashboardActivity : Activity() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private val directory by lazy {
        File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_PICTURES), "dashboard")
    }
    private lateinit var image: ImageView
    private lateinit var missing: TextView
    private var resumed = false
    private var loadJob: Job? = null
    private var directoryObserver: FileObserver? = null
    private var parentObserver: FileObserver? = null
    private val batteryReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            if (resumed && intent.action == Intent.ACTION_BATTERY_CHANGED) {
                if (keepScreenOnWhilePlugged(intent.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0))) {
                    window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                } else {
                    window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                }
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // Swipe in any direction leaves the dashboard; long-press opens settings.
        val gestures = GestureDetector(this, object : GestureDetector.SimpleOnGestureListener() {
            override fun onDown(e: MotionEvent) = true

            override fun onLongPress(e: MotionEvent) {
                startActivity(Intent(this@DashboardActivity, MainActivity::class.java))
            }

            override fun onFling(e1: MotionEvent?, e2: MotionEvent, velocityX: Float, velocityY: Float): Boolean {
                val start = e1 ?: return false
                if (!isExitSwipe(e2.x - start.x, e2.y - start.y, resources.displayMetrics.density)) return false
                // Return to whatever was open before the dashboard, like swiping away the Onyx sleep screen.
                // A HOME intent is not used: other apps (e.g. Millie) can sit on top of the Onyx launcher task.
                moveTaskToBack(true)
                return true
            }
        })
        val root = FrameLayout(this).apply {
            setBackgroundColor(Color.WHITE)
            setOnTouchListener { view, event ->
                gestures.onTouchEvent(event)
                if (event.action == MotionEvent.ACTION_UP) view.performClick()
                true
            }
        }
        image = ImageView(this).apply {
            scaleType = ImageView.ScaleType.FIT_CENTER
            contentDescription = "아침 대시보드"
            visibility = View.GONE
        }
        missing = TextView(this).apply {
            text = "대시보드가 아직 없습니다. 길게 눌러 설정을 여세요"
            setTextColor(Color.BLACK)
            gravity = Gravity.CENTER
            maxLines = 1
            val padding = (16 * resources.displayMetrics.density).toInt()
            setPadding(padding, padding, padding, padding)
            setAutoSizeTextTypeUniformWithConfiguration(10, 22, 1, TypedValue.COMPLEX_UNIT_SP)
        }
        root.addView(image, FrameLayout.LayoutParams(-1, -1))
        root.addView(missing, FrameLayout.LayoutParams(-1, -1))
        setContentView(root)
        AlarmScheduler(this).schedule()
    }

    override fun onResume() {
        super.onResume()
        resumed = true
        hideSystemBars()
        // The parent watch also handles the dashboard folder being created after an empty install.
        parentObserver = object : FileObserver(directory.parentFile!!,
            CREATE or MOVED_TO or DELETE or MOVED_FROM) {
            override fun onEvent(event: Int, path: String?) {
                if (path == directory.name) runOnUiThread {
                    if (resumed) {
                        watchDirectory()
                        reloadImage()
                    }
                }
            }
        }.also { it.startWatching() }
        watchDirectory()
        registerReceiver(batteryReceiver, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        reloadImage()
    }

    private fun watchDirectory() {
        directoryObserver?.stopWatching()
        directoryObserver = object : FileObserver(directory, MOVED_TO or CLOSE_WRITE) {
            override fun onEvent(event: Int, path: String?) {
                if (isDashboardReplacement(event, path)) runOnUiThread {
                    if (resumed) reloadImage()
                }
            }
        }.also { it.startWatching() }
    }

    private fun reloadImage() {
        loadJob?.cancel()
        loadJob = scope.launch {
            val bitmap = withContext(Dispatchers.IO) {
                runCatching { BitmapFactory.decodeFile(File(directory, "dashboard.png").absolutePath) }.getOrNull()
            }
            if (resumed) {
                image.setImageBitmap(bitmap)
                image.visibility = if (bitmap == null) View.GONE else View.VISIBLE
                missing.visibility = if (bitmap == null) View.VISIBLE else View.GONE
            }
        }
    }

    override fun onPause() {
        resumed = false
        directoryObserver?.stopWatching()
        directoryObserver = null
        parentObserver?.stopWatching()
        parentObserver = null
        unregisterReceiver(batteryReceiver)
        window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        loadJob?.cancel()
        super.onPause()
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) hideSystemBars()
    }

    @Suppress("DEPRECATION")
    private fun hideSystemBars() {
        window.decorView.systemUiVisibility = View.SYSTEM_UI_FLAG_FULLSCREEN or
            View.SYSTEM_UI_FLAG_HIDE_NAVIGATION or View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY or
            View.SYSTEM_UI_FLAG_LAYOUT_STABLE or View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN or
            View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
    }

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }
}
