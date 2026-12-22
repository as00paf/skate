package com.pafoid.skate.engine.platform

import com.pafoid.skate.engine.ecs.systems.System
import com.pafoid.skate.engine.ecs.systems.SystemPhase
import com.pafoid.skate.engine.net.online.Online

/** Pumps [PlatformServices] and [Online] callbacks once per frame, before gameplay systems run. */
class PlatformSystem(val services: PlatformServices) : System() {
    override val runsInEditMode: Boolean get() = true

    override val phase: SystemPhase get() = SystemPhase.PRE_UPDATE
    override val runsWhilePaused get() = true

    override fun update(dt: Float) {
        services.update()
        Online.pump()
    }

    override fun destroy() {
        services.shutdown()
        super.destroy()
    }
}
