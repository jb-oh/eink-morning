package app.einkmorning

import android.Manifest
import android.app.TimePickerDialog
import android.app.admin.DevicePolicyManager
import android.content.Intent
import android.content.SharedPreferences
import android.content.pm.PackageManager
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.Alignment
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Box
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.time.Instant
import java.time.LocalTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter

class MainActivity : ComponentActivity() {
    private var status by mutableStateOf(RunStatus())
    private var configuredTime by mutableStateOf(LocalTime.of(7, 0))
    private var adminActive by mutableStateOf(false)
    private var storageGranted by mutableStateOf(false)
    private var refreshing by mutableStateOf(false)
    private var redrawResult by mutableStateOf("")
    private var checking by mutableStateOf(false)
    private var refreshStartedFrom = 0L
    private val store by lazy { RunStore(this) }
    private val preferences by lazy { getSharedPreferences("dashboard", MODE_PRIVATE) }
    private val preferenceListener = SharedPreferences.OnSharedPreferenceChangeListener { _, _ -> refreshStatus() }
    private val storagePermission = registerForActivityResult(ActivityResultContracts.RequestPermission()) { refreshStatus() }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        preferences.registerOnSharedPreferenceChangeListener(preferenceListener)
        AlarmScheduler(this).schedule()
        refreshStatus()
        setContent {
            MaterialTheme(colorScheme = lightColorScheme(
                primary = Color.Black, onPrimary = Color.White,
                background = Color.White, onBackground = Color.Black,
                surface = Color.White, onSurface = Color.Black,
            )) {
                SettingsScreen(
                    status = status,
                    configuredTime = configuredTime,
                    adminActive = adminActive,
                    storageGranted = storageGranted,
                    refreshing = refreshing,
                    redrawResult = redrawResult,
                    checking = checking,
                    onClose = { finish() },
                    onRefresh = {
                        refreshing = true
                        refreshStartedFrom = status.time
                        startForegroundService(Intent(this@MainActivity, RefreshService::class.java))
                    },
                    onChangeTime = { showTimePicker() },
                    onCheckRedraw = { checkRedraw() },
                    onEnableAdmin = {
                        startActivity(Intent(DevicePolicyManager.ACTION_ADD_DEVICE_ADMIN)
                            .putExtra(DevicePolicyManager.EXTRA_DEVICE_ADMIN, DashboardAdminReceiver.component(this@MainActivity))
                            .putExtra(DevicePolicyManager.EXTRA_ADD_EXPLANATION, "갱신 후 화면을 잠가 대기 화면을 새로 그립니다"))
                    },
                    onGrantStorage = { storagePermission.launch(Manifest.permission.WRITE_EXTERNAL_STORAGE) },
                )
            }
        }
        if (savedInstanceState == null && !storageGranted) {
            storagePermission.launch(Manifest.permission.WRITE_EXTERNAL_STORAGE)
        }
    }

    override fun onResume() {
        super.onResume()
        refreshStatus()
    }

    private fun refreshStatus() {
        status = store.status()
        if (refreshing && status.time != refreshStartedFrom) refreshing = false
        configuredTime = store.configuredTime()
        redrawResult = store.redrawResult()
        adminActive = getSystemService(DevicePolicyManager::class.java)
            .isAdminActive(DashboardAdminReceiver.component(this))
        storageGranted = checkSelfPermission(Manifest.permission.WRITE_EXTERNAL_STORAGE) == PackageManager.PERMISSION_GRANTED
    }

    private fun checkRedraw() {
        if (checking) return
        checking = true
        val app = applicationContext
        Thread {
            val outcome = AdbRedraw.check(app)
            store.saveRedrawResult(outcome)
            runOnUiThread {
                checking = false
                refreshStatus()
            }
        }.start()
    }

    private fun showTimePicker() {
        TimePickerDialog(this, { _, hour, minute ->
            store.setTime(LocalTime.of(hour, minute))
            AlarmScheduler(this).schedule()
            refreshStatus()
        }, configuredTime.hour, configuredTime.minute, true).apply {
            setTitle("갱신 시간")
            window?.setWindowAnimations(0)
            show()
        }
    }

    override fun onDestroy() {
        preferences.unregisterOnSharedPreferenceChangeListener(preferenceListener)
        super.onDestroy()
    }
}

private val Gray = Color(0xFF555555)

