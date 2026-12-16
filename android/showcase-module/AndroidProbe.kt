// The showcase pack's game module for the player's device tests (ShowcaseModuleTest, ShowcasePlayerTest), added to
// the generated FeatureShowcase only while the sample has no Code/ of its own. Not compiled by
// this build: the CLI's pack compiles it into the pack's skate/code/module.jar, and ScriptDexer dexes it.
package androidprobe

import com.pafoid.skate.engine.core.Engine
import com.pafoid.skate.engine.ecs.components.Component
import com.pafoid.skate.engine.ecs.systems.System
import com.pafoid.skate.engine.modules.EngineHooks
import com.pafoid.skate.engine.modules.GameHooks
import com.pafoid.skate.engine.modules.GameModule
import com.pafoid.skate.engine.modules.component
import kotlinx.serialization.Serializable

@Serializable
class ProbeComponent(var label: String = "probe") : Component()

class ProbeSystem : System() {
    var updates = 0
        private set

    override fun update(dt: Float) {
        updates++
    }
}

object ProbeModule : GameModule {
    override fun register(hooks: GameHooks) = hooks.component { ProbeComponent() }

    override fun install(engine: Engine, hooks: EngineHooks) = hooks.system(ProbeSystem())
}
