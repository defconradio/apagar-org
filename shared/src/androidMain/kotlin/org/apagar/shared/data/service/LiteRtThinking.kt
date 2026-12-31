package org.apagar.shared.data.service

import android.content.SharedPreferences
import com.google.ai.edge.litertlm.ThinkingConfig
import org.apagar.shared.domain.model.LocalModelCatalogue
import org.apagar.shared.domain.model.LocalModelOption

private const val QWEN_THINKING_TOKENS = 256
private const val GEMMA_THINKING_TOKENS = 64

/** Only enable exports whose chat templates support a separate thought channel. */
internal enum class LiteRtThinking(val defaultEnabled: Boolean, val budget: Int) {
    QWEN_SMALL(true, QWEN_THINKING_TOKENS),
    QWEN_LARGE(false, QWEN_THINKING_TOKENS),
    GEMMA_4(false, GEMMA_THINKING_TOKENS),
    MEDGEMMA(false, GEMMA_THINKING_TOKENS);

    fun config(enabled: Boolean) = ThinkingConfig(enableThinking = enabled, thinkingTokenBudget = budget)

    companion object {
        fun forModel(option: LocalModelOption?): LiteRtThinking? = when (option) {
            LocalModelCatalogue.QWEN3_0_6B -> QWEN_SMALL
            LocalModelCatalogue.QWEN3_1_7B -> QWEN_LARGE
            LocalModelCatalogue.GEMMA_4_E2B, LocalModelCatalogue.GEMMA_4_COMMUNITY -> GEMMA_4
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
