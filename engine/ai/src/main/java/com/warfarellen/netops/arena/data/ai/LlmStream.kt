package com.warfarellen.netops.arena.data.ai

import java.io.InterruptedIOException
import org.json.JSONArray
import org.json.JSONObject
import kotlin.coroutines.AbstractCoroutineContextElement
import kotlin.coroutines.CoroutineContext

/**
 * Put into the coroutine context by long background generation: a request that hits the per-minute limit or an overload
 * of the provider then waits instead of failing. [onWait] gets the seconds, then 0 when the wait is over.
 */
class QuotaWait(
    /** The body of every answer that asked to come back later: some services name their limits there. */
    val onRefused: (body: String) -> Unit = {},
    val onWait: (seconds: Int) -> Unit = {}
) : AbstractCoroutineContextElement(QuotaWait) {
    companion object Key : CoroutineContext.Key<QuotaWait>
}

/** Put into the coroutine context to learn how much of a file has arrived; [onBytes] gets a total of null if the server did not name it. */
class DownloadProgress(val onBytes: (got: Long, total: Long?) -> Unit) : AbstractCoroutineContextElement(DownloadProgress) {
    companion object Key : CoroutineContext.Key<DownloadProgress>
}

/** What a model has been thinking so far: [text] holds only the end of it. */
data class AiThought(val seconds: Int, val text: String)

/**
 * Put into the coroutine context to show the thinking of the models. [onThought] may be called from any thread; requests
 * run side by side, so each names itself as the source, and sends null once its answer begins or it ends.
 */
class ThinkingProgress(val onThought: (source: Any, thought: AiThought?) -> Unit) : AbstractCoroutineContextElement(ThinkingProgress) {
    companion object Key : CoroutineContext.Key<ThinkingProgress>
}

/** Receives a reply sent as server-sent events. [start] is called before every attempt, so a retry begins from an empty text. */
internal interface StreamSink {
    fun start()
    fun event(data: String)

    /** Called for every line, blank ones included; throws when the answer has been waited for too long. */
    fun check() = Unit

    /** The message of a temporary error that ended the stream, or null. */
    val overload: String?
}

/** Collects the text of a streamed reply; [onText] gets the whole text so far, at most once per [intervalMs]. */
internal class StreamText(
    private val format: Format,
    private val onText: (String) -> Unit,
    private val intervalMs: Long = 150,
    private val onThought: (AiThought?) -> Unit = {},
    private val clock: () -> Long = { System.nanoTime() / 1_000_000 }
) : StreamSink {
    enum class Format { GEMINI, OPENAI, ANTHROPIC }

    private val text = StringBuilder()
    private var finish = ""
    private var error: AiException? = null
    private var lastSent = 0L
    private var startedAt = 0L
    private var lastVisibleAt = 0L
    private var lastSignAt = 0L
    private var lastThoughtSent = 0L
    private var isThoughtShown = false
    private val thoughts = StringBuilder()

    /** How long the model may be silent, and how long it may go without any of the answer. */
    var limits = AnswerLimits(Long.MAX_VALUE, Long.MAX_VALUE)

    /** True once the model has sent thoughts. */
    var hasThoughts = false
        private set

    override var overload: String? = null
        private set

    /** Tokens reported so far. */
    var usage: TokenUsage? = null
        private set

    /** True when the server really answered with a stream; some ignore the request and send an ordinary reply. */
    var received = false
        private set

    override fun start() {
        if (text.isNotEmpty()) onText("")
        text.clear()
        finish = ""
        error = null
        overload = null
        usage = null
        received = false
        startedAt = clock()
        lastVisibleAt = startedAt
        lastSent = startedAt - intervalMs
        lastSignAt = startedAt
        lastThoughtSent = startedAt - THOUGHT_INTERVAL_MS
        thoughts.clear()
        hasThoughts = false
        hideThought()
    }

    /** The request is over, whether it was answered or not. */
    fun hideThought() {
        if (isThoughtShown) onThought(null)
        isThoughtShown = false
    }

    private fun think(text: String) {
        hasThoughts = true
        // Blanks are no sign of life: some models send them without end.
        if (text.isNotBlank()) lastSignAt = clock()
        thoughts.append(text)
        if (thoughts.length > 2 * THOUGHT_CHARS) thoughts.delete(0, thoughts.length - THOUGHT_CHARS)
    }

    override fun check() {
        val now = clock()
        if (now - lastSignAt > limits.silenceMs) throw InterruptedIOException("The model was silent for ${limits.silenceMs / 1000} s")
        if (now - lastVisibleAt > limits.totalMs) throw InterruptedIOException("No answer from the model in ${limits.totalMs / 1000} s")
        if (hasThoughts && text.isBlank() && now - lastThoughtSent >= THOUGHT_INTERVAL_MS) {
            lastThoughtSent = now
            isThoughtShown = true
            onThought(AiThought(((now - startedAt) / 1000).toInt(), thoughts.toString().takeLast(THOUGHT_CHARS)))
        }
    }

    override fun event(data: String) {
        received = true
        val json = runCatching { JSONObject(data) }.getOrNull() ?: return
        json.optJSONObject("error")?.let {
            error = AiErrors.inBody(format.name, json)
            if (it.optInt("code") in 500..599 || it.optInt("code") == 429 || it.optString("type") == "overloaded_error") overload = data
        }
        TokenUsage.of(json, format)?.let { usage = usage?.merge(it) ?: it }
        val delta = when (format) {
            Format.GEMINI -> geminiDelta(json)
            Format.OPENAI -> openAiDelta(json)
            Format.ANTHROPIC -> anthropicDelta(json)
        }
        if (delta.isEmpty()) return
        text.append(delta)
        val now = clock()
        if (delta.isNotBlank()) {
            lastVisibleAt = now
            lastSignAt = now
            hideThought()
        }
        if (now - lastSent >= intervalMs) {
            lastSent = now
            onText(text.toString())
        }
    }

    fun result(): Result<String> {
        error?.let { return Result.failure(it) }
        AiErrors.finish(finish)?.let { return Result.failure(it) }
        if (text.isBlank()) return Result.failure(AiErrors.empty(finish))
        // Not every server names a finish reason, but without one an object that is still open means a lost connection.
        if (finish.isBlank() && text.trimStart().startsWith("{") && '}' !in text.takeLast(8)) {
            return Result.failure(AiException(AiErrorKind.INTERRUPTED, "The stream ended in the middle of the reply"))
        }
        onText(text.toString())
        return Result.success(text.toString())
    }

    private fun geminiDelta(json: JSONObject): String {
        json.optJSONObject("promptFeedback")?.optString("blockReason")?.takeIf { it.isNotBlank() }?.let { finish = it }
        val candidate = json.optJSONArray("candidates")?.optJSONObject(0) ?: return ""
        candidate.optString("finishReason").takeIf { it.isNotBlank() }?.let { finish = it }
        val parts = candidate.optJSONObject("content")?.optJSONArray("parts") ?: return ""
        return (0 until parts.length()).mapNotNull { parts.optJSONObject(it) }
            .filterNot { it.optBoolean("thought", false) }.joinToString("") { it.optString("text") }
    }

    private fun openAiDelta(json: JSONObject): String {
        val choice = json.optJSONArray("choices")?.optJSONObject(0) ?: return ""
        if (!choice.isNull("finish_reason")) finish = choice.optString("finish_reason")
        val delta = choice.optJSONObject("delta") ?: return ""
        THOUGHT_FIELDS.firstNotNullOfOrNull { field -> delta.optString(field).takeIf { !delta.isNull(field) && it.isNotEmpty() } }?.let(::think)
        return openAiText(delta.opt("content"))
    }

    private fun anthropicDelta(json: JSONObject): String {
        val delta = json.optJSONObject("delta") ?: return ""
        if (!delta.isNull("stop_reason")) finish = delta.optString("stop_reason")
        if (delta.optString("type") == "thinking_delta") think(delta.optString("thinking"))
        return if (delta.optString("type") == "text_delta") delta.optString("text") else ""
    }

    private companion object {
        const val THOUGHT_INTERVAL_MS = 500L
        const val THOUGHT_CHARS = 3_000
    }
}

