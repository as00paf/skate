package com.pafoid.skate.engine.ecs.systems

import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.animation.retarget.JointRemap
import com.pafoid.skate.engine.animation.retarget.JointRemapResult
import com.pafoid.skate.engine.assets.data.Texture
import com.pafoid.skate.engine.assets.data.models.Material
import com.pafoid.skate.engine.assets.data.models.MeshPart
import com.pafoid.skate.engine.assets.data.models.`3dModel`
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
import com.pafoid.skate.engine.gameplay.appearance.MaterialOverride
import com.pafoid.skate.engine.gameplay.appearance.SkeletonConfigs
import com.pafoid.skate.engine.gameplay.items.EquipDef
import com.pafoid.skate.engine.gameplay.items.ItemDatabase
import com.pafoid.skate.engine.gameplay.items.ItemStack
import com.pafoid.skate.engine.getComponent
import org.joml.Vector3f
import org.joml.Vector4f
import java.util.WeakHashMap
import java.util.logging.Logger

/**
 * Uploads a clothing mesh part whose joints were remapped onto the wearer's skeleton, and frees it when the item is
 * taken off (GPL-24f). The engine uploads to the GPU; tests and headless runs keep the part as it is.
 */
interface ClothingMeshes {
    fun upload(part: MeshPart): MeshPart
    fun delete(part: MeshPart)

    companion object {
        /** No GPU: the remapped part is used as it is (tests, headless). */
        val CPU_ONLY = object : ClothingMeshes {
            override fun upload(part: MeshPart) = part
            override fun delete(part: MeshPart) {}
        }
    }
}

/**
 * Shows what characters wear and how their body looks (GPL-24 §6.3–6.5). On [ItemEquipped] it adds a child
 * `Equip:<slot>` with the item's model; on [ItemUnequipped] it removes that child.
 * - a rigid item gets a [BoneAttachment] on the slot's socket;
 * - a skinned item (clothes exported on the body's rig) has its joints remapped by bone name onto the wearer's
 *   skeleton ([JointRemap]) and is skinned by it (the renderer's `SkinSource`); an item whose bones the wearer lacks is
 *   refused with a logged reason and shows nothing;
 * - the item's `materialOverrides` change its own materials by name, and the wearer's mesh parts named in its
 *   `hidesParts` are hidden while it is worn ([RenderComponent.hiddenParts]), shown again when it comes off;
 * - an [AppearanceComponent] tints the wearer's skin material ([RenderComponent.materialOverrides]), and is applied
 *   again whenever it changes.
 *
 * The children are runtime-only (never saved); after each scene init (on the first update) they are rebuilt from
 * each character's [EquipmentComponent], replacing any `Equip:*` child an older save kept.
 *
 * [loadModel] loads a model by path (the engine's assets; a fake in tests); a model that fails to load shows nothing.
 * [loadTexture] resolves override textures; [meshes] uploads remapped clothing.
 */
