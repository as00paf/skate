package com.pafoid.skate.editor.operations

/** Markdown for one operation, shared by `docs/cli.md` and the project AI kit so both render operations one way. */
object OperationDocs {
    fun kind(kind: OpKind): String = kind.name.lowercase()

    /** The kind, plus `needs display` for a pixel operation ([Operation.needsDisplay]). */
    fun kind(op: Operation<*>): String = kind(op.kind) + if (op.needsDisplay) ", $NEEDS_DISPLAY" else ""

    const val NEEDS_DISPLAY = "needs display"

    fun cell(text: String): String = text.replace("|", "\\|").replace("\n", " ")

    /** Heading at [level], description, then the option table; no trailing blank line. */
    fun section(op: Operation<*>, level: Int = 4): String = buildString {
        appendLine("${"#".repeat(level)} `${op.id}` (${kind(op)})")
        appendLine()
        appendLine(op.description)
        if (op.params.isNotEmpty()) {
            appendLine()
            appendLine("| Option | Type | Required | Description |")
            appendLine("|--------|------|----------|-------------|")
            op.params.forEach { p ->
                appendLine("| `--${p.name}` | ${p.type.name.lowercase()} | ${if (p.required) "yes" else "no"} | ${cell(p.doc)} |")
            }
        }
    }

    fun firstSentence(text: String): String {
        val line = text.lineSequence().first().trim()
        val end = Regex("\\.(\\s|$)").find(line)?.range?.first ?: return line.removeSuffix(".")
        return line.substring(0, end)
    }
}
