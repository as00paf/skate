package showcase

import com.pafoid.skate.engine.core.Engine
import com.pafoid.skate.engine.modules.EngineHooks
import com.pafoid.skate.engine.modules.GameHooks
import com.pafoid.skate.engine.modules.GameModule
import com.pafoid.skate.engine.modules.component
import com.pafoid.skate.engine.modules.on
import com.pafoid.skate.engine.ui.GameOption
import com.pafoid.skate.engine.ui.UiButtonClicked

/**
 * The Feature Showcase's game code. `register` runs when the project opens, so the editor knows [Spinner] in edit
 * mode; `install` runs each time the game starts (Play, exported game), and everything it adds is removed when it stops.
 */
object ShowcaseGame : GameModule {
    const val SPEED_OPTION = "showcase.spin"
    val SPEEDS = linkedMapOf("slow" to 0.25f, "normal" to 1f, "fast" to 4f)

    override fun register(hooks: GameHooks) = hooks.component { Spinner() }

    override fun install(engine: Engine, hooks: EngineHooks) {
        val spinners = SpinnerSystem()
        hooks.system(spinners)
        // Pause menu button "Spin: normal"; the choice is saved with the game settings.
        hooks.option(GameOption(SPEED_OPTION, SPEEDS.keys.toList(), "normal", { "$SPEED_OPTION.$it" }) { value ->
            spinners.speed = SPEEDS[value] ?: 1f
        })
        hooks.on<UiButtonClicked> { ZoneLegend.toggle(it.button) }
    }
}
