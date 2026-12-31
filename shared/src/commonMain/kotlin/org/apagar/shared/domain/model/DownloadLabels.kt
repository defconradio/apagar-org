package org.apagar.shared.domain.model

private const val MB = 1_000_000L
private const val MB_PER_GB = 1_000L
private const val HUNDREDTHS = 100L

/** Decimal units match Android storage. Only the displayed number is rounded. */
fun downloadSize(bytes: Long): String {
    val megabytes = (bytes + MB / 2) / MB
    if (megabytes < MB_PER_GB) return if (bytes in 1 until MB) "<1 MB" else "$megabytes MB"
    val scale = MB * MB_PER_GB / HUNDREDTHS
    val hundredths = (bytes + scale / 2) / scale
    val whole = hundredths / HUNDREDTHS
    val decimals = (hundredths % HUNDREDTHS).toString().padStart(2, '0').trimEnd('0')
    return if (decimals.isEmpty()) "$whole GB" else "$whole,$decimals GB"
}

fun downloadLabel(bytes: Long, downloaded: Boolean): String {
    val status = if (downloaded) "Descargado" else "Por descargar"
    return "$status · ${downloadSize(bytes)}"
}
