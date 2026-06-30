package com.github.pronskiy.phptypehintsextra

import com.github.pronskiy.phptypehintsextra.settings.PhpDocGenericsSettings
import com.intellij.testFramework.fixtures.BasePlatformTestCase

class PhpDocGenericsTypedHandlerTest : BasePlatformTestCase() {
    private fun withMode(block: () -> Unit) {
        val settings = PhpDocGenericsSettings.getInstance()
        val old = settings.collapseAsNative
        settings.collapseAsNative = true
        try {
            block()
        } finally {
            settings.collapseAsNative = old
        }
    }

    fun testConvertsSimpleTemplate() = withMode {
        myFixture.configureByText("a.php", "<?php\nfunction foo<T<caret>(\$p) {}")
        myFixture.type('>')
        myFixture.checkResult("<?php\n/**\n * @template T\n */\nfunction foo(\$p) {}")
    }

    fun testConvertsBoundTemplate() = withMode {
        myFixture.configureByText("a.php", "<?php\nfunction foo<T of Foo<caret>(\$p) {}")
        myFixture.type('>')
        myFixture.checkResult("<?php\n/**\n * @template T of Foo\n */\nfunction foo(\$p) {}")
    }

    fun testLeavesExistingDocblockAlone() = withMode {
        myFixture.configureByText("a.php", "<?php\n/** existing */\nfunction foo<T<caret>(\$p) {}")
        myFixture.type('>')
        myFixture.checkResult("<?php\n/** existing */\nfunction foo<T>(\$p) {}")
    }
}
