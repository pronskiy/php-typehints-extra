<?php
class Foo
{
<fold text='' expand='false'>    /**
     * @template T
     * @param T $p
     * @return T
     */
</fold>    function bar($p)<fold text='{...}' expand='true'>
    {
        // ...
    }</fold>
}
