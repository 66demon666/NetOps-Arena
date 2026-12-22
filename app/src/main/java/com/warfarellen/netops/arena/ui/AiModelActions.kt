package com.warfarellen.netops.arena.ui

import androidx.compose.runtime.Immutable
import com.warfarellen.netops.arena.data.ai.AiActivity
import com.warfarellen.netops.arena.data.ai.AiDepth
import com.warfarellen.netops.arena.data.ai.AiModel

/** Everything the AI settings screen can change. */
@Immutable
class AiModelActions(
    val save: (AiModel) -> Unit = {},
    val delete: (id: String) -> Unit = {},
    val makeDefault: (id: String) -> Unit = {},
    /** A null id returns the activity to the default model. */
    val assign: (AiActivity, id: String?) -> Unit = { _, _ -> },
    val setDepth: (AiActivity, AiDepth) -> Unit = { _, _ -> },
    /** Checks the connection without saving the model. */
    val test: (AiModel) -> Unit = {},
    /** Asks the provider which models the key can use. */
    val loadNames: (AiModel) -> Unit = {}
)
