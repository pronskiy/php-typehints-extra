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