class AppearanceSystem(
    events: EventSystem,
    private val items: ItemDatabase,
    private val loadTexture: (String) -> Texture? = { null },
    private val meshes: ClothingMeshes = ClothingMeshes.CPU_ONLY,
    private val loadModel: (String) -> `3dModel`?,
) : System() {
    private val logger = Logger.getLogger("AppearanceSystem")

    /** What this system did to each wearer, so it undoes only its own changes. */
    private class Wearer {
        /** Item worn per slot, for the union of hidden parts. */
        val worn = LinkedHashMap<String, EquipDef>()
        /** Parts this system hid. */
        val hidden = HashSet<String>()
        /** Body material overrides this system set, with what they were applied from. */
        val bodyKey = HashMap<String, Any>()
    }

    private val wearers = WeakHashMap<GameObject, Wearer>()
    /** Re-uploaded clothing parts per `Equip:*` child, freed when it is removed. */
    private val uploaded = WeakHashMap<GameObject, List<MeshPart>>()
    private val appearances = query(AppearanceComponent::class, RenderComponent::class)

    init {
        events.subscribe<ItemEquipped> { show(it.owner, it.slotId, it.stack) }
        events.subscribe<ItemUnequipped> { hide(it.owner, it.slotId) }
    }

    private var rebuildPending = false

    override fun init(scene: Scene) {
        super.init(scene)
        SkeletonConfigs.clear()
        // On the first update: the item set may be reloaded by another system's init (InventorySystem)
        rebuildPending = true
    }

    override fun update(dt: Float) {
        if (rebuildPending) {
            rebuildPending = false
            rebuild(scene)
        }
        appearances.forEach(::applyBody)
        // A removed AppearanceComponent: put the body's own materials back.
        wearers.entries.filter { (go, w) -> w.bodyKey.isNotEmpty() && go.getComponent<AppearanceComponent>() == null }
            .forEach { (go, _) -> applyBody(go) }
    }

    /** Recreates the `Equip:*` children of every character under [root] from what it wears. */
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

    /** A child skinned by [owner]'s skeleton, its joints remapped by bone name; null when it cannot be worn. */
    private fun skinnedChild(owner: GameObject, slotId: String, itemId: String, equip: EquipDef): GameObject? {
        val body = owner.getComponent<SkeletonComponent>()?.pose?.skeleton
            ?: return null.also { logger.warning("Skinned item '$itemId' needs a character with a skeleton; '${owner.name}' has none") }
        val model = load(itemId, equip) ?: return null
        val own = model.skeleton
            ?: return null.also { logger.warning("Skinned item '$itemId': model '${equip.model}' has no skeleton") }
        val joints = when (val result = JointRemap.remap(model.mesh, own, body)) {
            is JointRemapResult.Refused -> return null.also { logger.warning("Cannot wear '$itemId' on '${owner.name}': ${result.reason}") }
            is JointRemapResult.Remapped -> result.joints
        }
        val child = GameObject(APPEARANCE_PREFIX + slotId).apply { isRuntimeOnly = true }
        val sameJoints = model.mesh.indices.all { model.mesh[it].joints.contentEquals(joints[it]) }
        val worn = if (sameJoints) model else {
            // The model is shared with every wearer: remap into new parts, uploaded for this child only.
            val parts = model.mesh.mapIndexed { i, part ->
                meshes.upload(JointRemap.apply(part, joints[i])).also { it.name = part.name }
            }
            uploaded[child] = parts
            `3dModel`(model.path, parts, body).also { it.importSettings = model.importSettings }
        }
        return child.addComponent(Transform()).addComponent(RenderComponent(worn))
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

    /** Hides on [owner] the parts its worn items cover, and shows again those no item covers any more. */
    private fun refreshHidden(owner: GameObject) {
        val rc = owner.getComponent<RenderComponent>() ?: return
        val w = wearers[owner] ?: return
        val covered = w.worn.values.flatMapTo(HashSet()) { it.hidesParts }
        (w.hidden - covered).forEach(rc.hiddenParts::remove)
        rc.hiddenParts += covered
        w.hidden.clear()
        w.hidden += covered
    }

    /** Applies [go]'s [AppearanceComponent] to its body when it changed (or removes it once the component is gone). */
    private fun applyBody(go: GameObject) {
        val rc = go.getComponent<RenderComponent>() ?: return
        val appearance = go.getComponent<AppearanceComponent>()
        val w = if (appearance != null) wearer(go) else wearers[go] ?: return
        val wanted = HashMap<String, Any>()
        if (appearance != null && appearance.skinMaterial.isNotBlank()) wanted[appearance.skinMaterial] = Vector4f(appearance.skinTint)
        if (wanted == w.bodyKey && rc.model === modelOf[go]) return
        (w.bodyKey.keys - wanted.keys).forEach(rc.materialOverrides::remove)
        wanted.forEach { (name, tint) -> rc.materialOverrides[name] = MaterialOverride.tinted(materialNamed(rc, name), tint as Vector4f) }
        w.bodyKey.clear()
        w.bodyKey += wanted
        modelOf[go] = rc.model
    }

    /** The model each body override was made from, so a model swap re-applies it. */
    private val modelOf = WeakHashMap<GameObject, `3dModel`?>()

    /** The material named [name] among [rc]'s model parts, or a fresh one with that name. */
    private fun materialNamed(rc: RenderComponent, name: String): Material =
        rc.model?.mesh?.firstOrNull { it.material.name == name }?.material ?: Material(name = name)
}

/** Name prefix of the runtime children that show equipped items. */
const val APPEARANCE_PREFIX = "Equip:"
