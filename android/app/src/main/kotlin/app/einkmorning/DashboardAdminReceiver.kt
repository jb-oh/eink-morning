package app.einkmorning

import android.app.admin.DeviceAdminReceiver
import android.content.ComponentName
import android.content.Context

class DashboardAdminReceiver : DeviceAdminReceiver() {
    companion object {
        fun component(context: Context) = ComponentName(context, DashboardAdminReceiver::class.java)
    }
}
