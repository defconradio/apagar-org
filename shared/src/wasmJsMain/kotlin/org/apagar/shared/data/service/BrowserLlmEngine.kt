@file:OptIn(kotlin.js.ExperimentalWasmJsInterop::class)

package org.apagar.shared.data.service

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import org.apagar.shared.domain.model.BackendPreference
import org.apagar.shared.domain.model.CpuTiming
import org.apagar.shared.domain.model.DeviceSupport
import org.apagar.shared.domain.model.DownloadOutcome
import org.apagar.shared.domain.model.EngineAvailability
import org.apagar.shared.domain.model.InferenceBackend
import org.apagar.shared.domain.model.LocalModelChooser
import org.apagar.shared.domain.model.LocalModelMenu
import org.apagar.shared.domain.model.LocalModelSelection
import org.apagar.shared.domain.service.BackendControl
import org.apagar.shared.domain.service.ChatTurn
import org.apagar.shared.domain.service.CpuControl
import org.apagar.shared.domain.service.GenerationChunk
import org.apagar.shared.domain.service.ThinkingControl
import org.apagar.shared.domain.service.TurnBasedEngine

internal class BrowserLlmEngine : TurnBasedEngine {
    override val backend: InferenceBackend get() = model.backend
    private val models = BrowserModel.catalogue()
    private var model = models.first()
    private val worker = BrowserModelWorker()
    override val modelDownloads = BrowserModelDownloads(worker) {
        initialize()
        models
    }
    private var initialized = false

    private suspend fun initialize() {
        if (initialized) return
        // Group probes so each worker starts once, without loading weights.
        models.forEach { it.probe(worker, InferenceBackend.WEBGPU) }
        models.forEach { it.probe(worker, InferenceBackend.WASM_CPU) }
        models.forEach { it.activate() }
        val pinned = WebModelSelection.load()?.modelId
        val compatible = models.filter { it.availability != EngineAvailability.UNAVAILABLE }
        model = compatible.firstOrNull { it.id == pinned }
            ?: LocalModelChooser.defaultModel(compatible, BrowserModel::id) { it.cached }
            ?: models.first()
        initialized = true
    }

    override suspend fun support(): DeviceSupport {
        initialize()
        val status = model.availability
        val summary = when (status) {
            EngineAvailability.UNAVAILABLE -> model.choice().blockedReason.orEmpty()
            EngineAvailability.AVAILABLE -> "${model.name} está listo en este navegador."
            else -> "${model.name} · ${model.requirements}"
        }
        return DeviceSupport(
            status, summary, canDownload = status == EngineAvailability.DOWNLOADABLE, backend = backend,
        )
    }

    override suspend fun modelMenu(): LocalModelMenu {
        initialize()
        val cpu = model.cpu && model.availability != EngineAvailability.UNAVAILABLE
        return LocalModelMenu(
            choices = models.map { it.choice() },
            effectiveId = model.id.takeIf { model.availability != EngineAvailability.UNAVAILABLE },
            cpuSettings = if (cpu) worker.settingsFor(model) else null,
            thinking = if (cpu) worker.thinkingFor(model) else null,
        )
    }

    override suspend fun selectModel(modelId: String): Boolean {
        initialize()
        val next = models.firstOrNull {
            it.id == modelId && it.availability != EngineAvailability.UNAVAILABLE
        } ?: return false
        // Discard the previous model and its conversation before loading another.
        val previous = model.backend
        next.activate()
        if (next !== model || previous != next.backend) worker.close()
        model = next
        WebModelSelection.save(LocalModelSelection(modelId))
        return true
    }

    override suspend fun downloadModel(onProgress: (Float?) -> Unit): DownloadOutcome {
        if (!support().canDownload) return DownloadOutcome.NotAvailable
        var failure: String? = null
        val result = worker.execute("download", model, onFailure = { failure = it }) {
            onProgress(it.progress?.toFloat()?.coerceIn(0f, 1f))
        }
        return if (result?.cached == true) {
            model.markCached(model.backend, true)
            DownloadOutcome.Completed
        } else if (failure == "quota") {
            DownloadOutcome.Failed("No hay espacio en el navegador. Libera espacio y vuelve a intentarlo.")
        } else if (failure == "integrity") {
            DownloadOutcome.Failed("El archivo no coincide con el modelo original. Vuelve a descargarlo.")
        } else {
            val memory = if (model.cpu) "RAM" else "gráfica"
            DownloadOutcome.Failed(
                "No se pudo cargar ${model.name}. Revisa la conexión, el espacio y la memoria $memory.",
            )
        }
    }

