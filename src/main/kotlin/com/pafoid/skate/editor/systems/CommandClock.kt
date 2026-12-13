package com.pafoid.skate.editor.systems

object CommandClock {
    @Volatile
    var value: Long = 0L
        private set

    fun tick() {
        value++
    }
}
