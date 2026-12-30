package com.pafoid.skate.editor.animation.controllereditor

import com.pafoid.skate.editor.commands.Command
import com.pafoid.skate.editor.commands.animation.ControllerAction
import com.pafoid.skate.editor.commands.animation.CreateControllerCommand
import com.pafoid.skate.editor.operations.AnimationOps
import com.pafoid.skate.engine.animation.graph.ANY_STATE_NODE
import com.pafoid.skate.engine.animation.graph.AnimEventDef
import com.pafoid.skate.engine.animation.graph.AnimationControllerAsset
import com.pafoid.skate.engine.animation.graph.AnimationStateMachine
import com.pafoid.skate.engine.animation.graph.ControllerEditor
import com.pafoid.skate.engine.animation.graph.ControllerException
import com.pafoid.skate.engine.animation.graph.ControllerParameters
import com.pafoid.skate.engine.animation.graph.NodePos
import com.pafoid.skate.engine.animation.graph.ParameterDef
import com.pafoid.skate.engine.animation.graph.ParameterType
import com.pafoid.skate.engine.animation.graph.StateDef
import com.pafoid.skate.engine.animation.graph.animationControllerFromJson
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.components.Animator
import com.pafoid.skate.engine.ecs.systems.CharacterAnimationDriver
import com.pafoid.skate.engine.getComponent
import java.io.File

const val READ_ONLY_MESSAGE = "lbl.animator_window.error.read_only"
const val NOT_FOUND_MESSAGE = "lbl.animator_window.error.not_found"
const val NO_PROJECT_MESSAGE = "lbl.animator_window.error.no_project"