    override suspend fun deleteModel(modelId: String): DownloadOutcome {
        initialize()
        val target = models.firstOrNull { it.id == modelId && it.backends == null }
            ?: return DownloadOutcome.NotAvailable
        return backendControl.delete(modelId, target.backend)
    }

    override val backendControl: BackendControl = object : BackendControl {
        override fun select(modelId: String, preference: BackendPreference): Boolean {
            val target = models.firstOrNull { it.id == modelId } ?: return false
            val previous = target.backend
            val accepted = target.choose(preference)
            if (accepted && target === model && previous != target.backend) worker.close()
            return accepted
        }

        override suspend fun delete(modelId: String, backend: InferenceBackend): DownloadOutcome {
            initialize()
            val target = models.firstOrNull { it.id == modelId && it.installed(backend) }
                ?: return DownloadOutcome.NotAvailable
            val active = target === model && target.backend == backend
            val remover = if (active) worker else BrowserModelWorker()
            val deleted = try {
                remover.fileCommand("delete", target.id, backend) != null
            } finally {
                if (remover !== worker) remover.close()
            }
            return if (deleted) {
                if (active) worker.close()
                target.markCached(backend, false)
                DownloadOutcome.Completed
            } else {
                DownloadOutcome.Failed("No se pudo eliminar ${target.name} del navegador.")
            }
        }
    }

    override suspend fun warmUp(): Boolean =
        model.cached && worker.execute("warmup", model)?.cached == true

    override val cpuControl = CpuControl {
        worker.configure(model, it)
        models.forEach { entry -> entry.refreshCpuRate(worker) }
    }

    override val thinkingControl = ThinkingControl { modelId, enabled ->
        model.id == modelId && worker.setThinking(model, enabled)
    }

    override fun generateTurn(turn: ChatTurn): Flow<GenerationChunk> = flow {
        if (support().availability != EngineAvailability.AVAILABLE) return@flow
        var failure: String? = null
        var timing: WorkerReply? = null
        val answer = StringBuilder()
        val result = worker.execute("generate", model, turn, onFailure = { failure = it }) { reply ->
            val text = reply.text
            val delta = reply.delta
            if (delta != null) {
                answer.append(delta)
                emit(GenerationChunk.Text(answer.toString(), reply.output))
            } else if (text != null) {
                if (model.cpu) answer.clear().append(text)
                emit(GenerationChunk.Text(text, reply.output))
            } else {
                reply.output?.let { count ->
                    if (count >= MIN_TIMED_TOKENS) timing = reply
                    val cpu = reply.threads?.let {
                        CpuTiming(
                            it, reply.loadMs, reply.firstMs ?: 0, reply.decodeRate?.toFloat(),
                            reply.encodeMs, reply.prefillMs,
                        )
                    }
                    emit(GenerationChunk.Usage(count, reply.input, cpu))
                }
            }
        }
        if (result == null) {
            emit(GenerationChunk.Failure(model.failureMessage(failure)))
            model.probe(worker, model.backend)
        } else {
            timing?.let { reply -> reply.decodeRate?.let { model.recordRate(it, reply.threads) } }
        }
    }

    override fun resetConversation() {
        // CPU generation is stateless between calls; WebLLM may keep a GPU KV cache.
        if (!model.cpu) worker.close()
    }

    override fun close() = worker.close()

    private companion object {
        const val MIN_TIMED_TOKENS = 8
    }
}

private fun BrowserModel.failureMessage(code: String?): String {
    val detail = when (code) {
        "cache" -> "Faltan archivos en el navegador. Vuelve a descargar el modelo."
        "load" -> "No se pudo cargar el modelo guardado. Recarga la página e inténtalo de nuevo."
        "tokenizer" -> "No se pudo iniciar el tokenizador del modelo guardado."
        "template" -> "No se pudo preparar el formato de la conversación."
        "inference" -> "No se pudo ejecutar el modelo local en la CPU."
        "memory" -> "No hay memoria suficiente. Cierra otras pestañas o elige un modelo más pequeño."
        "timeout" -> "El modelo no respondió durante 3 minutos. Prueba con una pregunta más corta."
        "empty" -> "El modelo terminó sin generar texto visible. Prueba con otra pregunta."
        "worker" -> "Se interrumpió el proceso del navegador. Recarga la página."
        else -> "Falló la generación local. Prueba con un chat nuevo."
    }
    return "$name: $detail"
}
