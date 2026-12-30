package com.zenkai.recorder.core

import org.junit.Assert.assertEquals
import org.junit.Test

class DeviceModelNamesTest {
    @Test
    fun prefersOemMarketNameProperty() {
        val props = mapOf("ro.product.marketname" to "Xiaomi 15")
        val name = DeviceModelNames.resolve(
            propReader = { props[it] },
            brand = "Xiaomi",
            manufacturer = "Xiaomi",
            model = "24129PN74G",
        )
        assertEquals("Xiaomi 15", name)
    }

    @Test
    fun fallsBackToKnownModelTableWhenPropertyAbsent() {
        val name = DeviceModelNames.resolve(
            propReader = { null },
            brand = "Xiaomi",
            manufacturer = "Xiaomi",
            model = "24129PN74G",
        )
        assertEquals("Xiaomi 15", name)
    }

    @Test
    fun fallsBackToBrandAndModelWithoutDuplicatingBrand() {
        assertEquals(
            "Google Pixel 9 Pro",
            DeviceModelNames.resolve({ null }, "google", "Google", "Pixel 9 Pro"),
        )
        assertEquals(
            "Pixel 9 Pro",
            DeviceModelNames.resolve({ null }, "Pixel", "Pixel", "Pixel 9 Pro"),
        )
    }
}
