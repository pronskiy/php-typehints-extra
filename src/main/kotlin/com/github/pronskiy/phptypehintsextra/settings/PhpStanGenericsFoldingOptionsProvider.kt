package com.github.pronskiy.phptypehintsextra.settings

import com.github.pronskiy.phptypehintsextra.MyBundle
import com.intellij.application.options.editor.CodeFoldingOptionsProvider
import com.intellij.openapi.options.BeanConfigurable

class PhpStanGenericsFoldingOptionsProvider :
    BeanConfigurable<PhpStanGenericsSettings>(PhpStanGenericsSettings.getInstance(), "PHP"), CodeFoldingOptionsProvider {
    init {
        val settings = PhpStanGenericsSettings.getInstance()
        checkBox(
            MyBundle.message("folding.checkbox.collapse.phpstan.generics.as.native"),
            { settings.collapseAsNative },
            { value -> settings.collapseAsNative = value },
        )
    }
}
