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

    /** Class with @template + @implements: marker after the name and generic args on the interface. */
    fun testClassTemplateAndImplements() = withMode(enabled = false) {
        doTestProvider(
            "c.php",
            """
            <?php
            interface Collection {}
            /**
             * @template T
             * @implements Collection<T>
             */
            class Bar2/*<# <T> #>*/ implements Collection/*<# <T> #>*/
            {
            }
            """.trimIndent(),
            PhpStanGenericsDeclarativeInlayHintsProvider(),
            testMode = ProviderTestMode.SIMPLE,
        )
    }

    /** Class with @extends: generic args rendered on the parent reference. */
    fun testClassExtends() = withMode(enabled = false) {
        doTestProvider(
            "d.php",
            """
            <?php
            class Base {}
            /**
             * @template T
             * @extends Base<T>
             */
            class Foo/*<# <T> #>*/ extends Base/*<# <T> #>*/
            {
            }
            """.trimIndent(),
            PhpStanGenericsDeclarativeInlayHintsProvider(),
            testMode = ProviderTestMode.SIMPLE,
        )
    }

    /** @param with a generic type over a non-generic native type appends the args (no @template). */
    fun testParamGenericArgsOverNativeType() = withMode(enabled = false) {
        doTestProvider(
            "p.php",
            """
            <?php
            class Foo {}
            interface Collection {}
            /**
             * @param Collection<Foo> ${d}c
             */
            function foo6(Collection/*<# <Foo> #>*/ ${d}c): void {}
            """.trimIndent(),
            PhpStanGenericsDeclarativeInlayHintsProvider(),
            testMode = ProviderTestMode.SIMPLE,
        )
    }

    /** Same for @return over a non-generic native return type. */
    fun testReturnGenericArgsOverNativeType() = withMode(enabled = false) {
        doTestProvider(
            "r.php",
            """
            <?php
            class Foo {}
            interface Collection {}
            /**
             * @return Collection<Foo>
             */
            function foo7(): Collection/*<# <Foo> #>*/ {}
            """.trimIndent(),
            PhpStanGenericsDeclarativeInlayHintsProvider(),
            testMode = ProviderTestMode.SIMPLE,
        )
    }

    /** The additive @param args show regardless of the collapse toggle (nothing is folded). */
    fun testParamGenericArgsAlsoWhenModeOn() = withMode(enabled = true) {
        doTestProvider(
            "po.php",
            """
            <?php
            class Foo {}
            interface Collection {}
            /**
             * @param Collection<Foo> ${d}c
             */
            function foo8(Collection/*<# <Foo> #>*/ ${d}c): void {}
            """.trimIndent(),
            PhpStanGenericsDeclarativeInlayHintsProvider(),
            testMode = ProviderTestMode.SIMPLE,
        )
    }

    /** A plain generic class (no inheritance) still gets the <T> marker after its name. */
    fun testClassTemplateOnly() = withMode(enabled = false) {
        doTestProvider(
            "e.php",
            """
            <?php
            /**
             * @template T
             */
            class Box/*<# <T> #>*/
            {
            }
            """.trimIndent(),
            PhpStanGenericsDeclarativeInlayHintsProvider(),
            testMode = ProviderTestMode.SIMPLE,
        )
    }
}
