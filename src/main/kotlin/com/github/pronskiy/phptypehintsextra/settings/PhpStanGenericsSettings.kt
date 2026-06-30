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