@Composable
private fun SettingsScreen(
    status: RunStatus,
    configuredTime: LocalTime,
    adminActive: Boolean,
    storageGranted: Boolean,
    refreshing: Boolean,
    redrawResult: String,
    checking: Boolean,
    onClose: () -> Unit,
    onRefresh: () -> Unit,
    onChangeTime: () -> Unit,
    onCheckRedraw: () -> Unit,
    onEnableAdmin: () -> Unit,
    onGrantStorage: () -> Unit,
) {
    Column(Modifier.fillMaxSize().background(Color.White).verticalScroll(rememberScrollState())
        .padding(horizontal = 28.dp, vertical = 12.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text("아침 대시보드", fontSize = 26.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
            Text("닫기", fontSize = 18.sp, modifier = Modifier.tap(onClick = onClose).padding(start = 16.dp, top = 8.dp, bottom = 8.dp))
        }

        Spacer(Modifier.height(18.dp))
        Caption("마지막 갱신")
        Spacer(Modifier.height(6.dp))
        Text(if (status.time == 0L) "아직 없음" else formatTime(status.time), fontSize = 30.sp, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(4.dp))
        Text(resultLabel(status.result) + if (status.metaDate.isEmpty()) "" else " · ${status.metaDate} 게시분",
            fontSize = 18.sp)
        if (status.result !in setOf("", "updated", "unchanged") && status.note.isNotEmpty()) {
            Text(status.note, fontSize = 15.sp, color = Gray, lineHeight = 20.sp, maxLines = 2)
        }

        Spacer(Modifier.height(20.dp))
        Rule()
        SettingRow("매일 갱신", configuredTime.format(DateTimeFormatter.ofPattern("HH:mm")), "변경", onChangeTime)
        Rule()
        SettingRow("다음 갱신", if (status.nextTime == 0L) "예약 없음" else formatTime(status.nextTime))
        Rule()
        SettingRow("저장소 권한", if (storageGranted) "허용됨" else "필요", if (storageGranted) null else "허용",
            if (storageGranted) null else onGrantStorage)
        Rule()
        SettingRow("기기 관리자", if (adminActive) "켜짐" else "꺼짐", if (adminActive) null else "켜기",
            if (adminActive) null else onEnableAdmin)
        Rule()
        SettingRow("잠금화면 다시 그리기", if (checking) "확인 중…" else redrawLabel(redrawResult),
            if (checking) null else "확인", if (checking) null else onCheckRedraw)
        Rule()

        Spacer(Modifier.height(16.dp))
        Box(Modifier.fillMaxWidth().background(if (refreshing) Color.White else Color.Black)
            .border(2.dp, Color.Black).tap(enabled = !refreshing, onClick = onRefresh)
            .padding(vertical = 18.dp), contentAlignment = Alignment.Center) {
            Text(if (refreshing) "갱신 중…" else "지금 갱신", fontSize = 22.sp, fontWeight = FontWeight.Bold,
                color = if (refreshing) Color.Black else Color.White)
        }
        Spacer(Modifier.height(14.dp))
        Text("대시보드에서 길게 누르면 이 화면, 밀면 이전 화면", fontSize = 14.sp, color = Gray,
            modifier = Modifier.fillMaxWidth(), textAlign = TextAlign.Center)
    }
}

@Composable
private fun Caption(text: String) = Text(text, fontSize = 15.sp, color = Gray)

@Composable
private fun Rule() = Box(Modifier.fillMaxWidth().height(1.dp).background(Color.Black))

@Composable
private fun SettingRow(label: String, value: String, action: String? = null, onClick: (() -> Unit)? = null) {
    Row(Modifier.fillMaxWidth().tap(enabled = onClick != null) { onClick?.invoke() }.padding(vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically) {
        Text(label, fontSize = 18.sp, color = Gray, modifier = Modifier.weight(1f))
        Text(value, fontSize = 20.sp, fontWeight = FontWeight.Bold)
        if (action != null) {
            Text(action, fontSize = 16.sp, modifier = Modifier.padding(start = 14.dp)
                .border(1.dp, Color.Black).padding(horizontal = 10.dp, vertical = 4.dp))
        }
    }
}

// No ripple: e-ink redraws every animation frame.
private fun Modifier.tap(enabled: Boolean = true, onClick: () -> Unit) =
    clickable(enabled = enabled, interactionSource = null, indication = null, role = Role.Button, onClick = onClick)

private fun formatTime(epochMillis: Long): String = if (epochMillis == 0L) "없음" else
    DateTimeFormatter.ofPattern("M월 d일 HH:mm").withZone(ZoneId.systemDefault())
        .format(Instant.ofEpochMilli(epochMillis))

private fun resultLabel(result: String): String = when (result) {
    "updated" -> "갱신 완료"
    "unchanged" -> "변경 없음"
    "stale" -> "이전 게시일 이미지, 재시도 예정"
    "no_network" -> "인터넷 연결 실패"
    "http_error" -> "다운로드 실패"
    "invalid_image" -> "이미지 검증 실패"
    "write_error" -> "이미지 저장 실패"
    "timeout" -> "시간 초과"
    else -> "실행 기록 없음"
}
