package com.pafoid.skate.engine.scripting.runtime

import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.components.Animator
import com.pafoid.skate.engine.ecs.components.SkeletonComponent
import com.pafoid.skate.engine.events.AnimationEvent
import com.pafoid.skate.engine.gameplay.appearance.SkeletonConfig
import com.pafoid.skate.engine.getComponent
import com.pafoid.skate.engine.scripting.api.ScriptAnimationEvent
import com.pafoid.skate.engine.scripting.api.ScriptAnimationEvents
import com.pafoid.skate.engine.scripting.api.ScriptAnimator
import com.pafoid.skate.engine.scripting.api.ScriptEntity
import com.pafoid.skate.engine.scripting.api.ScriptUiClick
import com.pafoid.skate.engine.scripting.api.ScriptUiEvents
import com.pafoid.skate.engine.scripting.api.ScriptUiFocusChange
import com.pafoid.skate.engine.scripting.api.ScriptUiSliderChange
import com.pafoid.skate.engine.scripting.api.ScriptUiTextSubmit
import org.joml.Matrix4f
import org.joml.Quaternionf
import org.joml.Quaternionfc
import org.joml.Vector3f

/** Reads the controller on every call: the Animator builds (and rebuilds) it after the script may have got the facade. */
internal class AnimatorFacade(private val animator: Animator, private val go: GameObject) : ScriptAnimator {
    private val params get() = animator.parameters

    override val hasController: Boolean get() = animator.stateMachine != null
    override val state: String get() = animator.stateMachine?.currentState.orEmpty()

    override fun setFloat(name: String, value: Float): Boolean {
        if (!value.isFinite()) return false
        val p = params ?: return false
        p.setFloat(name, value)
        return true
    }

    override fun getFloat(name: String): Float = params?.getFloat(name) ?: 0f

    override fun setBool(name: String, value: Boolean): Boolean {
        val p = params ?: return false
        p.setBool(name, value)
        return true
    }

    override fun getBool(name: String): Boolean = params?.getBool(name) ?: false

    override fun setTrigger(name: String): Boolean {
        val p = params ?: return false
        p.setTrigger(name)
        return true
    }

    override fun play(state: String) = animator.play(state)

    override fun bonePosition(bone: String): Vector3f? = boneInWorld(bone)?.getTranslation(Vector3f())

    override fun boneOrientation(bone: String): Quaternionfc? =
        boneInWorld(bone)?.getUnnormalizedRotation(Quaternionf())?.normalize()

    private fun boneInWorld(bone: String): Matrix4f? {
        val pose = go.getComponent<SkeletonComponent>()?.pose ?: return null
        val index = pose.skeleton.getBoneByName(bone)?.index ?: SkeletonConfig.boneIndex(pose.skeleton, bone)
        return index?.let(pose.globalTransforms::getOrNull)?.let { go.worldMatrix().mul(it) }
    }
}

private class AnimationEventPayload(override val entity: ScriptEntity, override val name: String, override val state: String) :
    ScriptAnimationEvent

private class UiClickPayload(override val entity: ScriptEntity) : ScriptUiClick

private class UiTextSubmitPayload(override val entity: ScriptEntity, override val text: String) : ScriptUiTextSubmit

private class UiSliderChangePayload(override val entity: ScriptEntity, override val value: Float) : ScriptUiSliderChange

private class UiFocusChangePayload(override val from: ScriptEntity?, override val to: ScriptEntity?) : ScriptUiFocusChange

internal fun animationEventOf(event: AnimationEvent, env: ScriptFacadeEnv): Pair<String, Any> =
    ScriptAnimationEvents.EVENT to AnimationEventPayload(ScriptEntityImpl(event.gameObject, env), event.name, event.state)

internal fun uiClickOf(button: GameObject, env: ScriptFacadeEnv): Pair<String, Any> =
    ScriptUiEvents.CLICKED to UiClickPayload(ScriptEntityImpl(button, env))

internal fun uiTextSubmitOf(input: GameObject, text: String, env: ScriptFacadeEnv): Pair<String, Any> =
    ScriptUiEvents.TEXT_SUBMITTED to UiTextSubmitPayload(ScriptEntityImpl(input, env), text)

internal fun uiSliderChangeOf(slider: GameObject, value: Float, env: ScriptFacadeEnv): Pair<String, Any> =
    ScriptUiEvents.VALUE_CHANGED to UiSliderChangePayload(ScriptEntityImpl(slider, env), value)

internal fun uiFocusChangeOf(from: GameObject?, to: GameObject?, env: ScriptFacadeEnv): Pair<String, Any> =
    ScriptUiEvents.FOCUS_CHANGED to UiFocusChangePayload(from?.let { ScriptEntityImpl(it, env) }, to?.let { ScriptEntityImpl(it, env) })

internal fun uiHoverChangeOf(from: GameObject?, to: GameObject?, env: ScriptFacadeEnv): Pair<String, Any> =
    ScriptUiEvents.HOVER_CHANGED to uiFocusChangeOf(from, to, env).second
