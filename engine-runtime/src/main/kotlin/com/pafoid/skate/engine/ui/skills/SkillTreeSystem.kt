package com.pafoid.skate.engine.ui.skills

import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.components.isControlledCharacter
import com.pafoid.skate.engine.ecs.systems.InputSystem
import com.pafoid.skate.engine.ecs.systems.System
import com.pafoid.skate.engine.ecs.systems.SystemPhase
import com.pafoid.skate.engine.gameplay.skills.DEFAULT_SKILL_PROFILE
import com.pafoid.skate.engine.gameplay.skills.SkillNode
import com.pafoid.skate.engine.gameplay.skills.SkillNodeState
import com.pafoid.skate.engine.gameplay.skills.SkillRefusal
import com.pafoid.skate.engine.gameplay.skills.SkillService
import com.pafoid.skate.engine.gameplay.skills.SkillSlots
import com.pafoid.skate.engine.gameplay.skills.SkillTreeView
import com.pafoid.skate.engine.gameplay.skills.SkillsComponent
import com.pafoid.skate.engine.getComponent
import com.pafoid.skate.engine.input.ContextBlocking
import com.pafoid.skate.engine.input.ContextHandle
import com.pafoid.skate.engine.input.InputContext
import com.pafoid.skate.engine.input.InputContextStack
import com.pafoid.skate.engine.ui.PauseMenu
import com.pafoid.skate.engine.ui.UIButtonComponent
import com.pafoid.skate.engine.ui.UICanvasComponent
import com.pafoid.skate.engine.ui.UIElementComponent
import com.pafoid.skate.engine.ui.UiListItem
import com.pafoid.skate.engine.ui.UiScreenBinding

/**
 * Runs the scene's [SkillTreeWidget] (the object with a [SkillTreeComponent]) on the skill profile of the controlled
 * character, or on [DEFAULT_SKILL_PROFILE] when no controlled character has skills. The game is frozen while it is
 * open. Confirming the selected skill unlocks its next rank; the focus selects a skill, and so does a first click.
 * Assign puts the selected active skill in one of the character's slots, and takes it out of any other.
 */
