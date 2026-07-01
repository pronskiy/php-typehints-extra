<!-- Keep a Changelog guide -> https://keepachangelog.com -->

# PHP Typehints Extra Changelog

## [0.1.0] - 2026-07-01
### Added
- PHPDoc generics native-like view: folds `@template` docblocks and renders them as
  inline generic signatures (e.g. `function foo<T of Foo>(T $p): T`), with a typed
  handler to generate the docblock from `<T of Foo>` syntax. Toggle in Editor →
  General → Code Folding.
- PHP type inlay hints (`php.types`): inferred-type hints for variable assignments,
  foreach values/keys, function/method return types, and multi-line method chains,
  each independently toggleable.
