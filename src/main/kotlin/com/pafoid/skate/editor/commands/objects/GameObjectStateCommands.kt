package com.pafoid.skate.editor.commands.objects

import com.pafoid.skate.editor.commands.SetValueCommand
import com.pafoid.skate.engine.ecs.ComponentRef
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.GameObjectRef
import com.pafoid.skate.engine.ecs.components.Component

/** Sets one flag of a game object, found again by guid after a prefab instance rebuild. */
open class GameObjectFlagCommand(ref: GameObjectRef, before: Boolean, after: Boolean, write: GameObject.(Boolean) -> Unit) :
    SetValueCommand<Boolean>(before, after, { ref.get().name }, { ref.get().write(it) })

class LockToggleCommand private constructor(ref: GameObjectRef, locked: Boolean) :
    GameObjectFlagCommand(ref, ref.get().isLocked, locked, { isLocked = it }) {
    constructor(gameObject: GameObject, locked: Boolean) : this(GameObjectRef(gameObject), locked)
}

class VisibilityToggleCommand private constructor(ref: GameObjectRef, visible: Boolean) :
    GameObjectFlagCommand(ref, ref.get().isVisible, visible, { isVisible = it }) {
    constructor(gameObject: GameObject, visible: Boolean) : this(GameObjectRef(gameObject), visible)
}

class SetGameObjectEnabledCommand private constructor(ref: GameObjectRef, enabled: Boolean) :
    GameObjectFlagCommand(ref, ref.get().isEnabled, enabled, { isEnabled = it }) {
    constructor(gameObject: GameObject, enabled: Boolean) : this(GameObjectRef(gameObject), enabled)
}

class SetGameObjectTagCommand private constructor(ref: GameObjectRef, tag: String) :
    SetValueCommand<String>(ref.get().tag, tag, { ref.get().name }, { ref.get().tag = it }) {
    constructor(gameObject: GameObject, tag: String) : this(GameObjectRef(gameObject), tag)
}

/** Switches a component on or off; the component is found again by guid after a prefab instance rebuild. */
class SetComponentEnabledCommand private constructor(ref: ComponentRef<Component>, enabled: Boolean) :
    SetValueCommand<Boolean>(ref.get().enabled, enabled, { ref.get().name }, { ref.get().enabled = it }) {
    constructor(component: Component, enabled: Boolean) : this(ComponentRef(component), enabled)
}
