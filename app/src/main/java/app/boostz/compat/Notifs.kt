package app.boostz.compat

import android.content.Context
import androidx.core.app.NotificationChannelCompat
import androidx.core.app.NotificationManagerCompat

/** Canaux de notification : obligatoires depuis Android 8, inexistants avant (sans effet). */
object Notifs {
    fun channel(context: Context, id: String, name: String, importance: Int) {
        NotificationManagerCompat.from(context).createNotificationChannel(
            NotificationChannelCompat.Builder(id, importance).setName(name).build()
        )
    }
}
