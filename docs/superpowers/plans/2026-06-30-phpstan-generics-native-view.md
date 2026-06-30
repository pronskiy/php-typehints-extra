# PHPStan generics native-like view — Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Port the Ultimate "PHPStan generics native-like view" feature (folding + declarative inlays + typed handler) into the `php-typehints-extra` plugin at full parity, re-implementing the parts that patched core PhpStorm as plugin extensions.

**Architecture:** A single application-level settings service (`PhpStanGenericsSettings.collapseAsNative`) gates an own `FoldingBuilder`, the substitution half of a declarative `InlayHintsProvider`, and a `TypedHandlerDelegate`. The `<T of Bound>` inlay marker after the function name is always on. A `CodeFoldingOptionsProvider` exposes the toggle on the Code Folding settings page.

**Tech Stack:** Kotlin 2.3.10, IntelliJ Platform 2026.1 (build 261), bundled `com.jetbrains.php` plugin (PHP PSI), declarative inlay API (`com.intellij.codeInsight.hints.declarative`), JUnit via `BasePlatformTestCase`.

## Global Constraints

- Target PhpStorm 2026.1+ (build `261`); `kotlin.stdlib.default.dependency = false` (use platform stdlib).
- Plugin id `com.github.pronskiy.phptypehintsextra`; base package `com.github.pronskiy.phptypehintsextra`.
- Resource bundle is `messages.MyBundle`, accessed via `com.github.pronskiy.phptypehintsextra.MyBundle.message(key, ...)`.
- Depends on `com.jetbrains.php` (already in `gradle.properties` `platformBundledPlugins` and `plugin.xml`).
- No co-author lines in commits; commit messages short, human-style.
- The verbatim Ultimate source for the three ported Kotlin files lives in the session scratchpad at `/private/tmp/claude-501/-Users-pronskiy-projects-php-typehints-extra/ec262095-7b40-4f08-b614-da57c75f974b/scratchpad/src/` — copy from there, then apply the listed edits.
- `./gradlew build` compiles + runs tests; `./gradlew runIde` for manual checks.

---

### Task 1: Settings service, options provider, bundle keys, scaffold cleanup

**Files:**
- Create: `src/main/kotlin/com/github/pronskiy/phptypehintsextra/settings/PhpStanGenericsSettings.kt`
- Create: `src/main/kotlin/com/github/pronskiy/phptypehintsextra/settings/PhpStanGenericsFoldingOptionsProvider.kt`
- Modify: `src/main/resources/messages/MyBundle.properties` (add 4 keys)
- Modify: `src/main/resources/META-INF/plugin.xml` (remove sample service, add settings + options-provider registrations)
- Delete: `src/main/kotlin/com/github/pronskiy/phptypehintsextra/services/MyApplicationService.kt`
- Delete: `src/test/kotlin/com/github/pronskiy/phptypehintsextra/MyPluginTest.kt`, `src/test/testData/rename/foo.xml`, `src/test/testData/rename/foo_after.xml`
- Test: `src/test/kotlin/com/github/pronskiy/phptypehintsextra/PhpStanGenericsSettingsTest.kt`

**Interfaces:**
- Produces: `PhpStanGenericsSettings.getInstance(): PhpStanGenericsSettings` with `var collapseAsNative: Boolean` (default `false`). All later tasks gate on this.

- [ ] **Step 1: Write the failing test**

`src/test/kotlin/com/github/pronskiy/phptypehintsextra/PhpStanGenericsSettingsTest.kt`:
```kotlin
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
```

- [ ] **Step 2: Run test to verify it fails**

Run: `./gradlew test --tests "com.github.pronskiy.phptypehintsextra.PhpStanGenericsSettingsTest"`
Expected: FAIL — compilation error, `PhpStanGenericsSettings` unresolved.

- [ ] **Step 3: Create the settings service**