@Suppress("TooManyFunctions")
class SkillTreeSystem(
    private val skills: SkillService,
    private val openPressed: () -> Boolean = { false },
    private val setFrozen: (Boolean) -> Unit = {},
    private val inputContexts: () -> InputContextStack? = { null },
    /** Defines the open action's default bindings; called each time a scene's screen is bound. */
    private val defineAction: () -> Unit = {},
    /** The open action's own key or button; the open screen blocks the action itself. */
    private val closePressed: () -> Boolean = { false },
) : System() {
    override val runsInEditMode: Boolean get() = true
    override val phase = SystemPhase.PRE_UPDATE
    override val runsAfter get() = listOf(InputSystem::class)
    override val runsWhilePaused get() = true

    private val binding = UiScreenBinding(query(SkillTreeComponent::class), SkillTreeWidget::create)
    private val characters = query(SkillsComponent::class)
    private val nodeButtons = LinkedHashMap<String, GameObject>()
    private var shownLinks: List<Pair<SkillLink, Boolean>> = emptyList()
    private var modalInput: ContextHandle? = null
    private var openNextFrame = false

    /** The scene's screen while bound; null when the scene has none. */
    val screen: GameObject? get() = binding.root

    val isOpen: Boolean get() = binding.canvas?.computedVisible == true

    /** The profile the open screen shows. */
    var profile = DEFAULT_SKILL_PROFILE
        private set

    /** The id of the tree shown; empty when the game has none. */
    var tree = ""
        private set

    /** The skill whose details show and that Unlock and Refund act on; null in an empty tree. */
    var selected: String? = null
        private set

    /** The skill a slot is being chosen for; null otherwise. */
    var assigning: String? = null
        private set

    override fun init(scene: Scene) {
        close()
        bind(null)
        super.init(scene)
        follow()
    }

    override fun update(dt: Float) {
        if (!scene.isRunning) {
            openNextFrame = false
            close()
            follow()
            return
        }
        follow()
        when {
            isOpen && closePressed() -> close()
            isOpen -> sync()
            openNextFrame -> open()
        }
        openNextFrame = !isOpen && screen != null && openPressed()
    }

    override fun destroy() {
        close()
        bind(null)
        super.destroy()
    }

    /** Opens on [profile], or on the controlled character's when null. Ignored in a scene without the screen. */
    fun open(profile: String? = null) {
        if (isOpen || !scene.isRunning) return
        follow()
        val canvas = binding.canvas ?: return
        this.profile = profile ?: controlledProfile()
        if (skills.set.trees.none { it.id == tree }) tree = skills.set.trees.firstOrNull()?.id.orEmpty()
        canvas.computedVisible = true
        setFrozen(true)
        if (modalInput == null) {
            modalInput = inputContexts()
                ?.push(InputContext.UI, MODAL_PRIORITY, ContextBlocking.ALL, owner = INPUT_OWNER)
        }
        selected = null
        sync()
        focusSelected()
    }

    fun close() {
        modalInput?.let { inputContexts()?.pop(it) }
        modalInput = null
        assigning = null
        if (!isOpen) return
        binding.canvas?.computedVisible = false
        setFrozen(false)
    }

    private fun controlledProfile(): String =
        characters.entities.firstOrNull(::isControlledCharacter)?.getComponent<SkillsComponent>()
            ?.takeIf { it.enabled }?.profileName ?: DEFAULT_SKILL_PROFILE

    /** The character whose default slots the open profile starts from. */
    private fun character(): SkillsComponent? =
        characters.entities.sortedByDescending(::isControlledCharacter)
            .mapNotNull { it.getComponent<SkillsComponent>() }
            .firstOrNull { it.enabled && it.profileName == profile }

    private fun slotSkills(): Map<String, String> {
        val progress = skills.progress(profile)
        return character()?.slotSkills(progress) ?: progress.slots.filterValues { it.isNotEmpty() }
    }

    private fun follow() {
        val next = binding.next(scene.isRunning)
        if (next === binding.root) return
        close()
        bind(next)
        if (next == null) return
        defineAction()
        next.getComponent<UICanvasComponent>()?.apply {
            if (scene.isRunning) computedVisible = false
            onCancel = { if (assigning == null) close() else stopAssigning() }
        }
        listOf(SkillTreeWidget.AREA, SkillTreeWidget.TABS)
            .forEach { find(it)?.getComponent<UIElementComponent>()?.focusGroup = true }
        onClick(SkillTreeWidget.UNLOCK) { selected?.let { skills.unlock(profile, it) } }
        onClick(SkillTreeWidget.ASSIGN) { assigning = selected }
        onClick(SkillTreeWidget.REFUND) { selected?.let { skills.refund(profile, it) } }
        onClick(SkillTreeWidget.RESET) { skills.respec(profile, tree) }
        onClick(SkillTreeWidget.CLOSE, ::close)
    }

    private fun bind(root: GameObject?) {
        binding.bind(root)
        nodeButtons.clear()
        shownLinks = emptyList()
    }

    private fun find(name: String): GameObject? = screen?.let { PauseMenu.find(it, name) }

    private fun onClick(button: String, action: () -> Unit) {
        find(button)?.getComponent<UIButtonComponent>()?.onClick = action
    }

    private fun sync() {
        val view = SkillTreeView(skills, profile)
        val nodes = view.nodes(tree).sortedWith(compareBy({ it.row }, { it.column }))
        val focused = nodeButtons.entries.firstOrNull { it.value.getComponent<UIElementComponent>()?.focused == true }
        selected = (focused?.key ?: selected)?.takeIf { id -> nodes.any { it.id == id } }
            ?: (nodes.firstOrNull { it.state == SkillNodeState.AVAILABLE } ?: nodes.firstOrNull())?.id
        showTabs()
        showNodes(nodes)
        val shown = nodes.firstOrNull { it.id == selected }
        val assignable = shown != null && shown.active && shown.rank > 0
        if (!assignable || assigning != selected) assigning = null
        showDetails(shown, view.points)
        showSlots()
        enable(SkillTreeWidget.UNLOCK, shown != null && shown.refusal == null)
        enable(SkillTreeWidget.ASSIGN, assignable)
        enable(SkillTreeWidget.REFUND, shown?.refundable == true)
        enable(SkillTreeWidget.RESET, skills.set.refunds && nodes.any { hasBoughtRanks(it.id) })
    }

    private fun hasBoughtRanks(skill: String) = skills.progress(profile).boughtRanks(skill) > 0

    /** A disabled button cannot keep the focus, so the selected skill takes it. */
    private fun enable(button: String, enabled: Boolean) {
        val element = find(button)?.getComponent<UIElementComponent>() ?: return
        if (!enabled && element.focused) focusSelected()
        element.interactable = enabled
    }

    private fun focusSelected() {
        nodeButtons[selected]?.getComponent<UIElementComponent>()?.requestFocus()
    }

    private fun stopAssigning() {
        assigning = null
        find(SkillTreeWidget.ASSIGN)?.getComponent<UIElementComponent>()?.requestFocus()
    }

    /** The slots take the place of the buttons while a skill is being assigned. */
    private fun showSlots() {
        val row = find(SkillTreeWidget.SLOTS) ?: return
        val skill = assigning
        val wasShown = row.getComponent<UIElementComponent>()?.computedVisible == true
        row.getComponent<UIElementComponent>()?.computedVisible = skill != null
        find(SkillTreeWidget.BUTTONS)?.getComponent<UIElementComponent>()?.computedVisible = skill == null
        if (skill == null) return
        val held = slotSkills()
        val slots = (SkillSlots.ids + held.keys).distinct()
        val names = slots.map { SkillTreeWidget.SLOT_PREFIX + it }
        if (row.children.map { it.name } != names) {
            row.children.toList().forEach(row::removeChild)
            slots.zip(names).forEach { (slot, name) ->
                val button = SkillTreeWidget.tab(name)
                button.getComponent<UIButtonComponent>()?.onClick = { assign(slot) }
                row.addChild(button)
            }
        }
        slots.zip(row.children).forEach { (slot, button) ->
            SkillTreeWidget.showSlot(button, slot, held[slot]?.let { skills.definition(it)?.nameKey }, slots.size)
        }
        if (!wasShown) {
            val first = slots.firstOrNull { held[it] == skill } ?: slots.firstOrNull { it !in held } ?: slots.first()
            row.children[slots.indexOf(first)].getComponent<UIElementComponent>()?.requestFocus()
        }
    }

    private fun assign(slot: String) {
        val skill = assigning ?: return
        slotSkills().filter { it.value == skill && it.key != slot }.keys.forEach { skills.setSlot(profile, it, null) }
        skills.setSlot(profile, slot, skill)
        assigning = null
        focusSelected()
    }

    private fun showTabs() {
        val row = find(SkillTreeWidget.TABS) ?: return
        val trees = skills.set.trees
        val names = trees.map { SkillTreeWidget.TAB_PREFIX + it.id }
        if (row.children.map { it.name } != names) {
            row.children.toList().forEach(row::removeChild)
            trees.zip(names).forEach { (shown, name) ->
                val tab = SkillTreeWidget.tab(name)
                tab.getComponent<UIButtonComponent>()?.onClick = { showTree(shown.id) }
                row.addChild(tab)
            }
        }
        val width = row.getComponent<UIElementComponent>()?.rect?.w?.takeIf { it > 0f } ?: SkillTreeWidget.AREA_WIDTH
        trees.zip(row.children).forEach { (shown, tab) ->
            SkillTreeWidget.showTab(tab, shown, trees.size, width, current = shown.id == tree)
        }
    }

    private fun showTree(id: String) {
        tree = id
        selected = null
    }

    private fun showNodes(nodes: List<SkillNode>) {
        val area = find(SkillTreeWidget.AREA) ?: return
        val rect = area.getComponent<UIElementComponent>()?.rect?.takeIf { it.w > 0f && it.h > 0f }
        val plan = SkillTreeLayout.plan(
            nodes, rect?.w ?: SkillTreeWidget.AREA_WIDTH, rect?.h ?: SkillTreeWidget.AREA_HEIGHT,
        )
        val ids = nodes.map { it.id }.toSet()
        nodeButtons.keys.filter { it !in ids }.forEach { id -> nodeButtons.remove(id)?.let(area::removeChild) }
        for (node in nodes) {
            val button = nodeButtons.getOrPut(node.id) { nodeButton(node.id).also(area::addChild) }
            SkillTreeWidget.showSkill(
                button, node, plan.nodes.getValue(node.id), plan.scale, selected = node.id == selected,
            )
        }
        val ranks = nodes.associate { it.id to it.rank }
        val links = plan.links.map { it to (ranks.getValue(it.from) > 0) }
        if (links != shownLinks) {
            area.children.filter { it.name == SkillTreeWidget.LINK_NAME }.forEach(area::removeChild)
            links.forEach { (link, open) -> link.pieces.forEach { area.addChild(SkillTreeWidget.link(it, open)) } }
            shownLinks = links
        }
    }

    private fun nodeButton(id: String) = SkillTreeWidget.skill(SkillTreeWidget.SKILL_PREFIX + id).apply {
        getComponent<UIButtonComponent>()?.onClick = {
            if (selected == id) skills.unlock(profile, id) else selected = id
        }
    }

    private fun showDetails(node: SkillNode?, points: Int) {
        find(SkillTreeWidget.POINTS)?.showText("skills.points", listOf(points.toString()))
        val level = skills.progress(profile).level
        find(SkillTreeWidget.LEVEL)
            ?.showText(if (skills.set.levels.maxLevel > 1) "skills.level" else "", listOf(level.toString()))
        find(SkillTreeWidget.DETAILS)?.showText(node?.nameKey ?: "skills.empty")
        find(SkillTreeWidget.DESCRIPTION)?.showText(node?.descriptionKey.orEmpty())
        val status = when {
            node == null -> null
            assigning != null -> UiListItem("skills.status.slot", listOf("@${node.nameKey}"))
            else -> statusOf(node, points)
        }
        find(SkillTreeWidget.STATUS)?.showText(status?.key.orEmpty(), status?.args.orEmpty())
    }

    /** What the next rank costs, or why it cannot be unlocked. */
    private fun statusOf(node: SkillNode, points: Int): UiListItem = when (node.refusal) {
        null -> UiListItem("skills.status.cost", listOf(node.cost.toString()))
        SkillRefusal.LOCKED_BY_SKILL -> missingSkill(node.id)
        SkillRefusal.LEVEL ->
            UiListItem("skills.status.level", listOf(skills.definition(node.id)?.requiresLevel.toString()))
        SkillRefusal.POINTS -> UiListItem("skills.status.points", listOf(node.cost.toString(), points.toString()))
        else -> UiListItem("skills.status.${node.refusal.name.lowercase()}")
    }

    /** Names the first missing skill, unless it is still hidden or any one of several would do. */
    private fun missingSkill(skill: String): UiListItem {
        val progress = skills.progress(profile)
        val definition = skills.definition(skill)
        val missing = definition?.requires?.firstOrNull { progress.rank(it.skill) < it.rank }
        val required = missing?.let { skills.definition(it.skill) }
        val secret = required == null || (required.hidden && progress.rank(required.id) == 0)
        return when {
            definition?.requiresAny == true && definition.requires.size > 1 -> UiListItem("skills.status.any_skill")
            secret -> UiListItem("skills.status.other_skill")
            else -> UiListItem("skills.status.skill", listOf("@${required?.nameKey}", missing?.rank.toString()))
        }
    }

    private companion object {
        /** Same layer as the pause menu: above any gameplay, character or script context. */
        const val MODAL_PRIORITY = 1_000_000
        const val INPUT_OWNER = "skill-tree"
    }
}
