# PHP type inlay hints (`php.types`) — design

Date: 2026-06-30
Status: approved

## Goal

Add TypeScript-style inferred-type inlay hints for PHP: show the inferred type where
the source does not state it, in four positions. A new declarative inlay provider,
independent of the PHPStan-generics provider, enabled by default, short type names.

## Type source

Confirmed feasible by probe: `(element as PhpTypedElement).type.global(project)` resolves
clean types — `$a = new Foo()` → `\Foo`, `$c = 42` → `int`, `$list = [1,2,3]` → `int[]`,
`foreach ([new Foo()] as $item)` → `\Foo`, and `function inferred() { return new Foo(); }`
(no declared return) → `\Foo`.

`formatType(PhpType)` renders **short** names: strip namespace from each `|`-part
(`\App\Foo|null` → `Foo|null`, `\App\Foo[]` → `Foo[]`). Returns null (→ no hint) when the
resolved type is empty or `mixed`-only. Class segments are clickable: resolve the FQN via
`PhpIndex.getInstance(project).getAnyByFQN(fqn)`, attach a `PsiPointerInlayActionPayload`
with `PsiPointerInlayActionNavigationHandler.HANDLER_ID` (Goto Declaration). Scalars are plain.

## Component

`hints/PhpTypeInlayHintsProvider.kt` — `InlayHintsProvider` with a `SharedBypassCollector`,
mirroring `PhpStanGenericsDeclarativeInlayHintsProvider`. Registered:

```xml
<codeInsight.declarativeInlayProvider language="PHP"
    implementationClass="...hints.PhpTypeInlayHintsProvider"
    isEnabledByDefault="true" group="TYPES_GROUP"
    providerId="php.types"
    bundle="messages.MyBundle"
    nameKey="inlay.php.types.name" descriptionKey="inlay.php.types.description"/>
```

Two bundle keys added to `MyBundle.properties`.

## Positions (dispatch in `collectFromElement`)

| # | Trigger PSI | Anchor offset | Rule |
|---|---|---|---|
| 1 | `AssignmentExpression`, lvalue is a plain `Variable` | end of `$x` | only the **first** assignment of that name in its scope (declaration-like; avoids repeats on re-assignment) |
| 2 | `ForeachStatement` | end of `$value` and `$key` | always |
| 3 | `Function` (incl. `Method`), **not** closure, `typeDeclaration == null`, has a body | end of `)` | inferred return type; skip empty/`mixed` |
| 4 | `MethodReference` that is a link in a chain | end of its `)` | only when the next `->` in the chain is on a **new line** (multi-line chains only) |

Hint text is `": " + formatType(...)` for positions 1–3 and `": " + formatType(...)` for 4
(rendered after the `)`), e.g. `$x: Foo`, `foreach (... as $item: Foo)`, `function f(): Foo`,
and chain links `->where(...): Builder`.

### Position 1 — first assignment in scope

Find the enclosing scope (`PhpCodeInsightUtil.findScopeForUsage(variable)`, fallback to
containing file); show the hint only if no earlier `AssignmentExpression` with the same
variable name exists in that scope (compare start offsets). This makes the hint behave like
a declaration annotation rather than repeating on every write.

### Position 4 — multi-line method chains

For a `MethodReference` `M` whose result is the qualifier of an outer `MethodReference`
`Outer` (i.e. `M` is a link with a further `->call()`), show `M`'s inferred type after `M`'s
`)` **iff** the `->` that connects to `Outer` begins on a later line than `M`'s `)`. This
yields one hint per intermediate line of a multi-line fluent chain and nothing for
single-line calls.

## Noise control

- Position 1: first-in-scope only.
- Position 3: skip `void`? No — show it (informative); only skip empty/`mixed`/unknown.
- Position 4: multi-line chains only.
- All four share the single provider toggle. Per-position sub-toggles are a possible
  follow-up if the declarative options API supports them cleanly (to be checked during build).

## Testing

`DeclarativeInlayHintsProviderTestCase`, SIMPLE mode, `/*<# : Foo #>*/` markers — one test
per position (and a first-assignment-vs-reassignment case, a single-line-chain negative
case). PSI shapes for first-assignment scope and chain links are probed before writing the
matchers (throwaway `Diag*` tests, removed after).

## Build order

1 → 2 → 3 (each committed green) → 4. If position 4 proves too noisy/fragile, ship 1–3 and
bring chains back refined rather than ship something janky.

## Out of scope (for now)

- Closures / arrow-function return inference.
- Property type inference.
- `list()`/array destructuring targets.
- Per-position sub-toggles (pending options-API check).
