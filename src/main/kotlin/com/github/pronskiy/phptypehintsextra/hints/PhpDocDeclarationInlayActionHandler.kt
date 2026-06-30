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
