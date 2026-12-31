package org.apagar.shared.data.service

import android.content.SharedPreferences
import com.google.ai.edge.litertlm.ThinkingConfig
import org.apagar.shared.domain.model.LocalModelCatalogue
import org.apagar.shared.domain.model.LocalModelOption

/** Only enable exports whose chat templates support a separate thought channel. */
internal enum class LiteRtThinking(val defaultEnabled: Boolean, val budget: Int) {
    QWEN_SMALL(true, 256),
    QWEN_LARGE(false, 256),
    GEMMA_4(false, 64),
    MEDGEMMA(false, 64);

    fun config(enabled: Boolean) = ThinkingConfig(enableThinking = enabled, thinkingTokenBudget = budget)

    companion object {
        fun forModel(option: LocalModelOption?): LiteRtThinking? = when (option) {
            LocalModelCatalogue.QWEN3_0_6B -> QWEN_SMALL
            LocalModelCatalogue.QWEN3_1_7B -> QWEN_LARGE
            LocalModelCatalogue.GEMMA_4_E2B -> GEMMA_4
            LocalModelCatalogue.MEDGEMMA_2_E4B -> MEDGEMMA
            else -> null
        }
    }
}

internal class LiteRtThinkingPreferences(private val preferences: SharedPreferences) {
    fun configFor(option: LocalModelOption): ThinkingConfig? = LiteRtThinking.forModel(option)?.let {
        it.config(preferences.getBoolean("thinking.${option.id}", it.defaultEnabled))
    }

    fun save(modelId: String, enabled: Boolean): Boolean {
        if (LiteRtThinking.forModel(LocalModelCatalogue.byId(modelId)) == null) return false
        preferences.edit().putBoolean("thinking.$modelId", enabled).apply()
        return true
    }
}
