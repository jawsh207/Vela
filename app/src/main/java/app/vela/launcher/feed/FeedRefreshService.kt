/**
 * The background job that refreshes the feed on the schedule chosen in Home settings.
 */
package app.vela.launcher.feed

import android.app.job.JobInfo
import android.app.job.JobParameters
import android.app.job.JobScheduler
import android.app.job.JobService
import android.content.ComponentName
import android.os.PersistableBundle
import android.content.Context
import app.vela.launcher.Graph
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancelChildren
import kotlinx.coroutines.launch

/**
 * Refreshes the feed in the background on the schedule chosen in Home settings.
 *
 * This is a framework [JobScheduler] job rather than a WorkManager worker, so the launcher carries no
 * extra dependency: periodic jobs, an unmetered-network constraint and survival across reboots are
 * all the schedule needs. The refresh writes the same cache the panel reads, so opening the feed
 * afterwards is instant and already current.
 */
object FeedRefreshScheduler {

    private const val JOB_ID = 0x56454C42
    private const val EXTRA_SIGNATURE = "signature"

    fun schedule(context: Context, intervalMinutes: Int, wifiOnly: Boolean) {
        val scheduler = context.getSystemService(JobScheduler::class.java) ?: return
        // Names every condition of the job, so that one set by an earlier version is replaced.
        val signature = "$intervalMinutes/$wifiOnly/batteryNotLow"
        if (intervalMinutes <= 0) {
            scheduler.cancel(JOB_ID)
            return
        }
        // The launcher calls this every time it starts. Scheduling the same job again would restart
        // its period, so a phone that restarts the launcher often might never refresh; an
        // unchanged job is left alone.
        val pending = runCatching { scheduler.getPendingJob(JOB_ID) }.getOrNull()
        if (pending?.extras?.getString(EXTRA_SIGNATURE) == signature) return
        scheduler.cancel(JOB_ID)

        val info = JobInfo.Builder(
            JOB_ID,
            ComponentName(context, FeedRefreshService::class.java),
        )
            .setRequiredNetworkType(
                if (wifiOnly) JobInfo.NETWORK_TYPE_UNMETERED else JobInfo.NETWORK_TYPE_ANY,
            )
            // News can wait for the charger; opening the feed still fetches it.
            .setRequiresBatteryNotLow(true)
            .setPeriodic(intervalMinutes * 60_000L)
            .setPersisted(true)
            .setExtras(PersistableBundle().apply { putString(EXTRA_SIGNATURE, signature) })
            .build()

        runCatching { scheduler.schedule(info) }
    }
}

/** The job [FeedRefreshScheduler] schedules: one feed refresh, then done. */
class FeedRefreshService : JobService() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    override fun onStartJob(params: JobParameters?): Boolean {
        scope.launch {
            runCatching { Graph.of(this@FeedRefreshService).refreshFeed(force = true) }
            jobFinished(params, false)
        }
        return true
    }

    override fun onStopJob(params: JobParameters?): Boolean {
        scope.coroutineContext.cancelChildren()
        return false
    }
}
