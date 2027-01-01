package com.warfarellen.netops.arena.work

import com.warfarellen.netops.arena.data.ai.AiRun
import com.warfarellen.netops.arena.data.ai.AiThought
import com.warfarellen.netops.arena.data.ai.LiveLesson
import com.warfarellen.netops.arena.data.ai.QuotaWait
import com.warfarellen.netops.arena.data.ai.ThinkingProgress
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.job
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong

/** What the AI is making; decides what "Open" does with the result. */
enum class AiTask { COURSE, TOPIC, QUIZ, TOPOLOGY, PACKET, PROTOCOL_TRACE, PROTOCOL, ANATOMY, ARTICLE, QUESTION, ARTICLE_SCHEME, STUDIO, LIE, EXPLAIN, INTERVIEW, PROVIDER }

enum class AiWorkState {
    RUNNING,
    READY,
    FAILED,

    /** Stopped by the player. */
    STOPPED,

    /** The system closed the app before the work was finished. */
    INTERRUPTED
}

data class AiWorkItem(
    val id: String,
    val task: AiTask,
    val title: String,
    val state: AiWorkState = AiWorkState.RUNNING,
    /** The current step, or the result or error text. */
    val message: String = "",
    val done: Int = 0,
    /** Number of steps; 0 when it is not known in advance. */
    val total: Int = 0,
    /** What is needed to open the result or to go on after a stop; must be enough on its own after a restart. */
    val payload: String = "",
    val canResume: Boolean = false,
    /** The player closed the window that waited for the result: it must not open by itself. */
    val hidden: Boolean = false,
    /** There is text to read while the work goes on, see [AiWork.drafts]. */
    val hasText: Boolean = false,
    /** Not 0 while the work waits for the request limit of the provider. */
    val waitSeconds: Int = 0,
    /** Tells a continued work from its earlier run, which has the same [id]. */
    val run: Long = 0
) {
    val isRunning: Boolean get() = state == AiWorkState.RUNNING

    /** There is a result to open. A course has its page from the moment it is planned. */
    val canOpen: Boolean get() = payload.isNotBlank() && (!isRunning || task == AiTask.COURSE)
}

/** What a model thinks for the work of this [task]. */
data class WorkThought(val task: AiTask, val thought: AiThought)

/**
 * AI generation that does not depend on any screen: it lives in [scope] (the whole process in the app) and is only
 * stopped by [stop]. Unfinished and finished items are written to the [journal], so they survive the app being closed.
 */
