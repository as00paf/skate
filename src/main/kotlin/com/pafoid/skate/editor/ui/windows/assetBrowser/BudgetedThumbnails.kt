package com.pafoid.skate.editor.ui.windows.assetBrowser

class BudgetedThumbnails<T : Any>(private val perFrame: Int = 1) {
    private val done = HashMap<String, T>()
    private var budget = perFrame

    val size: Int get() = done.size

    fun beginFrame() {
        budget = perFrame
    }

    fun get(key: String, ready: () -> Boolean, render: () -> T): T? {
        done[key]?.let { return it }
        if (budget <= 0 || !ready()) return null
        budget--
        return render().also { done[key] = it }
    }
}
