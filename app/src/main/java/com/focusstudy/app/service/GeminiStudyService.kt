package com.focusstudy.app.service

import android.net.Uri
import com.focusstudy.app.data.Citation
import com.focusstudy.app.data.SearchMessage
import com.focusstudy.app.data.StudyMode
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URL

object GeminiStudyService {

    private const val ENDPOINT = "https://generativelanguage.googleapis.com/v1beta/interactions"
    private const val MODEL = "gemini-helium"
    private const val API_REVISION = "2026-05-20"
    private const val MAX_RESPONSE_BYTES = 2 * 1024 * 1024 // 2 MB cap prevents OOM
    private const val MAX_ERROR_CHARS = 240

    sealed class SearchResult {
        data class Success(val message: SearchMessage) : SearchResult()
        data class Error(val reason: String, val needsApiKey: Boolean = false) : SearchResult()
    }

    fun isSafeWebUrl(raw: String): Boolean {
        return runCatching {
            val uri = Uri.parse(raw.trim())
            val scheme = uri.scheme?.lowercase()
            (scheme == "https" || scheme == "http") && !uri.host.isNullOrBlank()
        }.getOrDefault(false)
    }

    suspend fun askStudyAssistant(
        apiKey: String,
        query: String,
        mode: StudyMode,
        topicContext: String?,
        useWebSearch: Boolean,
        previousInteractionId: String? = null
    ): SearchResult = withContext(Dispatchers.IO) {
        if (apiKey.isBlank()) {
            return@withContext SearchResult.Error(
                reason = "Add your Gemini API key in Settings to use live AI study search.",
                needsApiKey = true
            )
        }

        val cleanQuery = query.trim().take(2000)
        if (cleanQuery.isEmpty()) {
            return@withContext SearchResult.Error("Please enter a study question or topic.")
        }

        val systemPrompt = buildString {
            append("You are FocusStudy AI, a concise, encouraging tutor and study search engine for students. ")
            append("Format responses cleanly with short headings, bullet points, or numbered steps. ")
            append("Style mode: ${mode.label}. ${mode.instructionHint} ")
            if (!topicContext.isNullOrBlank()) {
                append("Current student study topic: ${topicContext.take(200)}. Tailor examples and explanations directly to this topic when relevant. ")
            }
            if (useWebSearch) {
                append("Use web search when factual verification, up-to-date syllabus info, or authoritative references help answer accurately.")
            }
        }

        val payload = JSONObject().apply {
            put("model", MODEL)
            put("input", cleanQuery)
            put("system_instruction", systemPrompt)
            if (useWebSearch) {
                put("tools", JSONArray().put(JSONObject().put("type", "google_search")))
            }
            if (!previousInteractionId.isNullOrBlank()) {
                put("previous_interaction_id", previousInteractionId)
            }
        }

        var conn: HttpURLConnection? = null
        try {
            val url = URL(ENDPOINT)
            require(url.protocol.equals("https", ignoreCase = true)) { "HTTPS required" }

            conn = (url.openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                connectTimeout = 20_000
                readTimeout = 45_000
                instanceFollowRedirects = false
                doOutput = true
                setRequestProperty("Content-Type", "application/json")
                setRequestProperty("x-goog-api-key", apiKey)
                setRequestProperty("Api-Revision", API_REVISION)
            }

            conn.outputStream.use { os ->
                os.write(payload.toString().toByteArray(Charsets.UTF_8))
            }

            val code = conn.responseCode
            val stream = if (code in 200..299) conn.inputStream else conn.errorStream
            val body = stream?.use { readBoundedUtf8(it, MAX_RESPONSE_BYTES) }.orEmpty()

            if (code !in 200..299) {
                val rawErr = runCatching {
                    JSONObject(body).optJSONObject("error")?.optString("message")
                }.getOrNull().orEmpty()
                val safeErr = sanitizeMessage(rawErr.ifBlank { "HTTP $code" }, apiKey)
                val needsKey = code == 401 || code == 403 || rawErr.contains("API key", ignoreCase = true)
                return@withContext SearchResult.Error(
                    reason = "Gemini API error ($code): $safeErr",
                    needsApiKey = needsKey
                )
            }

            val json = JSONObject(body)
            val interactionId = json.optString("id").takeIf { it.isNotBlank() }
            val steps = json.optJSONArray("steps") ?: JSONArray()

            val textParts = mutableListOf<String>()
            val citationsMap = linkedMapOf<String, Citation>()
            val searchQueries = mutableListOf<String>()

            for (i in 0 until steps.length()) {
                val step = steps.optJSONObject(i) ?: continue
                when (step.optString("type")) {
                    "google_search_call" -> {
                        val queries = step.optJSONObject("arguments")?.optJSONArray("queries")
                        if (queries != null) {
                            for (q in 0 until queries.length()) {
                                val qs = queries.optString(q)
                                if (qs.isNotBlank()) searchQueries.add(qs.take(120))
                            }
                        }
                    }

                    "model_output" -> {
                        val contents = step.optJSONArray("content") ?: continue
                        for (c in 0 until contents.length()) {
                            val item = contents.optJSONObject(c) ?: continue
                            if (item.optString("type") == "text") {
                                val t = item.optString("text")
                                if (t.isNotBlank()) textParts.add(t)

                                val annotations = item.optJSONArray("annotations")
                                if (annotations != null) {
                                    for (a in 0 until annotations.length()) {
                                        val ann = annotations.optJSONObject(a) ?: continue
                                        if (ann.optString("type") == "url_citation") {
                                            val citeUrl = ann.optString("url")
                                            if (isSafeWebUrl(citeUrl) && !citationsMap.containsKey(citeUrl)) {
                                                val title = ann.optString("title").ifBlank { citeUrl }.take(80)
                                                citationsMap[citeUrl] = Citation(title = title, url = citeUrl)
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }

            val finalAnswer = textParts.joinToString("\n\n").trim()
            if (finalAnswer.isEmpty()) {
                return@withContext SearchResult.Error("Gemini returned an empty response. Try rephrasing your question.")
            }

            SearchResult.Success(
                SearchMessage(
                    query = cleanQuery,
                    answer = finalAnswer,
                    mode = mode,
                    topicContext = topicContext,
                    citations = citationsMap.values.toList(),
                    searchQueries = searchQueries.distinct(),
                    interactionId = interactionId,
                    timestampMillis = System.currentTimeMillis()
                )
            )
        } catch (e: Exception) {
            val safeMsg = sanitizeMessage(e.localizedMessage ?: "Check your internet connection.", apiKey)
            SearchResult.Error(reason = "Could not reach Gemini AI: $safeMsg")
        } finally {
            conn?.disconnect()
        }
    }

    private fun readBoundedUtf8(input: InputStream, maxBytes: Int): String {
        val out = ByteArrayOutputStream()
        val buf = ByteArray(8192)
        var total = 0
        while (true) {
            val read = input.read(buf)
            if (read == -1) break
            total += read
            if (total > maxBytes) {
                throw IllegalStateException("Response exceeded maximum allowed size.")
            }
            out.write(buf, 0, read)
        }
        return out.toString(Charsets.UTF_8.name())
    }

    private fun sanitizeMessage(raw: String, apiKey: String): String {
        var cleaned = raw.replace(Regex("[\\r\\n\\t\\p{Cntrl}]+"), " ").trim()
        if (apiKey.length >= 6) {
            cleaned = cleaned.replace(apiKey, "[REDACTED]")
        }
        return if (cleaned.length > MAX_ERROR_CHARS) {
            cleaned.take(MAX_ERROR_CHARS) + "…"
        } else {
            cleaned
        }
    }
}
