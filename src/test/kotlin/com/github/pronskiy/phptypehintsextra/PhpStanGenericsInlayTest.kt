package com.github.pronskiy.phptypehintsextra

import com.github.pronskiy.phptypehintsextra.hints.PhpStanGenericsDeclarativeInlayHintsProvider
import com.github.pronskiy.phptypehintsextra.settings.PhpStanGenericsSettings
import com.intellij.testFramework.utils.inlays.declarative.DeclarativeInlayHintsProviderTestCase

class PhpStanGenericsInlayTest : DeclarativeInlayHintsProviderTestCase() {
    private val d = "$"

    private fun withMode(enabled: Boolean, block: () -> Unit) {
        val settings = PhpStanGenericsSettings.getInstance()
        val old = settings.collapseAsNative
        settings.collapseAsNative = enabled
        try {
            block()
        } finally {
            settings.collapseAsNative = old
        }
    }

    /** Mode off: only the additive `<T of Foo>` marker after the function name. */
    fun testMarkerAfterName() = withMode(enabled = false) {
        doTestProvider(
            "a.php",
            """
            <?php
            class Foo {}
            /**
             * @template T of Foo
             */
            function foo/*<# <T of Foo> #>*/(${d}p) {}
            """.trimIndent(),
            PhpStanGenericsDeclarativeInlayHintsProvider(),
            testMode = ProviderTestMode.SIMPLE,
        )
    }

    /** Mode on: marker plus @param / @return substitution inlays next to the (folded) native types. */
    fun testSubstitutionWhenModeOn() = withMode(enabled = true) {
        doTestProvider(
            "b.php",
            """
            <?php
            class Foo {}
            /**
             * @template T of Foo
             * @param T ${d}p
             * @return T
             */
            function foo/*<# <T of Foo> #>*/(Foo/*<# T #>*/ ${d}p): Foo/*<# T #>*/ {}
            """.trimIndent(),
            PhpStanGenericsDeclarativeInlayHintsProvider(),
            testMode = ProviderTestMode.SIMPLE,
        )
    }
}
