package com.warfarellen.netops.arena.data.content

import com.warfarellen.netops.arena.data.ai.AiPrompt
import com.warfarellen.netops.arena.data.content.course.CourseBank
import com.warfarellen.netops.arena.game.events.Bank
import com.warfarellen.netops.arena.model.AppLanguage
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Reads the built-in texts into memory in the background as soon as the app starts. Each of them is read once and kept,
 * so without this the first screen that needs one would read and parse the file on the main thread.
 * A new bank that reads a file belongs here.
 */
object ContentWarmUp {
    private val isStarted = AtomicBoolean()

    fun start(scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)) {
        if (!isStarted.compareAndSet(false, true)) return
        // The first screen needs the lessons and tasks; the rest is read beside them and must not delay them.
        scope.launch { listOf(ChallengeBank.allQuestions, CourseBank.articles, FieldManualBank.articles, TheoryBank.articles, HorizonBank.cards) }
        scope.launch {
            AiPrompt.loadAll()
            Bank.of(AppLanguage.current.tag)
            listOf(DialogBank.clients, DialogBank.interviews, PacketBuilderBank.scenarios, LieBank.tasks, ProtocolTraceBank.traces)
        }
    }
}
