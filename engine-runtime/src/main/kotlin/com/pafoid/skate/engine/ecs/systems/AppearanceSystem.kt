package com.pafoid.skate.engine.ecs.systems

import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.animation.cloth.ClothRig
import com.pafoid.skate.engine.animation.cloth.ClothRigResult
import com.pafoid.skate.engine.animation.retarget.JointRemap
import com.pafoid.skate.engine.animation.retarget.JointRemapResult
import com.pafoid.skate.engine.assets.data.Texture
import com.pafoid.skate.engine.assets.data.models.`3dModel`
import com.pafoid.skate.engine.assets.data.models.Material
import com.pafoid.skate.engine.assets.data.models.MeshPart
import com.pafoid.skate.engine.assets.data.models.animations.Skeleton
import com.pafoid.skate.engine.core.EventSystem
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.components.AppearanceComponent
import com.pafoid.skate.engine.ecs.components.BoneAttachment
import com.pafoid.skate.engine.ecs.components.EquipmentComponent
import com.pafoid.skate.engine.ecs.components.RenderComponent
import com.pafoid.skate.engine.ecs.components.SkeletonComponent
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.events.ItemEquipped
import com.pafoid.skate.engine.events.ItemUnequipped
import com.pafoid.skate.engine.gameplay.appearance.ClothGarment
import com.pafoid.skate.engine.gameplay.appearance.MaterialOverride
import com.pafoid.skate.engine.gameplay.appearance.SkeletonConfigs
import com.pafoid.skate.engine.gameplay.appearance.TattooDef
import com.pafoid.skate.engine.gameplay.appearance.Tattoos
import com.pafoid.skate.engine.gameplay.items.EquipDef
import com.pafoid.skate.engine.gameplay.items.ItemDatabase
import com.pafoid.skate.engine.gameplay.items.ItemStack
import com.pafoid.skate.engine.getComponent
import com.pafoid.skate.engine.render.material.TextureComposite
import org.joml.Vector3f
import org.joml.Vector4f
import java.lang.ref.WeakReference
import java.util.IdentityHashMap
import java.util.WeakHashMap
import java.util.logging.Logger

/** The engine uploads to the GPU; tests and headless runs keep the part as it is. */
interface ClothingMeshes {
    fun upload(part: MeshPart): MeshPart
    fun delete(part: MeshPart)

    companion object {
        val CPU_ONLY = object : ClothingMeshes {
            override fun upload(part: MeshPart) = part
            override fun delete(part: MeshPart) {}
        }
    }
}

/**
 * The `Equip:*` children are runtime-only (never saved); after each scene init (on the first update) they are rebuilt
 * from each character's [EquipmentComponent], replacing any `Equip:*` child an older save kept. An item whose bones the
 * wearer lacks is refused with a logged reason and shows nothing. A skinned item with a cloth profile gets its own
 * cloth skeleton ([ClothGarment]); when that cannot be built the reason is logged and the item only follows the bones.
 */
