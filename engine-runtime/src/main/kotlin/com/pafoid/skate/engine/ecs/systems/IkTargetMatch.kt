package com.pafoid.skate.engine.ecs.systems

import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.components.IkSetup
import com.pafoid.skate.engine.getComponent

/** [scope]: the object under which [target] is the one meant, the character itself or an object it hangs under. */
class IkTargetMatch(val target: GameObject, val scope: GameObject)

/**
 * The object an IK chain of [character] means by [name]: the nearest one, first under the character, then under its
 * parent, and so on up to the whole scene. Outside the character, what is under another one with an [IkSetup] is
 * skipped.
 */
fun findIkTarget(character: GameObject, name: String): IkTargetMatch? {
    val own = findNamed(character, name, searched = null, skipCharacters = false)
    if (own != null) return IkTargetMatch(own, character)
    return generateSequence(character) { it.parent }.zipWithNext().firstNotNullOfOrNull { (searched, scope) ->
        findNamed(scope, name, searched, skipCharacters = true)?.let { IkTargetMatch(it, scope) }
    }
}

private fun findNamed(root: GameObject, name: String, searched: GameObject?, skipCharacters: Boolean): GameObject? =
    root.children.firstNotNullOfOrNull { child ->
        when {
            child === searched || skipCharacters && child.getComponent<IkSetup>() != null -> null
            child.name == name -> child
            else -> findNamed(child, name, searched = null, skipCharacters)
        }
    }
