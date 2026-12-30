package app.interests

import android.content.Context
import androidx.work.Constraints
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.Worker
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import java.io.File
import java.io.IOException
import org.json.JSONException

private const val MAX_ATTEMPTS = 3

/** Gets the preview of one saved link, then asks the AI for its category. */
class SaveWorker(context: Context, params: WorkerParameters) : Worker(context, params) {

    private val store = Store.get(context)

    override fun doWork(): Result {
        val id = inputData.getLong("id", -1)
        val saved = store.find(id) ?: return Result.success()
        store.setError(id, null)

        if (saved.title == null) {
            try {
                loadPreview(saved)
            } catch (e: IOException) {
                return retryOrStop(id, "The app could not get a preview of this link.")
            }
        }

        val item = store.find(id) ?: return Result.success()
        if (item.category != null) return Result.success()
        if (item.title == null) return stop(id, "This link has no preview. Select a category.")
        val apiKey = store.apiKey
        if (apiKey.isEmpty()) return stop(id, "Add your OpenRouter API key in Settings.")

        return try {
            var category = OTHER
            for (evidence in evidenceSteps(item.details.orEmpty())) {
                val thumbnail =
                    item.image?.takeIf { needsThumbnail(evidence) }?.let { File(it).readBytes() }
                category = classify(apiKey, evidence, thumbnail, store.categories.value)
                if (category != OTHER) break
            }
            store.setAiCategory(id, category)
            Result.success()
        } catch (e: ClassifierException) {
            when {
                e.status == 429 -> retryOrStop(id, "You reached the free AI limit. Try again later.")
                e.canRetry -> retryOrStop(id, "The AI is not available (HTTP ${e.status}).")
                e.status == 401 -> stop(id, "OpenRouter did not accept the API key.")
                e.status == 402 -> stop(id, "Your OpenRouter account has no credits.")
                else -> stop(id, "OpenRouter refused the request (HTTP ${e.status}).")
            }
        } catch (e: IOException) {
            retryOrStop(id, "The app could not connect to OpenRouter.")
        } catch (e: JSONException) {
            stop(id, "The AI sent an answer that the app cannot read.")
        }
    }

    private fun loadPreview(item: Item) {
        val preview = fetchPreview(item.url)
        val image = preview.imageUrl?.let { imageUrl ->
            // Keep a local copy, because Instagram image links expire.
            try {
                val folder = File(applicationContext.filesDir, "images").apply { mkdirs() }
                File(folder, "${item.id}").apply { writeBytes(downloadImage(imageUrl)) }.path
            } catch (e: IOException) {
                null
            } catch (e: IllegalArgumentException) {
                null // The page gave an image address that is not a valid link.
            }
        }
        store.savePreview(item.id, preview.title, preview.details, image)
    }

    private fun retryOrStop(id: Long, message: String): Result =
        if (runAttemptCount + 1 < MAX_ATTEMPTS) Result.retry() else stop(id, message)

    private fun stop(id: Long, message: String): Result {
        store.setError(id, message)
        return Result.success()
    }

    companion object {
        fun start(context: Context, id: Long) {
            val request = OneTimeWorkRequestBuilder<SaveWorker>()
                .setInputData(workDataOf("id" to id))
                .setConstraints(
                    Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build(),
                )
                .build()
            WorkManager.getInstance(context)
                .enqueueUniqueWork("save-$id", ExistingWorkPolicy.REPLACE, request)
        }
    }
}
