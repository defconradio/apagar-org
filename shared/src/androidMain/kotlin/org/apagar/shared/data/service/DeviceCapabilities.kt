package org.apagar.shared.data.service

import android.app.ActivityManager
import android.content.Context
import android.os.Build

/**
 * What the device can realistically run.
 *
 * Gemma 4 E2B is a 2.4 GB model file. Once the weights are resident, plus the KV cache and the
 * runtime's own working set, a device needs comfortably more RAM than the file size or the process
 * is killed mid-generation. Offering the download on a device that cannot hold it produces an
 * out-of-memory crash after a 2.4 GB download, so the gate is checked before the user is asked to
 * spend bandwidth and storage.
 */
data class DeviceCapabilities(
    val totalMemoryBytes: Long,
    val installedMemoryBytes: Long = totalMemoryBytes,
) {
    /**
     * True when the device has enough RAM to host the model. [MIN_TOTAL_MEMORY_BYTES] is the total
     * (not available) memory, because a healthy device reports a lot of "used" memory that the
     * kernel will reclaim under pressure.
     */
    val canRunLargeModel: Boolean
        get() = totalMemoryBytes >= MIN_TOTAL_MEMORY_BYTES

    companion object {
        /**
         * 10 GB: the 2.4 GB model plus its KV cache and runtime overhead needs roughly 3.5 GB of
         * working set, and the system keeps a large share of RAM reserved. Below this threshold the
         * process is killed during generation.
         */
        const val MIN_TOTAL_MEMORY_BYTES = 10L * 1024 * 1024 * 1024

        /** Reads the device's total RAM from the platform. */
        fun from(context: Context): DeviceCapabilities {
            val manager = context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
            val info = ActivityManager.MemoryInfo()
            manager?.getMemoryInfo(info)
            // The advertised figure includes RAM reserved by the kernel on 12 GB phones.
            val installed = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                maxOf(info.advertisedMem, info.totalMem)
            } else info.totalMem
            return DeviceCapabilities(info.totalMem, installed)
        }
    }
}
