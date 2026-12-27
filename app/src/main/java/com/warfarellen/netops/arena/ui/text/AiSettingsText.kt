package com.warfarellen.netops.arena.ui.text

import com.warfarellen.netops.arena.model.AppLanguage
import com.warfarellen.netops.arena.R
import com.warfarellen.netops.arena.data.ai.AiActivity
import com.warfarellen.netops.arena.data.ai.AiConfig
import com.warfarellen.netops.arena.data.ai.AiModeSetup
import com.warfarellen.netops.arena.data.ai.AiReasoning
import com.warfarellen.netops.arena.data.ai.AiSettingsPlan
import com.warfarellen.netops.arena.data.ai.AiSettingsPlan.Reason
import com.warfarellen.netops.arena.data.ai.SamplingParam
import com.warfarellen.netops.arena.data.ai.setupOf
import com.warfarellen.netops.arena.model.AppText
import com.warfarellen.netops.arena.ui.components.reasoningTitleRes
import com.warfarellen.netops.arena.ui.components.titleRes

/** What a change of the AI settings really does, in the app's own words: the assistant's text may say something else. */
object AiSettingsText {
    fun of(plan: AiSettingsPlan, before: AiConfig): String = buildList {
        // Modes that change in the same way share a line.
        plan.changes.entries.groupBy({ (mode, setup) -> difference(before, mode, setup) }, { it.key }).forEach { (change, modes) ->
            add("• " + modes.joinToString("; ") { AppText.get(it.titleRes()) } + "\n   " + change.joinToString("\n   "))
        }
        addAll(problems(plan))
    }.joinToString("\n")

    /** Why there is nothing to change. */
    fun nothing(plan: AiSettingsPlan): String =
        (listOf(AppText.get(R.string.assistant_settings_nothing)) + problems(plan)).joinToString("\n")

    private fun difference(config: AiConfig, mode: AiActivity, after: AiModeSetup): List<String> {
        val before = config.setupOf(mode)
        fun line(title: Int, from: String, to: String) = if (from == to) null else AppText.get(R.string.assistant_settings_line, AppText.get(title), from, to)
        return listOfNotNull(
            line(R.string.ai_activity_model, model(config, before.modelId), model(config, after.modelId)),
            line(R.string.assistant_settings_thinking, thinking(before.thinking), thinking(after.thinking)),
            line(R.string.ai_mode_depth, AppText.get(before.depth.titleRes()), AppText.get(after.depth.titleRes()))
        ) + SamplingParam.entries.mapNotNull { line(it.titleRes(), value(before.sampling[it]), value(after.sampling[it])) }
    }

    private fun model(config: AiConfig, id: String?): String =
        config.models.find(id)?.modelName ?: AppText.get(R.string.ai_mode_model_default, config.models.default?.modelName.orEmpty())

    private fun thinking(r: AiReasoning): String = AppText.get(
        if (r.byDepth) R.string.ai_reasoning_by_depth else if (!r.enabled) R.string.ai_reasoning_no_thinking else reasoningTitleRes(r.effort)
    ).lowercase()

    private fun value(v: Double?): String = v?.let { "%.2f".format(AppLanguage.current.locale, it).trimEnd('0').trimEnd(',', '.') } ?: AppText.get(R.string.ai_reasoning_auto)

    private fun problems(plan: AiSettingsPlan): List<String> = plan.skipped.groupBy({ it.reason to it.subject }, { it.activity }).map { (what, modes) ->
        val (reason, subject) = what
        val text = AppText.get(
            when (reason) {
                Reason.UNKNOWN_MODE -> R.string.assistant_settings_unknown_mode
                Reason.UNKNOWN_MODEL -> R.string.assistant_settings_unknown_model
                Reason.NO_KEY -> R.string.assistant_settings_no_key
                Reason.UNKNOWN_VALUE -> R.string.assistant_settings_unknown_value
                Reason.SAMPLING_FIXED -> R.string.assistant_settings_sampling
                Reason.NO_THINKING -> R.string.assistant_settings_no_thinking
                Reason.ALWAYS_THINKS -> R.string.assistant_settings_always_thinks
            },
            SamplingParam.entries.firstOrNull { it.field == subject }?.let { AppText.get(it.titleRes()) } ?: subject
        )
        val where = modes.filterNotNull()
        "– " + text + if (where.isEmpty()) "" else " (" + where.joinToString("; ") { AppText.get(it.titleRes()) } + ")"
    }
}
