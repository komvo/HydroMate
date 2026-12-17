package com.hydromate.mobile

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import com.google.firebase.messaging.FirebaseMessaging
import com.google.firebase.messaging.FirebaseMessagingService
import com.google.firebase.messaging.RemoteMessage

/**
 * D87 (RF-21): alerts as push notifications through Firebase Cloud Messaging. Works only when
 * the build had app/google-services.json (BuildConfig.FIREBASE_CONFIGURED) and the server has its
 * service account; otherwise alerts are still listed in the app and nothing pretends to be pushed.
 */
object Push {
    const val CHANNEL = "alerts"
    const val EXTRA_OPEN_ALERTS = "open_alerts"
    private const val PREFS = "push"

    val configured get() = BuildConfig.FIREBASE_CONFIGURED

    fun createChannel(context: Context) {
        if (Build.VERSION.SDK_INT < 26) return
        val manager = context.getSystemService(NotificationManager::class.java)
        manager.createNotificationChannel(NotificationChannel(CHANNEL, "Alertas de la torre", NotificationManager.IMPORTANCE_HIGH).apply {
            description = "Rangos fuera de límite, nivel bajo, fallas y torre sin conexión."
        })
    }

    fun permitted(context: Context) = Build.VERSION.SDK_INT < 33 ||
        context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED

    /** Gets the phone's FCM token (async). Null when this build has no Firebase configuration. */
    fun token(done: (String?, Throwable?) -> Unit) {
        if (!configured) { done(null, IllegalStateException("Esta versión de la app no tiene Firebase configurado.")); return }
        runCatching { FirebaseMessaging.getInstance().token }.fold(
            onSuccess = { task -> task.addOnCompleteListener { if (it.isSuccessful) done(it.result, null) else done(null, it.exception) } },
            onFailure = { done(null, it) })
    }

    fun saved(context: Context): String? = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString("token", null)
    fun registeredFor(context: Context): String? = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString("registered_for", null)
    fun remember(context: Context, token: String?, registeredFor: String?) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString("token", token)
            .putString("registered_for", registeredFor).apply()
    }

    fun show(context: Context, title: String, body: String, tag: String?) {
        if (!permitted(context)) return
        createChannel(context)
        val open = PendingIntent.getActivity(context, 0, Intent(context, MainActivity::class.java)
            .putExtra(EXTRA_OPEN_ALERTS, true).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        @Suppress("DEPRECATION")
        val builder = if (Build.VERSION.SDK_INT >= 26) android.app.Notification.Builder(context, CHANNEL) else android.app.Notification.Builder(context)
        val notification = builder.setSmallIcon(R.drawable.ic_notification).setContentTitle(title).setContentText(body)
            .setStyle(android.app.Notification.BigTextStyle().bigText(body)).setAutoCancel(true).setContentIntent(open).build()
        context.getSystemService(NotificationManager::class.java).notify(tag, 0, notification)
    }
}

/** Receives FCM messages while the app is open (in background Android shows them by itself). */
class HydroMessagingService : FirebaseMessagingService() {
    override fun onMessageReceived(message: RemoteMessage) {
        val n = message.notification ?: return
        Push.show(this, n.title ?: "HydroMate", n.body.orEmpty(), message.data["alert_id"]?.let { "alert-$it" })
    }

    override fun onNewToken(token: String) {
        // The next time the app opens with a session it registers the new token (MainActivity.syncPush).
        Push.remember(this, token, null)
    }
}
