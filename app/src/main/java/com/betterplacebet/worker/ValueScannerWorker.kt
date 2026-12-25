package com.betterplacebet.worker

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.Data
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.betterplacebet.MainActivity
import com.betterplacebet.data.local.SecurePreferencesManager
import com.betterplacebet.data.repository.ScannerRepository
import com.betterplacebet.domain.model.MarketFilter
import com.betterplacebet.domain.model.SportType
import com.betterplacebet.domain.model.TimeHorizonFilter
import java.util.concurrent.TimeUnit

class ValueScannerWorker(
    appContext: Context,
    workerParams: WorkerParameters,
    private val prefs: SecurePreferencesManager,
    private val scannerRepository: ScannerRepository
) : CoroutineWorker(appContext, workerParams) {

    override suspend fun doWork(): Result {
        val settings = prefs.settings.value
        if (!settings.backgroundScanEnabled) return Result.success()
        if (settings.oddsApiKey.isBlank()) return Result.success()

        // Quota Guard: pause background polling automatically if monthly requests drop below 15
        val remaining = prefs.quotaStatus.value.remaining
        if (remaining != null && remaining < 15) {
            return Result.success()
        }

        val alerts = runCatching {
            scannerRepository.scanPinnedSportForAlerts(
                sport = settings.backgroundScanSport,
                minEvPercent = settings.backgroundScanMinEvPercent
            )
        }.getOrDefault(emptyList())

        if (alerts.isNotEmpty()) {
            postValueAlertNotification(
                title = "BetterPlaceBet · ${alerts.size} +EV / Arb Signal${if (alerts.size > 1) "s" else ""}",
                lines = alerts.take(4)
            )
        }
        return Result.success()
    }

    private fun postValueAlertNotification(title: String, lines: List<String>) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(applicationContext, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            return
        }

        val manager = applicationContext.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val channel = NotificationChannel(
            CHANNEL_ID,
            "BetterPlaceBet +EV & Arb Alerts",
            NotificationManager.IMPORTANCE_HIGH
        ).apply {
            description = "Alerts when high +EV discrepancies or Polymarket arbitrages appear on your pinned sport."
        }
        manager.createNotificationChannel(channel)

        val launchIntent = Intent(applicationContext, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val pendingIntent = PendingIntent.getActivity(
            applicationContext,
            1001,
            launchIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val inboxStyle = NotificationCompat.InboxStyle().setBigContentTitle(title)
        lines.forEach { inboxStyle.addLine(it) }

        val notification = NotificationCompat.Builder(applicationContext, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.stat_notify_more)
            .setContentTitle(title)
            .setContentText(lines.first())
            .setStyle(inboxStyle)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setAutoCancel(true)
            .setContentIntent(pendingIntent)
            .build()

        runCatching {
            NotificationManagerCompat.from(applicationContext).notify(NOTIFICATION_ID, notification)
        }
    }

    companion object {
        const val WORK_NAME = "betterplacebet_pinned_sport_scanner"
        private const val CHANNEL_ID = "bpb_ev_alerts_channel"
        private const val NOTIFICATION_ID = 4201
    }
}

class PreKickoffClvWorker(
    appContext: Context,
    workerParams: WorkerParameters,
    private val prefs: SecurePreferencesManager,
    private val scannerRepository: ScannerRepository
) : CoroutineWorker(appContext, workerParams) {

    override suspend fun doWork(): Result {
        val settings = prefs.settings.value
        if (settings.oddsApiKey.isBlank()) return Result.success()

        // Quota Guard: preserve monthly quota if < 15 requests left
        val remaining = prefs.quotaStatus.value.remaining
        if (remaining != null && remaining < 15) return Result.success()

        val sportName = inputData.getString(KEY_SPORT) ?: return Result.success()
        val sport = runCatching { SportType.valueOf(sportName) }.getOrNull() ?: return Result.success()
        val leagueKey = inputData.getString(KEY_LEAGUE)?.takeIf { it.isNotBlank() }

        // Refreshing the sport ~15 min before kickoff automatically runs autoHarvestClosingOdds()
        // without wiping the user's cached 3d/7d/All matches.
        runCatching {
            scannerRepository.refreshSportOdds(
                sport = sport,
                marketFilter = MarketFilter.MAIN_LINES,
                leagueKeyOverride = leagueKey,
                timeHorizon = TimeHorizonFilter.HOURS_24,
                preserveExistingCache = true
            )
        }
        return Result.success()
    }

    companion object {
        const val KEY_SPORT = "sport_name"
        const val KEY_LEAGUE = "league_key"
        const val WORK_PREFIX = "bpb_pre_kickoff_clv_"
    }
}

class BackgroundScannerScheduler(private val context: Context) {
    fun syncSchedule(enabled: Boolean, intervalMinutes: Int) {
        val workManager = WorkManager.getInstance(context)
        if (!enabled) {
            workManager.cancelUniqueWork(ValueScannerWorker.WORK_NAME)
            return
        }
        val safeInterval = intervalMinutes.coerceAtLeast(15).toLong()
        val constraints = Constraints.Builder()
            .setRequiredNetworkType(NetworkType.CONNECTED)
            .build()
        val request = PeriodicWorkRequestBuilder<ValueScannerWorker>(safeInterval, TimeUnit.MINUTES)
            .setConstraints(constraints)
            .build()

        workManager.enqueueUniquePeriodicWork(
            ValueScannerWorker.WORK_NAME,
            ExistingPeriodicWorkPolicy.UPDATE,
            request
        )
    }

    /**
     * Phase 3: Schedules a one-shot closing-line harvest ~15 minutes prior to kickoff
     * for a newly logged PENDING bet so CLV% reflects true closing sharp odds.
     */
    fun schedulePreKickoffClv(
        matchKey: String,
        sport: SportType,
        commenceTimeEpochMs: Long,
        leagueKey: String? = null
    ) {
        val now = System.currentTimeMillis()
        val targetTimeMs = commenceTimeEpochMs - 15L * 60_000L
        val delayMs = targetTimeMs - now
        if (delayMs < 60_000L || delayMs > 7L * 24 * 3_600_000L) return

        val constraints = Constraints.Builder()
            .setRequiredNetworkType(NetworkType.CONNECTED)
            .build()
        val data = Data.Builder()
            .putString(PreKickoffClvWorker.KEY_SPORT, sport.name)
            .apply { if (!leagueKey.isNullOrBlank()) putString(PreKickoffClvWorker.KEY_LEAGUE, leagueKey) }
            .build()
        val req = OneTimeWorkRequestBuilder<PreKickoffClvWorker>()
            .setInitialDelay(delayMs, TimeUnit.MILLISECONDS)
            .setConstraints(constraints)
            .setInputData(data)
            .build()

        val uniqueKey = PreKickoffClvWorker.WORK_PREFIX + matchKey.hashCode().toString()
        WorkManager.getInstance(context).enqueueUniqueWork(
            uniqueKey,
            ExistingWorkPolicy.REPLACE,
            req
        )
    }
}
