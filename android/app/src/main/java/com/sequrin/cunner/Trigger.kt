package com.sequrin.cunner

import android.content.Context
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.view.KeyEvent
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.Data
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import java.util.concurrent.TimeUnit

/** The volume-button trigger: PRESSES presses of either volume key within WINDOW_MS, while the app is open.
 *  The screen does not change. The phone vibrates once (long, short, short) and the request is queued. */
class Trigger(private val context: Context, private val store: Store) {
    private val presses = ArrayDeque<Long>()

    /** Handles a key event from the activity. Returns true when the event was consumed. Volume keys are always
     *  consumed while the app is open: pressing them does nothing visible, which is the point. */
    fun onKey(event: KeyEvent): Boolean {
        if (event.keyCode != KeyEvent.KEYCODE_VOLUME_UP && event.keyCode != KeyEvent.KEYCODE_VOLUME_DOWN) return false
        if (event.action != KeyEvent.ACTION_DOWN || event.repeatCount > 0) return true
        val now = System.currentTimeMillis()
        presses.addLast(now)
        while (presses.isNotEmpty() && now - presses.first() > WINDOW_MS) presses.removeFirst()
        if (presses.size >= PRESSES) {
            presses.clear()
            fire()
        }
        return true
    }

    /** Vibrates and queues the trigger. Also used by the "Test call" button (test = true). */
    fun fire(test: Boolean = false) {
        vibrate(context)
        enqueue(context, store, test)
    }

    companion object {
        const val PRESSES = 5
        const val WINDOW_MS = 3_000L

        fun vibrate(context: Context) {
            val v: Vibrator = if (Build.VERSION.SDK_INT >= 31)
                (context.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as VibratorManager).defaultVibrator
            else @Suppress("DEPRECATION") context.getSystemService(Context.VIBRATOR_SERVICE) as Vibrator
            v.vibrate(VibrationEffect.createWaveform(longArrayOf(0, 450, 150, 120, 150, 120), -1))
        }

        /** The request goes out as soon as there is a network, and is retried with backoff until it is accepted or
         *  refused for good. A real trigger replaces any queued one; a test is kept separate. */
        fun enqueue(context: Context, store: Store, test: Boolean) {
            val contacts = store.contacts
            if (contacts.isEmpty()) return
            val req = OneTimeWorkRequestBuilder<TriggerWorker>()
                .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
                .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 15, TimeUnit.SECONDS)
                .setInputData(Data.Builder().putBoolean("test", test).build())
                .build()  // not expedited: below Android 12 that needs a foreground service and a notification
            WorkManager.getInstance(context).enqueueUniqueWork(if (test) "test-call" else "trigger", ExistingWorkPolicy.REPLACE, req)
        }
    }
}

/** Sends the trigger (Api.trigger). Retries on connection failure; stops on a refusal that retrying cannot fix. */
class TriggerWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val store = (applicationContext as CunnerApp).store
        val test = inputData.getBoolean("test", false)
        val contacts = if (test) store.contacts.take(1) else store.contacts  // a test rings the first contact only, so only that one leaves the phone
        if (contacts.isEmpty()) return Result.failure()
        return try {
            Api.trigger(applicationContext, store, store.holderName.trim(), contacts, test)
            Result.success()
        } catch (e: ApiException) {
            when {
                e.status == 0 && runAttemptCount < 20 -> Result.retry()        // no connection: try again
                e.status == 401 && runAttemptCount < 3 -> Result.retry()       // install credential gone: re-register
                e.status >= 500 && runAttemptCount < 10 -> Result.retry()
                else -> Result.failure()                                        // 400s: refused, retrying will not help
            }
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            // Play Integrity hiccups (no Play services yet, network, throttling) and anything else unexpected
            if (runAttemptCount < 10) Result.retry() else Result.failure()
        }
    }
}
