package com.pafoid.skate.editor.automation

internal class UiItemFinder(
    private val items: () -> List<UiItem>,
    private val gestures: UiGestures,
    private val reveal: (UiPath?) -> Unit,
) {
    private class Search(val path: UiPath, val timeout: Int, val text: String?) {
        var waited = 0
        var missing = 0
        var menuCooldown = 0
    }

    suspend fun SequenceScope<Unit>.await(
        path: UiPath,
        timeout: Int,
        covered: Boolean = false,
        text: String? = null,
    ): UiItem {
        val search = Search(path, timeout, text)
        try {
            var item = shown(path)
            while (item == null || (text != null && !item.shows(text))) {
                keepLooking(search, item)
                item = shown(path)
            }
            if (covered) checkNotCovered(item)
            return item
        } finally {
            reveal(null)
        }
    }

    private suspend fun SequenceScope<Unit>.keepLooking(search: Search, shown: UiItem?) {
        if (shown == null) askToShow(search) else reveal(null)
        if (search.waited >= search.timeout) fail(failure(search, shown))
        if (shown == null && search.path.root == UiPath.MENU && search.menuCooldown <= 0) {
            search.waited += openToward(search.path)
            search.menuCooldown = MENU_SETTLE_FRAMES
        }
        yield(Unit)
        search.waited++
        search.menuCooldown--
    }

    private fun askToShow(search: Search) {
        val drawn = search.path.find(items()).count { !it.closed }
        search.missing = if (drawn == 0) search.missing + 1 else 0
        reveal(search.path.takeIf { drawn == 1 || search.missing > OPEN_ROWS_AFTER_FRAMES })
    }

    private fun shown(path: UiPath): UiItem? {
        val found = path.shown(items())
        if (found.size > 1) fail("matches ${found.size} items: ${found.joinToString { it.describe() }}")
        return found.singleOrNull()
    }

    private fun failure(search: Search, shown: UiItem?): String {
        if (shown == null) return search.path.notFound(items(), search.timeout)
        val value = shown.value ?: shown.node.plainText
        return "after ${search.timeout} frames shows '$value', not '${search.text}'"
    }

    fun checkNotCovered(item: UiItem) {
        val modalKey = items().firstOrNull { it.node.keys.contains(UiNode.MODAL) }?.scope?.first()?.keys?.first()
            ?: return
        val root = item.scope.firstOrNull() ?: return
        if (root.keys != listOf(UiPath.POPUP) && item.scope.none { it.matches(modalKey) }) {
            fail("${item.describe()} is covered by the open modal '$modalKey'; close it first")
        }
    }

    private suspend fun SequenceScope<Unit>.openToward(path: UiPath): Int {
        var prefix = path.parent()
        while (prefix != null) {
            val found = prefix.shown(items())
            if (found.size == 1) {
                with(gestures) { click(found.single(), 0) }
                return CLICK_FRAMES
            }
            prefix = prefix.parent()
        }
        return 0
    }

    private fun fail(message: String): Nothing = throw UiScriptRunner.StepFailure(message)

    private companion object {
        const val OPEN_ROWS_AFTER_FRAMES = 30
        const val MENU_SETTLE_FRAMES = 4
        const val CLICK_FRAMES = 3
    }
}
