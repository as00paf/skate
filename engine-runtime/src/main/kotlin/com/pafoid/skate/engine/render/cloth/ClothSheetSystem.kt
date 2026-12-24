package com.pafoid.skate.engine.render.cloth

import com.pafoid.skate.engine.assets.data.models.Material
import com.pafoid.skate.engine.ecs.components.ClothComponent
import com.pafoid.skate.engine.ecs.components.RenderComponent
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.ecs.systems.System
import com.pafoid.skate.engine.ecs.systems.SystemPhase
import com.pafoid.skate.engine.getComponent
import com.pafoid.skate.engine.render.RuntimeMeshPool
import com.pafoid.skate.engine.render.lighting.ModelBounds
import org.joml.Matrix4f
import org.joml.Vector4f
import java.util.Collections
import java.util.IdentityHashMap

/**
 * Keeps the mesh of every [ClothComponent] that has no garment driver ([ClothComponent.sheet]) on its particles. The
 * object's own [RenderComponent], with or without a model, gives the sheet its material, texture scale and shadow
 * settings; without one it is plain fabric.
 */
class ClothSheetSystem(private val pool: RuntimeMeshPool = RuntimeMeshPool.shared) : System() {
    override val phase = SystemPhase.RENDER
    override val runsInEditMode: Boolean get() = true

    private val cloths = query(ClothComponent::class, Transform::class)
    private val sheets = IdentityHashMap<ClothComponent, Sheet>()
    private val seen: MutableSet<ClothComponent> = Collections.newSetFromMap(IdentityHashMap())

    override fun render(alpha: Float) {
        seen.clear()
        cloths.forEach { go ->
            val cloth = go.getComponent<ClothComponent>()?.takeIf { it.enabled && it.driver == null }
            val world = go.getComponent<Transform>()?.worldMatrix
            val sheet = if (cloth == null || world == null) null else sheetOf(cloth, world)
            if (cloth != null && sheet != null) {
                seen += cloth
                sheet.dress(go.getComponent<RenderComponent>())
                cloth.sheet = sheet.renderer
            }
        }
        dropUnseen()
    }

    private fun sheetOf(cloth: ClothComponent, world: Matrix4f): Sheet? {
        val rows = cloth.profile.rows.coerceAtLeast(2)
        val columns = cloth.profile.columns
        if (columns < 2 || cloth.positions.size != rows * columns * 3) return null
        val known = sheets[cloth]
        val kept = known?.takeIf { it.fits(rows, columns) && it.follow(cloth.positions, world) }
        if (kept == null) known?.release()
        return kept ?: Sheet(rows, columns, cloth.positions, world).also { sheets[cloth] = it }
    }

    private fun dropUnseen() {
        val entries = sheets.entries.iterator()
        while (entries.hasNext()) {
            val (cloth, sheet) = entries.next()
            if (cloth in seen) continue
            cloth.sheet = null
            sheet.release()
            entries.remove()
        }
    }

    override fun destroy() {
        seen.clear()
        dropUnseen()
        super.destroy()
    }

    private inner class Sheet(private val rows: Int, private val columns: Int, particles: FloatArray, world: Matrix4f) {
        private val mesh = ClothSheetMesh(rows, columns)
        private val shownParticles = particles.copyOf()
        private val shownWorld = Matrix4f(world)
        private var shown = mesh.update(particles, world)
        private val part = pool.upload(mesh.positions, mesh.normals, mesh.uvs, mesh.indices, fabric()).also {
            it.backFaces = true
            mesh.tangents.copyInto(it.tangents)
            pool.update(it)
        }
        private val model = pool.model(listOf(part))
        val renderer = RenderComponent(model)

        fun fits(rows: Int, columns: Int) = rows == this.rows && columns == this.columns

        /** False when the pool no longer holds the mesh (the renderer was torn down): build a new one. */
        fun follow(particles: FloatArray, world: Matrix4f): Boolean {
            val moved = world != shownWorld || !particles.contentEquals(shownParticles)
            if (moved) {
                shownWorld.set(world)
                particles.copyInto(shownParticles)
                shown = mesh.update(particles, world)
            }
            return if (moved && shown) upload() else pool.isLive(part)
        }

        private fun upload(): Boolean {
            mesh.tangents.copyInto(part.tangents)
            ModelBounds.refresh(model)
            return pool.update(part)
        }

        fun dress(own: RenderComponent?) {
            renderer.enabled = shown && own?.enabled != false
            renderer.material = own?.material
            renderer.textureScale = own?.textureScale ?: 1f
            renderer.castShadow = own?.castShadow ?: true
            renderer.receiveShadow = own?.receiveShadow ?: true
        }

        fun release() = pool.release(part)
    }
}

private fun fabric() = Material(baseColor = Vector4f(0.85f, 0.85f, 0.82f, 1f), roughnessFactor = 0.9f)
