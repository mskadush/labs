package ai.finist.agent.api.detekt

import com.intellij.psi.PsiElement
import dev.detekt.api.Config
import dev.detekt.api.Entity
import dev.detekt.api.Finding
import dev.detekt.api.Rule
import dev.detekt.api.internal.AutoCorrectable
import dev.detekt.api.modifiedText
import org.jetbrains.kotlin.psi.KtFile

/**
 * Wraps comment lines that exceed `maxLineLength`: KDoc, block and `//` comments.
 *
 * Code lines belong to `MaxLineLength` (`excludeCommentStatements: true`); this rule owns comment
 * lines. Both read one limit through a YAML anchor in `detekt.yml`.
 *
 * With auto-correct a line is wrapped at word boundaries, keeping indent and marker; a doc-tag
 * continuation is indented four spaces and a list item by its marker width. A URL, a backtick span
 * and a `[link]` are never split, and a fenced code block is left alone. A line that cannot be
 * wrapped, or a trailing comment that follows code, is left unchanged and stays a finding.
 */
@AutoCorrectable(since = "1.0.0")
class CommentWrap(config: Config) : Rule(
    config,
    "Comment lines are wrapped at the configured maximum line length"
) {
    // Lazy: detekt instantiates every rule with an empty config to read metadata, and that must not throw.
    private val maxLength: Int by lazy {
        config.valueOrNull<Int>("maxLineLength")
            ?: error("CommentWrap needs maxLineLength in detekt.yml; point it at the MaxLineLength anchor")
    }

    override fun visit(root: KtFile) {
        val comments = mutableListOf<PsiElement>()
        collect(root, comments)
        val text = root.text
        val edits = mutableListOf<Edit>()
        for (comment in comments) {
            for (line in commentLines(comment, text)) {
                if (line.length <= maxLength) continue
                val replacement = if (autoCorrect) wrap(line) else null
                if (replacement == null) {
                    report(
                        Finding(
                            Entity.from(locate(comment, line)),
                            "This comment line is ${line.length} characters; the limit is $maxLength.",
                        ),
                    )
                } else {
                    edits += Edit(line.start, line.end, replacement)
                }
            }
        }
        if (edits.isNotEmpty()) {
            val out = StringBuilder(text)
            edits.sortedByDescending { it.start }.forEach { out.replace(it.start, it.end, it.text) }
            root.modifiedText = out.toString()
        }
    }

    // firstChild/nextSibling: getChildren() skips comment nodes, and KDoc never reaches visitComment.
    private fun collect(element: PsiElement, into: MutableList<PsiElement>) {
        var child = element.firstChild
        while (child != null) {
            when (child.node?.elementType?.toString()) {
                "KDoc", "BLOCK_COMMENT", "EOL_COMMENT" -> into += child
                else -> collect(child, into)
            }
            child = child.nextSibling
        }
    }

    // Entity.from(element, offset) throws past the element's end, so point at the leaf that starts the line.
    private fun locate(comment: PsiElement, line: Line): PsiElement {
        val at = line.offsetInComment + (line.content.length - line.content.trimStart().length)
        return comment.findElementAt(at) ?: comment
    }

    private class Edit(val start: Int, val end: Int, val text: String)

    /**
     * One physical line of a comment. [content] is the part the comment owns, starting at [start]
     * in the file; [before] is whatever precedes it on the physical line (code, or indent).
     */
    private class Line(
        val content: String,
        val before: String,
        val after: String,
        val start: Int,
        val offsetInComment: Int,
        val kind: String,
        val inFence: Boolean,
    ) {
        val end get() = start + content.length
        val length get() = before.length + content.length + after.length
    }

    private fun commentLines(comment: PsiElement, fileText: String): List<Line> {
        val kind = comment.node.elementType.toString()
        val begin = comment.textRange.startOffset
        val before = fileText.substring(fileText.lastIndexOf('\n', begin - 1) + 1, begin)
        val endOffset = comment.textRange.endOffset
        val rawLines = comment.text.split("\n")
        var offset = 0
        var fence = false
        return rawLines.mapIndexed { index, rawLine ->
            val raw = rawLine.trimEnd('\r')
            val isLast = index == rawLines.lastIndex
            val body = raw.replace(MARKER, "")
            val toggles = kind != "EOL_COMMENT" && body.trimStart().startsWith("```")
            val line = Line(
                content = raw,
                before = if (index == 0) before else "",
                after = if (isLast) fileText.substring(endOffset).substringBefore('\n').trimEnd('\r') else "",
                start = begin + offset,
                offsetInComment = offset,
                kind = kind,
                inFence = fence || toggles,
            )
            if (toggles) fence = !fence
            offset += rawLines[index].length + 1
            line
        }
    }

    /** Returns the wrapped replacement for [line], or null when it must stay as it is. */
    private fun wrap(line: Line): String? {
        if (line.inFence || line.after.isNotBlank() || line.before.isNotBlank()) return null
        val content = line.content
        if (content.trimEnd().endsWith("*/") && content.trim() != "*/") return null
        val prefixMatch = when {
            line.kind == "EOL_COMMENT" -> EOL_PREFIX.find(content)
            content.startsWith("/*") -> BLOCK_START.find(content)
            else -> BLOCK_LINE.find(content)
        } ?: return null
        val prefix = prefixMatch.value
        val text = content.substring(prefix.length).trim()
        if (text.isEmpty()) return null
        val continuation = continuationPrefix(line, prefix, text)
        val atoms = atoms(text)
        val out = mutableListOf<StringBuilder>()
        var current = StringBuilder(prefix)
        var first = true
        for (atom in atoms) {
            val gap = if (first) "" else atom.gap
            val lead = if (out.isEmpty()) line.before.length else 0
            val fits = lead + current.length + gap.length + atom.text.length <= maxLength
            if (first || fits) {
                current.append(gap).append(atom.text)
            } else {
                out += current
                current = StringBuilder(continuation).append(atom.text)
            }
            first = false
        }
        out += current
        if (out.indices.any { i -> out[i].length + (if (i == 0) line.before.length else 0) > maxLength }) return null
        return out.joinToString("\n")
    }

    // A continuation line re-uses the marker; the first line of `/** text` continues as ` * text`.
    private fun continuationPrefix(line: Line, prefix: String, text: String): String {
        val base = when {
            line.kind == "EOL_COMMENT" -> line.before + prefix
            !prefix.startsWith("/*") -> prefix
            else -> " ".repeat(line.before.length) + " * "
        }
        val extra = TAG.find(text)?.let { "    " }
            ?: BULLET.find(text)?.let { " ".repeat(it.value.length) }
            ?: ""
        return base + extra
    }

    private class Atom(val gap: String, val text: String)

    /** Splits on whitespace except inside balanced backticks, `[...]` and `{...}`. */
    private fun atoms(text: String): List<Atom> {
        val trackTicks = text.count { it == '`' } % 2 == 0
        val trackBrackets = text.count { it == '[' } == text.count { it == ']' } &&
            text.count { it == '{' } == text.count { it == '}' }
        val atoms = mutableListOf<Atom>()
        val word = StringBuilder()
        val gap = StringBuilder()
        var inTick = false
        var depth = 0
        for (c in text) {
            if (c.isWhitespace() && !inTick && depth == 0) {
                if (word.isNotEmpty()) {
                    atoms += Atom(gap.toString(), word.toString())
                    word.clear()
                    gap.clear()
                }
                gap.append(c)
                continue
            }
            word.append(c)
            if (trackTicks && c == '`') inTick = !inTick
            if (trackBrackets && !inTick) {
                if (c == '[' || c == '{') depth++
                if ((c == ']' || c == '}') && depth > 0) depth--
            }
        }
        if (word.isNotEmpty()) atoms += Atom(gap.toString(), word.toString())
        return atoms
    }

    companion object {
        private val MARKER = Regex("^[ \t]*\\*?[ \t]*")
        private val EOL_PREFIX = Regex("^/{2,}[ \t]*")
        private val BLOCK_START = Regex("^/\\*+[ \t]*")
        private val BLOCK_LINE = Regex("^[ \t]*(\\*(?!/)[ \t]*)?")
        private val TAG = Regex("^@[A-Za-z]")
        private val BULLET = Regex("^([-*+]|\\d+[.)])[ \t]+")
    }
}
