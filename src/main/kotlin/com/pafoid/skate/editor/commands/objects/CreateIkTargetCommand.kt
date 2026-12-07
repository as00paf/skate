package com.pafoid.skate.editor.commands.objects

import com.pafoid.skate.editor.commands.Command
import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.animation.ik.placeIkTarget
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.components.IkChainDef
import com.pafoid.skate.engine.ecs.components.IkSetup
import com.pafoid.skate.engine.ecs.components.IkTarget
import com.pafoid.skate.engine.ecs.components.SkeletonComponent
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.ecs.systems.GameObjectManager
import com.pafoid.skate.engine.getComponent

/**
 * "Create target here" (ANI-28 §5): adds a child [IkTarget] to the character at the chain's end bone (see
 * [placeIkTarget]), points the chain at it and selects it, so the designer can drag it at once. Undo removes it and
 * gives the chain its old target back.
 */
class CreateIkTargetCommand(
    private val setup: IkSetup,
    private val chainName: String,
    private val gameObjectManager: GameObjectManager,
) : Command {
    private val character = setup.gameObject
    private val before = setup.chains.firstOrNull { it.name == chainName }
    val target: GameObject? = build()

    val isNoOp: Boolean get() = target == null

    private fun build(): GameObject? {
        val def = before ?: return null
        val pose = character?.getComponent<SkeletonComponent>()?.pose ?: return null
        val placement = placeIkTarget(def, pose) ?: return null
        val taken = character.children.map { it.name }.toSet()
        val name = generateSequence(1) { it + 1 }.map { if (it == 1) "$chainName target" else "$chainName target $it" }.first { it !in taken }
        return GameObject(name)
            .addComponent(Transform(translation = placement.translation, rotation = placement.rotationDegrees))
            .addComponent(IkTarget(label = chainName))
    }

    override fun execute() {
        val go = target ?: return
        val parent = character ?: return
        gameObjectManager.addGameObject(go, parent)
        replaceChain { it.copy(target = go.name) }
        gameObjectManager.scene.selectedGameObject = go
        gameObjectManager.scene.isDirty = true
    }

    override fun undo() {
        val go = target ?: return
        gameObjectManager.removeGameObject(go)
        gameObjectManager.scene.removeFromSelection(go)
        before?.let { old -> replaceChain { old } }
    }

    private fun replaceChain(change: (IkChainDef) -> IkChainDef) {
        val i = setup.chains.indexOfFirst { it.name == chainName }
        if (i >= 0) setup.chains[i] = change(setup.chains[i])
    }

    override fun getDisplayName(): String = "Create IK Target"
    override fun getTargetName(): String? = target?.name
}
