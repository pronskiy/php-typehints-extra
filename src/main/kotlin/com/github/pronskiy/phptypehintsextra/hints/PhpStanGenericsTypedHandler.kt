package com.github.pronskiy.phptypehintsextra.hints

import com.github.pronskiy.phptypehintsextra.MyBundle
import com.github.pronskiy.phptypehintsextra.settings.PhpStanGenericsSettings
import com.intellij.codeInsight.editorActions.TypedHandlerDelegate
import com.intellij.openapi.command.WriteCommandAction
import com.intellij.openapi.editor.Document
import com.intellij.openapi.editor.Editor
import com.intellij.openapi.project.Project
import com.intellij.psi.PsiDocumentManager
import com.intellij.psi.PsiFile
import com.intellij.psi.util.PsiTreeUtil
import com.jetbrains.php.lang.psi.PhpFile
import com.jetbrains.php.lang.psi.elements.Function

/**
 * When PHPStan-generics mode is enabled, typing `<T>` / `<T of Foo>` / `<T, U>` right
 * between a function's name and its opening `(` rewrites that illegal-in-PHP syntax
 * into a matching `@template` line inside (or freshly created on top of) the function's
 * docblock. The `<...>` never survives in the source — the parser never sees it.
 */
class PhpStanGenericsTypedHandler : TypedHandlerDelegate() {
  override fun charTyped(c: Char, project: Project, editor: Editor, file: PsiFile): Result {
    if (file !is PhpFile) return Result.CONTINUE
    if (c != '>') return Result.CONTINUE
    if (!PhpStanGenericsSettings.getInstance().collapseAsNative) return Result.CONTINUE

    val closeOffset = editor.caretModel.offset                    // just after the `>`
    val text = editor.document.immutableCharSequence
    val openOffset = findMatchingLessThan(text, closeOffset - 1)
      ?: return Result.CONTINUE

    PsiDocumentManager.getInstance(project).commitDocument(editor.document)

    val function = findGenericZoneFunction(file, openOffset)
      ?: return Result.CONTINUE
    if (function.docComment != null) return Result.CONTINUE        // v1: only creates a new docblock

    val rawContent = text.subSequence(openOffset + 1, closeOffset - 1).toString().trim()
    val templates = parseTemplates(rawContent) ?: return Result.CONTINUE

    rewriteGenericIntoDocblock(project, editor, function, openOffset, closeOffset, templates)
    return Result.STOP
  }

  private fun findMatchingLessThan(text: CharSequence, fromOffset: Int): Int? {
    var i = fromOffset
    while (i > 0) {
      i--
      when (text[i]) {
        '<' -> return i
        '\n', '>' -> return null
      }
    }
    return null
  }

  private fun findGenericZoneFunction(file: PsiFile, openOffset: Int): Function? {
    // `function foo<...>(` is a syntax error, so the parser truncates the function at its
    // name and the `<` lands outside the FunctionImpl. Anchor on the char just before `<`
    // (the last char of the name) and require that `<` immediately follows the name — that
    // is exactly the "between the name and the parameter list" zone.
    if (openOffset <= 0) return null
    val element = file.findElementAt(openOffset - 1) ?: return null
    val function = PsiTreeUtil.getParentOfType(element, Function::class.java) ?: return null
    if (function.isClosure) return null
    val nameNode = function.nameNode ?: return null
    if (nameNode.textRange.endOffset != openOffset) return null
    return function
  }

  private data class TemplateSpec(val name: String, val bound: String?)

  private fun parseTemplates(raw: String): List<TemplateSpec>? {
    val parts = raw.split(',').map { it.trim() }.filter { it.isNotEmpty() }
    if (parts.isEmpty()) return null
    val specs = parts.map { part ->
      val ofIdx = part.indexOf(" of ")
      val asIdx = part.indexOf(" as ")
      val sepIdx = when {
        ofIdx >= 0 && asIdx >= 0 -> minOf(ofIdx, asIdx)
        ofIdx >= 0 -> ofIdx
        asIdx >= 0 -> asIdx
        else -> -1
      }
      if (sepIdx >= 0) {
        TemplateSpec(part.substring(0, sepIdx).trim(), part.substring(sepIdx + 4).trim())
      }
      else {
        TemplateSpec(part, null)
      }
    }
    return specs.takeIf { all -> all.all { it.name.isNotEmpty() && it.name.all(::isNameChar) } }
  }

  private fun isNameChar(c: Char): Boolean = c.isLetterOrDigit() || c == '_'

  private fun rewriteGenericIntoDocblock(
    project: Project,
    editor: Editor,
    function: Function,
    openOffset: Int,
    closeOffset: Int,
    templates: List<TemplateSpec>,
  ) {
    val funcStart = function.textRange.startOffset
    WriteCommandAction.runWriteCommandAction(project, MyBundle.message("command.phpstan.generic.to.template"), null, Runnable {
      val document = editor.document
      // Docblock goes in before funcStart; <...> is after funcStart. Delete <...> first so
      // funcStart stays valid when we insert the docblock before it.
      document.deleteString(openOffset, closeOffset)
      editor.caretModel.moveToOffset(openOffset)

      val indent = lineIndent(document, funcStart)
      val lines = templates.joinToString("") { spec ->
        val boundText = spec.bound?.let { " of $it" } ?: ""
        "$indent * @template ${spec.name}$boundText\n"
      }
      val docBlock = "${indent}/**\n$lines$indent */\n"
      document.insertString(lineStart(document, funcStart), docBlock)

      PsiDocumentManager.getInstance(project).commitDocument(document)
    })
  }

  private fun lineStart(document: Document, offset: Int): Int =
    document.getLineStartOffset(document.getLineNumber(offset))

  private fun lineIndent(document: Document, offset: Int): String {
    val start = lineStart(document, offset)
    val sb = StringBuilder()
    var i = start
    val text = document.immutableCharSequence
    while (i < offset && (text[i] == ' ' || text[i] == '\t')) {
      sb.append(text[i])
      i++
    }
    return sb.toString()
  }
}
