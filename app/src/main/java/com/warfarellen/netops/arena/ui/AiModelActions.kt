package com.warfarellen.netops.arena.ui

import androidx.compose.runtime.Immutable
import com.warfarellen.netops.arena.data.ai.AiActivity
import com.warfarellen.netops.arena.data.ai.AiDepth
import com.warfarellen.netops.arena.data.ai.AiModel
import com.warfarellen.netops.arena.data.ai.AiPrompt
import com.warfarellen.netops.arena.data.ai.AiReasoning
import com.warfarellen.netops.arena.data.ai.AiSampling

/** Everything the AI settings and the sheet inside each mode can change. */
@Immutable
class AiModelActions(
    val save: (AiModel) -> Unit = {},
    val delete: (id: String) -> Unit = {},
    val makeDefault: (id: String) -> Unit = {},
    /** A null id returns the activity to the default model. */
    val assign: (AiActivity, id: String?) -> Unit = { _, _ -> },
    val setDepth: (AiActivity, AiDepth) -> Unit = { _, _ -> },
    val setEffort: (AiActivity, AiReasoning) -> Unit = { _, _ -> },
    val setSampling: (AiActivity, AiSampling) -> Unit = { _, _ -> },
    /** A null text returns the prompt to the standard one. */
    val setPrompt: (AiPrompt, text: String?) -> Unit = { _, _ -> },
    val resetPrompts: () -> Unit = {},
    /** Checks the connection without saving the model. */
    val test: (AiModel, AiSampling) -> Unit = { _, _ -> },
    /** Asks the provider which models the key can use. */
    val loadNames: (AiModel) -> Unit = {}
)