`settings/PhpStanGenericsSettings.kt`:
```kotlin
package com.github.pronskiy.phptypehintsextra.settings

import com.intellij.openapi.components.BaseState
import com.intellij.openapi.components.SimplePersistentStateComponent
import com.intellij.openapi.components.State
import com.intellij.openapi.components.Storage
import com.intellij.openapi.components.service

@State(name = "PhpStanGenericsSettings", storages = [Storage("php-typehints-extra.xml")])
class PhpStanGenericsSettings : SimplePersistentStateComponent<PhpStanGenericsSettings.MyState>(MyState()) {
    class MyState : BaseState() {
        var collapseAsNative: Boolean by property(false)
    }

    var collapseAsNative: Boolean
        get() = state.collapseAsNative
        set(value) {
            state.collapseAsNative = value
        }

    companion object {
        fun getInstance(): PhpStanGenericsSettings = service()
    }
}
```

- [ ] **Step 4: Create the options provider**

`settings/PhpStanGenericsFoldingOptionsProvider.kt`:
```kotlin
package com.github.pronskiy.phptypehintsextra.settings

import com.github.pronskiy.phptypehintsextra.MyBundle
import com.intellij.application.options.editor.CodeFoldingOptionsProvider
import com.intellij.openapi.options.BeanConfigurable

class PhpStanGenericsFoldingOptionsProvider :
    BeanConfigurable<PhpStanGenericsSettings>(PhpStanGenericsSettings.getInstance()), CodeFoldingOptionsProvider {
    init {
        val settings = PhpStanGenericsSettings.getInstance()
        checkBox(
            MyBundle.message("folding.checkbox.collapse.phpstan.generics.as.native"),
            { settings.collapseAsNative },
            { value -> settings.collapseAsNative = value },
        )
    }
}
```

- [ ] **Step 5: Add bundle keys**

Append to `src/main/resources/messages/MyBundle.properties`:
```properties
inlay.phpstan.generics.name=PHPStan generics
inlay.phpstan.generics.description=Shows PHPStan/Psalm generic type parameters (@template) as a native-like <T of Bound> marker after the function name.
command.phpstan.generic.to.template=Convert <T> to @template
folding.checkbox.collapse.phpstan.generics.as.native=PHPStan generics as native-like syntax
```

- [ ] **Step 6: Update plugin.xml extensions and delete the sample service**

Replace the `<extensions>` block in `src/main/resources/META-INF/plugin.xml` with:
```xml
    <extensions defaultExtensionNs="com.intellij">
        <applicationService serviceImplementation="com.github.pronskiy.phptypehintsextra.settings.PhpStanGenericsSettings"/>
        <codeFoldingOptionsProvider instance="com.github.pronskiy.phptypehintsextra.settings.PhpStanGenericsFoldingOptionsProvider"/>
    </extensions>
```
Then delete `services/MyApplicationService.kt` (and the now-empty `services/` dir), the sample `MyPluginTest.kt`, and `src/test/testData/rename/`.

- [ ] **Step 7: Run test to verify it passes**

Run: `./gradlew test --tests "com.github.pronskiy.phptypehintsextra.PhpStanGenericsSettingsTest"`
Expected: PASS.

- [ ] **Step 8: Commit**

```bash
git add -A
git commit -m "Add PHPStan generics settings service and folding option"
```

---

### Task 2: Folding builder (docblock + native types)

**Files:**
- Create: `src/main/kotlin/com/github/pronskiy/phptypehintsextra/folding/PhpStanGenericsFoldingBuilder.kt`
- Modify: `src/main/resources/META-INF/plugin.xml` (add `lang.foldingBuilder`)
- Test: `src/test/kotlin/com/github/pronskiy/phptypehintsextra/PhpStanGenericsFoldingTest.kt`
- Test data: `src/test/testData/folding/phpStanGenerics/{1,2,3,4}.php`

**Interfaces:**
- Consumes: `PhpStanGenericsSettings.getInstance().collapseAsNative`.
- Produces: empty-placeholder, collapsed-by-default fold regions over the `@template` docblock (incl. leading indent + trailing newline) and over each native param/return type whose tag carries a type.

