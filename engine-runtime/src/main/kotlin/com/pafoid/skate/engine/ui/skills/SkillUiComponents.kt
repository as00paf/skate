package com.pafoid.skate.engine.ui.skills

import com.pafoid.skate.engine.ecs.components.Component
import kotlinx.serialization.Serializable

/** The scene's skill tree screen: [SkillTreeSystem] runs it in Play. A scene without one has no skill tree. */
@Serializable
class SkillTreeComponent : Component()

/** The scene's skill bar: [SkillBarSystem] fills its cells in Play. */
@Serializable
class SkillBarComponent : Component()