class AppearanceSystem(
    events: EventSystem,
    private val items: ItemDatabase,
    private val loadTexture: (String) -> Texture? = { null },
    private val meshes: ClothingMeshes = ClothingMeshes.CPU_ONLY,
    private val readTattoo: (String) -> TattooDef? = { Tattoos.load(it) },
    private val loadModel: (String) -> `3dModel`?,
) : System() {
    override val runsInEditMode: Boolean get() = true

    private val logger = Logger.getLogger("AppearanceSystem")

    /** What this system did to each wearer, so it undoes only its own changes. */
    private class Wearer {
        val worn = LinkedHashMap<String, EquipDef>()
        val hidden = HashSet<String>()
        val bodyKey = HashMap<String, BodyLook>()
        val composites = HashMap<String, TextureComposite>()

        /** A prefab rebuild gives the object a new one, without the look. */
        var renderer = WeakReference<RenderComponent>(null)

        /** Apply the body look again even when unchanged (after a scene init). */
        var stale = false
    }

    private data class BodyLook(val tint: Vector4f, val tattoos: List<TattooDef>)

    private val wearers = WeakHashMap<GameObject, Wearer>()
    private val uploaded = IdentityHashMap<GameObject, List<MeshPart>>()
    private val appearances = query(AppearanceComponent::class, RenderComponent::class)

    init {
        events.subscribe<ItemEquipped> { show(it.owner, it.slotId, it.stack) }
        events.subscribe<ItemUnequipped> { hide(it.owner, it.slotId) }
    }

    private var rebuildPending = false

    override fun init(scene: Scene) {
        super.init(scene)
        SkeletonConfigs.clear()
        wearers.entries.removeIf { (go, w) ->
            (generateSequence(go) { it.parent }.last() !== scene).also { gone -> if (gone) w.composites.values.forEach(TextureComposite::release) }
        }
        uploaded.entries.removeIf { (garment, parts) ->
            val gone = generateSequence(garment) { it.parent }.last() !== scene
            if (gone) parts.forEach(meshes::delete)
            gone
        }
        wearers.values.forEach { it.stale = true }
        tattooFiles.clear()
        rebuildPending = true
    }

    override fun update(dt: Float) {
        if (rebuildPending) {
            rebuildPending = false
            rebuild(scene)
        }
        appearances.forEach(::applyBody)
        wearers.entries.filter { (go, w) -> w.bodyKey.isNotEmpty() && go.getComponent<AppearanceComponent>() == null }
            .forEach { (go, _) -> applyBody(go) }
    }

    fun rebuild(root: GameObject) {
        val characters = mutableListOf<GameObject>()
        fun walk(go: GameObject) {
            if (go.getComponent<EquipmentComponent>() != null) characters += go
            go.children.toList().forEach(::walk)
        }
        walk(root)
        characters.forEach { character ->
            character.children.filter { it.name.startsWith(APPEARANCE_PREFIX) }.forEach { remove(character, it) }
            wearers[character]?.worn?.clear()
            character.getComponent<EquipmentComponent>()?.equipped?.forEach { (slot, stack) -> show(character, slot, stack) }
            refreshHidden(character)
        }
    }

    /** Puts on again what [owner] wears in [slotId], as the item is defined now. */
    fun rebuild(owner: GameObject, slotId: String) {
        val stack = owner.getComponent<EquipmentComponent>()?.equipped?.get(slotId)
        if (stack == null) hide(owner, slotId) else show(owner, slotId, stack)
    }

    private fun show(owner: GameObject, slotId: String, stack: ItemStack) {
        hide(owner, slotId)
        val equip = items[stack.itemId]?.equip ?: return
        if (equip.model.isBlank()) return
        val child = if (equip.skinned) skinnedChild(owner, slotId, stack.itemId, equip) else rigidChild(owner, slotId, stack.itemId, equip)
        child ?: return
        child.getComponent<RenderComponent>()?.let { rc -> overrideMaterials(rc, equip.materialOverrides) }
        owner.addChild(child)
        wearer(owner).worn[slotId] = equip
        refreshHidden(owner)
    }

    private fun rigidChild(owner: GameObject, slotId: String, itemId: String, equip: EquipDef): GameObject? {
        val socket = SkeletonConfigs.resolveFor(owner)?.socketOf(slotId)?.name
            ?: SkeletonConfigs.configOf(owner).slot(slotId)?.socket
            ?: return null.also { logger.warning("Slot '$slotId' has no socket for rigid item '$itemId'") }
        val model = load(itemId, equip) ?: return null
        return GameObject(APPEARANCE_PREFIX + slotId).apply { isRuntimeOnly = true }
            .addComponent(Transform())
            .addComponent(RenderComponent(model))
            .addComponent(BoneAttachment(socket, Vector3f(equip.offset), Vector3f(equip.rotationDeg), Vector3f(equip.scale)))
    }

    private fun skinnedChild(owner: GameObject, slotId: String, itemId: String, equip: EquipDef): GameObject? {
        val wearer = owner.getComponent<SkeletonComponent>()
        val body = wearer?.pose?.skeleton
            ?: return null.also { logger.warning("Skinned item '$itemId' needs a character with a skeleton; '${owner.name}' has none") }
        val model = load(itemId, equip) ?: return null
        val own = model.skeleton
            ?: return null.also { logger.warning("Skinned item '$itemId': model '${equip.model}' has no skeleton") }
        val joints = when (val result = JointRemap.remap(model.mesh, own, body)) {
            is JointRemapResult.Refused -> return null.also { logger.warning("Cannot wear '$itemId' on '${owner.name}': ${result.reason}") }
            is JointRemapResult.Remapped -> result.joints
        }
        val child = GameObject(APPEARANCE_PREFIX + slotId).apply { isRuntimeOnly = true }
        val rig = clothRig(itemId, equip, model, body)
        val profile = equip.cloth
        if (rig != null && profile != null) {
            val parts = upload(child, rig.apply(model.mesh), model)
            val garment = ClothGarment(rig, parts, model, owner, wearer, profile)
            return garment.attachTo(child.addComponent(Transform()).addComponent(RenderComponent(garment.model)))
        }
        val sameJoints = model.mesh.indices.all { model.mesh[it].joints.contentEquals(joints[it]) }
        val worn = if (sameJoints) model else {
            val parts = upload(child, model.mesh.mapIndexed { i, part -> JointRemap.apply(part, joints[i]) }, model)
            `3dModel`(model.path, parts, body).also { it.importSettings = model.importSettings }
        }
        return child.addComponent(Transform()).addComponent(RenderComponent(worn))
    }

    private fun upload(garment: GameObject, parts: List<MeshPart>, source: `3dModel`): List<MeshPart> =
        parts.mapIndexed { i, part -> meshes.upload(part).also { it.name = source.mesh[i].name } }
            .also { uploaded[garment] = it }

    private fun clothRig(
        itemId: String,
        equip: EquipDef,
        model: `3dModel`,
        body: Skeleton,
    ): ClothRig? {
        val profile = equip.cloth
        val source = model.skeleton
        if (profile == null || source == null) return null
        return when (val result = ClothRig.build(model.mesh, source, body, profile)) {
            is ClothRigResult.Built -> result.rig
            is ClothRigResult.Refused -> {
                logger.warning("'$itemId' is worn without cloth: ${result.reason}")
                null
            }
        }
    }

    private fun load(itemId: String, equip: EquipDef): `3dModel`? = runCatching { loadModel(equip.model) }.getOrNull()
        ?: null.also { logger.warning("Item '$itemId': model '${equip.model}' could not be loaded") }

    private fun overrideMaterials(rc: RenderComponent, overrides: Map<String, MaterialOverride>) {
        overrides.forEach { (name, override) ->
            rc.materialOverrides[name] = override.applyTo(materialNamed(rc, name), loadTexture)
        }
    }

    private fun hide(owner: GameObject, slotId: String) {
        owner.children.filter { it.name == APPEARANCE_PREFIX + slotId }.forEach { remove(owner, it) }
        if (wearers[owner]?.worn?.remove(slotId) != null) refreshHidden(owner)
    }

    private fun remove(owner: GameObject, child: GameObject) {
        owner.removeChild(child)
        uploaded.remove(child)?.forEach(meshes::delete)
        child.destroy()
    }

    private fun wearer(go: GameObject) = wearers.getOrPut(go) { Wearer() }

    private fun refreshHidden(owner: GameObject) {
        val rc = owner.getComponent<RenderComponent>() ?: return
        val w = wearers[owner] ?: return
        val covered = w.worn.values.flatMapTo(HashSet()) { it.hidesParts }
        (w.hidden - covered).forEach(rc.hiddenParts::remove)
        rc.hiddenParts += covered
        w.hidden.clear()
        w.hidden += covered
    }

    /** Tattoos on a material without a base colour texture are skipped (logged). */
    private fun applyBody(go: GameObject) {
        val rc = go.getComponent<RenderComponent>() ?: return
        val appearance = go.getComponent<AppearanceComponent>()
        val w = if (appearance != null) wearer(go) else wearers[go] ?: return
        if (w.renderer.get() !== rc) {
            w.renderer = WeakReference(rc)
            w.stale = true
            refreshHidden(go)
        }
        val wanted = appearance?.let(::looksOf).orEmpty()
        if (!w.stale && wanted == w.bodyKey && rc.model === modelOf[go]) return
        w.stale = false
        (w.bodyKey.keys - wanted.keys).forEach(rc.materialOverrides::remove)
        (w.composites.keys - wanted.filterValues { it.tattoos.isNotEmpty() }.keys).forEach { w.composites.remove(it)?.release() }
        wanted.forEach { (name, look) -> applyLook(go, rc, w, name, look) }
        w.bodyKey.clear()
        w.bodyKey += wanted
        modelOf[go] = rc.model
    }

    private fun applyLook(go: GameObject, rc: RenderComponent, w: Wearer, name: String, look: BodyLook) {
        val base = materialNamed(rc, name)
        val material = MaterialOverride.tinted(base, look.tint)
        val layers = Tattoos.layers(look.tattoos, loadTexture)
        val texture = base.baseColorTexture
        if (layers.isNotEmpty() && texture == null) logger.warning("'${go.name}': material '$name' has no base colour texture to tattoo")
        if (layers.isNotEmpty() && texture != null) {
            val composite = w.composites.getOrPut(name) { TextureComposite() }
            composite.set(texture, layers)
            material.baseColorTexture = composite.texture
        } else {
            w.composites.remove(name)?.release()
        }
        val unchanged = layers.isEmpty() && rc.material == null && material.baseColor.equals(base.baseColor, SAME_COLOR)
        if (unchanged) rc.materialOverrides.remove(name) else rc.materialOverrides[name] = material
    }

    private fun looksOf(appearance: AppearanceComponent): Map<String, BodyLook> {
        val skin = appearance.skinMaterial
        val tattoos = appearance.tattoos.filter { it.isNotBlank() }.mapNotNull(::tattoo)
        val looks = LinkedHashMap<String, BodyLook>()
        val tinted = (appearance.alsoTinted + skin).filter { it.isNotBlank() }
        tinted.forEach { looks[it] = BodyLook(Vector4f(appearance.skinTint), emptyList()) }
        tattoos.groupBy { Tattoos.materialOf(it, skin) }.forEach { (name, list) ->
            if (name.isBlank()) return@forEach logger.warning("Tattoos ${list.map { it.id }} have no material: set Skin Material")
            looks[name] = BodyLook(looks[name]?.tint ?: Vector4f(1f), list)
        }
        return looks
    }

    private val tattooFiles = HashMap<String, TattooDef?>()

    private fun tattoo(path: String): TattooDef? = tattooFiles.getOrPut(path) { readTattoo(path) }

    /** The model each body override was made from, so a model swap re-applies it. */
    private val modelOf = WeakHashMap<GameObject, `3dModel`?>()

    private fun materialNamed(rc: RenderComponent, name: String): Material =
        rc.model?.mesh?.firstOrNull { it.material.name == name }?.material ?: Material(name = name)
}

const val APPEARANCE_PREFIX = "Equip:"

/** A model file rounds its colours. */
private const val SAME_COLOR = 0.005f
