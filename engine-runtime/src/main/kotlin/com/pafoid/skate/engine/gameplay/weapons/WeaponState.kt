package com.pafoid.skate.engine.gameplay.weapons

enum class WeaponPhase { READY, RELOADING, SWITCHING }

/** What the trigger did this step. */
data class Trigger(val pressed: Boolean = false, val held: Boolean = false)

/**
 * What one [WeaponState.tick] decided. The caller applies it: it fires [shots] and takes [loaded] rounds out of the
 * reserve (the state already assumed they were there).
 */
data class WeaponTick(
    val shots: Int = 0,
    val dryFire: Boolean = false,
    val reloadStarted: Boolean = false,
    val reloadFinished: Boolean = false,
    val loaded: Int = 0,
) {
    val idle: Boolean get() = shots == 0 && !dryFire && !reloadStarted && !reloadFinished && loaded == 0
}

/**
 * Cooldown, burst, reload and draw timers of one weapon, with no engine references. At most one shot happens per tick;
 * the overshoot of a cooldown carries over, so the fire rate holds at any frame rate up to it.
 */
class WeaponState(val definition: WeaponDefinition, magazine: Int = definition.magazineSize) {
    var magazine: Int = magazine.coerceIn(0, definition.magazineSize)
        private set
    var phase: WeaponPhase = WeaponPhase.READY
        private set
    var cooldownLeft: Float = 0f
        private set
    var reloadLeft: Float = 0f
        private set
    var burstLeft: Int = 0
        private set
    private var drawLeft = 0f

    val reloadProgress: Float
        get() = if (phase == WeaponPhase.RELOADING && definition.reloadSeconds > 0f) {
            1f - (reloadLeft / definition.reloadSeconds).coerceIn(0f, 1f)
        } else {
            0f
        }

    /** Starts the draw time; also what a switch to this weapon does. */
    fun equip() {
        cancel()
        phase = WeaponPhase.SWITCHING
        drawLeft = definition.drawSeconds
        if (drawLeft <= 0f) phase = WeaponPhase.READY
    }

    /** Drops a reload in progress and a burst: what putting the weapon away does. */
    fun cancel() {
        phase = WeaponPhase.READY
        reloadLeft = 0f
        burstLeft = 0
        drawLeft = 0f
    }

    fun setMagazine(rounds: Int) {
        magazine = rounds.coerceIn(0, definition.magazineSize)
    }

    @Suppress("ReturnCount") // guard clauses keep the flow flat
    fun tick(dt: Float, trigger: Trigger, reloadRequested: Boolean, reserve: Int): WeaponTick {
        cooldownLeft = (cooldownLeft - dt).coerceAtLeast(-dt)
        if (phase == WeaponPhase.SWITCHING) {
            drawLeft -= dt
            if (drawLeft > 0f) return WeaponTick()
            phase = WeaponPhase.READY
        }
        if (phase == WeaponPhase.RELOADING) return reloading(dt, trigger, reserve)
        val wantsShot = wantsShot(trigger)
        if (wantsShot && magazine == 0) return empty(trigger, reserve)
        if (reloadRequested && canReload(reserve)) return startReload()
        if (wantsShot && cooldownLeft <= 0f) return shoot()
        return WeaponTick()
    }

    private fun wantsShot(trigger: Trigger): Boolean = when (definition.fireMode) {
        FireMode.SEMI -> trigger.pressed
        FireMode.AUTO -> trigger.held || trigger.pressed
        FireMode.BURST -> burstLeft > 0 || trigger.pressed
    }

    private fun canReload(reserve: Int) = magazine < definition.magazineSize && reserve > 0

    private fun empty(trigger: Trigger, reserve: Int): WeaponTick {
        burstLeft = 0
        if (definition.autoReload && canReload(reserve)) return startReload()
        return WeaponTick(dryFire = trigger.pressed)
    }

    private fun startReload(): WeaponTick {
        phase = WeaponPhase.RELOADING
        reloadLeft = definition.reloadSeconds
        burstLeft = 0
        return WeaponTick(reloadStarted = true)
    }

    private fun shoot(): WeaponTick {
        if (definition.fireMode == FireMode.BURST) {
            burstLeft = if (burstLeft > 0) burstLeft - 1 else definition.burstCount - 1
        }
        magazine--
        cooldownLeft += definition.shotInterval
        return WeaponTick(shots = 1)
    }

    @Suppress("ReturnCount") // guard clauses keep the flow flat
    private fun reloading(dt: Float, trigger: Trigger, reserve: Int): WeaponTick {
        val perRound = definition.reloadMode == ReloadMode.PER_ROUND
        if (perRound && magazine > 0 && wantsShot(trigger)) {
            phase = WeaponPhase.READY
            reloadLeft = 0f
            return WeaponTick(reloadFinished = true)
        }
        reloadLeft -= dt
        if (reloadLeft > 0f) return WeaponTick()
        val room = definition.magazineSize - magazine
        if (!perRound) {
            val loaded = minOf(room, reserve)
            magazine += loaded
            phase = WeaponPhase.READY
            reloadLeft = 0f
            return WeaponTick(reloadFinished = true, loaded = loaded)
        }
        val loaded = if (reserve > 0 && room > 0) 1 else 0
        magazine += loaded
        val more = magazine < definition.magazineSize && reserve - loaded > 0
        if (more) {
            reloadLeft += definition.reloadSeconds.coerceAtLeast(MIN_ROUND_SECONDS)
        } else {
            phase = WeaponPhase.READY
            reloadLeft = 0f
        }
        return WeaponTick(reloadFinished = !more, loaded = loaded)
    }

    private companion object {
        const val MIN_ROUND_SECONDS = 0.01f
    }
}
