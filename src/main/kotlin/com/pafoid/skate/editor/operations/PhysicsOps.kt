package com.pafoid.skate.editor.operations

import com.pafoid.skate.editor.commands.objects.EditJointCommand
import com.pafoid.skate.editor.commands.objects.JointSettings
import com.pafoid.skate.editor.operations.OpTargets.ENTITY
import com.pafoid.skate.editor.operations.OpTargets.SCENE
import com.pafoid.skate.editor.operations.OpTargets.changed
import com.pafoid.skate.editor.operations.OpTargets.componentRef
import com.pafoid.skate.editor.operations.OpTargets.patch
import com.pafoid.skate.editor.operations.OpTargets.patched
import com.pafoid.skate.engine.ecs.components.JointComponent

/** The Joint inspector. The project's physics settings are project settings operations. */
object PhysicsOps {
    val editJoint = object : Operation<ComponentEdit<JointComponent, JointSettings>>(
        "physics.editJoint", "A joint's type, connected body, anchors, axes and limits, as one undo step", OpKind.EDIT,
        listOf(
            SCENE, ENTITY,
            OpParam("joint", OpParamType.STRING, required = false, doc = "The joint's component name, when the entity has several (default: the first)"),
            OpParam("fields", OpParamType.JSON, required = true, doc = "Field values to change, as entity.get shows them; other fields keep their value"),
        ),
    ) {
        override fun parse(args: OpArgs): ComponentEdit<JointComponent, JointSettings> {
            val fields = patch(args, "fields")
            return ComponentEdit(componentRef(args, args.optString("joint"))) { s, j -> JointSettings.of(patched(s, j, JointComponent.serializer(), fields)) }
        }
        override fun run(session: EditorSession, args: ComponentEdit<JointComponent, JointSettings>): OpResult {
            val joint = args.target.resolve(session)
            val command = EditJointCommand(joint, args.settings(session, joint))
            if (command.isNoOp) return changed(false)
            session.execute(command)
            return changed(true)
        }
    }

    val all: List<Operation<*>> = listOf(editJoint)
}
