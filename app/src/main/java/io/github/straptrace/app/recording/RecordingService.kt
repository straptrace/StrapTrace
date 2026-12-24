package io.github.straptrace.app.recording

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.drawable.Icon
import android.os.IBinder
import android.os.PowerManager
import androidx.core.app.ServiceCompat
import io.github.straptrace.app.MainActivity
import io.github.straptrace.app.R
import io.github.straptrace.app.StrapTraceApp
import io.github.straptrace.app.core.RecordingLength

/** Keeps the process, Bluetooth and CPU alive while recording with the screen off. */
class RecordingService : Service() {
    private var wakeLock: PowerManager.WakeLock? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val hub = (application as StrapTraceApp).hub
        if (intent?.action == ACTION_STOP) {
            if (hub.isRecording) hub.stopRecording() else stopSelf()
            return START_NOT_STICKY
        }
        ServiceCompat.startForeground(
            this, NOTIFICATION_ID, notification(), ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE,
        )
        if (wakeLock == null) {
            wakeLock = getSystemService(PowerManager::class.java)
                .newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "StrapTrace:recording")
                .apply { acquire(RecordingLength.MAX_MS + 60_000) }
        }
        // A restarted process cannot resume the Bluetooth stream; the saved data is recovered on next launch.
        return START_NOT_STICKY
    }

    override fun onDestroy() {
        wakeLock?.takeIf { it.isHeld }?.release()
        wakeLock = null
        super.onDestroy()
    }

    private fun notification(): Notification {
        getSystemService(NotificationManager::class.java).createNotificationChannel(
            NotificationChannel(CHANNEL_ID, "Recording", NotificationManager.IMPORTANCE_LOW)
        )
        val open = PendingIntent.getActivity(
            this, 0, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE,
        )
        val stop = PendingIntent.getService(
            this, 1, Intent(this, RecordingService::class.java).setAction(ACTION_STOP), PendingIntent.FLAG_IMMUTABLE,
        )
        return Notification.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_ecg)
            .setContentTitle("Recording ECG")
            .setContentText("Tap to view the live signal")
            .setContentIntent(open)
            .setOngoing(true)
            .setUsesChronometer(true)
            .setForegroundServiceBehavior(Notification.FOREGROUND_SERVICE_IMMEDIATE)
            .addAction(Notification.Action.Builder(null as Icon?, "Stop", stop).build())
            .build()
    }

    private companion object {
        const val ACTION_STOP = "io.github.straptrace.app.STOP"
        const val CHANNEL_ID = "recording"
        const val NOTIFICATION_ID = 1
    }
}
