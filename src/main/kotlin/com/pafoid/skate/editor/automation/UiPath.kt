package com.pafoid.skate.editor.automation

data class UiNode(val keys: List<String>, val text: String) {
    val plainText: String = plain(text)

    fun matchesKey(segment: String): Boolean = segment in keys

    fun matches(segment: String): Boolean = matchesKey(segment) || (plainText.isNotEmpty() && segment == plainText)

    companion object {
        const val MODAL = "@modal"

        const val WINDOW = "@window"

        fun of(key: String?, text: String = key.orEmpty()): UiNode = UiNode(listOfNotNull(key), text)

        private fun isIcon(c: Char) = c in '\uE000'..'\uF8FF' || Character.isSurrogate(c)

        fun plain(text: String): String =
            text.substringBefore("##").trimStart { it.isWhitespace() || isIcon(it) }.trim()
    }
}

data class UiItem(
    val scope: List<UiNode>,
    val node: UiNode,
    val minX: Float,
    val minY: Float,
    val maxX: Float,
    val maxY: Float,
    val visible: Boolean = true,
    val value: String? = null,
    val closed: Boolean = false,
) {
    val centerX: Float get() = (minX + maxX) / 2f
    val centerY: Float get() = (minY + maxY) / 2f

    fun shows(text: String): Boolean = value?.contains(text) == true || node.text.contains(text)

    fun describe(): String = (scope + node).joinToString("/") { it.keys.firstOrNull() ?: it.plainText }
}

data class UiPath(val segments: List<String>) {
    init {
        require(segments.isNotEmpty() && segments.none { it.isBlank() }) { "a path needs non-empty segments" }
    }

    val root: String get() = segments.first()

    fun parent(): UiPath? = if (segments.size > 1) UiPath(segments.dropLast(1)) else null

    override fun toString(): String = segments.joinToString("/")

    fun matches(item: UiItem): Boolean {
        if (segments.size == 1) return item.scope.isEmpty() && item.node.matches(root)
        val chain = item.scope + item.node
        return item.scope.isNotEmpty() && item.scope.first().matches(root) && item.node.matches(segments.last()) &&
            middleMatches(chain)
    }

    private fun middleMatches(chain: List<UiNode>): Boolean {
        var at = 1
        for (segment in segments.subList(1, segments.size - 1)) {
            while (at < chain.size - 1 && !chain[at].matches(segment)) at++
            if (at >= chain.size - 1) return false
            at++
        }
        return true
    }

    fun find(items: List<UiItem>): List<UiItem> {
        val all = items.filter(::matches)
        val byKey = all.filter { it.node.matchesKey(segments.last()) }
        return byKey.ifEmpty { all }.distinctBy { listOf(it.describe(), it.minX, it.minY) }
    }

    fun shown(items: List<UiItem>): List<UiItem> = find(items).filter { it.visible }

    fun notFound(items: List<UiItem>, timeout: Int): String {
        val closed = find(items).filter { it.closed }
        if (closed.isNotEmpty()) {
            return "matches ${closed.size} rows under closed parents: ${closed.joinToString { it.describe() }}"
        }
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
