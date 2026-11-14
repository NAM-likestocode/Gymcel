package app.gymcel

import android.Manifest
import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.AudioAttributes
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import app.gymcel.domain.AppState

/**
 * Wakes the user when a rest timer ends while the app is in the background or the screen is off.
 * The alarm is derived from persisted state, so it is re-armed after a process restart and simply
 * dropped if the rest timer was skipped/adjusted in the meantime.
 */
object RestAlarm {
    private const val CHANNEL = "rest"
    private const val NOTIF_ID = 1

    fun createChannel(ctx: Context) {
        val ch = NotificationChannel(CHANNEL, "Rest timer", NotificationManager.IMPORTANCE_HIGH).apply {
            description = "Tells you when it’s time for the next set."
            enableVibration(true)
            vibrationPattern = longArrayOf(0, 300, 150, 300)
        }
        ctx.getSystemService(NotificationManager::class.java).createNotificationChannel(ch)
    }

    private fun pending(ctx: Context) = PendingIntent.getBroadcast(
        ctx, 0, Intent(ctx, RestAlarmReceiver::class.java), PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
    )

    fun sync(ctx: Context, s: AppState) {
        val am = ctx.getSystemService(AlarmManager::class.java) ?: return
        val r = s.session.rest
        val pi = pending(ctx)
        if (r == null || r.done || r.end <= System.currentTimeMillis()) {
            am.cancel(pi)
            return
        }
        try {
            if (Build.VERSION.SDK_INT < 31 || am.canScheduleExactAlarms()) am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, r.end, pi)
            else am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, r.end, pi)
        } catch (e: SecurityException) {
            Log.w("Gymcel", "Exact alarm refused, falling back", e)
            am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, r.end, pi)
        }
    }

    fun notify(ctx: Context, s: AppState) {
        if (Build.VERSION.SDK_INT >= 33 && ContextCompat.checkSelfPermission(ctx, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
            buzz(ctx)
            return
        }
        val next = app.gymcel.domain.Logic.nextUp(s.session.active) ?: "All sets logged"
        val open = PendingIntent.getActivity(
            ctx, 0, Intent(ctx, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val n = NotificationCompat.Builder(ctx, CHANNEL)
            .setSmallIcon(R.drawable.ph_timer)
            .setContentTitle("Rest over")
            .setContentText("Next: $next")
            .setColor(0xFF9184D9.toInt())
            .setCategory(NotificationCompat.CATEGORY_ALARM)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setAutoCancel(true)
            .setTimeoutAfter(5 * 60_000)
            .setContentIntent(open)
            .build()
        try {
            NotificationManagerCompat.from(ctx).notify(NOTIF_ID, n)
        } catch (e: SecurityException) {
            buzz(ctx)
        }
    }

    fun dismiss(ctx: Context) = NotificationManagerCompat.from(ctx).cancel(NOTIF_ID)

    fun buzz(ctx: Context) {
        val v: Vibrator? = if (Build.VERSION.SDK_INT >= 31) ctx.getSystemService(VibratorManager::class.java)?.defaultVibrator
        else @Suppress("DEPRECATION") ctx.getSystemService(Vibrator::class.java)
        if (v?.hasVibrator() != true) return
        val attrs = AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ALARM).build()
        @Suppress("DEPRECATION")
        v.vibrate(VibrationEffect.createWaveform(longArrayOf(0, 250, 120, 250), -1), attrs)
    }
}

class RestAlarmReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val app = context.applicationContext as GymcelApp
        if (app.isForeground()) return // the in-app timer card handles it
        val s = app.store.state
        val r = s.session.rest ?: return
        if (System.currentTimeMillis() < r.end - 1500) {
            RestAlarm.sync(context, s) // stale alarm from an earlier timer; re-arm for the current one
            return
        }
        RestAlarm.notify(context, s)
    }
}
