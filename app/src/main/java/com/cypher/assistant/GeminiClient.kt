package com.cypher.assistant

import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL

data class ChatMessage(
    val role: String,
    val text: String
)

class GeminiClient {

    @Volatile
    private var active: HttpURLConnection? = null

    fun cancel() {
        active?.disconnect()
    }

    fun generate(
        apiKey: String,
        model: String,
        history: List<ChatMessage>,
        language: String,
        length: String,
        search: Boolean,
        onUpdate: (String) -> Unit
    ): String {

        require(apiKey.isNotBlank()) {
            "Configure your Gemini API key first."
        }

        require(model.matches(Regex("[A-Za-z0-9._-]+"))) {
            "Invalid Gemini model name."
        }

        val url = URL(
            "https://generativelanguage.googleapis.com/" +
                "v1beta/models/$model:streamGenerateContent?alt=sse"
        )

        val connection = url.openConnection() as HttpURLConnection
        active = connection

        try {
            connection.requestMethod = "POST"
            connection.connectTimeout = 15000
            connection.readTimeout = 90000
            connection.doOutput = true
            connection.instanceFollowRedirects = false

            connection.setRequestProperty(
                "Content-Type",
                "application/json; charset=UTF-8"
            )
            connection.setRequestProperty("x-goog-api-key", apiKey)

            val instructions = """
                You are CYPHER, a personal AI assistant.
                Address the owner as Boss.
                Be intelligent, professional, respectful, calm and natural.
                Use occasional subtle wit.
                Preferred language: $language.
                Respond in the user's language when they switch.
                Response length preference: $length.
                Never claim to have performed a device action.
                You cannot directly control the phone.
                Distinguish verified information from uncertainty.
            """.trimIndent()

            val contents = JSONArray()

            history.forEach {
                contents.put(
                    JSONObject()
                        .put("role", it.role)
                        .put(
                            "parts",
                            JSONArray().put(
                                JSONObject().put("text", it.text)
                            )
                        )
                )
            }

            val body = JSONObject()
                .put(
                    "systemInstruction",
                    JSONObject().put(
                        "parts",
                        JSONArray().put(
                            JSONObject().put("text", instructions)
                        )
                    )
                )
                .put("contents", contents)
                .put(
                    "generationConfig",
                    JSONObject()
                        .put("temperature", 0.65)
                        .put("maxOutputTokens", 2048)
                )

            if (search) {
                body.put(
                    "tools",
                    JSONArray().put(
                        JSONObject().put("google_search", JSONObject())
                    )
                )
            }

            connection.outputStream.use {
                it.write(body.toString().toByteArray(Charsets.UTF_8))
            }

            val code = connection.responseCode

            if (code !in 200..299) {
                val error = connection.errorStream
                    ?.bufferedReader()
                    ?.use { it.readText() }
                    .orEmpty()

                val reason = runCatching {
                    JSONObject(error)
                        .getJSONObject("error")
                        .getString("message")
                }.getOrDefault("Request failed.")

                throw IOException(
                    when (code) {
                        400 -> "Invalid request or API key. $reason"
                        401, 403 -> "API access denied. Check your key."
                        404 -> "Model unavailable. Change the model."
                        429 -> "Gemini quota or rate limit reached."
                        in 500..599 -> "Gemini service unavailable."
                        else -> "Gemini error $code: $reason"
                    }
                )
            }

            val answer = StringBuilder()
            val sources = linkedSetOf<String>()

            connection.inputStream.bufferedReader().useLines { lines ->
                lines.forEach { line ->
                    if (!line.startsWith("data:")) {
                        return@forEach
                    }

                    val raw = line.removePrefix("data:").trim()

                    if (raw.isBlank() || raw == "[DONE]") {
                        return@forEach
                    }

                    val event = JSONObject(raw)

                    event.optJSONObject("error")?.let {
                        throw IOException(
                            it.optString("message", "Streaming error.")
                        )
                    }

                    val candidate = event.optJSONArray("candidates")
                        ?.optJSONObject(0)

                    val parts = candidate
                        ?.optJSONObject("content")
                        ?.optJSONArray("parts")

                    if (parts != null) {
                        for (i in 0 until parts.length()) {
                            val part = parts.optJSONObject(i) ?: continue
                            if (!part.optBoolean("thought", false)) {
                                answer.append(part.optString("text", ""))
                            }
                        }
                        onUpdate(answer.toString())
                    }

                    val chunks = candidate
                        ?.optJSONObject("groundingMetadata")
                        ?.optJSONArray("groundingChunks")

                    if (chunks != null) {
                        for (i in 0 until chunks.length()) {
                            val web = chunks.optJSONObject(i)
                                ?.optJSONObject("web") ?: continue

                            val uri = web.optString("uri")
                            if (uri.startsWith("https://")) {
                                sources.add(uri)
                            }
                        }
                    }
                }
            }

            if (answer.isBlank()) {
                throw IOException(
                    "Gemini returned no usable response."
                )
            }

            if (sources.isNotEmpty()) {
                answer.append("\n\nSources:\n")
                answer.append(sources.take(5).joinToString("\n"))
            }

            return answer.toString()

        } finally {
            if (active === connection) active = null
            connection.disconnect()
        }
    }
}
