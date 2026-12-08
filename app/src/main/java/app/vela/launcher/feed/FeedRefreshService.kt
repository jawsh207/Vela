package app.vela.launcher.feed

import android.app.job.JobInfo
import android.app.job.JobParameters
import android.app.job.JobScheduler
import android.app.job.JobService
import android.content.ComponentName
import android.content.Context
import app.vela.launcher.Graph
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancelChildren
import kotlinx.coroutines.flow.first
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

    fun schedule(context: Context, intervalMinutes: Int, wifiOnly: Boolean) {
        val scheduler = context.getSystemService(JobScheduler::class.java) ?: return
        scheduler.cancel(JOB_ID)
        if (intervalMinutes <= 0) return

        val info = JobInfo.Builder(
            JOB_ID,
            ComponentName(context, FeedRefreshService::class.java),
        )
            .setRequiredNetworkType(
                if (wifiOnly) JobInfo.NETWORK_TYPE_UNMETERED else JobInfo.NETWORK_TYPE_ANY,
            )
            .setPeriodic(intervalMinutes * 60_000L)
            .setPersisted(true)
            .build()

        runCatching { scheduler.schedule(info) }
    }
}

class FeedRefreshService : JobService() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    override fun onStartJob(params: JobParameters?): Boolean {
        scope.launch {
            runCatching {
                val graph = Graph.of(this@FeedRefreshService)
                val sources = graph.prefs.feeds.first()
                val keepDays = graph.prefs.feedKeepDays.first()
                val starred = graph.prefs.starredArticles.first()
                if (sources.isNotEmpty()) {
                    graph.feedStore.refresh(sources, force = true, keepDays = keepDays, keep = starred)
                }
            }
            jobFinished(params, false)
        }
        return true
    }

    override fun onStopJob(params: JobParameters?): Boolean {
        scope.coroutineContext.cancelChildren()
        return false
    }
}
