package com.github.pronskiy.phptypehintsextra.hints

import com.github.pronskiy.phptypehintsextra.settings.PhpStanGenericsSettings
import com.intellij.codeInsight.hints.declarative.HintColorKind
import com.intellij.codeInsight.hints.declarative.HintFormat
import com.intellij.codeInsight.hints.declarative.InlayActionData
import com.intellij.codeInsight.hints.declarative.InlayHintsCollector
import com.intellij.codeInsight.hints.declarative.InlayHintsProvider
import com.intellij.codeInsight.hints.declarative.InlayTreeSink
import com.intellij.codeInsight.hints.declarative.InlineInlayPosition
import com.intellij.codeInsight.hints.declarative.PresentationTreeBuilder
import com.intellij.codeInsight.hints.declarative.PsiPointerInlayActionNavigationHandler
import com.intellij.codeInsight.hints.declarative.PsiPointerInlayActionPayload
import com.intellij.codeInsight.hints.declarative.SharedBypassCollector
import com.intellij.openapi.editor.Editor
import com.intellij.psi.PsiElement
import com.intellij.psi.PsiFile
import com.intellij.psi.SmartPointerManager
import com.intellij.psi.util.PsiTreeUtil
import com.jetbrains.php.lang.documentation.phpdoc.psi.PhpDocComment
import com.jetbrains.php.lang.documentation.phpdoc.psi.PhpDocType
import com.jetbrains.php.lang.documentation.phpdoc.psi.impl.tags.PhpDocTemplateTag
import com.jetbrains.php.lang.documentation.phpdoc.psi.tags.PhpDocParamTag
import com.jetbrains.php.lang.documentation.phpdoc.psi.tags.PhpDocReturnTag
import com.jetbrains.php.lang.documentation.phpdoc.psi.tags.PhpDocTag
import com.jetbrains.php.lang.lexer.PhpTokenTypes
import com.jetbrains.php.lang.psi.elements.Function
import com.jetbrains.php.lang.psi.elements.Parameter

class PhpStanGenericsDeclarativeInlayHintsProvider : InlayHintsProvider {
  companion object {
    const val PROVIDER_ID: String = "php.phpstan.generics"
  }

  override fun createCollector(file: PsiFile, editor: Editor): InlayHintsCollector = Collector()

  private class Collector : SharedBypassCollector {
    override fun collectFromElement(element: PsiElement, sink: InlayTreeSink) {
      if (element !is Function || element.isClosure) return
      val nameNode = element.nameNode ?: return
      val doc = element.docComment ?: return
      val templates = collectTemplateTags(doc).ifEmpty { return }

      // <T of Foo> after the function name — always shown (additive, no fold coupling).
      sink.addPresentation(
        position = InlineInlayPosition(nameNode.textRange.endOffset, false),
        hintFormat = HintFormat.default.withColorKind(HintColorKind.TextWithoutBackground)
      ) {
        text("<")
        templates.forEachIndexed { i, tag ->
          if (i > 0) text(", ")
          renderTemplate(tag, this)
        }
        text(">")
      }

      // Substitution inlays for @param / @return are paired with the native-type folds and
      // only make visual sense when folding is on — otherwise the native type would stay
      // visible next to the inlay.
      if (!PhpStanGenericsSettings.getInstance().collapseAsNative) return

      for (parameter in element.parameters) {
        val paramTag = doc.getParamTagByName(parameter.name) ?: continue
        if (!hasTypeChild(paramTag)) continue
        emitParameterHint(parameter, paramTag, sink)
      }

      val returnTag = doc.returnTag
      if (returnTag != null && hasTypeChild(returnTag)) {
        emitReturnHint(element, returnTag, sink)
      }
    }
  }
}

private fun emitParameterHint(parameter: Parameter, tag: PhpDocParamTag, sink: InlayTreeSink) {
  val nativeType = parameter.typeDeclaration
  val offset: Int
  val relatedToPrevious: Boolean
  val needsTrailingSpace: Boolean
  if (nativeType != null) {
    // Anchor at end of folded native type, attached to the next (visible) char —
    // inlays anchored to an offset inside a folded range get hidden with the fold.
    offset = nativeType.textRange.endOffset
    relatedToPrevious = false
    needsTrailingSpace = false
  }
  else {
    offset = parameter.textRange.startOffset
    relatedToPrevious = true
    needsTrailingSpace = true
  }
  sink.addPresentation(
    position = InlineInlayPosition(offset, relatedToPrevious),
    hintFormat = HintFormat.default.withColorKind(HintColorKind.TextWithoutBackground)
  ) {
    renderTagTypes(tag, this)
    if (needsTrailingSpace) text(" ", null)
  }
}

private fun emitReturnHint(function: Function, tag: PhpDocReturnTag, sink: InlayTreeSink) {
  val nativeReturn = function.typeDeclaration
  val offset: Int
  val relatedToPrevious: Boolean
  val prefix: String
  if (nativeReturn != null) {
    offset = nativeReturn.textRange.endOffset
    relatedToPrevious = false
    prefix = ""
  }
  else {
    val rparen = function.node.findChildByType(PhpTokenTypes.chRPAREN) ?: return
    offset = rparen.textRange.endOffset
    relatedToPrevious = true
    prefix = ": "
  }
  sink.addPresentation(
    position = InlineInlayPosition(offset, relatedToPrevious),
    hintFormat = HintFormat.default.withColorKind(HintColorKind.TextWithoutBackground)
  ) {
    if (prefix.isNotEmpty()) text(prefix, null)
    renderTagTypes(tag, this)
  }
}

