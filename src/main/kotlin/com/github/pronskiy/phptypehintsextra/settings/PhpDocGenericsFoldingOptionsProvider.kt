package com.github.pronskiy.phptypehintsextra.settings

import com.github.pronskiy.phptypehintsextra.MyBundle
import com.intellij.application.options.editor.CodeFoldingOptionsProvider
import com.intellij.openapi.options.BeanConfigurable

class PhpDocGenericsFoldingOptionsProvider :
    BeanConfigurable<PhpDocGenericsSettings>(PhpDocGenericsSettings.getInstance(), "PHPDoc"), CodeFoldingOptionsProvider {
    init {
        val settings = PhpDocGenericsSettings.getInstance()
        checkBox(
            MyBundle.message("folding.checkbox.collapse.phpdoc.generics.as.native"),
            { settings.collapseAsNative },
            { value -> settings.collapseAsNative = value },
        )
    }
}
