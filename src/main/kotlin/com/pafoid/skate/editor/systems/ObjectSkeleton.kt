package com.pafoid.skate.editor.systems

import com.pafoid.skate.engine.assets.data.models.animations.Skeleton
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.components.RenderComponent
import com.pafoid.skate.engine.ecs.components.SkeletonComponent
import com.pafoid.skate.engine.getComponent

fun skeletonOf(gameObject: GameObject): Skeleton? = gameObject.getComponent<SkeletonComponent>()?.pose?.skeleton
    ?: gameObject.getComponent<RenderComponent>()?.model?.skeleton?.takeIf { it.boneCount > 0 }
