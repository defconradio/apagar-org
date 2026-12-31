package org.apagar.shared.domain.model

/**
 * Turns the catalogue and the platform's own model into the rows the chooser shows.
 *
 * Pure Kotlin, so the rules about what is offered and what is refused can be unit tested without a
 * device. The two refusals are deliberately different: the platform model is refused because the
 * *system* lacks the runtime, while a catalogue option is refused because the *device* lacks the
 * memory.
 */
object LocalModelChooser {

    /** Keep the picker order independent of the first selection. MedGemma is always opt-in. */
    fun <T> defaultModel(compatible: List<T>, id: (T) -> String, installed: (T) -> Boolean): T? {
        val general = compatible.filter {
            id(it) != LocalModelCatalogue.MEDGEMMA_2_E4B.id && CommunityEdition.byId(id(it)) == null
        }
        return general.firstOrNull(installed)
            ?: general.firstOrNull { id(it) == LocalModelCatalogue.GEMMA_3_270M.id }
            ?: general.firstOrNull()
    }

    /** Where the platform model comes from, as the first row of the chooser. */
    fun platformChoice(support: DeviceSupport, manager: String = "el sistema"): ModelChoice {
        val canRun = canServe(support.availability)
        return ModelChoice(
            id = PlatformModel.ID,
            displayName = PlatformModel.DISPLAY_NAME,
            subtitle = when (support.availability) {
                EngineAvailability.DOWNLOADABLE -> "Por descargar · Administrado por $manager"
                EngineAvailability.DOWNLOADING -> "Descargando…"
                EngineAvailability.AVAILABLE -> "Descargado · Administrado por $manager"
                EngineAvailability.UNAVAILABLE -> support.summary
            },
            enabled = canRun,
            // The platform's own explanation names the missing piece — AICore, the browser version,
            // the OS release — which is more use to the user than a generic "unavailable".
            blockedReason = if (canRun) null else support.summary,
        )
    }

    /** The platform model as a whole menu, for engines whose only model is the platform's. */
    fun platformMenu(
        support: DeviceSupport,
        requirements: List<String> = emptyList(),
        manager: String = "el sistema",
    ): LocalModelMenu {
        val choice = platformChoice(support, manager).copy(requirements = requirements)
        return LocalModelMenu(
            choices = listOf(choice),
            effectiveId = choice.id.takeIf { choice.enabled },
        )
    }

    /** The catalogue options this device has the memory to run, best first. */
    fun choices(
        deviceMemoryBytes: Long,
        installedBytes: Long = deviceMemoryBytes,
        downloaded: (LocalModelOption) -> Long? = { null },
    ): List<ModelChoice> = LocalModelCatalogue.all.map { option ->
        choiceFor(option, fits(option, deviceMemoryBytes, installedBytes), downloaded(option))
    }

    /**
     * True when the device can host [option].
     *
     * A device that reports no memory at all is not gated: the value is unknown rather than zero, and
     * refusing every model on an unknown reading would make the chooser useless.
     */
    fun fits(option: LocalModelOption, deviceMemoryBytes: Long, installedBytes: Long = deviceMemoryBytes): Boolean {
        val memory = if (option == LocalModelCatalogue.MEDGEMMA_2_E4B) installedBytes else deviceMemoryBytes
        return memory <= 0L || memory >= option.minTotalMemoryBytes
    }

    private fun choiceFor(option: LocalModelOption, fits: Boolean, bytes: Long?): ModelChoice {
        val runtime = if (option == LocalModelCatalogue.GEMMA_3_270M) "CPU" else "GPU"
        val status = downloadLabel(bytes ?: option.sizeBytes, bytes != null)
        return ModelChoice(
            id = option.id,
            displayName = option.displayName,
            subtitle = if (CommunityEdition.byId(option.id) == null) "$status · LiteRT-LM ($runtime)" else status,
            downloadedBytes = bytes,
            enabled = fits,
            blockedReason = if (fits) null else "Requiere ${option.requiredMemoryGigabytes} GB de RAM.",
            isAppOwned = true,
            requirements = listOfNotNull(
                "App Android con LiteRT-LM. No requiere AICore.",
                "Al menos ${option.requiredMemoryGigabytes} GB de RAM total.",
                "Descarga: ${option.sizeLabel}. Deja espacio adicional para la instalación.",
                // The Gemma 3 build comes from a third-party mirror under the Gemma licence.
                if (option == LocalModelCatalogue.GEMMA_3_270M) {
                    "Gemma 3 270M (CPU) · apbaxel/gemma-3-270m-it · https://gemma.ai/resources/terms/"
                } else {
                    null
                },
            ),
        )
    }

    /** An availability that means the model can be used, now or after a download. */
    private fun canServe(availability: EngineAvailability): Boolean = when (availability) {
        EngineAvailability.AVAILABLE,
        EngineAvailability.DOWNLOADABLE,
        EngineAvailability.DOWNLOADING,
        -> true

        EngineAvailability.UNAVAILABLE -> false
    }
}