- [ ] **Step 1: Add the four fixtures**

Copy verbatim from scratchpad `testData/{1,2,3,4}.php` into `src/test/testData/folding/phpStanGenerics/`. Contents:

`1.php`:
```php
<?php
<fold text='' expand='false'>/**
 * @template T
 * @param T $p
 * @return T
 */
</fold>function foo($p)<fold text='{...}' expand='true'>
{
    // ...
}</fold>
```

`2.php`:
```php
<?php
class Foo {}

<fold text='' expand='false'>/**
 * @template T of Foo
 * @param T $p
 * @return T
 */
</fold>function foo(<fold text='' expand='false'>Foo</fold> $p): <fold text='' expand='false'>Foo</fold><fold text='{...}' expand='true'>
{
    // ...
}</fold>
```

`3.php`:
```php
<?php
<fold text='' expand='false'>/**
 * @template T of object
 * @param class-string<T> $className
 * @return T
 */
</fold>function foo(<fold text='' expand='false'>string</fold> $className): <fold text='' expand='false'>object</fold><fold text='{...}' expand='true'>
{
    // ...
}</fold>
```

`4.php`:
```php
<?php
<fold text='' expand='false'>/**
 * @template TKey of array-key
 * @param array<TKey, mixed> $p
 * @return array<TKey, mixed>
 */
</fold>function foo(<fold text='' expand='false'>array</fold> $p): <fold text='' expand='false'>array</fold><fold text='{...}' expand='true'>
{
    // ...
}</fold>
```

- [ ] **Step 2: Write the failing folding test**

`src/test/kotlin/com/github/pronskiy/phptypehintsextra/PhpStanGenericsFoldingTest.kt`:
```kotlin
package com.github.pronskiy.phptypehintsextra

import com.github.pronskiy.phptypehintsextra.settings.PhpStanGenericsSettings
import com.intellij.testFramework.fixtures.BasePlatformTestCase

class PhpStanGenericsFoldingTest : BasePlatformTestCase() {
    override fun getTestDataPath() = "src/test/testData"

    private fun doFoldingTest(file: String) {
        val settings = PhpStanGenericsSettings.getInstance()
        val old = settings.collapseAsNative
        settings.collapseAsNative = true
        try {
            myFixture.testFolding("$testDataPath/folding/phpStanGenerics/$file")
        } finally {
            settings.collapseAsNative = old
        }
    }

    fun testSimpleTemplate() = doFoldingTest("1.php")
    fun testBoundToClass() = doFoldingTest("2.php")
    fun testClassStringOfObject() = doFoldingTest("3.php")
    fun testArrayKey() = doFoldingTest("4.php")
}
```

- [ ] **Step 3: Run test to verify it fails**

Run: `./gradlew test --tests "com.github.pronskiy.phptypehintsextra.PhpStanGenericsFoldingTest"`
Expected: FAIL — `PhpStanGenericsFoldingBuilder` unresolved (compile) or fold regions don't match.

- [ ] **Step 4: Implement the folding builder**

