package com.pafoid.skate.editor.operations

object OperationDocs {
    fun kind(kind: OpKind): String = kind.name.lowercase()

    fun kind(op: Operation<*>): String = kind(op.kind) + if (op.needsDisplay) ", $NEEDS_DISPLAY" else ""

    const val NEEDS_DISPLAY = "needs display"

    fun cell(text: String): String = text.replace("|", "\\|").replace("\n", " ")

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
