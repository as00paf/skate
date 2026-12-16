package com.pafoid.skate.editor.commands.objects

import com.pafoid.skate.engine.ecs.GameObjectRef
import com.pafoid.skate.editor.commands.SetValueCommand
import com.pafoid.skate.engine.ecs.GameObject

class RenameGameObjectCommand private constructor(ref: GameObjectRef, newName: String, oldName: String) :
    SetValueCommand<String>(oldName, newName, { ref.get().name }, { ref.get().name = it }) {
    /** The object is found again by guid after a prefab instance rebuild. */
    constructor(gameObject: GameObject, newName: String, oldName: String) : this(GameObjectRef(gameObject), newName, oldName)
}
