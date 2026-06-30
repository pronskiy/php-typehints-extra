package com.github.pronskiy.phptypehintsextra.hints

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
import com.intellij.openapi.project.Project
import com.intellij.psi.PsiElement
import com.intellij.psi.PsiFile
import com.intellij.psi.SmartPointerManager
import com.intellij.psi.util.PsiTreeUtil
import com.jetbrains.php.PhpIndex
import com.jetbrains.php.lang.lexer.PhpTokenTypes
import com.jetbrains.php.lang.psi.elements.AssignmentExpression
import com.jetbrains.php.lang.psi.elements.ForeachStatement
import com.jetbrains.php.lang.psi.elements.Function
import com.jetbrains.php.lang.psi.elements.Method
import com.jetbrains.php.lang.psi.elements.MethodReference
import com.jetbrains.php.lang.psi.elements.PhpTypedElement
import com.jetbrains.php.lang.psi.elements.Variable
import com.jetbrains.php.lang.psi.resolve.types.PhpType

const val OPTION_VARIABLES: String = "php.types.variables"
const val OPTION_FOREACH: String = "php.types.foreach"
const val OPTION_RETURNS: String = "php.types.returns"
const val OPTION_CHAINS: String = "php.types.chains"

class PhpTypeInlayHintsProvider : InlayHintsProvider {
  companion object {
    const val PROVIDER_ID: String = "php.types"
  }

  override fun createCollector(file: PsiFile, editor: Editor): InlayHintsCollector = Collector()

  private class Collector : SharedBypassCollector {
    override fun collectFromElement(element: PsiElement, sink: InlayTreeSink) {
      when (element) {
        is AssignmentExpression -> sink.whenOptionEnabled(OPTION_VARIABLES) { handleAssignment(element, sink) }
        is ForeachStatement -> sink.whenOptionEnabled(OPTION_FOREACH) { handleForeach(element, sink) }
        is Function -> sink.whenOptionEnabled(OPTION_RETURNS) { handleReturn(element, sink) }
        is MethodReference -> sink.whenOptionEnabled(OPTION_CHAINS) { handleChainLink(element, sink) }
      }
    }
  }
}

// Position 1: `$x = expr` → `$x: T`, only on the first assignment of that name in its scope.
private fun handleAssignment(assign: AssignmentExpression, sink: InlayTreeSink) {
  val variable = assign.variable as? Variable ?: return
  if (!isFirstAssignmentInScope(assign, variable)) return
  val segs = typeSegments(variable.type, assign.project) ?: return
  emitTypeHint(variable.textRange.endOffset, segs, assign.project, sink)
}

private fun isFirstAssignmentInScope(assign: AssignmentExpression, variable: Variable): Boolean {
  val name = variable.name ?: return false
  val scope: PsiElement = PsiTreeUtil.getParentOfType(assign, Function::class.java) ?: assign.containingFile
  val start = assign.textRange.startOffset
  for (other in PsiTreeUtil.findChildrenOfType(scope, AssignmentExpression::class.java)) {
    if (other === assign) continue
    val otherVar = other.variable as? Variable ?: continue
    if (otherVar.name == name && other.textRange.startOffset < start) return false
  }
  return true
}

// Position 2: `foreach (... as $k => $v)` → `$k: T`, `$v: T`.
private fun handleForeach(foreach: ForeachStatement, sink: InlayTreeSink) {
  val project = foreach.project
  foreach.key?.let { key -> emitFor(key, project, sink) }
  foreach.value?.let { value -> emitFor(value, project, sink) }
}

private fun emitFor(target: PsiElement, project: Project, sink: InlayTreeSink) {
  val typed = target as? PhpTypedElement ?: return
  val segs = typeSegments(typed.type, project) ?: return
  emitTypeHint(target.textRange.endOffset, segs, project, sink)
}

// Position 3: `function foo()` with no declared return type → `): T`.
private fun handleReturn(function: Function, sink: InlayTreeSink) {
  if (function.isClosure) return
  if (function is Method && function.name.equals("__construct", ignoreCase = true)) return
  if (function.typeDeclaration != null) return
  val rparen = function.node.findChildByType(PhpTokenTypes.chRPAREN) ?: return
  val segs = typeSegments(function.type, function.project) ?: return
  emitTypeHint(rparen.textRange.endOffset, segs, function.project, sink)
}

// Position 4: each link of a multi-line method chain → `->call(): T`.
private fun handleChainLink(call: MethodReference, sink: InlayTreeSink) {
  val parent = call.parent as? MethodReference ?: return
  if (parent.classReference !== call) return
  val arrow = parent.node.findChildByType(PhpTokenTypes.ARROW) ?: return
  val end = call.textRange.endOffset
  val gap = call.containingFile.viewProvider.contents.subSequence(end, arrow.startOffset)
  if (!gap.contains('\n')) return
  val segs = typeSegments(call.type, call.project) ?: return
  emitTypeHint(end, segs, call.project, sink)
}

private fun emitTypeHint(offset: Int, segs: List<TypeSeg>, project: Project, sink: InlayTreeSink) {
  sink.addPresentation(
    position = InlineInlayPosition(offset, true),
    hintFormat = HintFormat.default.withColorKind(HintColorKind.TextWithoutBackground)
  ) {
    text(": ")
    renderSegments(segs, project, this)
  }
}

private fun renderSegments(segs: List<TypeSeg>, project: Project, builder: PresentationTreeBuilder) {
  segs.forEachIndexed { i, seg ->
    if (i > 0) builder.text("|", null)
    val target = seg.fqn?.let { resolveClass(project, it) }
    builder.text(seg.text, target?.let { navigationTo(it) })
  }
}

private data class TypeSeg(val text: String, val fqn: String?)

// Resolves and shortens an inferred type into clickable-or-plain display segments.
// Returns null when the type is empty or only `mixed` (no useful hint).
private fun typeSegments(type: PhpType, project: Project): List<TypeSeg>? {
  val global = type.global(project)
  if (global.isEmpty) return null
  val parts = global.toString().split('|')
    .map { it.trim() }
    .filter { it.isNotEmpty() && it != "mixed" }
  if (parts.isEmpty()) return null
  return parts.map { part ->
    val nullable = part.startsWith("?")
    val core = part.removePrefix("?")
    val isArray = core.endsWith("[]")
    val base = core.removeSuffix("[]")
    val short = base.substringAfterLast('\\')
    val display = (if (nullable) "?" else "") + short + (if (isArray) "[]" else "")
    TypeSeg(display, if (base.startsWith("\\")) base else null)
  }
}

private fun resolveClass(project: Project, fqn: String): PsiElement? =
  PhpIndex.getInstance(project).getAnyByFQN(fqn).firstOrNull()

private fun navigationTo(target: PsiElement): InlayActionData =
  InlayActionData(
    PsiPointerInlayActionPayload(SmartPointerManager.createPointer(target)),
    PsiPointerInlayActionNavigationHandler.HANDLER_ID
  )
