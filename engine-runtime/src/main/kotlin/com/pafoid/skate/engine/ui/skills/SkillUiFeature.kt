package com.pafoid.skate.engine.ui.skills

import com.pafoid.skate.engine.core.Engine
import com.pafoid.skate.engine.ecs.systems.InputSystem
import com.pafoid.skate.engine.gameplay.BuiltInFeature
import com.pafoid.skate.engine.gameplay.skills.SkillsSystem
import com.pafoid.skate.engine.input.ActionBinding
import com.pafoid.skate.engine.input.ActionInputReader

/** The skill tree screen and the skill bar, for the scenes that hold them. */
class SkillUiFeature : BuiltInFeature {
    override fun register() = Unit

    override fun install(engine: Engine) {
        val systems = engine.systemManager
        if (systems.getSystem<SkillTreeSystem>() != null) return
        val input = { systems.getSystem<InputSystem>() }
        systems.addSystem(
            SkillTreeSystem(
                engine.skills,
                openPressed = { input()?.reader?.wasActionPressed(SkillTreeWidget.ACTION) == true },
                setFrozen = engine::setPaused,
                inputContexts = { input()?.contexts },
                defineAction = { (input()?.reader as? ActionInputReader)?.actions?.let(SkillTreeWidget::bindDefaults) },
                closePressed = { (input()?.reader as? ActionInputReader)?.pressesOpenKey() == true },
            ),
        )
        systems.addSystem(SkillBarSystem(engine.skills) { systems.getSystem<SkillsSystem>() })
    }

    private fun ActionInputReader.pressesOpenKey() = actions.bindings(SkillTreeWidget.ACTION).any {
        when (it) {
            is ActionBinding.Key -> wasKeyPressed(it.key)
            is ActionBinding.MouseButton -> wasMouseButtonPressed(it.button)
            is ActionBinding.GamepadButton -> wasGamepadButtonPressed(it.button)
            is ActionBinding.GamepadAxis -> false
        }
    }
}