private fun hasTypeChild(tag: PhpDocTag): Boolean {
  val types = PsiTreeUtil.getChildrenOfType(tag, PhpDocType::class.java)
  return types != null && types.isNotEmpty()
}

private fun collectTemplateTags(doc: PhpDocComment): List<PhpDocTemplateTag> {
  val tags = ArrayList<PhpDocTemplateTag>()
  for (name in arrayOf("@template", "@template-covariant", "@template-contravariant")) {
    for (tag in doc.getTagElementsByName(name)) {
      if (tag is PhpDocTemplateTag) tags += tag
    }
  }
  return tags
}

private fun renderTemplate(tag: PhpDocTemplateTag, builder: PresentationTreeBuilder) {
  val parameter = tag.templateParameter
  val name = parameter?.name?.takeIf { it.isNotEmpty() } ?: return
  when {
    tag.isCovariant -> builder.text("+", null)
    tag.isContravariant -> builder.text("-", null)
  }
  builder.text(name, showUsagesOf(parameter))
  val bounds = tag.superTypeComponents
  if (bounds.isNotEmpty()) {
    builder.text(" of ", null)
    renderTypesList(bounds, builder)
  }
}

private fun renderTagTypes(tag: PhpDocTag, builder: PresentationTreeBuilder) {
  val types = PsiTreeUtil.getChildrenOfType(tag, PhpDocType::class.java) ?: return
  if (types.isEmpty()) return
  renderTypesList(types, builder)
}

private fun renderTypesList(types: Array<PhpDocType>, builder: PresentationTreeBuilder) {
  types.forEachIndexed { i, type ->
    if (i > 0) builder.text("|", null)
    renderDocType(type, builder)
  }
}

private fun renderDocType(type: PhpDocType, builder: PresentationTreeBuilder) {
  val nested = collectTypeArguments(type)
  if (nested.isEmpty()) {
    // Leaf type (e.g. T, int, Foo, object, array-key): single clickable segment.
    val resolved = type.multiResolve(false).asSequence()
      .mapNotNull { it.element }
      .firstOrNull()
    builder.text(type.text, navigationTo(resolved ?: type))
    return
  }

  // Composite type (e.g. class-string<T>, array<int, T>, list<T>).
  // Split into: outer name + '<' + each nested type separated by source punctuation + '>'.
  val typeStart = type.textRange.startOffset
  val fullText = type.text
  val firstChildRel = nested.first().textRange.startOffset - typeStart
  val lastChildEndRel = nested.last().textRange.endOffset - typeStart
  val prefix = fullText.substring(0, firstChildRel)   // e.g. "class-string<" or "array<"
  val suffix = fullText.substring(lastChildEndRel)    // e.g. ">"

  val outerResolved = type.multiResolve(false).asSequence()
    .mapNotNull { it.element }
    .firstOrNull()
  val outerTarget = navigationTo(outerResolved ?: type)

  val openIdx = prefix.indexOf('<')
  if (openIdx >= 0) {
    builder.text(prefix.substring(0, openIdx), outerTarget)
    builder.text(prefix.substring(openIdx), null)
  }
  else {
    builder.text(prefix, outerTarget)
  }

  nested.forEachIndexed { i, child ->
    if (i > 0) {
      val prevEnd = nested[i - 1].textRange.endOffset - typeStart
      val currStart = child.textRange.startOffset - typeStart
      val separator = fullText.substring(prevEnd, currStart)
      if (separator.isNotEmpty()) builder.text(separator, null)
    }
    renderDocType(child, builder)
  }

  if (suffix.isNotEmpty()) builder.text(suffix, null)
}

// Nested PhpDocTypes inside a composite type (e.g. class-string<T>, array<int, T>) are
// wrapped in an intermediate element (phpDocAttributeList), so direct getChildrenOfType
// misses them. Walk descendants but stop at any nested PhpDocType boundary so we only
// collect the outer type's immediate arguments, not arguments-of-arguments.
private fun collectTypeArguments(type: PhpDocType): List<PhpDocType> {
  val result = ArrayList<PhpDocType>()
  collectTypeArgsInto(type, result)
  return result
}

private fun collectTypeArgsInto(element: PsiElement, sink: MutableList<PhpDocType>) {
  var child: PsiElement? = element.firstChild
  while (child != null) {
    if (child is PhpDocType) {
      sink += child
    }
    else {
      collectTypeArgsInto(child, sink)
    }
    child = child.nextSibling
  }
}

private fun navigationTo(target: PsiElement?): InlayActionData? {
  target ?: return null
  return InlayActionData(
    PsiPointerInlayActionPayload(SmartPointerManager.createPointer(target)),
    PsiPointerInlayActionNavigationHandler.HANDLER_ID
  )
}

private fun showUsagesOf(target: PsiElement): InlayActionData =
  InlayActionData(
    PsiPointerInlayActionPayload(SmartPointerManager.createPointer(target)),
    PhpDocDeclarationInlayActionHandler.HANDLER_ID
  )
