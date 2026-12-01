package ai.finist.agent.api.detekt

import com.intellij.psi.PsiElement
import dev.detekt.api.Config
import dev.detekt.api.Entity
import dev.detekt.api.Finding
import dev.detekt.api.Rule
import org.jetbrains.kotlin.psi.KtFile

/**
 * Caps comment length: 3 lines for a comment, 6 for KDoc, obligatory doc-tag lines excluded.
 *
 * A long comment is usually reasoning that belongs in the commit message — how a bug was found,
 * what was tried, what an earlier version got wrong. Keep what cannot be read from the code and put
 * the history in git. Suppress with `@Suppress("CommentLength")` when it earns its length.
 *
 * Doc tags are not reasoning: CONVENTIONS §9 requires every property and parameter to be documented,
 * so a wide type or a long signature is *obliged* to carry one line each. Charging them against the
 * prose budget made the cap a function of field count and pushed well-documented declarations into
 * blanket suppression — which loses the cap on the prose it was written to limit. One line per tag
 * is free; a wrapped continuation line is not.
 */
class CommentLength(config: Config) : Rule(
    config,
    "Comments are capped at $MAX_COMMENT_LINES lines ($MAX_KDOC_LINES for KDoc)"
) {
    override fun visit(root: KtFile) = walk(root)

    // firstChild/nextSibling rather than getChildren(), which skips comment nodes. KDoc does not
    // reach visitComment, so all four types are matched here by element-type debug name.
    // Consecutive `//` lines are separate nodes but one comment to a reader, so they count as a run.
    private fun walk(element: PsiElement) {
        var child = element.firstChild
        var runStart: PsiElement? = null
        var runLines = 0
        while (child != null) {
            when (child.node?.elementType?.toString()) {
                KDOC -> reportIfLong(child, kdocLines(child.text), MAX_KDOC_LINES, "KDoc", KDOC_NOTE)
                BLOCK_COMMENT ->
                    reportIfLong(child, child.text.trim().lines().size, MAX_COMMENT_LINES, "comment")

                EOL_COMMENT -> {
                    if (runStart == null) runStart = child
                    runLines++
                }

                WHITE_SPACE -> if (child.text.count { it == '\n' } > 1) {
                    endRun(runStart, runLines)
                    runStart = null
                    runLines = 0
                }

                else -> {
                    endRun(runStart, runLines)
                    runStart = null
                    runLines = 0
                    walk(child)
                }
            }
            child = child.nextSibling
        }
        endRun(runStart, runLines)
    }

    private fun endRun(start: PsiElement?, lines: Int) {
        if (start != null) reportIfLong(start, lines, MAX_COMMENT_LINES, "comment")
    }

    /**
     * Counts a KDoc's billable lines: everything except one line per obligatory doc tag.
     *
     * A tag wrapping onto a second line still costs, so the allowance stays one line per tag rather
     * than becoming an untracked budget of its own.
     */
    private fun kdocLines(text: String): Int = text.trim().lines().count { line ->
        val content = line.trimStart().removePrefix("*").trimStart()
        FREE_TAGS.none { content.startsWith(it) }
    }

    private fun reportIfLong(at: PsiElement, lines: Int, limit: Int, kind: String, note: String = "") {
        if (lines <= limit) return
        report(
            Finding(
                Entity.from(at),
                "This $kind is $lines lines$note; the limit is $limit. Keep what cannot be read " +
                    "from the code and move the reasoning into the commit message.",
            ),
        )
    }

    companion object {
        private const val MAX_COMMENT_LINES = 3
        private const val MAX_KDOC_LINES = 6
        /**
         * Tags the conventions oblige an author to write, so their lines are not a choice about
         * how much to say. `@exception` is here because KDoc treats it as `@throws`, and two
         * spellings of one tag behaving differently would be a trap rather than a rule.
         */
        private val FREE_TAGS = listOf("@property", "@param", "@return", "@throws", "@exception", "@receiver")
        private const val KDOC_NOTE = " excluding doc tags"
        private const val KDOC = "KDoc"
        private const val EOL_COMMENT = "EOL_COMMENT"
        private const val BLOCK_COMMENT = "BLOCK_COMMENT"
        private const val WHITE_SPACE = "WHITE_SPACE"
    }
}
