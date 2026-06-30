package com.github.pronskiy.phptypehintsextra

import com.github.pronskiy.phptypehintsextra.hints.PhpTypeInlayHintsProvider
import com.intellij.testFramework.utils.inlays.declarative.DeclarativeInlayHintsProviderTestCase

class PhpTypeInlayTest : DeclarativeInlayHintsProviderTestCase() {
    private val d = "$"

    private val allOn = mapOf(
        "php.types.variables" to true,
        "php.types.foreach" to true,
        "php.types.returns" to true,
        "php.types.chains" to true,
    )

    private fun check(text: String, options: Map<String, Boolean> = allOn) {
        doTestProvider("a.php", text, PhpTypeInlayHintsProvider(), enabledOptions = options, testMode = ProviderTestMode.SIMPLE)
    }

    fun testVariableClassType() = check(
        """
        <?php
        class Foo {}
        ${d}a/*<# : Foo #>*/ = new Foo();
        """.trimIndent(),
    )

    fun testVariableScalarType() = check(
        """
        <?php
        ${d}c/*<# : int #>*/ = 42;
        """.trimIndent(),
    )

    fun testOnlyFirstAssignmentAnnotated() = check(
        """
        <?php
        ${d}a/*<# : int #>*/ = 1;
        ${d}a = 2;
        """.trimIndent(),
    )

    fun testForeachValue() = check(
        """
        <?php
        class Foo {}
        foreach ([new Foo()] as ${d}item/*<# : Foo #>*/) {
        }
        """.trimIndent(),
    )

    fun testInferredReturnType() = check(
        """
        <?php
        class Foo {}
        function makeFoo()/*<# : Foo #>*/ {
            return new Foo();
        }
        """.trimIndent(),
    )

    fun testDeclaredReturnTypeNotAnnotated() = check(
        """
        <?php
        function answer(): int {
            return 42;
        }
        """.trimIndent(),
    )

    fun testMultiLineChain() = check(
        """
        <?php
        class B {
            function a(): B { return ${d}this; }
            function b(): B { return ${d}this; }
            function c(): int { return 1; }
        }
        ${d}q/*<# : B #>*/ = new B();
        ${d}r/*<# : int #>*/ = ${d}q
            ->a()/*<# : B #>*/
            ->b()/*<# : B #>*/
            ->c();
        """.trimIndent(),
    )

    fun testSingleLineChainNotAnnotated() = check(
        """
        <?php
        class B {
            function a(): B { return ${d}this; }
            function c(): int { return 1; }
        }
        ${d}r/*<# : int #>*/ = (new B())->a()->c();
        """.trimIndent(),
    )

    fun testConstructorReturnNotAnnotated() = check(
        """
        <?php
        class Foo {
            public function __construct() {
            }

            public function make()/*<# : Foo #>*/ {
                return new Foo();
            }
        }
        """.trimIndent(),
    )

    fun testOptionTogglesPosition() = check(
        """
        <?php
        class Foo {}
        ${d}a = new Foo();
        function makeFoo()/*<# : Foo #>*/ {
            return new Foo();
        }
        """.trimIndent(),
        options = mapOf(
            "php.types.variables" to false,
            "php.types.foreach" to false,
            "php.types.returns" to true,
            "php.types.chains" to false,
        ),
    )
}
