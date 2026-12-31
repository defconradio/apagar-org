package org.apagar.shared.data.service

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

internal object VoiceFiles {
    private const val REVISION = "0b8ad96c026b90e3d47e20fa2b3d7b0c87a68239"
    const val BASE = "https://huggingface.co/TelegramMessenger/TinyASR/resolve/$REVISION/models/"
    const val ES = "en-es-it-pt.tzf"
    const val EN = "en-ru-uk.tzf"
    const val VAD = "silero_vad.onnx"
    const val LID = "tinylid.bin"
    val hashes = mapOf(
        VAD to "4f4fd094f7d05a852d037c5c190c91fd2c0b87047f4f788da63ad7322e7fbc13",
        LID to "40237963d6012b31ac8a62a3efe887f0a1a1a07ed6dd99bf0b3e48b739029876",
        ES to "7f2dcfcf16abd076769291aff538afa48ae08697c1ec69b90c7b9896f28b2e20",
        EN to "5215d4e6c90b9c119f1267862d83833ba5b6ea9c28c5df4ebefe4265e26f2f53",
    )
}

/** The streaming API replaces the tentative tail, never the previous committed sentences. */
internal class TinyTranscript {
    private val committed = StringBuilder()
    private var partial = ""

    fun accept(events: String): String {
        for (event in Json.parseToJsonElement(events).jsonArray) {
            val item = event.jsonObject
            when (item["type"]?.jsonPrimitive?.content) {
                "commit" -> {
                    committed.appendWords(item, "words")
                    partial = ""
                }
                "partial" -> partial = buildString {
                    appendWords(item, "open")
                    appendWords(item, "tail")
                }
            }
        }
        return "$committed $partial".trim()
    }

    private fun StringBuilder.appendWords(event: JsonObject, key: String) {
        for (word in event[key]?.jsonArray.orEmpty()) {
            val fields = word.jsonObject
            if (isNotEmpty() && fields["join"]?.jsonPrimitive?.booleanOrNull != true) append(' ')
            append(fields.getValue("text").jsonPrimitive.content)
        }
    }
}
