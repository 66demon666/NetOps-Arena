package com.warfarellen.netops.arena.ui

import com.warfarellen.netops.arena.data.ai.AiActivity
import com.warfarellen.netops.arena.data.ai.AiPrompt

/** A page of the AI settings. */
sealed interface AiSettingsPage {
    /** Models with keys, every mode, the prompts. */
    data object Main : AiSettingsPage

    data class Mode(val activity: AiActivity) : AiSettingsPage

    /** Prompts of one mode; null = all of them. */
    data class Prompts(val activity: AiActivity?) : AiSettingsPage

    /** Spending, balance and the log of generations. */
    data object Usage : AiSettingsPage

    /** Who reads theory aloud, the keys for that and what it costs. */
    data object Voice : AiSettingsPage

    /** Lessons that are already read aloud, and where they are kept. */
    data object Recordings : AiSettingsPage

    /** How fast the models answered. */
    data object Speed : AiSettingsPage

    /** The requests of one generation from the log. */
    data class UsageRun(val runId: String) : AiSettingsPage

    data class Prompt(val prompt: AiPrompt) : AiSettingsPage
}
