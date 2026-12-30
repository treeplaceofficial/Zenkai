package com.zenkai.recorder.core

import android.os.Build

/**
 * Resolves a human-readable marketing device name (e.g. "Xiaomi 15", "Galaxy S25 Ultra")
 * instead of raw factory codes like "24129PN74G", using:
 * 1. OEM system properties (`ro.product.marketname`, `ro.vendor.oplus.market.name`, etc.)
 * 2. Compact local fallback table for common models
 * 3. Clean `Brand Model` fallback without duplicating the brand prefix.
 */
object DeviceModelNames {
    private val MARKET_PROPS = listOf(
        "ro.product.marketname",
        "ro.product.vendor.marketname",
        "ro.product.odm.marketname",
        "ro.vendor.oplus.market.name",
        "ro.oppo.market.name",
        "ro.vivo.market.name",
        "ro.config.marketing_name",
    )

    private val KNOWN_MODELS: Map<String, String> = mapOf(
        "24129PN74G" to "Xiaomi 15",
        "24129PN74C" to "Xiaomi 15",
        "2410DPN6CC" to "Xiaomi 15 Pro",
        "25010PN30G" to "Xiaomi 15 Ultra",
        "23127PN0CG" to "Xiaomi 14",
        "23116PN5BC" to "Xiaomi 14 Pro",
        "24030PN60G" to "Xiaomi 14 Ultra",
        "24117RK2CG" to "POCO F7 Ultra",
        "24116RKC7G" to "POCO F7 Pro",
        "SM-S938B" to "Samsung Galaxy S25 Ultra",
        "SM-S936B" to "Samsung Galaxy S25+",
        "SM-S931B" to "Samsung Galaxy S25",
        "SM-S928B" to "Samsung Galaxy S24 Ultra",
        "SM-S921B" to "Samsung Galaxy S24",
        "RMX5061" to "Realme GT 7 Pro",
        "RMX5010" to "Realme GT 7",
        "CPH2653" to "OnePlus 13",
        "CPH2581" to "OnePlus 12",
    )

    private fun readSystemProperty(key: String): String? = runCatching {
        val cls = Class.forName("android.os.SystemProperties")
        val get = cls.getMethod("get", String::class.java, String::class.java)
        (get.invoke(null, key, "") as? String)?.trim()?.takeIf { it.isNotEmpty() }
    }.getOrNull()

    /** Pure resolver for deterministic unit testing and runtime use. */
    internal fun resolve(
        propReader: (String) -> String?,
        brand: String,
        manufacturer: String,
        model: String,
    ): String {
        for (prop in MARKET_PROPS) {
            val v = propReader(prop)?.trim()
            if (!v.isNullOrEmpty() && !v.equals("unknown", ignoreCase = true)) {
                return v
            }
        }
        KNOWN_MODELS[model.trim().uppercase()]?.let { return it }
        val cleanModel = model.trim()
        val cleanBrand = manufacturer.trim().ifEmpty { brand.trim() }
        if (cleanBrand.isEmpty()) return cleanModel
        return if (cleanModel.startsWith(cleanBrand, ignoreCase = true)) {
            cleanModel
        } else {
            val titleBrand = cleanBrand.replaceFirstChar { if (it.isLowerCase()) it.titlecase() else it.toString() }
            "$titleBrand $cleanModel"
        }
    }

    fun humanName(): String = resolve(
        propReader = ::readSystemProperty,
        brand = Build.BRAND.orEmpty(),
        manufacturer = Build.MANUFACTURER.orEmpty(),
        model = Build.MODEL.orEmpty(),
    )

    fun rawIdentifier(): String = "${Build.MANUFACTURER} ${Build.MODEL}".trim()
}