class AnimatorWindowController(
    private val execute: (Command) -> Unit,
    private val resolve: (String) -> ResolvedController?,
    private val project: AnimatorWindowProject = AnimatorWindowProject(),
    private val onSaved: (ControllerDocument) -> Unit = {},
    private val assignController: (Animator, String) -> Unit = { _, _ -> },
    writtenParameters: (Animator?) -> List<ParameterDef> = CharacterAnimationDriver::writtenParameters,
) {
    private val documents = HashMap<String, ControllerDocument>()

    var document: ControllerDocument? = null; private set
    val asset: AnimationControllerAsset? get() = document?.asset?.let { LayerGraphs.view(it, graph) }

    val fullAsset: AnimationControllerAsset? get() = document?.asset

    private var shownLayer: String? = null

    val graph: String? get() = shownLayer?.takeIf { g -> document?.asset?.layers?.any { it.name == g } == true }

    fun showGraph(layer: String?) {
        val target = layer?.takeIf { l -> fullAsset?.layers?.any { it.name == l } == true }
        if (target == graph && target == shownLayer) return
        shownLayer = target
        clearSelection()
        transitions.cancelConnect()
        view.frameAll(positions(), 640f, 360f)
    }

    internal fun layerRenamed(old: String, new: String?) {
        if (shownLayer != old) return
        shownLayer = new
        clearSelection()
    }

    var preview: Animator? = null

    val view = ControllerGraphView()

    val transitions = ControllerTransitionEdits(this)
    val parameterEdits = ControllerParameterEdits(this, writtenParameters)
    val ikWeights = StateIkWeightEdits(this)
    val blendTrees = BlendTreeEdits(this)
    val layers = ControllerLayerEdits(this)

    var selectedNodes: Set<String> = emptySet()
        get() { dropGoneSelection(); return field }
        private set
    var selectedTransition: Int? = null
        get() { dropGoneSelection(); return field }
        internal set

    private var selectionRevision = 0L

    private fun dropGoneSelection() {
        val doc = document ?: return
        if (selectionRevision == doc.revision) return
        selectionRevision = doc.revision
        val boxes = positions().keys
        selectedNodes = selectedNodes.filter { it in boxes }.toSet()
        selectedTransition = selectedTransition?.takeIf { it in asset?.transitions.orEmpty().indices }
    }

    var message: String? = null
        internal set(value) {
            field = value
            messageArgs = emptyList()
        }

    var messageArgs: List<Any> = emptyList(); private set

    private fun fail(key: String, vararg args: Any): Boolean {
        message = key
        messageArgs = args.toList()
        return false
    }

    private fun fail(e: ControllerException): Boolean {
        message = e.problem.messageKey
        messageArgs = e.args
        return false
    }

    private var clipboard: CopiedStates? = null
    val canPaste: Boolean get() = clipboard?.states?.isNotEmpty() == true

    fun open(path: String): Boolean {
        message = null
        lookup = null
        val resolved = try { resolve(path) } catch (e: Exception) { null }
        if (resolved == null) return fail(NOT_FOUND_MESSAGE, path)
        val key = keyOf(resolved)
        val doc = documents[key] ?: try {
            ControllerDocument(resolved.path, resolved.file?.absoluteFile, animationControllerFromJson(resolved.text))
                .also { documents[key] = it }
        } catch (e: ControllerException) {
            return fail(e)
        } catch (e: Exception) {
            message = e.message ?: e.javaClass.simpleName
            return false
        }
        show(doc)
        return true
    }

    fun openFor(animator: Animator): Boolean {
        preview = animator
        return animator.controllerPath?.let { open(it) } ?: false
    }

    private var followed: GameObject? = null

    var animatorWithoutController: Animator? = null; private set

    fun follow(selected: GameObject?) {
        if (selected === followed) return
        followed = selected
        animatorWithoutController = null
        val animator = selected?.getComponent<Animator>() ?: return
        if (animator.controllerPath == null) {
            preview = animator
            close()
            animatorWithoutController = animator
        } else {
            openFor(animator)
        }
    }

    fun close() { document = null; shownLayer = null; clearSelection(); transitions.cancelConnect() }

    private fun show(doc: ControllerDocument) {
        if (document !== doc) {
            document = doc
            shownLayer = null
            clearSelection()
            transitions.cancelConnect()
            view.frameAll(positions(), 640f, 360f)
        }
    }

    private fun keyOf(r: ResolvedController) = r.file?.absoluteFile?.normalize()?.path ?: r.path

    fun newController(name: String = "New Controller"): Boolean {
        val dir = project.animationsDir ?: return fail(NO_PROJECT_MESSAGE)
        val file = CreateControllerCommand.freeFile(dir, name)
        val asset = AnimationControllerAsset(
            file.name.removeSuffix(CreateControllerCommand.EXTENSION), "Idle", listOf(StateDef("Idle", "")),
            layout = mapOf("Idle" to NodePos(0f, 0f)),
        )
        return create(asset, file)
    }

    fun makeProjectCopy(): Boolean {
        val doc = document ?: return false
        val dir = project.animationsDir ?: return fail(NO_PROJECT_MESSAGE)
        val file = CreateControllerCommand.freeFile(dir, doc.asset.name.ifBlank { doc.displayName.removeSuffix(CreateControllerCommand.EXTENSION) })
        return create(doc.asset, file)
    }

    private fun create(asset: AnimationControllerAsset, file: File): Boolean {
        val command = AnimationOps.createController(asset, file, project.root, execute)
        if (!command.wasSuccessful()) { message = command.getFailureReason(); return false }
        return open(file.absolutePath)
    }

    val canUseOnPreview: Boolean
        get() {
            val doc = document ?: return false
            val p = preview ?: return false
            return !doc.readOnly && !uses(p, doc)
        }

    fun usePreviewOnDocument() {
        val doc = document ?: return
        val p = preview ?: return
        doc.file?.let { assignController(p, it.absolutePath) }
    }

    fun save(): Boolean = document?.let(::save) ?: false

    fun unsavedDocuments(): List<ControllerDocument> = documents.values.filter { it.dirty && !it.readOnly }

    fun discard(doc: ControllerDocument) {
        documents.values.remove(doc)
        if (document === doc) close()
    }

    fun save(doc: ControllerDocument): Boolean {
        if (doc.readOnly) { message = READ_ONLY_MESSAGE; return false }
        val command = AnimationOps.saveController(doc, project.root, execute)
        if (!command.wasSuccessful()) { message = command.getFailureReason(); return false }
        message = null
        lookup = null
        onSaved(doc)
        return true
    }

    fun uses(animator: Animator, doc: ControllerDocument): Boolean {
        val path = animator.controllerPath ?: return false
        if (path == doc.path) return true
        val key = lookedUpKey(path) ?: return false
        return documents[key] === doc || doc.file?.absoluteFile?.normalize()?.path == key
    }

    private data class Lookup(val path: String, val root: File?, val key: String?)

    private var lookup: Lookup? = null

    private fun lookedUpKey(path: String): String? {
        val root = project.root
        lookup?.let { if (it.path == path && it.root == root) return it.key }
        val key = try { resolve(path)?.let(::keyOf) } catch (e: Exception) { null }
        lookup = Lookup(path, root, key)
        return key
    }

    private var positionsCache: Pair<Long, Map<String, NodePos>>? = null
    private var positionsDoc: ControllerDocument? = null
    private var positionsGraph: String? = null

    fun positions(): Map<String, NodePos> {
        val doc = document ?: return emptyMap()
        val g = graph
        positionsCache?.let { (rev, p) -> if (rev == doc.revision && positionsDoc === doc && positionsGraph == g) return p }
        return ControllerGraphView.positions(LayerGraphs.view(doc.asset, g)).also { positionsCache = doc.revision to it; positionsDoc = doc; positionsGraph = g }
    }

    fun arrows(): List<ControllerGraphView.Arrow> = asset?.let { ControllerGraphView.arrows(it, positions()) } ?: emptyList()

    fun parameters(): List<ParameterDef> = fullAsset?.let { ControllerParameters.effective(it) } ?: emptyList()

    fun isDeclared(name: String) = fullAsset?.parameters?.any { it.name == name } == true

    fun isRequest(p: ParameterDef) =
        p.type == ParameterType.BOOL && fullAsset?.states?.any { it.name == p.name } == true

    fun clipFiles(): List<String> = project.paths(fullAsset?.clips.orEmpty())

    private fun listedClips(): List<ProjectClip> {
        val listed = clipFiles().toSet()
        return project.clips().filter { it.path in listed }
    }

    internal fun listProjectClip(editor: ControllerEditor, option: ClipOption?) {
        val path = option?.takeIf { it.source == ClipSource.PROJECT }?.path ?: return
        editor.addClipFile(project.reference(path))
    }

    fun clipOptions(): List<ClipOption> {
        val a = asset ?: return emptyList()
        val out = LinkedHashMap<String, ClipOption>()
        preview?.animations?.forEach { out.putIfAbsent(it.name, ClipOption(it.name, ClipSource.CHARACTER)) }
        listedClips().forEach { out.putIfAbsent(it.name, ClipOption(it.name, ClipSource.CONTROLLER, it.path)) }
        project.clips().forEach { out.putIfAbsent(it.name, ClipOption(it.name, ClipSource.PROJECT, it.path)) }
        a.poses.keys.forEach { out.putIfAbsent(it, ClipOption(it, ClipSource.POSE)) }
        return out.values.toList()
    }

    fun errors(): List<String> {
        val a = fullAsset ?: return emptyList()
        val p = preview ?: return emptyList()
        val own = listedClips().map { it.name }
        return a.issues((p.animations.map { it.name } + p.controllerClips.map { it.name } + own).toSet())
    }

    fun warnings(): List<String> = fullAsset?.warnings() ?: emptyList()

    val liveMachine: AnimationStateMachine?
        get() {
            val doc = document ?: return null
            val p = preview ?: return null
            return p.stateMachine?.takeIf { uses(p, doc) }
        }

    val graphMachine: AnimationStateMachine?
        get() {
            val live = liveMachine ?: return null
            val g = graph ?: return live
            val layers = fullAsset?.layers ?: return null
            if (live.layers.size != layers.size) return null
            return live.layers.getOrNull(layers.indexOfFirst { it.name == g })
        }

    fun select(node: String, additive: Boolean = false) {
        selectedTransition = null
        selectedNodes = if (additive) (if (node in selectedNodes) selectedNodes - node else selectedNodes + node) else setOf(node)
    }

    fun selectNodes(nodes: Set<String>) { selectedTransition = null; selectedNodes = nodes }

    fun selectTransition(index: Int?) {
        selectedNodes = emptySet()
        selectedTransition = index?.takeIf { asset?.transitions?.indices?.contains(it) == true }
    }

    fun clearSelection() { selectedNodes = emptySet(); selectedTransition = null }

    val selectedState: StateDef?
        get() = selectedNodes.singleOrNull()?.let { n -> asset?.states?.firstOrNull { it.name == n } }

    internal fun edit(action: ControllerAction, block: (ControllerEditor) -> Unit): Boolean =
        editAsset(action) { ControllerEditor(it).also(block).asset }

    internal fun editWhole(action: ControllerAction, block: (ControllerEditor) -> Unit): Boolean =
        editFull(action) { ControllerEditor(it).also(block).asset }

    internal fun editAsset(action: ControllerAction, change: (AnimationControllerAsset) -> AnimationControllerAsset): Boolean {
        val g = graph
        return editFull(action) { full -> LayerGraphs.merge(full, g, change(LayerGraphs.view(full, g))) }
    }

    internal fun editFull(action: ControllerAction, change: (AnimationControllerAsset) -> AnimationControllerAsset): Boolean {
        val doc = document ?: return false
        if (doc.readOnly) { message = READ_ONLY_MESSAGE; return false }
        val before = LayerGraphs.placed(doc.asset)
        val next = try {
            change(before)
        } catch (e: ControllerException) {
            return fail(e)
        }
        message = null
        if (next == before) return false
        AnimationOps.editController(doc, doc.asset, LayerGraphs.placed(next), action, execute)
        return true
    }

    fun addState(pos: NodePos, base: String = "New State"): String? {
        var name: String? = null
        edit(ControllerAction.ADD_STATE) { name = it.addState(base, "", pos) }
        name?.let { select(it) }
        return name
    }

    fun addStateFromClip(option: ClipOption, pos: NodePos): String? {
        var name: String? = null
        edit(ControllerAction.ADD_STATE) {
            name = it.addState(option.name, option.name, pos)
            listProjectClip(it, option)
        }
        name?.let { select(it) }
        return name
    }

    fun renameState(old: String, new: String): Boolean {
        val trimmed = new.trim()
        if (trimmed == old) return false
        val selected = selectedNodes
        val ok = edit(ControllerAction.RENAME_STATE) { it.renameState(old, trimmed) }
        if (ok) selectedNodes = selected.map { if (it == old) trimmed else it }.toSet()
        return ok
    }

    fun duplicateSelection(withTransitions: Boolean = false): List<String> {
        val names = selectedNodes.filter { it != ANY_STATE_NODE }
        if (names.isEmpty()) return emptyList()
        val copies = mutableListOf<String>()
        edit(ControllerAction.DUPLICATE_STATE) { e -> names.forEach { copies += e.duplicateState(it, withTransitions) } }
        if (copies.isNotEmpty()) selectNodes(copies.toSet())
        return copies
    }

    fun deleteSelection(): Boolean {
        selectedTransition?.let { index ->
            val ok = edit(ControllerAction.REMOVE_TRANSITION) { it.removeTransition(index) }
            if (ok) selectedTransition = null
            return ok
        }
        val names = selectedNodes
        if (names.isEmpty()) return false
        val ok = edit(ControllerAction.DELETE_STATE) { e ->
            if (ANY_STATE_NODE in names) {
                e.asset.transitions.withIndex().filter { it.value.from == null }.map { it.index }.reversed().forEach(e::removeTransition)
            }
            names.filter { it != ANY_STATE_NODE }.forEach(e::removeState)
        }
        if (ok) clearSelection()
        return ok
    }

    fun setDefault(state: String) = edit(ControllerAction.SET_DEFAULT) { it.setDefaultState(state) }

    fun setControllerName(name: String) = editWhole(ControllerAction.SET_CONTROLLER) { it.setName(name.trim()) }

    fun setClip(state: String, option: ClipOption?) = edit(ControllerAction.SET_MOTION) { e ->
        e.updateState(state) { it.copy(motion = option?.name ?: "") }
        listProjectClip(e, option)
    }

    fun updateState(state: String, change: (StateDef) -> StateDef) = edit(ControllerAction.SET_STATE) { it.updateState(state, change) }

    fun addEvent(state: String, time: Float = 0f, name: String = "event") =
        edit(ControllerAction.ADD_EVENT) { it.addEvent(state, AnimEventDef(time.coerceIn(0f, 1f), name)) }

    fun removeEvent(state: String, index: Int) = edit(ControllerAction.REMOVE_EVENT) { it.removeEvent(state, index) }

    fun updateEvent(state: String, index: Int, event: AnimEventDef) = edit(ControllerAction.SET_STATE) { e ->
        e.updateState(state) { s ->
            s.copy(events = s.events.mapIndexed { i, ev -> if (i == index) event.copy(time = event.time.coerceIn(0f, 1f)) else ev }.sortedBy { it.time })
        }
    }

    private var dragStart: Pair<AnimationControllerAsset, Map<String, NodePos>>? = null

    fun beginDrag(node: String) {
        val doc = document ?: return
        if (doc.readOnly) return
        if (node !in selectedNodes) select(node)
        val pos = positions()
        dragStart = doc.asset to selectedNodes.mapNotNull { n -> pos[n]?.let { n to it } }.toMap()
    }

    fun dragTo(dx: Float, dy: Float) {
        val doc = document ?: return
        val (start, from) = dragStart ?: return
        val moved = from.mapValues { (_, p) -> NodePos(p.x + dx, p.y + dy) }
        doc.replace(if (moved == from) start else LayerGraphs.moved(start, graph, moved))
    }

    fun endDrag() {
        val doc = document ?: return
        val (start, _) = dragStart ?: return
        dragStart = null
        val after = doc.asset
        if (after == start) return
        doc.replace(start)
        AnimationOps.editController(doc, start, after, ControllerAction.MOVE_STATES, execute)
    }

    val dragging: Boolean get() = dragStart != null

    fun copySelection(): Boolean {
        val a = asset ?: return false
        val names = selectedNodes.filter { it != ANY_STATE_NODE }.toSet()
        if (names.isEmpty()) return false
        val pos = positions()
        clipboard = CopiedStates(
            a.states.filter { it.name in names },
            a.transitions.filter { it.from in names && it.to in names },
            pos.filterKeys { it in names },
        )
        return true
    }

    fun paste(offset: NodePos = NodePos(40f, 40f)): Boolean {
        val c = clipboard ?: return false
        var renames: Map<String, String> = emptyMap()
        val ok = edit(ControllerAction.PASTE_STATES) { renames = it.pasteStates(c.states, c.transitions, c.positions, offset) }
        if (ok) selectNodes(renames.values.toSet())
        return ok
    }

    fun setLive(p: ParameterDef, value: Float) {
        val params = liveMachine?.parameters ?: return
        when (p.type) {
            ParameterType.FLOAT -> params.setFloat(p.name, value)
            ParameterType.BOOL -> params.setBool(p.name, value != 0f)
            ParameterType.TRIGGER -> if (value != 0f) params.setTrigger(p.name) else params.consumeTrigger(p.name)
        }
    }

    fun liveValue(p: ParameterDef): Float? {
        val params = liveMachine?.parameters ?: return null
        return when (p.type) {
            ParameterType.FLOAT -> params.getFloat(p.name)
            ParameterType.BOOL -> if (params.getBool(p.name)) 1f else 0f
            ParameterType.TRIGGER -> if (params.hasTrigger(p.name)) 1f else 0f
        }
    }
}
