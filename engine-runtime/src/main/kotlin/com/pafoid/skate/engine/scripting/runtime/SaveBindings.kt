package com.pafoid.skate.engine.scripting.runtime

import com.pafoid.skate.engine.assets.save.GameSaves
import com.pafoid.skate.engine.assets.save.SaveVersionMismatchException
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.scripting.api.ScriptSaves

/**
 * [ScriptSaves] over [GameSaves] and the running scene. Every failure (bad slot name, another engine's save, I/O) is
 * turned into false plus a [warn], so a save call never disables the script.
 */
class GameScriptSaves(
    private val current: () -> GameSaves?,
    private val sceneRoot: () -> GameObject,
    private val warn: (String) -> Unit,
    override val data: MutableMap<String, Any?> = mutableMapOf(),
) : ScriptSaves {
    override fun save(slot: String): Boolean = guarded("save", slot) {
        val saves = saves() ?: return@guarded false
        val scene = scene() ?: return@guarded false
        saves.save(slot, scene)
        true
    }

    override fun load(slot: String): Boolean = guarded("load", slot) {
        val saves = saves() ?: return@guarded false
        val scene = scene() ?: return@guarded false
        saves.load(slot, scene)
    }

    override fun exists(slot: String): Boolean = guarded("check", slot) { saves()?.store?.fileOf(slot)?.isFile ?: false }

    override fun slots(): List<String> = try {
        saves()?.store?.slots().orEmpty()
    } catch (e: Exception) {
        warn("Listing save slots failed: ${e.message ?: e.javaClass.simpleName}")
        emptyList()
    }

    override fun delete(slot: String): Boolean = guarded("delete", slot) { saves()?.store?.delete(slot) ?: false }

    private var warnedUnavailable = false

    /** The current saves; the first call without any warns once, so a per-frame check does not flood the console. */
    private fun saves(): GameSaves? = current().also {
        if (it == null && !warnedUnavailable) {
            warnedUnavailable = true
            warn("Saving is unavailable: no project is open")
        }
    }

    private fun scene(): Scene? = (sceneRoot() as? Scene).also { if (it == null) warn("No running scene to save or load") }

    private inline fun guarded(what: String, slot: String, block: () -> Boolean): Boolean = try {
        block()
    } catch (e: SaveVersionMismatchException) {
        warn("Save slot '$slot' was written by another engine version: ${e.message}")
        false
    } catch (e: Exception) {
        warn("Could not $what save slot '$slot': ${e.message ?: e.javaClass.simpleName}")
        false
    }
}