/** Names of the text of the thoughts next to the answer: DeepSeek and most others, OpenRouter. */
internal val THOUGHT_FIELDS = listOf("reasoning_content", "reasoning")

/**
 * The answer in the `content` of an OpenAI-style message. Mistral sends a list of parts when the model thinks:
 * the thoughts are left out. A missing text comes as null, which optString would turn into the word "null".
 */
internal fun openAiText(content: Any?): String = when (content) {
    is String -> content
    is JSONArray -> (0 until content.length()).mapNotNull { content.optJSONObject(it) }
        .filter { it.optString("type") == "text" }.joinToString("") { it.optString("text") }
    else -> ""
}

/** Reads string values out of a JSON text that is still being written. */
internal object PartialJson {
    /** [closed] is false for the value the model is writing right now. */
    data class Field(val key: String, val value: String, val closed: Boolean)

    /** Every string value in order of appearance; the items of a list get the key of the list. */
    fun strings(raw: String): List<Field> {
        val out = ArrayList<Field>()
        // Keys of the open lists; null stands for an open object, where a string may be a key.
        val open = ArrayList<String?>()
        var key = ""
        var afterColon = false
        var i = raw.indexOf('{')
        if (i < 0) return out
        while (i < raw.length) {
            when (raw[i++]) {
                '{' -> { open += null; afterColon = false }
                '[' -> { open += key; afterColon = false }
                '}', ']' -> open.removeLastOrNull()
                ':' -> afterColon = true
                ',' -> afterColon = false
                '"' -> {
                    val value = StringBuilder()
                    val end = readString(raw, i, value)
                    val list = open.lastOrNull()
                    val isValue = afterColon || list != null
                    if (isValue) out += Field(if (afterColon) key else list.orEmpty(), value.toString(), end >= 0)
                    else key = value.toString()
                    if (end < 0) return out
                    i = end
                }
            }
        }
        return out
    }

    /** Appends the string that starts at [from] to [out]; returns the index after its closing quote, or -1 when it is not closed yet. */
    private fun readString(raw: String, from: Int, out: StringBuilder): Int {
        var i = from
        while (i < raw.length) {
            val c = raw[i]
            if (c == '"') return i + 1
            if (c != '\\') {
                out.append(c)
                i++
                continue
            }
            val escaped = raw.getOrNull(i + 1) ?: return -1
            if (escaped == 'u') {
                if (i + 6 > raw.length) return -1
                raw.substring(i + 2, i + 6).toIntOrNull(16)?.let { out.append(it.toChar()) }
                i += 6
                continue
            }
            out.append(
                when (escaped) {
                    'n' -> '\n'
                    't' -> '\t'
                    'r', 'b', 'f' -> ' '
                    else -> escaped
                }
            )
            i += 2
        }
        return -1
    }
}
