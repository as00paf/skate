package com.pafoid.skate.editor.vcs

/**
 * EDT-83 §2.2: what the Merge confirmation says about a [MergePreview], free of ImGui. Each line is a string key and
 * its arguments; files that will conflict are listed up to [MAX_LISTED], then counted.
 */
object MergeConfirmModel {
    const val MAX_LISTED = 10

    data class Line(val key: String, val args: List<Any> = emptyList())

    data class Summary(
        val lines: List<Line>,
        /** The conflicting files to list, and how many more there are. */
        val conflicts: List<String> = emptyList(),
        val moreConflicts: Int = 0,
        /** False when there is nothing to merge: the dialog only offers Close. */
        val canMerge: Boolean,
    )

    fun summary(preview: MergePreview, current: String): Summary {
        val branch = preview.branch
        return when {
            preview.upToDate -> Summary(listOf(Line("vcs.merge.up_to_date", listOf(current, branch))), canMerge = false)
            preview.fastForward -> Summary(
                listOf(Line("vcs.merge.fast_forward", listOf(current, branch)), Line("vcs.merge.summary", listOf(preview.incoming, branch, preview.files.size))),
                canMerge = true,
            )
            preview.conflicts.isEmpty() -> Summary(
                listOf(Line("vcs.merge.summary", listOf(preview.incoming, branch, preview.files.size)), Line("vcs.merge.no_conflicts")),
                canMerge = true,
            )
            else -> Summary(
                listOf(Line("vcs.merge.summary", listOf(preview.incoming, branch, preview.files.size)), Line("vcs.merge.conflicts", listOf(preview.conflicts.size))),
                conflicts = preview.conflicts.take(MAX_LISTED),
                moreConflicts = (preview.conflicts.size - MAX_LISTED).coerceAtLeast(0),
                canMerge = true,
            )
        }
    }
}
