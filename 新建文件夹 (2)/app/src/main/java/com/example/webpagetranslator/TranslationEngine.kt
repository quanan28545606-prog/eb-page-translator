package com.example.webpagetranslator

import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedReader
import java.io.InputStreamReader
import java.io.OutputStreamWriter
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.util.concurrent.ConcurrentHashMap

class TranslationEngine(private val settings: SettingsStore) {

    // Simple in-memory cache keyed by "engine|targetLang|text"
    private val cache = ConcurrentHashMap<String, String>()

    fun clearCache() {
        cache.clear()
    }

    fun translateBatch(texts: List<String>, targetLang: String): List<String> {
        if (texts.isEmpty()) return emptyList()

        return when (settings.engine) {
            EngineType.OPENAI -> translateViaOpenAI(texts, targetLang)
            EngineType.MYMEMORY -> texts.map { translateSingleMyMemory(it, targetLang) }
            EngineType.GOOGLE_PROXY -> texts // Handled via WebView URL redirect
        }
    }

    private fun cacheKey(text: String, targetLang: String): String =
        "${settings.engine.id}|$targetLang|$text"

    private fun translateSingleMyMemory(text: String, targetLang: String): String {
        val key = cacheKey(text, targetLang)
        cache[key]?.let { return it }

        val encoded = URLEncoder.encode(text.take(450), "UTF-8")
        val langPair = URLEncoder.encode("autodetect|$targetLang", "UTF-8")
        val endpoint = "https://api.mymemory.translated.net/get?q=$encoded&langpair=$langPair"

        return try {
            val conn = (URL(endpoint).openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = 8000
                readTimeout = 8000
                setRequestProperty("User-Agent", "WebPageTranslatorAndroid/1.0")
            }

            if (conn.responseCode in 200..299) {
                val body = conn.inputStream.bufferedReader(Charsets.UTF_8).use(BufferedReader::readText)
                val json = JSONObject(body)
                val translated = json.optJSONObject("responseData")
                    ?.optString("translatedText", text)
                    ?.ifBlank { text } ?: text
                cache[key] = translated
                translated
            } else {
                text
            }
        } catch (_: Exception) {
            text
        }
    }

    private fun translateViaOpenAI(texts: List<String>, targetLang: String): List<String> {
        val apiKey = settings.apiKey
        if (apiKey.isBlank()) {
            return texts
        }

        val results = MutableList(texts.size) { texts[it] }
        val uncachedIndices = mutableListOf<Int>()
        val uncachedTexts = mutableListOf<String>()

        texts.forEachIndexed { i, t ->
            val cached = cache[cacheKey(t, targetLang)]
            if (cached != null) {
                results[i] = cached
            } else {
                uncachedIndices.add(i)
                uncachedTexts.add(t)
            }
        }

        if (uncachedTexts.isEmpty()) return results

        val langName = SupportedLanguages.byCode(targetLang).fullName
        val endpoint = "${settings.apiBaseUrl}/chat/completions"

        val inputArray = JSONArray()
        uncachedTexts.forEach { inputArray.put(it) }

        val systemPrompt = "You are a precise web page translator. Translate each string in the provided JSON array into $langName. " +
            "Return ONLY a valid JSON array of translated strings with the exact same length and order. Do not include markdown fences or extra text."

        val payload = JSONObject().apply {
            put("model", settings.apiModel.ifBlank { "gpt-4o-mini" })
            put("temperature", 0.2)
            put("messages", JSONArray().apply {
                put(JSONObject().put("role", "system").put("content", systemPrompt))
                put(JSONObject().put("role", "user").put("content", inputArray.toString()))
            })
        }

        return try {
            val conn = (URL(endpoint).openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                connectTimeout = 15000
                readTimeout = 30000
                doOutput = true
                setRequestProperty("Content-Type", "application/json; charset=UTF-8")
                setRequestProperty("Authorization", "Bearer $apiKey")
            }

            OutputStreamWriter(conn.outputStream, Charsets.UTF_8).use {
                it.write(payload.toString())
            }

            if (conn.responseCode in 200..299) {
                val body = conn.inputStream.bufferedReader(Charsets.UTF_8).use(BufferedReader::readText)
                val content = JSONObject(body)
                    .getJSONArray("choices")
                    .getJSONObject(0)
                    .getJSONObject("message")
                    .getString("content")
                    .trim()
                    .removePrefix("```json")
                    .removePrefix("```")
                    .removeSuffix("```")
                    .trim()

                val translatedArray = JSONArray(content)
                for (j in uncachedIndices.indices) {
                    val originalIdx = uncachedIndices[j]
                    val translated = translatedArray.optString(j, texts[originalIdx])
                    results[originalIdx] = translated
                    cache[cacheKey(texts[originalIdx], targetLang)] = translated
                }
            }
            results
        } catch (_: Exception) {
            results
        }
    }

    fun buildGoogleProxyUrl(url: String, targetLang: String): String {
        val encoded = URLEncoder.encode(url, "UTF-8")
        return "https://translate.google.com/translate?sl=auto&tl=$targetLang&u=$encoded"
    }
}
