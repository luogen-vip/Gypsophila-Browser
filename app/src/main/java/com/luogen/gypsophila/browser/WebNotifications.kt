package com.luogen.gypsophila.browser

import android.Manifest
import android.app.Activity
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.content.ContextCompat
import com.luogen.gypsophila.MainActivity
import com.luogen.gypsophila.R
import org.mozilla.geckoview.WebNotification

/** 把网页 Notification 落到 Android 通知栏；点击后回传给网页。 */
object WebNotifications {
    private const val CHANNEL_ID = "gypsophila_web"
    private val active = mutableMapOf<String, WebNotification>()

    private fun key(n: WebNotification): String =
        n.tag?.takeIf { it.isNotBlank() } ?: n.origin?.takeIf { it.isNotBlank() } ?: n.title.orEmpty()

    fun show(activity: Activity, n: WebNotification) {
        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(activity, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) return
        val manager = activity.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        manager.createNotificationChannel(
            NotificationChannel(CHANNEL_ID, "网页通知", NotificationManager.IMPORTANCE_DEFAULT).apply {
                description = "来自网页的通知"
            }
        )
        val k = key(n)
        active[k] = n
        val intent = Intent(activity, MainActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP)
            putExtra("web_notification_tag", k)
        }
        val pending = PendingIntent.getActivity(
            activity, k.hashCode(), intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val text = n.text?.takeIf { it.isNotBlank() }
        val builder = Notification.Builder(activity, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(n.title?.takeIf { it.isNotBlank() } ?: "网页通知")
            .setContentIntent(pending)
            .setAutoCancel(true)
        if (text != null) builder.setContentText(text)
        if (n.origin != null) builder.setSubText(n.origin)
        manager.notify(k.hashCode(), builder.build())
    }

    fun close(activity: Activity, n: WebNotification) {
        val k = key(n)
        active.remove(k)
        (activity.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager).cancel(k.hashCode())
    }

    fun click(activity: Activity, tag: String?) {
        val n = tag?.let { active.remove(it) } ?: return
        runCatching { n.click() }
    }
}
