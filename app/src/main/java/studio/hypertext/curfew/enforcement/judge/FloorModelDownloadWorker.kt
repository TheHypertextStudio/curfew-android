package studio.hypertext.curfew.enforcement.judge

import android.content.Context
import android.util.Log
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.util.concurrent.TimeUnit

/**
 * Fetches the floor model on an unmetered network and retries with backoff until a verified copy
 * is in place. The file is about 1 GB, so Curfew never fetches it over mobile data.
 */
class FloorModelDownloadWorker(
    context: Context,
    params: WorkerParameters,
) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result =
        withContext(Dispatchers.IO) {
            if (FloorModel.installed(applicationContext) != null) return@withContext Result.success()
            try {
                val request = Request.Builder().url(FloorModel.URL).build()
                OkHttpClient().newCall(request).execute().use { response ->
                    val body = response.body
                    val verified =
                        response.isSuccessful &&
                            installVerified(
                                body.byteStream(),
                                FloorModel.file(applicationContext),
                                FloorModel.SIZE_BYTES,
                                FloorModel.SHA256,
                            )
                    if (verified) Result.success() else Result.retry()
                }
            } catch (error: java.io.IOException) {
                Log.w(TAG, "The floor model is not in place yet", error)
                Result.retry()
            }
        }

    companion object {
        private const val TAG = "CurfewJudge"
        private const val WORK_NAME = "curfew-floor-model"
        private const val BACKOFF_MINUTES = 5L

        /** Asks for the floor model. A request already waiting or running keeps going. */
        fun enqueue(context: Context) {
            val request =
                OneTimeWorkRequestBuilder<FloorModelDownloadWorker>()
                    .setConstraints(
                        Constraints
                            .Builder()
                            .setRequiredNetworkType(NetworkType.UNMETERED)
                            .setRequiresStorageNotLow(true)
                            .build(),
                    ).setBackoffCriteria(BackoffPolicy.EXPONENTIAL, BACKOFF_MINUTES, TimeUnit.MINUTES)
                    .build()
            WorkManager
                .getInstance(context.applicationContext)
                .enqueueUniqueWork(WORK_NAME, ExistingWorkPolicy.KEEP, request)
        }
    }
}
