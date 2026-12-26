package com.focusstudy.app.service

import com.focusstudy.app.data.Citation
import com.focusstudy.app.data.SearchMessage
import com.focusstudy.app.data.StudyMode
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedReader
import java.io.InputStreamReader
import java.net.HttpURLConnection
import java.net.URL

object GeminiStudyService {

    private const val ENDPOINT = "https://generativelanguage.googleapis.com/v1beta/interactions"
    private const val MODEL = "gemini-helium"
    private const val API_REVISION = "2026-05-20"

    sealed class SearchResult {
        data class Success(val message: SearchMessage) : SearchResult()
        data class Error(val reason: String, val needsApiKey: Boolean = false) : SearchResult()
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

        val cleanQuery = query.trim()
        if (cleanQuery.isEmpty()) {
            return@withContext SearchResult.Error("Please enter a study question or topic.")
        }

        val systemPrompt = buildString {
            append("You are FocusStudy AI, a concise, encouraging tutor and study search engine for students. ")
            append("Format responses cleanly with short headings, bullet points, or numbered steps. ")
            append("Style mode: ${mode.label}. ${mode.instructionHint} ")
            if (!topicContext.isNullOrBlank()) {
                append("Current student study topic: $topicContext. Tailor examples and explanations directly to this topic when relevant. ")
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
            conn = (URL(ENDPOINT).openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                connectTimeout = 20_000
                readTimeout = 45_000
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
            val body = stream?.let { s ->
                BufferedReader(InputStreamReader(s, Charsets.UTF_8)).use { it.readText() }
            }.orEmpty()

            if (code !in 200..299) {
                val errMsg = runCatching {
                    JSONObject(body).optJSONObject("error")?.optString("message")
                }.getOrNull().orEmpty().ifBlank { "HTTP $code" }
                val needsKey = code == 401 || code == 403 || errMsg.contains("API key", ignoreCase = true)
                return@withContext SearchResult.Error(
                    reason = "Gemini API error ($code): $errMsg",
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
                                if (qs.isNotBlank()) searchQueries.add(qs)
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
                                            val url = ann.optString("url")
                                            if (url.isNotBlank() && !citationsMap.containsKey(url)) {
                                                val title = ann.optString("title").ifBlank { url }
                                                citationsMap[url] = Citation(title = title, url = url)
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
            SearchResult.Error(
                reason = "Could not reach Gemini AI: ${e.localizedMessage ?: "Check your internet connection."}"
            )
        } finally {
            conn?.disconnect()
        }
    }
}
