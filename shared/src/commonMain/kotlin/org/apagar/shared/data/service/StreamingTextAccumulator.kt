package org.apagar.shared.data.service

/**
 * Normalizes streamed model output into a cumulative snapshot.
 *
 * The platform streams disagree on chunk semantics: Chrome's `promptStreaming()` and ML Kit's
 * `generateContentStream()` are documented to deliver *delta* chunks, but observed runtime versions
 * also emit the full text so far. [append] accepts both by treating a chunk that extends the text
 * already seen as a delta and a chunk that restarts it as a fresh cumulative snapshot.
 */
internal class StreamingTextAccumulator {

    private var accumulated = ""

    /** Folds [chunk] in and returns the full text produced so far. */
    fun append(chunk: String): String {
        accumulated = when {
            chunk.isEmpty() -> accumulated
            accumulated.isEmpty() -> chunk
            chunk.startsWith(accumulated) -> chunk
            else -> accumulated + chunk
        }
        return accumulated
    }

    /** Full text produced so far. */
    fun text(): String = accumulated
}
