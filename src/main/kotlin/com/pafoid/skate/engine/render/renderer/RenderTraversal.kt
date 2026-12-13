package com.pafoid.skate.engine.render.renderer

import com.pafoid.skate.engine.ecs.GameObject

/**
 * The one scene walk shared by the geometry, shadow and picking passes, so they agree on what is drawn. A hidden,
 * disabled or dead object prunes its whole subtree.
 */
object RenderTraversal {

    /** Its ancestors are checked by the walk. */
    fun isRendered(go: GameObject): Boolean = go.isVisible && go.isEnabled && !go.isDead

    /** Not [root] itself; parents before children. */
    fun forEachRendered(root: GameObject, action: (GameObject) -> Unit) {
        for (go in root.children) {
            if (!isRendered(go)) continue
            action(go)
            forEachRendered(go, action)
        }
    }
}
