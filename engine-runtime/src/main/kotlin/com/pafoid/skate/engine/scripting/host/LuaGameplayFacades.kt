package com.pafoid.skate.engine.scripting.host

import com.pafoid.skate.engine.scripting.api.ScriptAudioSource
import com.pafoid.skate.engine.scripting.api.ScriptCharacter
import com.pafoid.skate.engine.scripting.api.ScriptClouds
import com.pafoid.skate.engine.scripting.api.ScriptDestructible
import com.pafoid.skate.engine.scripting.api.ScriptDrivingPath
import com.pafoid.skate.engine.scripting.api.ScriptEntity
import com.pafoid.skate.engine.scripting.api.ScriptFollowCamera
import com.pafoid.skate.engine.scripting.api.ScriptMountRider
import com.pafoid.skate.engine.scripting.api.ScriptParticleEmitter
import com.pafoid.skate.engine.scripting.api.ScriptRagdoll
import com.pafoid.skate.engine.scripting.api.ScriptVehicleDriver
import org.luaj.vm2.LuaBoolean
import org.luaj.vm2.LuaDouble
import org.luaj.vm2.LuaTable
import org.luaj.vm2.LuaValue
import org.luaj.vm2.Varargs
import org.luaj.vm2.lib.VarArgFunction

/**
 * Lua tables of the ragdoll, character, destructible, particle emitter, clouds, audio source, follow camera, mount
 * rider, vehicle driver and driving path facades. Functions are called with a dot (`ragdoll.goLimp()`); [toLua] and
 * [fromLua] turn entities into the host's entity tables and back.
 */
