package app.interests

import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.util.Base64
import org.json.JSONArray
import org.json.JSONObject

private const val ENDPOINT = "https://openrouter.ai/api/v1/decisions"
private const val MODEL = "perplexity/pplx-decider-flash-v1.3:free"
private const val TIMEOUT_MS = 20_000

class ClassifierException(val status: Int) : IOException("OpenRouter returned HTTP $status") {
    val canRetry get() = status == 429 || status >= 500
}

/**
 * Asks a decision model on OpenRouter to select one of [categories] (name to description).
 * [details] is the JSON evidence from the preview. [thumbnail] is a JPEG image.
 */
fun classify(
    apiKey: String,
    details: String,
    thumbnail: ByteArray?,
    categories: Map<String, String?>,
): String {
    val connection = URL(ENDPOINT).openConnection() as HttpURLConnection
    try {
        connection.requestMethod = "POST"
        connection.connectTimeout = TIMEOUT_MS
        connection.readTimeout = TIMEOUT_MS
        connection.doOutput = true
        connection.setRequestProperty("Authorization", "Bearer $apiKey")
        connection.setRequestProperty("Content-Type", "application/json")
        val body = buildRequest(details, thumbnail, categories)
        connection.outputStream.use { it.write(body.toByteArray()) }
        if (connection.responseCode != 200) throw ClassifierException(connection.responseCode)
        return parseChoice(connection.inputStream.bufferedReader().use { it.readText() })
    } finally {
        connection.disconnect()
    }
}

fun buildRequest(
    details: String,
    thumbnail: ByteArray?,
    categories: Map<String, String?>,
): String {
    val criteria = JSONObject()
    categories.forEach { (name, description) -> criteria.put(name, description ?: JSONObject.NULL) }
    var instructions = "Which category is the main topic of this saved link?"
    var state: Any = JSONObject(details)
    if (thumbnail != null) {
        instructions += " Prefer the description over the thumbnail."
        val address = "data:image/jpeg;base64," + Base64.getEncoder().encodeToString(thumbnail)
        val image = JSONObject()
            .put("type", "image_url")
            .put("image_url", JSONObject().put("url", address))
        state = JSONArray().put(state).put("Thumbnail:").put(image)
    }
    val question = JSONObject()
        .put("type", "choice")
        .put("instructions", instructions)
        .put("criteria", criteria)
    return JSONObject()
        .put("model", MODEL)
        .put("state", state)
        .put("questions", JSONObject().put("category", question))
        .toString()
}

fun parseChoice(response: String): String =
    JSONObject(response).getJSONObject("answers").getJSONObject("category").getString("choice")
