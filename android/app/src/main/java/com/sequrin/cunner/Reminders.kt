package com.sequrin.cunner

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.Worker
import androidx.work.WorkerParameters
import java.time.LocalDate
import java.util.concurrent.TimeUnit

/** An optional daily check: two days before the predicted period, one notification. Runs on the phone; nothing is
 *  sent anywhere. Off by default. */
object Reminders {
    private const val CHANNEL = "period"

    fun schedule(context: Context, on: Boolean) {
        val wm = WorkManager.getInstance(context)
        if (!on) { wm.cancelUniqueWork("reminder"); return }
        wm.enqueueUniquePeriodicWork("reminder", ExistingPeriodicWorkPolicy.KEEP,
            PeriodicWorkRequestBuilder<ReminderWorker>(1, TimeUnit.DAYS).build())
    }

    fun notifyIfDue(context: Context, store: Store, today: LocalDate = LocalDate.now()) {
        val days = store.cycles(today).daysToNextPeriod ?: return
        if (days != 2) return
        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        nm.createNotificationChannel(NotificationChannel(CHANNEL, "Period reminders", NotificationManager.IMPORTANCE_DEFAULT))
        if (context.checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) return
        val open = PendingIntent.getActivity(context, 0, Intent(context, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
        NotificationManagerCompat.from(context).notify(1, NotificationCompat.Builder(context, CHANNEL)
            .setSmallIcon(R.drawable.ic_launcher_foreground).setContentTitle("Period expected in 2 days")
            .setContentText("Based on your last cycles.").setContentIntent(open).setAutoCancel(true).build())
    }
}

class ReminderWorker(context: Context, params: WorkerParameters) : Worker(context, params) {
    override fun doWork(): Result {
        Reminders.notifyIfDue(applicationContext, (applicationContext as CunnerApp).store)
        return Result.success()
    }
}
