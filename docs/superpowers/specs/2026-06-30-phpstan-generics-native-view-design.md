# PHPStan generics native-like view — design

Date: 2026-06-30
Status: approved

## Goal

Port the "PHPStan generics native-like view" feature from the JetBrains Ultimate
monorepo (10 commits, ~9 weeks old, authored by Roman Pronskiy) into the
standalone `php-typehints-extra` PhpStorm plugin, at full feature parity.

The feature makes PHPStan/Psalm generics (`@template` docblocks) read like a
language with native generics:

```php
/**
 * @template T of Foo
 * @param T $p
 * @return T
 */
function foo(Foo $p): Foo { ... }
```

renders (when enabled) as:

```
function foo<T of Foo>(T $p): T { ... }
```

— the docblock and the native `@param`/`@return` types are folded away, and
inlays reconstruct the generic signature inline. Each fragment is a clickable
navigation segment.

## Source commits (Ultimate)

Inspected read-only via `git show` (the Ultimate repo and its branch were never
modified). Range, oldest → newest:

1. `2c1fb86` fold `@template` docblock on functions (+ folding config + options checkbox + folding test + 4 fixtures)
2. `3e0cb94` show generics as inline hint after function name (inlay provider + action handler + registration)
3. `45f0bcb` substitute native param/return types with generic inlays (folding + inlay extension)
4. `552002b` docs: inlay design notes
5. `4c2ac29` docs: plan E2 + S1
6. `1b2f698` rename template parameter from inlay click — **reverted later**
7. `833c806` auto-convert `function foo<T>(` typing into `@template` docblock (typed handler)
8. `a49629c` **Revert** of `1b2f698` (rename-on-click)
9. `f222cfc` docs: record revert + shipped outcome
10. `87d0d2a` fix double indent when collapsing on indented methods (folding)

Net code to port = commits 1, 2, 3, 7, 10. The rename-on-click handler (6) is
excluded because it was reverted (8). Docs commits are context only.

## Key constraint driving the port

The Ultimate commits **patch core PhpStorm classes** that a plugin cannot modify,
and reference an API (`PhpCodeFoldingConfiguration.isCollapsePhpStanGenericsAsNative()`)
that **does not exist in stock PhpStorm 2026.1**. So a literal cherry-pick is
impossible — the folding and settings must be re-implemented as plugin extensions.

| Ultimate (core patch) | Plugin (extension) |
|---|---|
| `PhpCodeFoldingBuilder.java` patched | own `lang.foldingBuilder` |
| `PhpCodeFoldingConfiguration` flag added | own `PersistentStateComponent` service |
| `PhpCodeFoldingOptionsProvider` checkbox | own `codeFoldingOptionsProvider` |

The inlay provider, inlay action handler, and typed handler are extension points
already and port nearly verbatim — only the settings reference and message bundle
change.

## Components (package `com.github.pronskiy.phptypehintsextra`)

- **`settings/PhpStanGenericsSettings.kt`** — `@Service` + `SimplePersistentStateComponent`
  with a single `collapseAsNative: Boolean` (default `false`). The only "glue"
  replacing the core flag; folding, inlay substitution, and the typed handler all
  gate on it.
- **`settings/PhpStanGenericsFoldingOptionsProvider.kt`** — `CodeFoldingOptionsProvider`
  contributing the checkbox "PHPStan generics as native-like syntax" to
  *Editor → General → Code Folding*. The platform refolds open editors on Apply.
- **`folding/PhpStanGenericsFoldingBuilder.kt`** — `FoldingBuilderEx`, `DumbAware`.
  Ports `tryBuildPhpStanGenericFolds`: folds the `@template` docblock (capturing
  leading indent + trailing newline — the "double indent" fix from `87d0d2a`) and
  each native param/return type to an empty placeholder, collapsed by default.
  Only active when `collapseAsNative` is on.
- **`hints/PhpStanGenericsDeclarativeInlayHintsProvider.kt`** — port ~1:1. The
  `<T, +U of Foo>` marker after the name shows whenever `@template` tags exist;
  the `@param`/`@return` substitution inlays show only when `collapseAsNative` is on.
- **`hints/PhpDocDeclarationInlayActionHandler.kt`** — port 1:1 (template-name click → Show Usages).
- **`hints/PhpStanGenericsTypedHandler.kt`** — port ~1:1. Typing `<T of Foo, U>`
  between a function name and `(` rewrites it into a fresh `@template` docblock
  (only when no docblock exists yet; gated on `collapseAsNative`).

## plugin.xml registrations

```xml
<codeInsight.declarativeInlayProvider language="PHP"
    implementationClass="...hints.PhpStanGenericsDeclarativeInlayHintsProvider"
    isEnabledByDefault="true" group="TYPES_GROUP"
    providerId="php.phpstan.generics"
    bundle="messages.MyBundle"
    nameKey="inlay.phpstan.generics.name" descriptionKey="inlay.phpstan.generics.description"/>
<codeInsight.inlayActionHandler implementationClass="...hints.PhpDocDeclarationInlayActionHandler"
    handlerId="php.phpdoc.declaration.show.usages"/>
<lang.foldingBuilder language="PHP" implementationClass="...folding.PhpStanGenericsFoldingBuilder"/>
<typedHandler implementation="...hints.PhpStanGenericsTypedHandler"/>
<codeFoldingOptionsProvider instance="...settings.PhpStanGenericsFoldingOptionsProvider"/>
```

The Ultimate `order="before xmlAuto"` on the typed handler is dropped — it is a
fragile cross-plugin id reference, and our handler returns `CONTINUE` for every
case except its own, so chain order is irrelevant.

Four keys added to `MyBundle.properties`:
`inlay.phpstan.generics.name`, `inlay.phpstan.generics.description`,
`command.phpstan.generic.to.template`, `folding.checkbox.collapse.phpstan.generics.as.native`.

## Principal risk: folding overlap with built-in docblock fold

PhpStorm's built-in PHP folding already folds the same `/** … */` docblock. Two
folding builders producing overlapping regions → the platform keeps one and drops
the other; tie-break favors the builder registered first (core), which would beat
ours.

Mitigation:
- **Built-in verification**: port `PhpFoldingTest` + the 4 fixtures. The test
  asserts exact `<fold text='' expand='false'>` markup, so it immediately reveals
  whether our empty-placeholder fold wins.
- **Fallbacks if core wins** (apply in order): (a) make our docblock fold a strict
  superset and set EP `order` so ours is processed first; (b) if still losing, keep
  the native-type folds (no overlap there) + the inlay marker, and let the user
  collapse the docblock manually.
- Validate live in `./gradlew runIde` during implementation.

## Tests

- Port `PhpFoldingTest` (4 cases) + `testData/folding/phpStanGenerics/{1..4}.php`,
  toggling **our** settings service instead of the core flag.
- Add a typed-handler test (`<T of Foo>` → docblock) — pure document logic, cheap
  and valuable; absent in the original.
- Inlay rendering verified manually via `runIde` (declarative inlays are awkward to
  unit-test).

## Scaffold cleanup

Remove the sample no-op `services/MyApplicationService.kt` and its registration,
and the unused `src/test/testData/rename/` fixtures. Keep `MyBundle`.

## Out of scope

- Rename-on-click handler (reverted in source history).
- Syntax coloring inside the inlay (a platform limitation of the declarative API,
  accepted in the original).