class AiWork(
    private val scope: CoroutineScope,
    private val journal: Journal = Journal.None,
    private val onStarted: () -> Unit = {},
    private val onFinished: (AiWorkItem) -> Unit = {},
    /** The text for the player when the work ends with an exception. */
    private val describe: (Throwable) -> String = { it.message.orEmpty() }
) {
    interface Journal {
        fun read(): String
        fun write(json: String)

        object None : Journal {
            override fun read() = ""
            override fun write(json: String) = Unit
        }
    }

    private val jobs = ConcurrentHashMap<String, Job>()
    private val runs = AtomicLong()
    private val itemsFlow = MutableStateFlow(
        decode(journal.read()).map { if (it.isRunning) it.copy(state = AiWorkState.INTERRUPTED, message = "") else it }
    )
    val items: StateFlow<List<AiWorkItem>> = itemsFlow

    private val draftsFlow = MutableStateFlow<Map<String, List<LiveLesson>>>(emptyMap())

    /** Lessons as the model writes them, by work id. Kept in memory only, until the item leaves the list. */
    val drafts: StateFlow<Map<String, List<LiveLesson>>> = draftsFlow

    private val thinkingFlow = MutableStateFlow<Map<String, WorkThought>>(emptyMap())

    /** What the models are thinking right now, by work id. */
    val thinking: StateFlow<Map<String, WorkThought>> = thinkingFlow

    /** Of the requests that run side by side the first one is shown until it answers, so that the text does not jump. */
    private fun watchThinking(id: String, task: AiTask, run: Long): ThinkingProgress {
        val sources = LinkedHashMap<Any, AiThought>()
        return ThinkingProgress { source, thought ->
            synchronized(sources) {
                if (thought == null) sources.remove(source) else sources[source] = thought
                val first = sources.values.firstOrNull()
                val isRunning = itemsFlow.value.any { it.id == id && it.run == run && it.isRunning }
                if (isRunning) thinkingFlow.update { if (first == null) it - id else it + (id to WorkThought(task, first)) }
            }
        }
    }

    /** Reports from inside a running job. A job that ends without [ready] or [failed] leaves no trace in the list. */
    inner class Handle internal constructor(val id: String) {
        val item: AiWorkItem? get() = itemsFlow.value.firstOrNull { it.id == id }

        fun step(message: String, done: Int = 0, total: Int = 0) =
            change(id) { if (it.isRunning) it.copy(message = message, done = done, total = total) else it }

        /** Shows [lesson] number [index] of this work; may be called from any thread. */
        fun draft(lesson: LiveLesson, index: Int = 0) {
            if (item?.isRunning != true) return
            draftsFlow.update { all ->
                val lessons = all[id].orEmpty()
                // A continued course starts with lessons that are already in the database.
                val padded = if (lessons.size > index) lessons else lessons + List(index + 1 - lessons.size) { LiveLesson() }
                all + (id to padded.mapIndexed { i, old -> if (i == index) lesson else old })
            }
            if (item?.hasText == false && lesson.title.isNotBlank()) change(id) { it.copy(hasText = true) }
        }

        /** From now on a stopped job can be continued from [payload]. */
        fun savePoint(payload: String) {
            change(id) { it.copy(payload = payload, canResume = true) }
            save()
        }

        fun ready(message: String, payload: String = "", canResume: Boolean = false) =
            finish(AiWorkState.READY, message, payload, canResume)

        fun failed(message: String, payload: String = "", canResume: Boolean = false) =
            finish(AiWorkState.FAILED, message, payload, canResume)

        private fun finish(state: AiWorkState, message: String, payload: String, canResume: Boolean) =
            change(id) { if (it.isRunning) it.copy(state = state, message = message, payload = payload, canResume = canResume) else it }
    }

    /**
     * Starts [block]. [onStopped] runs last when the job was stopped or crashed: it must bring the screens
     * that show this work back to their idle state.
     */
    fun start(
        task: AiTask,
        title: String,
        message: String,
        id: String = UUID.randomUUID().toString(),
        onStopped: () -> Unit = {},
        block: suspend Handle.() -> Unit
    ): String {
        val handle = Handle(id)
        val run = runs.incrementAndGet()
        itemsFlow.update { list -> list.filterNot { it.id == id } + AiWorkItem(id, task, title, message = message, run = run) }
        save()
        draftsFlow.update { it - id }
        val waiting = AtomicInteger()
        val quotaWait = QuotaWait { seconds ->
            val left = if (seconds > 0) waiting.incrementAndGet() else waiting.decrementAndGet()
            if (seconds > 0 || left == 0) change(id) { it.copy(waitSeconds = seconds) }
        }
        val job = scope.launch(quotaWait + watchThinking(id, task, run) + AiRun(id, title)) {
            var completed = false
            try {
                handle.block()
                // Some AI calls report a cancelled request as an ordinary failure.
                completed = coroutineContextIsActive()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                handle.failed(describe(e))
            } finally {
                jobs.remove(id, coroutineContext.job)
                close(id, run, completed, onStopped)
            }
        }
        if (job.isActive) jobs[id] = job
        onStarted()
        return id
    }

    private suspend fun coroutineContextIsActive(): Boolean = kotlin.coroutines.coroutineContext.isActive

    private fun close(id: String, run: Long, completed: Boolean, onStopped: () -> Unit) {
        // A stopped job was already moved out of RUNNING by stop(), so what is still running simply ended.
        // A failed work can be continued before its first run gets here: the new item is not this run's to remove.
        itemsFlow.update { list -> list.filterNot { it.id == id && it.run == run && it.isRunning } }
        trim()
        dropDrafts()
        save()
        itemsFlow.value.firstOrNull { it.id == id && it.run == run }
            ?.takeIf { it.state == AiWorkState.READY || it.state == AiWorkState.FAILED }
            ?.let(onFinished)
        // Last: once the screens are idle the same id can be started again, and its new item must not be touched here.
        if (!completed) onStopped()
    }

    /** Stops the work for good; an item that can be continued stays in the list. */
    fun stop(id: String, state: AiWorkState = AiWorkState.STOPPED) {
        itemsFlow.update { list ->
            list.mapNotNull {
                when {
                    it.id != id || !it.isRunning -> it
                    it.canResume || state == AiWorkState.INTERRUPTED -> it.copy(state = state, message = "")
                    else -> null
                }
            }
        }
        dropDrafts()
        save()
        jobs.remove(id)?.cancel()
    }

    fun stopAll(state: AiWorkState = AiWorkState.STOPPED) = items.value.filter { it.isRunning }.forEach { stop(it.id, state) }

    /** The window waiting for [task] was closed while it goes on. */
    fun hide(task: AiTask) = itemsFlow.update { list -> list.map { if (it.task == task && it.isRunning) it.copy(hidden = true) else it } }

    /** Changes the result of a finished work, for example a plan the player edits; the work itself does not start. */
    fun edit(id: String, transform: (AiWorkItem) -> AiWorkItem) {
        change(id) { if (it.isRunning) it else transform(it) }
        save()
    }

    /** Removes a finished item from the list. */
    fun dismiss(id: String) {
        itemsFlow.update { list -> list.filterNot { it.id == id && !it.isRunning } }
        dropDrafts()
        save()
    }

    private fun dropDrafts() {
        val items = itemsFlow.value
        val ids = items.mapTo(HashSet()) { it.id }
        val running = items.filter { it.isRunning }.mapTo(HashSet()) { it.id }
        thinkingFlow.update { all -> all.filterKeys { it in running } }
        draftsFlow.update { all -> all.filterKeys { it in ids } }
    }

    private fun change(id: String, transform: (AiWorkItem) -> AiWorkItem) =
        itemsFlow.update { list -> list.map { if (it.id == id) transform(it) else it } }

    private fun trim() = itemsFlow.update { list ->
        val old = list.filterNot { it.isRunning }.dropLast(MAX_FINISHED).mapTo(HashSet()) { it.id }
        if (old.isEmpty()) list else list.filterNot { it.id in old }
    }

    private fun save() = synchronized(journal) { journal.write(encode(itemsFlow.value)) }

    companion object {
        private const val MAX_FINISHED = 20

        fun encode(items: List<AiWorkItem>): String = JSONArray().apply {
            items.forEach {
                put(
                    JSONObject().put("id", it.id).put("task", it.task.name).put("title", it.title).put("state", it.state.name)
                        .put("message", it.message).put("done", it.done).put("total", it.total)
                        .put("payload", it.payload).put("canResume", it.canResume)
                )
            }
        }.toString()

        fun decode(raw: String): List<AiWorkItem> {
            if (raw.isBlank()) return emptyList()
            val array = runCatching { JSONArray(raw) }.getOrNull() ?: return emptyList()
            return (0 until array.length()).mapNotNull { i ->
                runCatching {
                    val o = array.getJSONObject(i)
                    AiWorkItem(
                        id = o.getString("id"), task = AiTask.valueOf(o.getString("task")), title = o.getString("title"),
                        state = AiWorkState.valueOf(o.getString("state")), message = o.optString("message"),
                        done = o.optInt("done"), total = o.optInt("total"),
                        payload = o.optString("payload"), canResume = o.optBoolean("canResume")
                    )
                }.getOrNull()
            }
        }
    }
}
