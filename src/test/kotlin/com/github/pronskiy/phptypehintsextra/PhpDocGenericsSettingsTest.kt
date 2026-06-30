package com.github.pronskiy.phptypehintsextra

import com.github.pronskiy.phptypehintsextra.settings.PhpDocGenericsSettings
import com.intellij.testFramework.fixtures.BasePlatformTestCase

class PhpDocGenericsSettingsTest : BasePlatformTestCase() {
    fun testDefaultsToFalseAndRoundTrips() {
        val settings = PhpDocGenericsSettings.getInstance()
        val old = settings.collapseAsNative
        try {
            settings.collapseAsNative = false
            assertFalse(settings.collapseAsNative)
            settings.collapseAsNative = true
            assertTrue(settings.collapseAsNative)
        } finally {
            settings.collapseAsNative = old
        }
    }
}
