package com.github.pronskiy.phptypehintsextra.folding

import com.github.pronskiy.phptypehintsextra.settings.PhpStanGenericsSettings
import com.intellij.lang.ASTNode
import com.intellij.lang.folding.FoldingBuilderEx
import com.intellij.lang.folding.FoldingDescriptor
import com.intellij.openapi.editor.Document
import com.intellij.openapi.project.DumbAware
import com.intellij.openapi.util.TextRange
import com.intellij.psi.PsiElement
import com.intellij.psi.util.PsiTreeUtil
import com.jetbrains.php.lang.documentation.phpdoc.psi.PhpDocComment
import com.jetbrains.php.lang.documentation.phpdoc.psi.PhpDocType
import com.jetbrains.php.lang.documentation.phpdoc.psi.tags.PhpDocTag
import com.jetbrains.php.lang.psi.elements.Function
import com.jetbrains.php.lang.psi.elements.PhpClass

class PhpStanGenericsFoldingBuilder : FoldingBuilderEx(), DumbAware {
    override fun buildFoldRegions(root: PsiElement, document: Document, quick: Boolean): Array<FoldingDescriptor> {
        if (!PhpStanGenericsSettings.getInstance().collapseAsNative) return FoldingDescriptor.EMPTY_ARRAY
        val result = ArrayList<FoldingDescriptor>()
        for (doc in PsiTreeUtil.findChildrenOfType(root, PhpDocComment::class.java)) {
            addGenericFolds(doc, result)
        }
        return result.toTypedArray()
    }

    private fun addGenericFolds(doc: PhpDocComment, out: MutableList<FoldingDescriptor>) {
        if (!hasTemplateTag(doc)) return
        val owner = doc.nextPsiSibling
        if (owner !is Function || owner is PhpClass) return
        if (owner.isClosure) return

        val text = doc.containingFile.viewProvider.contents
        var docStart = doc.textRange.startOffset
        var docEnd = doc.textRange.endOffset

        // If the docblock is alone on its line, swallow the leading indent too, so the
        // following signature keeps its native indent (avoids double-indent on methods).
        var scan = docStart - 1
        while (scan >= 0 && (text[scan] == ' ' || text[scan] == '\t')) scan--
        if (scan < 0 || text[scan] == '\n') docStart = scan + 1

        if (docEnd + 1 < text.length && text[docEnd] == '\r' && text[docEnd + 1] == '\n') docEnd += 2
        else if (docEnd < text.length && text[docEnd] == '\n') docEnd += 1

        if (docStart < docEnd) {
            out.add(FoldingDescriptor(doc.node, TextRange(docStart, docEnd), null, "", true, emptySet()))
        }

        for (parameter in owner.parameters) {
            val paramTag = doc.getParamTagByName(parameter.name) ?: continue
            if (!hasTypeChild(paramTag)) continue
            val nativeType = parameter.typeDeclaration ?: continue
            out.add(FoldingDescriptor(nativeType.node, nativeType.textRange, null, "", true, emptySet()))
        }

        val returnTag = doc.returnTag
        if (returnTag != null && hasTypeChild(returnTag)) {
            val nativeReturn = owner.typeDeclaration
            if (nativeReturn != null) {
                out.add(FoldingDescriptor(nativeReturn.node, nativeReturn.textRange, null, "", true, emptySet()))
            }
        }
    }

    private fun hasTypeChild(tag: PhpDocTag): Boolean {
        val types = PsiTreeUtil.getChildrenOfType(tag, PhpDocType::class.java)
        return types != null && types.isNotEmpty()
    }

    private fun hasTemplateTag(doc: PhpDocComment): Boolean =
        doc.getTagElementsByName("@template").isNotEmpty() ||
            doc.getTagElementsByName("@template-covariant").isNotEmpty() ||
            doc.getTagElementsByName("@template-contravariant").isNotEmpty()

    override fun getPlaceholderText(node: ASTNode): String = ""

    override fun isCollapsedByDefault(node: ASTNode): Boolean = true
}
