package app.einkmorning

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import java.time.ZonedDateTime

class AlarmScheduler(private val context: Context) {
    fun schedule(): NextTrigger {
        val store = RunStore(context)
        val next = nextTriggerTime(ZonedDateTime.now(), store.configuredTime(), store.attempt())
        val alarm = PendingIntent.getBroadcast(
            context, 1, Intent(context, AlarmReceiver::class.java).putExtra("retry_number", next.retryNumber),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val show = PendingIntent.getActivity(
            context, 2, Intent(context, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        context.getSystemService(AlarmManager::class.java)
            .setAlarmClock(AlarmManager.AlarmClockInfo(next.time.toEpochMilli(), show), alarm)
        store.saveNext(next)
        return next
    }
}

class AlarmReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        // The alarm's own wake lock ends when onReceive returns. Hold the CPU until the service takes over,
        // or a dozing device suspends before the service starts (seen on the Poke: 5 min late).
        RefreshService.holdCpuForHandoff(context)
        context.startForegroundService(
            Intent(context, RefreshService::class.java)
                .putExtra("retry_number", intent.getIntExtra("retry_number", 0)),
        )
    }
}

class RescheduleReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        when (intent.action) {
            Intent.ACTION_BOOT_COMPLETED, Intent.ACTION_MY_PACKAGE_REPLACED,
            Intent.ACTION_TIME_CHANGED, Intent.ACTION_TIMEZONE_CHANGED -> AlarmScheduler(context).schedule()
        }
    }
}
