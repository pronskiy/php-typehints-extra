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
import com.jetbrains.php.lang.psi.elements.PhpClass
import com.jetbrains.php.lang.psi.elements.PhpReference

class PhpStanGenericsDeclarativeInlayHintsProvider : InlayHintsProvider {
  companion object {
    const val PROVIDER_ID: String = "php.phpstan.generics"
  }

  override fun createCollector(file: PsiFile, editor: Editor): InlayHintsCollector = Collector()

  private class Collector : SharedBypassCollector {
    override fun collectFromElement(element: PsiElement, sink: InlayTreeSink) {
      when {
        element is Function && !element.isClosure -> collectForFunction(element, sink)
        element is PhpClass -> collectForClass(element, sink)
      }
    }
  }
}

private fun collectForFunction(function: Function, sink: InlayTreeSink) {
  val doc = function.docComment ?: return
  val templates = collectTemplateTags(doc)

  // <T of Foo> after the function name — always shown when @template is present.
  if (templates.isNotEmpty()) {
    function.nameNode?.let { emitTemplateMarker(it.textRange.endOffset, templates, sink) }
  }

  if (PhpStanGenericsSettings.getInstance().collapseAsNative && templates.isNotEmpty()) {
    // Collapse mode for template generics: native param/return types are folded away and
    // replaced by the full @param/@return doc types reconstructed from the docblock.
    for (parameter in function.parameters) {
      val paramTag = doc.getParamTagByName(parameter.name) ?: continue
      if (!hasTypeChild(paramTag)) continue
      emitParameterHint(parameter, paramTag, sink)
    }
    val returnTag = doc.returnTag
    if (returnTag != null && hasTypeChild(returnTag)) {
      emitReturnHint(function, returnTag, sink)
    }
  }
  else {
    // Additive mode: nothing is folded, so only append the generic arguments when the
    // @param/@return doc type is the same base type as the native one carrying arguments —
    // e.g. native `Collection` + `@param Collection<Foo>` renders `Collection<Foo>`.
    for (parameter in function.parameters) {
      val paramTag = doc.getParamTagByName(parameter.name) ?: continue
      emitAdditiveTypeArgs(parameter.typeDeclaration, paramTag, sink)
    }
    val returnTag = doc.returnTag
    if (returnTag != null) emitAdditiveTypeArgs(function.typeDeclaration, returnTag, sink)
  }
}

private fun collectForClass(clazz: PhpClass, sink: InlayTreeSink) {
  val nameNode = clazz.nameNode ?: return
  val doc = clazz.docComment ?: return

  // <T> after the class name — from @template, always shown (mirrors the function marker).
  val templates = collectTemplateTags(doc)
  if (templates.isNotEmpty()) {
    emitTemplateMarker(nameNode.textRange.endOffset, templates, sink)
  }

  // <Args> after each implements/extends reference whose name matches an @implements /
  // @extends tag — e.g. `implements Collection` + `@implements Collection<T>` → Collection<T>.
  // Additive (PHP has no native generic syntax to fold here), so always shown.
  emitInheritGenerics(clazz, doc, sink)
}

private fun emitTemplateMarker(offset: Int, templates: List<PhpDocTemplateTag>, sink: InlayTreeSink) {
  sink.addPresentation(
    position = InlineInlayPosition(offset, false),
    hintFormat = HintFormat.default.withColorKind(HintColorKind.TextWithoutBackground)
  ) {
    text("<")
    templates.forEachIndexed { i, tag ->
      if (i > 0) text(", ")
      renderTemplate(tag, this)
    }
    text(">")
  }
}

private fun emitInheritGenerics(clazz: PhpClass, doc: PhpDocComment, sink: InlayTreeSink) {
  val typeByName = HashMap<String, PhpDocType>()
  for (tagName in arrayOf("@implements", "@extends")) {
    for (tag in doc.getTagElementsByName(tagName)) {
      val type = PsiTreeUtil.getChildOfType(tag, PhpDocType::class.java) ?: continue
      val name = type.name ?: continue
      typeByName[name] = type
    }
  }
  if (typeByName.isEmpty()) return

  for (ref in clazz.implementsList.referenceElements) emitInheritRef(ref, typeByName, sink)
  for (ref in clazz.extendsList.referenceElements) emitInheritRef(ref, typeByName, sink)
}

// Appends `<Args>` right after a native parameter/return type when the matching @param/@return
// doc type is the same base type carrying type arguments (native `Collection` + `Collection<Foo>`).
private fun emitAdditiveTypeArgs(nativeType: PsiElement?, tag: PhpDocTag, sink: InlayTreeSink) {
  nativeType ?: return
  val docType = PsiTreeUtil.getChildrenOfType(tag, PhpDocType::class.java)?.firstOrNull() ?: return
  val args = collectTypeArguments(docType)
  if (args.isEmpty()) return
  if (!sameBaseName(nativeType, docType)) return
  sink.addPresentation(
    position = InlineInlayPosition(nativeType.textRange.endOffset, false),
    hintFormat = HintFormat.default.withColorKind(HintColorKind.TextWithoutBackground)
  ) {
    text("<")
    args.forEachIndexed { i, arg ->
      if (i > 0) text(", ")
      renderDocType(arg, this)
    }
    text(">")
  }
}

private fun sameBaseName(nativeType: PsiElement, docType: PhpDocType): Boolean {
  val docName = (docType.name ?: return false).substringAfterLast('\\')
  val nativeName = nativeType.text.removePrefix("?").substringAfterLast('\\').trim()
  return nativeName.equals(docName, ignoreCase = true)
}

private fun emitInheritRef(ref: PhpReference, typeByName: Map<String, PhpDocType>, sink: InlayTreeSink) {
  val type = typeByName[ref.name] ?: return
  val args = collectTypeArguments(type)
  if (args.isEmpty()) return
  sink.addPresentation(
    position = InlineInlayPosition(ref.textRange.endOffset, false),
    hintFormat = HintFormat.default.withColorKind(HintColorKind.TextWithoutBackground)
  ) {
    text("<")
    args.forEachIndexed { i, arg ->
      if (i > 0) text(", ")
      renderDocType(arg, this)
    }
    text(">")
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