`folding/PhpStanGenericsFoldingBuilder.kt`:
```kotlin
package com.github.pronskiy.phptypehintsextra.folding

import com.github.pronskiy.phptypehintsextra.settings.PhpStanGenericsSettings
import com.intellij.lang.ASTNode
import com.intellij.lang.folding.FoldingBuilderEx
import com.intellij.lang.folding.FoldingDescriptor
import com.intellij.openapi.editor.Document
import com.intellij.openapi.project.DumbAware
import com.intellij.openapi.util.TextRange
import com.intellij.psi.PsiElement
import com.intellij.psi.util.PsiTreeUtil
import com.jetbrains.php.lang.documentation.phpdoc.psi.PhpDocComment
import com.jetbrains.php.lang.documentation.phpdoc.psi.PhpDocType
import com.jetbrains.php.lang.documentation.phpdoc.psi.tags.PhpDocTag
import com.jetbrains.php.lang.psi.elements.Function
import com.jetbrains.php.lang.psi.elements.PhpClass

class PhpStanGenericsFoldingBuilder : FoldingBuilderEx(), DumbAware {
    override fun buildFoldRegions(root: PsiElement, document: Document, quick: Boolean): Array<FoldingDescriptor> {
        if (!PhpStanGenericsSettings.getInstance().collapseAsNative) return FoldingDescriptor.EMPTY_ARRAY
        val result = ArrayList<FoldingDescriptor>()
        for (doc in PsiTreeUtil.findChildrenOfType(root, PhpDocComment::class.java)) {
            addGenericFolds(doc, result)
        }
        return result.toTypedArray()
    }

    private fun addGenericFolds(doc: PhpDocComment, out: MutableList<FoldingDescriptor>) {
        if (!hasTemplateTag(doc)) return
        val owner = doc.nextPsiSibling
        if (owner !is Function || owner is PhpClass) return
        if (owner.isClosure) return

        val text = doc.containingFile.viewProvider.contents
        var docStart = doc.textRange.startOffset
        var docEnd = doc.textRange.endOffset

        // If the docblock is alone on its line, swallow the leading indent too, so the
        // following signature keeps its native indent (avoids double-indent on methods).
        var scan = docStart - 1
        while (scan >= 0 && (text[scan] == ' ' || text[scan] == '\t')) scan--
        if (scan < 0 || text[scan] == '\n') docStart = scan + 1

        if (docEnd + 1 < text.length && text[docEnd] == '\r' && text[docEnd + 1] == '\n') docEnd += 2
        else if (docEnd < text.length && text[docEnd] == '\n') docEnd += 1

        if (docStart < docEnd) {
            out.add(FoldingDescriptor(doc.node, TextRange(docStart, docEnd), null, "", true, emptySet()))
        }

        for (parameter in owner.parameters) {
            val paramTag = doc.getParamTagByName(parameter.name) ?: continue
            if (!hasTypeChild(paramTag)) continue
            val nativeType = parameter.typeDeclaration ?: continue
            out.add(FoldingDescriptor(nativeType.node, nativeType.textRange, null, "", true, emptySet()))
        }

        val returnTag = doc.returnTag
        if (returnTag != null && hasTypeChild(returnTag)) {
            val nativeReturn = owner.typeDeclaration
            if (nativeReturn != null) {
                out.add(FoldingDescriptor(nativeReturn.node, nativeReturn.textRange, null, "", true, emptySet()))
            }
        }
    }

    private fun hasTypeChild(tag: PhpDocTag): Boolean {
        val types = PsiTreeUtil.getChildrenOfType(tag, PhpDocType::class.java)
        return types != null && types.isNotEmpty()
    }

    private fun hasTemplateTag(doc: PhpDocComment): Boolean =
        doc.getTagElementsByName("@template").isNotEmpty() ||
            doc.getTagElementsByName("@template-covariant").isNotEmpty() ||
            doc.getTagElementsByName("@template-contravariant").isNotEmpty()

    override fun getPlaceholderText(node: ASTNode): String = ""

    override fun isCollapsedByDefault(node: ASTNode): Boolean = true
}
```

- [ ] **Step 5: Register the folding builder**

Add inside `<extensions defaultExtensionNs="com.intellij">` in `plugin.xml`:
```xml
        <lang.foldingBuilder language="PHP"
                             implementationClass="com.github.pronskiy.phptypehintsextra.folding.PhpStanGenericsFoldingBuilder"/>
```

- [ ] **Step 6: Run test to verify it passes**

Run: `./gradlew test --tests "com.github.pronskiy.phptypehintsextra.PhpStanGenericsFoldingTest"`
Expected: PASS.

