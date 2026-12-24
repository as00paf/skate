package com.pafoid.skate.editor.automation

/**
 * One level of the editor's UI as the automation driver sees it: a window, a menu, a settings category, a row or a
 * widget. [keys] are stable names (string keys such as `window.project_settings`, menu item ids); [text] is what the
 * user reads, in the current language.
 */
data class UiNode(val keys: List<String>, val text: String) {
    /** [text] without its ImGui ID part (`##...`) and leading icon glyphs: what a path segment compares with. */
    val plainText: String = plain(text)

    fun matchesKey(segment: String): Boolean = segment in keys

    fun matches(segment: String): Boolean = matchesKey(segment) || (plainText.isNotEmpty() && segment == plainText)

    companion object {
        /** The key of the marker item an open modal reports; see [UiProbe.modal]. */
        const val MODAL = "@modal"

        const val WINDOW = "@window"

        fun of(key: String?, text: String = key.orEmpty()): UiNode = UiNode(listOfNotNull(key), text)

        private fun isIcon(c: Char) = c in '\uE000'..'\uF8FF' || Character.isSurrogate(c)

        fun plain(text: String): String =
            text.substringBefore("##").trimStart { it.isWhitespace() || isIcon(it) }.trim()
    }
}

/**
 * An item drawn in one frame: its [scope] (outermost first: a window, `menu` or `popup`), itself and its screen rect.
 */
data class UiItem(
    val scope: List<UiNode>,
    val node: UiNode,
    val minX: Float,
    val minY: Float,
    val maxX: Float,
    val maxY: Float,
    val visible: Boolean = true,
    /** The value the item shows, when its helper reports one (a combo's choice). */
    val value: String? = null,
) {
    val centerX: Float get() = (minX + maxX) / 2f
    val centerY: Float get() = (minY + maxY) / 2f

    /** Whether the item's value or text contains [text]. */
    fun shows(text: String): Boolean = value?.contains(text) == true || node.text.contains(text)

    /** The item as a path a script can use, by key where it has one. */
    fun describe(): String = (scope + node).joinToString("/") { it.keys.firstOrNull() ?: it.plainText }
}

/**
 * `<root>/<segment>/.../<item>`: [root] matches the outermost scope (a window key, `menu` or `popup`), [item] the item
 * itself, and the segments between match the item's scopes in order, skipping scopes they don't name. Each segment
 * matches a stable key or the shown text; when both kinds of match exist for the item, key matches win.
 */
data class UiPath(val segments: List<String>) {
    init {
        require(segments.isNotEmpty() && segments.none { it.isBlank() }) { "a path needs non-empty segments" }
    }

    val root: String get() = segments.first()

    /** The path without its last segment; null for a one-segment path. */
    fun parent(): UiPath? = if (segments.size > 1) UiPath(segments.dropLast(1)) else null

    override fun toString(): String = segments.joinToString("/")

    fun matches(item: UiItem): Boolean {
        if (segments.size == 1) return item.scope.isEmpty() && item.node.matches(root)
        val chain = item.scope + item.node
        return item.scope.isNotEmpty() && item.scope.first().matches(root) && item.node.matches(segments.last()) &&
            middleMatches(chain)
    }

    /** The middle segments, in order, among the scopes between the root and the item. */
    private fun middleMatches(chain: List<UiNode>): Boolean {
        var at = 1
        for (segment in segments.subList(1, segments.size - 1)) {
            while (at < chain.size - 1 && !chain[at].matches(segment)) at++
            if (at >= chain.size - 1) return false
            at++
        }
        return true
    }

    /** The items this path names in [items]; key matches of the last segment win over text matches. */
    fun find(items: List<UiItem>): List<UiItem> {
        val all = items.filter(::matches)
        val byKey = all.filter { it.node.matchesKey(segments.last()) }
        return byKey.ifEmpty { all }.distinctBy { listOf(it.describe(), it.minX, it.minY) }
    }

    /** The visible items this path names. */
    fun shown(items: List<UiItem>): List<UiItem> = find(items).filter { it.visible }

    /** Why the path found nothing: the visible items under its root (or at the top level), for the log. */
    fun notFound(items: List<UiItem>, timeout: Int): String {
        val near = items.filter {
            it.scope.firstOrNull()?.matches(root) == true || (it.scope.isEmpty() && it.node.matches(root))
        }
        val pool = near.ifEmpty { items.filter { it.scope.isEmpty() } }
        val seen = pool.filter { it.visible }.map { it.describe() }.distinct()
        val more = if (seen.size > MAX_LISTED) ", ... (${seen.size - MAX_LISTED} more)" else ""
        val list = (seen.take(MAX_LISTED).joinToString() + more).ifEmpty { "nothing" }
        val where = if (near.isEmpty()) "at the top level" else "under $root"
        return "not found after $timeout frames; seen $where: $list"
    }

    companion object {
        const val MENU = "menu"
        const val POPUP = "popup"
        private const val MAX_LISTED = 25

        fun parse(text: String): UiPath = UiPath(text.split('/').map { it.trim() })
    }
}
