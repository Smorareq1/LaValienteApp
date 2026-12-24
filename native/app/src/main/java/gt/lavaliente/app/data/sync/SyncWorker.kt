package gt.lavaliente.app.data.sync

import android.content.Context
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import gt.lavaliente.app.App
import java.util.concurrent.TimeUnit

/** Termina de subir lo pendiente aunque la app ya no esté abierta. */
class SyncWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val container = (applicationContext as App).container
        container.awaitReady()
        container.updates.checkQuietly()
        if (container.sync.runOnce()) return Result.success()
        return if (runAttemptCount < 8) Result.retry() else Result.success()
    }

    companion object {
        private val WITH_NETWORK = Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()

        /** Al salir de la app con cambios sin subir. */
        fun finishLater(context: Context) {
            WorkManager.getInstance(context).enqueueUniqueWork(
                "subir",
                ExistingWorkPolicy.REPLACE,
                OneTimeWorkRequestBuilder<SyncWorker>()
                    .setConstraints(WITH_NETWORK)
                    .setInitialDelay(10, TimeUnit.SECONDS)
                    .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 30, TimeUnit.SECONDS)
                    .build(),
            )
        }

        /** Para que en la mañana la app abra con lo que hicieron los demás. */
        fun keepFresh(context: Context) {
            WorkManager.getInstance(context).enqueueUniquePeriodicWork(
                "al-dia",
                ExistingPeriodicWorkPolicy.KEEP,
                PeriodicWorkRequestBuilder<SyncWorker>(2, TimeUnit.HOURS).setConstraints(WITH_NETWORK).build(),
            )
        }
    }
}
