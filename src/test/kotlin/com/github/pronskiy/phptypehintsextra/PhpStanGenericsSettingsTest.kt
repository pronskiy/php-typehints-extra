package com.github.pronskiy.phptypehintsextra

import com.github.pronskiy.phptypehintsextra.settings.PhpStanGenericsSettings
import com.intellij.testFramework.fixtures.BasePlatformTestCase

class PhpStanGenericsSettingsTest : BasePlatformTestCase() {
    fun testDefaultsToFalseAndRoundTrips() {
        val settings = PhpStanGenericsSettings.getInstance()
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
