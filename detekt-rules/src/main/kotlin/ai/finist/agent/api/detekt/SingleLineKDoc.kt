package ai.finist.agent.api.detekt

import com.intellij.psi.PsiElement
import dev.detekt.api.Config
import dev.detekt.api.Entity
import dev.detekt.api.Finding
import dev.detekt.api.Rule
import org.jetbrains.kotlin.psi.KtFile

/**
 * Single-line KDoc format (/** text */) is forbidden; use the multi-line block form.
 */
class SingleLineKDoc(config: Config) : Rule(
    config,
    "KDoc comments must use the multi-line block form, never /** text */"
) {
    // PsiElement.getChildren() and every PsiTreeUtil helper that calls it explicitly
    // exclude PsiComment / PsiWhiteSpace nodes. We walk firstChild/nextSibling instead.
    //
    // Classloader isolation between the custom-rule JAR and detekt's runtime means
    // `child is PsiComment` can silently return false even when the element is KDocImpl.
    // Matching by element-type debug name ("KDOC") avoids the identity problem entirely.
    //
    // A well-formed multi-line KDoc has at least 4 asterisks:
    //   /**        → 2
    //    * text    → 1 per content line
    //    */        → 1
    // A single-line /** text */ has exactly 3.
    override fun visit(root: KtFile) {
        walkKDocs(root) { kdoc ->
            if (kdoc.text.count { c -> c == '*' } < 4) {
                report(Finding(Entity.from(kdoc), MESSAGE))
            }
        }
    }

    private fun walkKDocs(element: PsiElement, action: (PsiElement) -> Unit) {
        var child = element.firstChild
        while (child != null) {
            if (child.node?.elementType?.toString() == "KDoc") action(child)
            else walkKDocs(child, action)
            child = child.nextSibling
        }
    }

    companion object {
        private const val MESSAGE =
            "KDoc must use multi-line format: /**\\n * documentation\\n */ — never /** documentation */"
    }
}
