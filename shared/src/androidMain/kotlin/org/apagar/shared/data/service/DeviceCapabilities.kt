package org.apagar.shared.data.service

import android.app.ActivityManager
import android.content.Context

/**
 * What the device can realistically run.
 *
 * A 4-bit Gemma 3 1B still needs roughly 1.5-2 GB of working memory once the runtime, the KV cache
 * and the model are all resident. Offering the download on a device that cannot hold it produces an
 * out-of-memory crash after a 530 MB download, so the gate is checked before the user is asked to
 * spend bandwidth and storage.
 */
data class DeviceCapabilities(
    val totalMemoryBytes: Long,
) {
    /**
     * True when the device has enough RAM to host the model. [MIN_TOTAL_MEMORY_BYTES] is the total
     * (not available) memory, because a healthy device reports a lot of "used" memory that the
     * kernel will reclaim under pressure.
     */
    val canRunLargeModel: Boolean
        get() = totalMemoryBytes >= MIN_TOTAL_MEMORY_BYTES

    companion object {
        /** 6 GB: comfortably above the ~2 GB a 1B model needs, below a mid-range 4 GB phone. */
        const val MIN_TOTAL_MEMORY_BYTES = 6L * 1024 * 1024 * 1024

        /** Reads the device's total RAM from the platform. */
        fun from(context: Context): DeviceCapabilities {
            val manager = context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
            val info = ActivityManager.MemoryInfo()
            manager?.getMemoryInfo(info)
            return DeviceCapabilities(totalMemoryBytes = info.totalMem)
        }
    }
}
