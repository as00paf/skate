package com.pafoid.skate.engine.gameplay.appearance

import com.pafoid.skate.engine.assets.data.models.animations.Skeleton
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.components.SkeletonComponent
import com.pafoid.skate.engine.gameplay.CharacterConfigs
import com.pafoid.skate.engine.gameplay.ProvidesSkeletonConfig
import com.pafoid.skate.engine.getComponent
import java.util.IdentityHashMap
import java.util.concurrent.ConcurrentHashMap
import java.util.logging.Logger

/** A blank path is the built-in [SkeletonConfig.HUMANOID]. */
object SkeletonConfigs {
    private val logger = Logger.getLogger("SkeletonConfigs")
    private val configs = ConcurrentHashMap<String, SkeletonConfig>()
    private val resolved = IdentityHashMap<Skeleton, MutableMap<SkeletonConfig, ResolvedSkeleton>>()

    fun load(path: String): SkeletonConfig =
        if (path.isBlank()) SkeletonConfig.HUMANOID
        else configs.getOrPut(path) { CharacterConfigs.load(path) { SkeletonConfig.HUMANOID } }

    fun configOf(character: GameObject): SkeletonConfig = load(
        character.components.firstNotNullOfOrNull { it as? ProvidesSkeletonConfig }?.skeletonConfig.orEmpty()
    )

    /** Cached; unresolved sockets are logged once per rig. */
    @Synchronized
    fun resolve(config: SkeletonConfig, skeleton: Skeleton): ResolvedSkeleton =
        resolved.getOrPut(skeleton) { HashMap() }.getOrPut(config) {
            config.resolve(skeleton).also { r -> r.warnings.forEach(logger::warning) }
        }

    /** Null without a `SkeletonComponent`. */
    fun resolveFor(character: GameObject): ResolvedSkeleton? {
        val skeleton = character.getComponent<SkeletonComponent>()?.pose?.skeleton ?: return null
        return resolve(configOf(character), skeleton)
    }

    /** The enabled ones on its rig, or every config slot without a rig. */
    fun slotsOf(character: GameObject): Set<String> =
        resolveFor(character)?.enabledSlots ?: configOf(character).slotIds.toSet()

    /** Play start: edited configs are picked up. */
    @Synchronized
    fun clear() {
        configs.clear()
        resolved.clear()
    }
}
