package com.nmr.instafinder.work

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.ForegroundInfo
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.OutOfQuotaPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import com.nmr.instafinder.MainActivity
import com.nmr.instafinder.R
import com.nmr.instafinder.data.Prefs
import com.nmr.instafinder.data.Store
import java.util.concurrent.TimeUnit

/** Runs one search with a progress notification, so it keeps going while the app is closed. */
class FindWorker(ctx: Context, params: WorkerParameters) : CoroutineWorker(ctx, params) {
    override suspend fun getForegroundInfo(): ForegroundInfo = Notify.foreground(applicationContext, RunState.flow.value)

    override suspend fun doWork(): Result {
        val id = inputData.getString("searchId") ?: return Result.success()
        runCatching { setForeground(Notify.foreground(applicationContext, RunState.flow.value)) }
        var lastTick = 0L
        val found = runCatching {
            Finder.run(applicationContext, id) { prog ->
                val now = System.currentTimeMillis()
                if (now - lastTick > 1500) {
                    lastTick = now
                    Notify.progress(applicationContext, prog)
                }
            }
        }.getOrElse {
            RunState.log("⚠️ Run failed: ${it.message}")
            0
        }
        if (found > 0) Notify.done(applicationContext, RunState.flow.value)
        return Result.success()
    }
}

object Runner {
    fun runNow(ctx: Context, searchId: String) {
        val req = OneTimeWorkRequestBuilder<FindWorker>()
            .setInputData(workDataOf("searchId" to searchId))
            .setExpedited(OutOfQuotaPolicy.RUN_AS_NON_EXPEDITED_WORK_REQUEST)
            .build()
        WorkManager.getInstance(ctx).enqueueUniqueWork("run-now", ExistingWorkPolicy.KEEP, req)
    }

    fun stop() {
        RunState.stop.set(true)
    }

    /** (Re)creates the background schedules of all searches that have one. */
    fun applySchedules(ctx: Context) {
        Thread { runCatching { applySchedulesNow(ctx.applicationContext) } }.start()
    }

    private fun applySchedulesNow(ctx: Context) {
        val wm = WorkManager.getInstance(ctx)
        val prefs = Prefs(ctx)
        val searches = Store(ctx).searches()
        val keep = mutableSetOf<String>()
        for (s in searches.filter { it.scheduleHours > 0 }) {
            val name = "sched-${s.id}-${s.scheduleHours}-${if (prefs.wifiOnly) "w" else "a"}"
            keep += name
            val req = PeriodicWorkRequestBuilder<FindWorker>(s.scheduleHours.toLong(), TimeUnit.HOURS)
                .setInputData(workDataOf("searchId" to s.id))
                .setInitialDelay(s.scheduleHours.toLong(), TimeUnit.HOURS)
                .setConstraints(
                    Constraints.Builder()
                        .setRequiredNetworkType(if (prefs.wifiOnly) NetworkType.UNMETERED else NetworkType.CONNECTED)
                        .setRequiresBatteryNotLow(true)
                        .build()
                )
                .addTag("schedule")
                .addTag(name)
                .build()
            wm.enqueueUniquePeriodicWork(name, ExistingPeriodicWorkPolicy.KEEP, req)
        }
        // Cancel schedules that were removed or changed.
        runCatching {
            wm.getWorkInfosByTag("schedule").get().forEach { info ->
                val names = info.tags.filter { it.startsWith("sched-") }
                if (names.isNotEmpty() && names.none { it in keep }) wm.cancelWorkById(info.id)
            }
        }
        searches.forEach { s ->
            if (s.scheduleHours == 0) listOf("w", "a").forEach { w ->
                listOf(6, 12, 24, 48).forEach { h -> wm.cancelUniqueWork("sched-${s.id}-$h-$w") }
            }
        }
    }
}

object Notify {
    private const val CH_RUN = "run"
    private const val CH_DONE = "done"
    private const val ID_RUN = 10
    private const val ID_DONE = 11

    fun ensureChannels(ctx: Context) {
        val nm = ctx.getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(NotificationChannel(CH_RUN, "Search progress", NotificationManager.IMPORTANCE_LOW))
        nm.createNotificationChannel(NotificationChannel(CH_DONE, "New matches", NotificationManager.IMPORTANCE_DEFAULT))
    }

    private fun openApp(ctx: Context) = PendingIntent.getActivity(
        ctx, 0, Intent(ctx, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
    )

    private fun build(ctx: Context, p: RunProgress): Notification {
        ensureChannels(ctx)
        val text = "${p.found}/${p.wanted} found · ${p.checked} checked"
        return NotificationCompat.Builder(ctx, CH_RUN)
            .setSmallIcon(R.drawable.ic_notif)
            .setContentTitle(p.searchName.ifBlank { "Insta Finder" } + " — " + p.phase.ifBlank { "starting…" })
            .setContentText(text)
            .setProgress(maxOf(p.wanted, 1), p.found, p.checked == 0 && p.found == 0)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setContentIntent(openApp(ctx))
            .build()
    }

    fun foreground(ctx: Context, p: RunProgress): ForegroundInfo {
        val n = build(ctx, p)
        return if (Build.VERSION.SDK_INT >= 29) ForegroundInfo(ID_RUN, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
        else ForegroundInfo(ID_RUN, n)
    }

    private fun allowed(ctx: Context) = Build.VERSION.SDK_INT < 33 ||
        ContextCompat.checkSelfPermission(ctx, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED

    fun progress(ctx: Context, p: RunProgress) {
        if (!allowed(ctx) || !p.running) return
        runCatching { NotificationManagerCompat.from(ctx).notify(ID_RUN, build(ctx, p)) }
    }

    fun done(ctx: Context, p: RunProgress) {
        if (!allowed(ctx)) return
        ensureChannels(ctx)
        val n = NotificationCompat.Builder(ctx, CH_DONE)
            .setSmallIcon(R.drawable.ic_notif)
            .setContentTitle("${p.found} new account${if (p.found == 1) "" else "s"} found")
            .setContentText(p.searchName)
            .setContentIntent(openApp(ctx))
            .setAutoCancel(true)
            .build()
        runCatching { NotificationManagerCompat.from(ctx).notify(ID_DONE, n) }
    }
}
