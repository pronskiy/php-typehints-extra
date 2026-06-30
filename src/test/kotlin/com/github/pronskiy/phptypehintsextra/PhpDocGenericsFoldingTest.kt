package com.github.pronskiy.phptypehintsextra

import com.github.pronskiy.phptypehintsextra.settings.PhpDocGenericsSettings
import com.intellij.testFramework.fixtures.BasePlatformTestCase
import java.io.File

class PhpDocGenericsFoldingTest : BasePlatformTestCase() {
    override fun getTestDataPath() = "src/test/testData"

    private data class Fold(val start: Int, val end: Int, val placeholder: String, val collapsed: Boolean)

    /**
     * Parse a `<fold text='..' expand='..'>..</fold>`-annotated fixture into the clean source
     * plus the list of expected fold regions (offsets into the clean source).
     */
    private fun parseFixture(raw: String): Pair<String, List<Fold>> {
        val clean = StringBuilder()
        val folds = ArrayList<Fold>()
        val open = Regex("<fold text='([^']*)' expand='(true|false)'>")
        val stack = ArrayDeque<Triple<Int, String, Boolean>>()
        var i = 0
        while (i < raw.length) {
            val m = open.matchAt(raw, i)
            if (m != null) {
                stack.addLast(Triple(clean.length, m.groupValues[1], m.groupValues[2] == "true"))
                i = m.range.last + 1
                continue
            }
            if (raw.startsWith("</fold>", i)) {
                val (start, placeholder, expanded) = stack.removeLast()
                folds.add(Fold(start, clean.length, placeholder, !expanded))
                i += "</fold>".length
                continue
            }
            clean.append(raw[i])
            i++
        }
        return clean.toString() to folds
    }

    private fun actualFolds(source: String): Set<Fold> {
        myFixture.configureByText("test.php", source)
        myFixture.doHighlighting()
        return myFixture.editor.foldingModel.allFoldRegions
            .map { Fold(it.startOffset, it.endOffset, it.placeholderText, !it.isExpanded) }
            .toSet()
    }

    private fun doFoldingTest(file: String) {
        val (source, expected) = parseFixture(File("$testDataPath/folding/phpDocGenerics/$file").readText())
        val settings = PhpDocGenericsSettings.getInstance()
        val old = settings.collapseAsNative
        settings.collapseAsNative = true
        try {
            val actual = actualFolds(source)
            // Plugin folds must all be produced; the platform may add extra (nested) folds we
            // cannot suppress, so this is a subset check rather than exact equality.
            val missing = expected.filterNot { it in actual }
            assertTrue("Missing expected folds in $file: $missing\nActual: $actual", missing.isEmpty())
            // The generic docblock must collapse to an empty placeholder.
            assertTrue(
                "No empty-collapsed docblock fold in $file. Actual: $actual",
                actual.any { it.collapsed && it.placeholder.isEmpty() && source.substring(it.start, it.end).trimStart().startsWith("/**") },
            )
        } finally {
            settings.collapseAsNative = old
        }
    }

    fun testSimpleTemplate() = doFoldingTest("1.php")
    fun testBoundToClass() = doFoldingTest("2.php")
    fun testClassStringOfObject() = doFoldingTest("3.php")
    fun testArrayKey() = doFoldingTest("4.php")
    fun testIndentedMethodNoDoubleIndent() = doFoldingTest("5.php")

    fun testNoFoldsWhenDisabled() {
        val (source, _) = parseFixture(File("$testDataPath/folding/phpDocGenerics/2.php").readText())
        val settings = PhpDocGenericsSettings.getInstance()
        val old = settings.collapseAsNative
        settings.collapseAsNative = false
        try {
            val actual = actualFolds(source)
            // Without the mode, our empty-placeholder native-type/docblock folds must be absent.
            assertFalse(
                "Plugin folds should not appear when mode is off. Actual: $actual",
                actual.any { it.placeholder.isEmpty() && source.substring(it.start, it.end) == "Foo" },
            )
        } finally {
            settings.collapseAsNative = old
        }
    }
}
