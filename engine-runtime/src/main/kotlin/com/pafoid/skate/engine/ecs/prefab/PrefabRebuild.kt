package com.pafoid.skate.engine.ecs.prefab

import com.pafoid.skate.engine.attachComponent
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.removeComponent
import kotlinx.serialization.json.JsonObject
import java.util.Collections
import java.util.IdentityHashMap

/** A guid can be both an added child's and a template child's (one moved to another parent): this tells them apart. */
internal const val ADDED_GUID = "+"

/**
 * Puts a freshly decoded tree in place of an [instance]'s. Objects are matched by guid and kept, with new components;
 * added children are kept as they are, components too. So undo entries and selections that hold them stay right.
 * [takenOff] holds the objects earlier rebuilds took off, for an undo that needs them again.
 */
internal class PrefabRebuild(
    private val instance: GameObject,
    template: JsonObject,
    overrides: Set<String>,
    private val takenOff: MutableMap<String, GameObject>,
) {
    private val addedGuids = overrides.map(PrefabOverrideKey::parse)
        .filter { it.second == PrefabOverrideKey.CHILD }.mapTo(HashSet()) { it.third }
    private val rootAddedComponents = overrides.map(PrefabOverrideKey::parse)
        .count { (path, _, property) -> path.isEmpty() && property == PrefabOverrideKey.ADDED }
    private val old = persistentDescendants(instance)
    private val live = HashMap<String, GameObject>()
    private val liveAdded = HashMap<String, GameObject>()
    private val used: MutableSet<GameObject> = Collections.newSetFromMap(IdentityHashMap())

    init {
        collect(instance)
        val match = PrefabNodeMatch(instance.guid, template, live.keys + liveAdded.keys)
        pairWithTemplate(instance, template, match)
    }

    fun replaceBy(fresh: GameObject) {
        adopt(instance, fresh)
        old.filter { it !in used }.forEach {
            it.destroy()
            takenOff[it.guid] = it
        }
    }

    private fun collect(node: GameObject) {
        node.children.filterNot { it.isRuntimeOnly || it.isDead }.forEach {
            if (it.guid in addedGuids) {
                liveAdded.putIfAbsent(it.guid, it)
            } else {
                live.putIfAbsent(it.guid, it)
                collect(it)
            }
        }
    }

    private fun pairWithTemplate(node: GameObject, template: JsonObject, match: PrefabNodeMatch) {
        val children = node.children.filter { !it.isRuntimeOnly && !it.isDead && it.guid !in addedGuids }
        val templates = template.savedChildren
        match.pair(templates, children, { it.guid }, { it.name }).forEachIndexed { i, child ->
            if (child == null) return@forEachIndexed
            live.putIfAbsent(instanceChildGuid(instance.guid, templates[i].savedGuid), child)
            pairWithTemplate(child, templates[i], match)
        }
    }

    private fun place(fresh: GameObject): GameObject {
        if (fresh.guid.startsWith(ADDED_GUID)) return placeAdded(fresh)
        val target = live[fresh.guid] ?: takenOff.remove(fresh.guid) ?: fresh
        target.guid = fresh.guid
        target.isDead = false
        used += target
        adopt(target, fresh)
        return target
    }

    private fun placeAdded(fresh: GameObject): GameObject {
        val guid = fresh.guid.removePrefix(ADDED_GUID)
        val known = liveAdded[guid] ?: takenOff.remove(guid)
        val target = known ?: fresh.also {
            it.guid = guid
            it.initComponents()
        }
        (persistentDescendants(target) + target).forEach {
            it.isDead = false
            used += it
        }
        return target
    }

    private fun adopt(target: GameObject, fresh: GameObject) {
        val children = fresh.children.toList().map(::place)
        if (target === fresh) {
            fresh.components.forEach { it.generateId(); it.init(fresh) }
        } else {
            target.name = fresh.name
            target.tag = fresh.tag
            target.isEnabled = fresh.isEnabled
            target.isVisible = fresh.isVisible
            target.isLocked = fresh.isLocked
            replaceComponents(target, fresh)
        }
        val runtimeOnly = target.children.filter { it.isRuntimeOnly }
        target.children.toList().forEach(target::removeChild)
        (children + runtimeOnly).forEach { target.addChild(it) }
    }

    /** The marker goes after the prefab's own components, as in a new instance. */
    private fun replaceComponents(target: GameObject, fresh: GameObject) {
        val markers = target.components.filterIsInstance<PrefabInstance>()
        target.components.toList().forEach {
            if (it !is PrefabInstance) it.destroy()
            target.removeComponent(it)
        }
        fresh.components.forEach {
            it.generateId()
            target.attachComponent(it)
            it.init(target)
        }
        val added = if (target === instance) rootAddedComponents else 0
        val markerAt = (fresh.components.size - added).coerceAtLeast(0)
        markers.forEach { target.attachComponent(it, markerAt) }
    }

    private fun persistentDescendants(node: GameObject): List<GameObject> =
        node.children.filterNot { it.isRuntimeOnly }.flatMap { listOf(it) + persistentDescendants(it) }
}

/** The components of the object and of everything under it. */
internal fun GameObject.initComponents() {
    components.forEach { it.generateId(); it.init(this) }
    children.forEach { it.initComponents() }
}