internal class LuaGameplayFacades(
    private val toLua: (ScriptEntity) -> LuaValue,
    private val fromLua: (LuaValue) -> ScriptEntity?,
) {
    fun wrap(component: Any?): LuaValue? = when (component) {
        is ScriptRagdoll -> ragdoll(component)
        is ScriptCharacter -> character(component)
        is ScriptDestructible -> destructible(component)
        is ScriptParticleEmitter -> particles(component)
        is ScriptClouds -> clouds(component)
        is ScriptAudioSource -> audioSource(component)
        is ScriptFollowCamera -> followCamera(component)
        is ScriptMountRider -> mountRider(component)
        is ScriptVehicleDriver -> vehicleDriverTable(component, toLua, fromLua)
        is ScriptDrivingPath -> drivingPathTable(component)
        else -> null
    }

    private fun ragdoll(r: ScriptRagdoll): LuaTable = object : LuaTable() {
        init {
            fn("goLimp") { bool(r.goLimp()) }
            fn("power") { bool(r.power()) }
            fn("recover") { bool(r.recover()) }
        }

        override fun get(key: LuaValue): LuaValue = when (key.tojstring()) {
            "state" -> LuaValue.valueOf(r.state)
            "limp" -> bool(r.limp)
            "bonesBuilt" -> bool(r.bonesBuilt)
            else -> super.get(key)
        }
    }

    private fun particles(p: ScriptParticleEmitter): LuaTable = object : LuaTable() {
        init {
            fn("play") { p.play(); LuaValue.NIL }
            fn("stop") { p.stop(); LuaValue.NIL }
            fn("clear") { p.clear(); LuaValue.NIL }
            fn("burst") { a -> bool(p.burst(a.checkint(1))) }
        }

        override fun get(key: LuaValue): LuaValue = when (key.tojstring()) {
            "isPlaying" -> bool(p.isPlaying)
            "particleCount" -> LuaValue.valueOf(p.particleCount)
            "emissionRate" -> num(p.emissionRate)
            "startColor" -> colorProxy(p.startColor) { p.startColor = it }
            "endColor" -> colorProxy(p.endColor) { p.endColor = it }
            "gravity" -> vectorProxy(p.gravity) { p.gravity = it }
            "startSize" -> num(p.startSize)
            "endSize" -> num(p.endSize)
            "speedMin" -> num(p.speedMin)
            "speedMax" -> num(p.speedMax)
            "endSpeedScale" -> num(p.endSpeedScale)
            "lifetimeMin" -> num(p.lifetimeMin)
            "lifetimeMax" -> num(p.lifetimeMax)
            "lit" -> bool(p.lit)
            "litBrightness" -> num(p.litBrightness)
            else -> super.get(key)
        }

        override fun set(key: LuaValue, value: LuaValue) {
            when (key.tojstring()) {
                "emissionRate" -> p.emissionRate = value.checkdouble().toFloat()
                "startColor" -> p.startColor = toColor(value)
                "endColor" -> p.endColor = toColor(value)
                "gravity" -> p.gravity = toVector(value)
                "startSize" -> p.startSize = value.checkdouble().toFloat()
                "endSize" -> p.endSize = value.checkdouble().toFloat()
                "speedMin" -> p.speedMin = value.checkdouble().toFloat()
                "speedMax" -> p.speedMax = value.checkdouble().toFloat()
                "endSpeedScale" -> p.endSpeedScale = value.checkdouble().toFloat()
                "lifetimeMin" -> p.lifetimeMin = value.checkdouble().toFloat()
                "lifetimeMax" -> p.lifetimeMax = value.checkdouble().toFloat()
                "lit" -> p.lit = value.checkboolean()
                "litBrightness" -> p.litBrightness = value.checkdouble().toFloat()
                else -> super.set(key, value)
            }
        }
    }

    private fun clouds(c: ScriptClouds): LuaTable = object : LuaTable() {
        init {
            fn("applyPreset") { a -> bool(c.applyPreset(a.checkjstring(1))) }
            fn("transitionTo") { a ->
                val first = a.arg(1)
                val second = a.checkdouble(2).toFloat()
                bool(
                    if (first.type() == LuaValue.TSTRING) {
                        c.transitionTo(first.tojstring(), second)
                    } else {
                        c.transitionTo(first.checkdouble().toFloat(), second, a.checkdouble(3).toFloat())
                    },
                )
            }
        }

        override fun get(key: LuaValue): LuaValue = when (key.tojstring()) {
            "coverage" -> num(c.coverage)
            "density" -> num(c.density)
            "transitioning" -> bool(c.transitioning)
            else -> super.get(key)
        }
    }

    private fun audioSource(s: ScriptAudioSource): LuaTable = object : LuaTable() {
        init {
            fn("play") { s.play(); LuaValue.NIL }
            fn("stop") { s.stop(); LuaValue.NIL }
            fn("pause") { s.pause(); LuaValue.NIL }
            fn("fadeTo") { a -> s.fadeTo(a.checkdouble(1).toFloat(), a.checkdouble(2).toFloat()); LuaValue.NIL }
        }

        override fun get(key: LuaValue): LuaValue = when (key.tojstring()) {
            "volume" -> num(s.volume)
            "loops" -> bool(s.loops)
            "isPlaying" -> bool(s.isPlaying)
            "position" -> num(s.position)
            "pitch" -> num(s.pitch)
            else -> super.get(key)
        }

        override fun set(key: LuaValue, value: LuaValue) {
            when (key.tojstring()) {
                "volume" -> s.volume = value.checkdouble().toFloat()
                "loops" -> s.loops = value.checkboolean()
                "position" -> s.position = value.checkdouble().toFloat()
                "pitch" -> s.pitch = value.checkdouble().toFloat()
                else -> super.set(key, value)
            }
        }
    }

    private fun followCamera(c: ScriptFollowCamera): LuaTable = object : LuaTable() {
        init {
            fn("shake") { a -> bool(c.shake(a.checkdouble(1).toFloat())) }
        }

        override fun get(key: LuaValue): LuaValue = when (key.tojstring()) {
            "target" -> c.target?.let(toLua) ?: LuaValue.NIL
            "distance" -> num(c.distance)
            "fov" -> num(c.fov)
            "currentFov" -> num(c.currentFov)
            "yawOffset" -> num(c.yawOffset)
            "speedFov" -> num(c.speedFov)
            "speedFovAt" -> num(c.speedFovAt)
            "lookAhead" -> num(c.lookAhead)
            "lookAheadMax" -> num(c.lookAheadMax)
            "maxTrail" -> num(c.maxTrail)
            "trauma" -> num(c.trauma)
            else -> super.get(key)
        }

        override fun set(key: LuaValue, value: LuaValue) {
            when (key.tojstring()) {
                "target" -> c.target = fromLua(value)
                "distance" -> c.distance = value.checkdouble().toFloat()
                "fov" -> c.fov = value.checkdouble().toFloat()
                "yawOffset" -> c.yawOffset = value.checkdouble().toFloat()
                "speedFov" -> c.speedFov = value.checkdouble().toFloat()
                "speedFovAt" -> c.speedFovAt = value.checkdouble().toFloat()
                "lookAhead" -> c.lookAhead = value.checkdouble().toFloat()
                "lookAheadMax" -> c.lookAheadMax = value.checkdouble().toFloat()
                "maxTrail" -> c.maxTrail = value.checkdouble().toFloat()
                else -> super.set(key, value)
            }
        }
    }

    private fun mountRider(m: ScriptMountRider): LuaTable = object : LuaTable() {
        init {
            fn("mount") { bool(m.mount()) }
            fn("dismount") { bool(m.dismount()) }
        }

        override fun get(key: LuaValue): LuaValue = when (key.tojstring()) {
            "mounted" -> bool(m.mounted)
            "carried" -> bool(m.carried)
            "mountObject" -> m.mountObject?.let(toLua) ?: LuaValue.NIL
            "distance" -> num(m.distance)
            else -> super.get(key)
        }
    }

    private fun LuaTable.fn(name: String, body: (Varargs) -> LuaValue) {
        rawset(name, object : VarArgFunction() {
            override fun invoke(args: Varargs): Varargs = body(args)
        })
    }

    private fun bool(b: Boolean): LuaValue = LuaBoolean.valueOf(b)
    private fun num(f: Float): LuaValue = LuaDouble.valueOf(f.toDouble())
}

private fun character(c: ScriptCharacter): LuaTable = object : LuaTable() {
    override fun get(key: LuaValue): LuaValue = when (key.tojstring()) {
        "traversal" -> LuaValue.valueOf(c.traversal)
        "posture" -> LuaValue.valueOf(c.posture)
        "swim" -> LuaValue.valueOf(c.swim)
        "grounded" -> LuaBoolean.valueOf(c.grounded)
        else -> super.get(key)
    }
}

private fun destructible(d: ScriptDestructible): LuaTable = object : LuaTable() {
    override fun get(key: LuaValue): LuaValue =
        if (key.tojstring() == "broken") LuaBoolean.valueOf(d.broken) else super.get(key)
}
