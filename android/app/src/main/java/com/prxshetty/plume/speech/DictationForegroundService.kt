package com.prxshetty.plume.speech

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import com.prxshetty.plume.R

/** A microphone-type foreground service for the life of a dictation. Android 14 suspends microphone input from a
 * background app: the IME's recorder stays alive while the keyboard is hidden but reads silence. The notification
 * keeps the app in the foreground (and visible to the person) for as long as any MicCapture is recording or
 * transcribing, so scrolling a page or switching apps no longer cuts the audio off.
 *
 * The keyboard, Home, the quick tile and speech requests each own a MicCapture, so [users] keeps one service for
 * all of them: it starts with the first dictation and stops when the last one finishes. */
internal class DictationForegroundService : Service() {
    override fun onCreate() {
        super.onCreate()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(CHANNEL, getString(R.string.dictation_channel), NotificationManager.IMPORTANCE_LOW)
            getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val notification = Notification.Builder(this, CHANNEL)
            .setSmallIcon(R.drawable.ic_mic)
            .setContentTitle(getString(R.string.dictation_active))
            .setContentText(getString(R.string.dictation_active_detail))
            .setOngoing(true)
            .setCategory(Notification.CATEGORY_SERVICE)
            .build()
        startForeground(NOTIFICATION_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE)
        // If Android stops the process, a dictation held by MicCapture is gone too: don't restart a silent service.
        return START_NOT_STICKY
    }

    override fun onBind(intent: Intent?): IBinder? = null

    internal companion object {
        private const val CHANNEL = "hex_dictation"
        private const val NOTIFICATION_ID = 1
        private var users = 0

        /** Called when a MicCapture starts a dictation. A failed start from the background leaves the microphone
         * suspended, but must not break the dictation itself. */
        @Synchronized fun acquire(context: Context) {
            if (users++ > 0) return
            runCatching { context.startForegroundService(Intent(context, DictationForegroundService::class.java)) }
        }

        /** Called when a MicCapture has no dictation left. */
        @Synchronized fun release(context: Context) {
            if (users == 0) return
            if (--users == 0) runCatching { context.stopService(Intent(context, DictationForegroundService::class.java)) }
        }
    }
}
