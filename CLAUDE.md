# CLAUDE.md

This file provides guidance to Claude Code (claude.ai/code) when working with code in this repository.

## Project Overview

PhpStorm plugin (`php-typehints-extra`) built with Kotlin and Gradle. Adds extra
type-hinting capabilities to PHP code. Targets PhpStorm 2026.1+ (build 261+).

Two features ship today:

- **PHPDoc generics native-like view** — folds `@template` PHPDoc tags and renders them as
  inlay hints reconstructing a generic-style signature (e.g. `function foo<T of Foo>(T $p): T`),
  with a typed handler that converts `<T of Foo>` typed after a function name into a
  `@template` docblock. Gated behind a "collapse as native" settings toggle. See
  `docs/superpowers/specs/2026-06-30-phpstan-generics-native-view-design.md`.
- **PHP type inlay hints** (`php.types`) — TypeScript-style inferred-type inlay hints for
  variable assignments, foreach values/keys, inferred function/method return types, and
  multi-line method chain links. Each position has its own settings toggle. See
  `docs/superpowers/specs/2026-06-30-php-type-inlay-hints-design.md`.

## Build Commands

```bash
./gradlew build              # Full build (compile + test)
./gradlew runIde             # Launch PhpStorm sandbox with plugin loaded
./gradlew test               # Run unit tests
./gradlew buildPlugin        # Build distributable plugin ZIP
./gradlew verifyPlugin       # Verify plugin structure
./gradlew publishPlugin      # Publish to JetBrains Marketplace (requires PUBLISH_TOKEN)
```

## Architecture

### Plugin descriptor

`src/main/resources/META-INF/plugin.xml` — registers all extensions and dependencies. Plugin ID: `com.github.pronskiy.phptypehintsextra`. Depends on `com.intellij.modules.platform` and `com.jetbrains.php` (the bundled PhpStorm PHP plugin, giving access to PHP PSI and type inference).

### Source layout

All source lives under `src/main/kotlin/com/github/pronskiy/phptypehintsextra/`:

| File | Purpose |
|------|---------|
| `MyBundle.kt` | i18n resource bundle accessor (`MyBundle.message("key")`) |
| `folding/PhpDocGenericsFoldingBuilder.kt` | Folds `@template` docblocks and native param/return types when "collapse as native" is on |
| `hints/PhpDocGenericsDeclarativeInlayHintsProvider.kt` | Renders the `<T of Foo>` generic-signature inlays, including class-level generics and additive `@param`/`@return` type-argument hints |
| `hints/PhpDocDeclarationInlayActionHandler.kt` | Click handler for template-name inlay segments (Show Usages) |
| `hints/PhpDocGenericsTypedHandler.kt` | Converts `<T of Foo>` typed after a function name into a fresh `@template` docblock |
| `hints/PhpTypeInlayHintsProvider.kt` | Inferred-type inlay hints (`php.types`) for assignments, foreach, return types, and method chains |
| `settings/PhpDocGenericsSettings.kt` | Persists the "collapse as native" toggle |
| `settings/PhpDocGenericsFoldingOptionsProvider.kt` | Contributes the folding checkbox to Editor → General → Code Folding |

### Resource bundle

`src/main/resources/messages/MyBundle.properties` — message keys for the plugin UI.

### Tests

`src/test/kotlin/com/github/pronskiy/phptypehintsextra/` — all extend `BasePlatformTestCase`, use `myFixture` for PSI testing. Test data in `src/test/testData/`.

| File | Covers |
|------|--------|
| `PhpDocGenericsFoldingTest.kt` | Docblock/native-type folding fixtures under `src/test/testData/folding/phpDocGenerics/` |
| `PhpDocGenericsInlayTest.kt` | Generic-signature and additive type-argument inlays |
| `PhpDocGenericsSettingsTest.kt` | Settings persistence |
| `PhpDocGenericsTypedHandlerTest.kt` | `<T of Foo>` → docblock conversion |
| `PhpTypeInlayTest.kt` | All four `php.types` inlay positions and their per-position toggles |

## Build Configuration

- **Kotlin 2.3.10**, JVM toolchain Java 21
- **Gradle 9.3.1** with Kotlin DSL (`build.gradle.kts`)
- Dependencies managed via version catalog: `gradle/libs.versions.toml`
- Plugin metadata (version, platform target, dependencies): `gradle.properties`
- Bundled plugin dependency: `platformBundledPlugins = com.jetbrains.php` in `gradle.properties`
- Kotlin stdlib is NOT bundled (`kotlin.stdlib.default.dependency = false`) — uses the one from the IntelliJ Platform
- Gradle configuration cache and build cache are enabled