**If it FAILS because the docblock fold shows the built-in `/**...*/` placeholder instead of `''`** (core docblock fold won the overlap), apply fallbacks in order, re-running the test after each:
  1. In `plugin.xml`, give our builder priority: `<lang.foldingBuilder language="PHP" order="first" implementationClass="..."/>`.
  2. If still failing, confirm via `./gradlew runIde` whether the visual result is acceptable; if core keeps winning the docblock range, keep the native-type folds + inlay marker and change the fixtures' docblock fold expectation to the built-in placeholder, documenting the limitation in the spec's risk section.

- [ ] **Step 7: Commit**

```bash
git add -A
git commit -m "Fold PHPStan generic docblock and native types"
```

---

### Task 3: Inlay action handler (template-name click → Show Usages)

**Files:**
- Create: `src/main/kotlin/com/github/pronskiy/phptypehintsextra/hints/PhpDocDeclarationInlayActionHandler.kt`
- Modify: `src/main/resources/META-INF/plugin.xml` (add `codeInsight.inlayActionHandler`)

**Interfaces:**
- Produces: `PhpDocDeclarationInlayActionHandler.HANDLER_ID = "php.phpdoc.declaration.show.usages"` (consumed by Task 4's provider).

- [ ] **Step 1: Create the handler** (verbatim from scratchpad `src/PhpDocDeclarationInlayActionHandler.kt`, only the package line changed)

`hints/PhpDocDeclarationInlayActionHandler.kt`:
```kotlin
package com.github.pronskiy.phptypehintsextra.hints

import com.intellij.codeInsight.hints.declarative.InlayActionHandler
import com.intellij.codeInsight.hints.declarative.InlayActionPayload
import com.intellij.codeInsight.hints.declarative.PsiPointerInlayActionPayload
import com.intellij.codeInsight.navigation.actions.GotoDeclarationAction
import com.intellij.openapi.editor.event.EditorMouseEvent

class PhpDocDeclarationInlayActionHandler : InlayActionHandler {
    override fun handleClick(e: EditorMouseEvent, payload: InlayActionPayload) {
        val pointer = (payload as? PsiPointerInlayActionPayload)?.pointer ?: return
        val element = pointer.element ?: return
        val project = e.editor.project ?: return
        GotoDeclarationAction.startFindUsages(e.editor, project, element)
    }

    companion object {
        const val HANDLER_ID: String = "php.phpdoc.declaration.show.usages"
    }
}
```

- [ ] **Step 2: Register the handler**

Add inside `<extensions defaultExtensionNs="com.intellij">`:
```xml
        <codeInsight.inlayActionHandler
            implementationClass="com.github.pronskiy.phptypehintsextra.hints.PhpDocDeclarationInlayActionHandler"
            handlerId="php.phpdoc.declaration.show.usages"/>
```

- [ ] **Step 3: Verify it compiles**

Run: `./gradlew compileKotlin`
Expected: BUILD SUCCESSFUL.

- [ ] **Step 4: Commit**

```bash
git add -A
git commit -m "Add inlay action handler for template name clicks"
```

---

### Task 4: Declarative inlay hints provider

**Files:**
- Create: `src/main/kotlin/com/github/pronskiy/phptypehintsextra/hints/PhpStanGenericsDeclarativeInlayHintsProvider.kt`
- Modify: `src/main/resources/META-INF/plugin.xml` (add `codeInsight.declarativeInlayProvider`)

**Interfaces:**
- Consumes: `PhpStanGenericsSettings.getInstance().collapseAsNative`, `PhpDocDeclarationInlayActionHandler.HANDLER_ID`.

- [ ] **Step 1: Create the provider** — copy verbatim from scratchpad `src/PhpStanGenericsDeclarativeInlayHintsProvider.kt`, then apply exactly these three edits:
  1. Change the package line to `package com.github.pronskiy.phptypehintsextra.hints`.
  2. Remove the import `import com.jetbrains.php.lang.folding.PhpCodeFoldingConfiguration` and add `import com.github.pronskiy.phptypehintsextra.settings.PhpStanGenericsSettings`.
  3. Replace the gate line (was line 61):
     `if (!PhpCodeFoldingConfiguration.getInstance().isCollapsePhpStanGenericsAsNative) return`
     with
     `if (!PhpStanGenericsSettings.getInstance().collapseAsNative) return`

  Everything else (the `Collector`, `emitParameterHint`, `emitReturnHint`, `renderTemplate`, `renderDocType`, `collectTypeArguments`, `navigationTo`, `showUsagesOf`, etc.) is copied unchanged. `showUsagesOf` already references `PhpDocDeclarationInlayActionHandler.HANDLER_ID`, which now resolves to the class created in Task 3 (same `hints` package).

- [ ] **Step 2: Register the provider**

Add inside `<extensions defaultExtensionNs="com.intellij">`:
```xml
        <codeInsight.declarativeInlayProvider language="PHP"
            implementationClass="com.github.pronskiy.phptypehintsextra.hints.PhpStanGenericsDeclarativeInlayHintsProvider"
            isEnabledByDefault="true"
            group="TYPES_GROUP"
            providerId="php.phpstan.generics"
            bundle="messages.MyBundle"
            nameKey="inlay.phpstan.generics.name"
            descriptionKey="inlay.phpstan.generics.description"/>
```

- [ ] **Step 3: Verify it compiles**

Run: `./gradlew compileKotlin`
Expected: BUILD SUCCESSFUL.

- [ ] **Step 4: Commit**

```bash
git add -A
git commit -m "Add PHPStan generics inlay hints provider"
```

---

### Task 5: Typed handler (`<T>` → `@template` docblock)

**Files:**
- Create: `src/main/kotlin/com/github/pronskiy/phptypehintsextra/hints/PhpStanGenericsTypedHandler.kt`
- Modify: `src/main/resources/META-INF/plugin.xml` (add `typedHandler`)
- Test: `src/test/kotlin/com/github/pronskiy/phptypehintsextra/PhpStanGenericsTypedHandlerTest.kt`

**Interfaces:**
- Consumes: `PhpStanGenericsSettings.getInstance().collapseAsNative`, `MyBundle.message("command.phpstan.generic.to.template")`.

- [ ] **Step 1: Write the failing test**

`src/test/kotlin/com/github/pronskiy/phptypehintsextra/PhpStanGenericsTypedHandlerTest.kt`:
```kotlin
package com.github.pronskiy.phptypehintsextra

import com.github.pronskiy.phptypehintsextra.settings.PhpStanGenericsSettings
import com.intellij.testFramework.fixtures.BasePlatformTestCase

class PhpStanGenericsTypedHandlerTest : BasePlatformTestCase() {
    private fun withMode(block: () -> Unit) {
        val settings = PhpStanGenericsSettings.getInstance()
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
```

- [ ] **Step 2: Run test to verify it fails**

Run: `./gradlew test --tests "com.github.pronskiy.phptypehintsextra.PhpStanGenericsTypedHandlerTest"`
Expected: FAIL — `PhpStanGenericsTypedHandler` unresolved.

- [ ] **Step 3: Create the typed handler** — copy verbatim from scratchpad `src/PhpStanGenericsTypedHandler.kt`, then apply exactly these edits:
  1. Change the package line to `package com.github.pronskiy.phptypehintsextra.hints`.
  2. Remove imports `import com.jetbrains.php.lang.folding.PhpCodeFoldingConfiguration` and `import com.jetbrains.php.PhpBundle`; add `import com.github.pronskiy.phptypehintsextra.MyBundle` and `import com.github.pronskiy.phptypehintsextra.settings.PhpStanGenericsSettings`.
  3. Replace the gate line (was line 28):
     `if (!PhpCodeFoldingConfiguration.getInstance().isCollapsePhpStanGenericsAsNative) return Result.CONTINUE`
     with
     `if (!PhpStanGenericsSettings.getInstance().collapseAsNative) return Result.CONTINUE`
  4. In `rewriteGenericIntoDocblock`, change `PhpBundle.message("command.phpstan.generic.to.template")` to `MyBundle.message("command.phpstan.generic.to.template")`.

  All other logic (`findMatchingLessThan`, `findGenericZoneFunction`, `parseTemplates`, `rewriteGenericIntoDocblock`, `lineStart`, `lineIndent`) is copied unchanged.

- [ ] **Step 4: Register the typed handler**

Add inside `<extensions defaultExtensionNs="com.intellij">`:
```xml
        <typedHandler implementation="com.github.pronskiy.phptypehintsextra.hints.PhpStanGenericsTypedHandler"/>
```

- [ ] **Step 5: Run test to verify it passes**

Run: `./gradlew test --tests "com.github.pronskiy.phptypehintsextra.PhpStanGenericsTypedHandlerTest"`
Expected: PASS.

- [ ] **Step 6: Commit**

```bash
git add -A
git commit -m "Auto-convert function generic syntax into @template docblock"
```

---

### Task 6: Full build, plugin verification, and manual smoke test

**Files:** none (verification only).

- [ ] **Step 1: Full build + all tests**

Run: `./gradlew build`
Expected: BUILD SUCCESSFUL; `PhpStanGenericsSettingsTest`, `PhpStanGenericsFoldingTest`, `PhpStanGenericsTypedHandlerTest` all pass.

- [ ] **Step 2: Plugin structure verification**

Run: `./gradlew verifyPlugin`
Expected: no errors (warnings about since-build acceptable).

- [ ] **Step 3: Manual smoke test in sandbox**

Run: `./gradlew runIde`. In the sandbox PhpStorm:
1. Open *Settings → Editor → General → Code Folding*; confirm the checkbox "PHPStan generics as native-like syntax" is present and **off** by default.
2. Open a PHP file with:
   ```php
   <?php
   class Foo {}
   /**
    * @template T of Foo
    * @param T $p
    * @return T
    */
   function foo(Foo $p): Foo { return $p; }
   ```
   Confirm the `<T of Foo>` inlay shows after `foo`. Ctrl/Cmd-click `Foo` in the inlay → Goto Declaration to `class Foo`; click `T` → Show Usages.
3. Enable the checkbox. Confirm the docblock collapses, native `Foo` param/return types fold away, and the collapsed view reads like `function foo<T of Foo>(T $p): T`.
4. With the mode on, in a function with no docblock, type `<T of Foo>` between the name and `(`; confirm it rewrites into a `@template` docblock and one Ctrl-Z undoes the whole rewrite.

- [ ] **Step 4: Final commit (if any fixes were needed)**

```bash
git add -A
git commit -m "Polish PHPStan generics view after sandbox testing"
```

---

## Self-Review

**Spec coverage:** folding (Task 2) ✓; settings service + flag (Task 1) ✓; settings UI checkbox (Task 1) ✓; inlay marker + substitution (Task 4) ✓; inlay action handler (Task 3) ✓; typed handler (Task 5) ✓; bundle keys (Task 1) ✓; scaffold cleanup (Task 1) ✓; folding tests + fixtures (Task 2) ✓; typed-handler test (Task 5) ✓; folding overlap risk + fallbacks (Task 2 Step 6) ✓; rename handler excluded (not in any task) ✓; manual inlay verification (Task 6) ✓.

**Placeholder scan:** none — every code step contains full source or an exact copy-plus-edits recipe against a named scratchpad file.

**Type consistency:** `collapseAsNative: Boolean` used identically in Tasks 1/2/4/5; `PhpDocDeclarationInlayActionHandler.HANDLER_ID` defined in Task 3, consumed in Task 4; bundle key `command.phpstan.generic.to.template` defined in Task 1, used in Task 5; `MyBundle.message(...)` signature matches the existing accessor.
