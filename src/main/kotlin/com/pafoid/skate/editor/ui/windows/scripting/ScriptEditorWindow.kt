package com.pafoid.skate.editor.ui.windows.scripting

import com.pafoid.skate.editor.data.EditorFocus
import com.pafoid.skate.editor.data.EditorShortcuts
import com.pafoid.skate.editor.data.KeyCombo
import com.pafoid.skate.editor.events.CodeEvent
import com.pafoid.skate.editor.events.EditorError
import com.pafoid.skate.editor.events.ScriptSaved
import com.pafoid.skate.editor.imgui.EditorToast
import com.pafoid.skate.editor.imgui.EditorWindow
import com.pafoid.skate.editor.imgui.EmptyState
import com.pafoid.skate.editor.imgui.EnterField
import com.pafoid.skate.editor.imgui.MImGui
import com.pafoid.skate.editor.imgui.ModalPopup
import com.pafoid.skate.editor.imgui.Tooltips
import com.pafoid.skate.editor.imgui.data.Icons
import com.pafoid.skate.editor.imgui.label
import com.pafoid.skate.editor.imgui.tipped
import com.pafoid.skate.editor.operations.OpResult
import com.pafoid.skate.editor.operations.Ref
import com.pafoid.skate.editor.operations.ScriptOps
import com.pafoid.skate.editor.scripting.BracketAutoClose
import com.pafoid.skate.editor.scripting.CompletionSession
import com.pafoid.skate.editor.scripting.DiagnosticSource
import com.pafoid.skate.editor.scripting.GoToLine
import com.pafoid.skate.editor.scripting.ScriptChecker
import com.pafoid.skate.editor.scripting.ScriptConflicts
import com.pafoid.skate.editor.scripting.ScriptDiagnostic
import com.pafoid.skate.editor.scripting.ScriptDocument
import com.pafoid.skate.editor.scripting.ScriptLanguage
import com.pafoid.skate.editor.scripting.ScriptSyntax
import com.pafoid.skate.editor.scripting.ScriptTabs
import com.pafoid.skate.editor.scripting.ScriptTemplates
import com.pafoid.skate.editor.scripting.SignatureHints
import com.pafoid.skate.editor.scripting.TextEdit
import com.pafoid.skate.editor.scripting.TextSearch
import com.pafoid.skate.editor.scripting.TokenKind
import com.pafoid.skate.editor.scripting.gutterMarkers
import com.pafoid.skate.editor.systems.EditorSettingsManager
import com.pafoid.skate.editor.systems.ProjectManager
import com.pafoid.skate.editor.systems.UnsavedAsset
import com.pafoid.skate.editor.systems.UnsavedKind
import com.pafoid.skate.editor.ui.actions.EditorViews
import com.pafoid.skate.editor.ui.actions.ScriptEditorControls
import com.pafoid.skate.engine.core.Engine
import com.pafoid.skate.engine.core.LoggerService.LogLevel
import com.pafoid.skate.engine.scripting.completion.CompletionHandle
import com.pafoid.skate.engine.scripting.completion.CompletionKind
import com.pafoid.skate.engine.scripting.completion.CompletionRequest
import com.pafoid.skate.engine.scripting.completion.CompletionService
import com.pafoid.skate.engine.scripting.host.ScriptError
import com.pafoid.skate.engine.scripting.host.ScriptSource
import com.pafoid.skate.engine.scripting.runtime.ScriptErrorEvent
import imgui.ImGui
import imgui.ImGuiInputTextCallbackData
import imgui.callback.ImGuiInputTextCallback
import imgui.flag.ImGuiCol
import imgui.flag.ImGuiInputTextFlags
import imgui.flag.ImGuiKey
import imgui.flag.ImGuiWindowFlags
import imgui.type.ImBoolean
import imgui.type.ImString
import org.lwjgl.glfw.GLFW
import java.io.File
import java.util.concurrent.ConcurrentLinkedQueue
import java.util.concurrent.Executors

class ScriptEditorWindow(
    private val engine: Engine,
    private val projectManager: ProjectManager,
    private val settingsManager: EditorSettingsManager,
    private val tabs: ScriptTabs = ScriptTabs(),
    conflicts: ScriptConflicts = ScriptConflicts(),
) : EditorWindow(NAME, true) {
    override val icon = Icons.EDIT
    override val relatedWindows = listOf("window.project", "window.console")

    private val strings = engine.stringManager
    private val events = engine.eventSystem

    private val active: ScriptDocument? get() = tabs.active
    private val diskSync = ScriptDiskSync(events, conflicts, { if (write(it.file, it.text)) check(it) }, ::showReloaded)

    private var findOpen = false
    private var replaceOpen = false
    private var focusFind = false
    private val findText = ImString(256)
    private val replaceText = ImString(256)
    private val matchCase = ImBoolean(false)
    private var currentMatch = -1
    private var openGoTo = false
    private var openCloseConfirm = false
    private val goToText = ImString(32)
    private val buffer = ImString(BUFFER_SIZE)
    private var bufferOwner: ScriptDocument? = null
    private var bufferVersion = 0
    private val newName = ImString(64)
    private var cursorPos = 0
    private var jumpToLine = -1

    private val pendingOpen = ConcurrentLinkedQueue<Pair<File, Int?>>()

    val controls = object : ScriptEditorControls {
        override fun open(file: File, line: Int?) = this@ScriptEditorWindow.open(file, line)
    }

    @Volatile
    private var codeErrors: List<ScriptError> = emptyList()

    @Volatile
    private var codeErrorsChanged = false
    private val pendingRuntime = ConcurrentLinkedQueue<ScriptEditorUpdate>()
    private val compiler = Executors.newSingleThreadExecutor { r -> Thread(r, "skate-script-diagnostics").apply { isDaemon = true } }
    private val checker = ScriptChecker {
        engine.logger.log("Script language not available: ${it.message}", LogLevel.ERROR)
    }

    private class ScriptEditorUpdate(val path: String, val source: DiagnosticSource, val errors: List<ScriptDiagnostic>)

    private val completionService by lazy { CompletionService(checker.hosts) }
    private val signatureExecutor by lazy {
        Executors.newSingleThreadExecutor { r -> Thread(r, "skate-signature-help").apply { isDaemon = true } }
    }
    private val signatureHints by lazy {
        SignatureHints({ checker.hosts.completionProviderFor(it) }, signatureExecutor)
    }
    private val signatureWidget by lazy { SignatureHintWidget(strings) }
    private var session: CompletionSession? = null
    private var pendingRequest: CompletionHandle? = null
    private var autoRequestAt = -1.0
    private var explicitRequest = false
    private var lastTyped = 0.toChar()
    private var acceptRequested = false
    private var moveRequested = 0
    private var lastCaret = 0
    private var lastText = ""
    private var pendingCaret = -1
    private var refocus = false
    private val signatures = HashMap<String, String>()
    private var caretScreenX = 0f
    private var caretScreenY = 0f

    private fun byteOffset(text: String, chars: Int) = text.substring(0, chars.coerceIn(0, text.length)).toByteArray().size

    private fun charOffset(text: String, bytes: Int): Int {
        val raw = text.toByteArray()
        return String(raw, 0, bytes.coerceIn(0, raw.size)).length
    }

    private fun applyEdit(data: ImGuiInputTextCallbackData, text: String, edit: TextEdit) {
        val start = byteOffset(text, edit.pos)
        val count = byteOffset(text, edit.pos + edit.deleteCount) - start
        if (count > 0) data.deleteChars(start, count)
        if (edit.insert.isNotEmpty()) data.insertChars(start, edit.insert)
        val caret = byteOffset(edit.apply(text), edit.caretAfter)
        data.cursorPos = caret
        data.selectionStart = caret
        data.selectionEnd = caret
    }

    private val callback = object : ImGuiInputTextCallback() {
        override fun accept(data: ImGuiInputTextCallbackData) {
            if (data.eventFlag == ImGuiInputTextFlags.CallbackCharFilter) {
                val c = data.eventChar.toChar()
                if (session != null && (c == '\n' || c == '\t' || c == '\r')) {
                    data.eventChar = 0
                    acceptRequested = true
                } else {
                    lastTyped = c
                }
                return
            }
            val text = data.buf
            var caret = charOffset(text, data.cursorPos)
            if (pendingCaret >= 0) {
                caret = pendingCaret.coerceAtMost(text.length)
                data.cursorPos = byteOffset(text, caret)
                data.selectionStart = data.cursorPos
                data.selectionEnd = data.cursorPos
                pendingCaret = -1
            }
            val active = session
            if (acceptRequested) {
                acceptRequested = false
                active?.accept(caret)?.let { applyEdit(data, text, it) }
                session = null
            } else if (active != null && moveRequested != 0) {
                active.move(moveRequested)
                data.cursorPos = byteOffset(text, lastCaret)
                data.selectionStart = data.cursorPos
                data.selectionEnd = data.cursorPos
            } else if (lastTyped != 0.toChar() && text != lastText) {
                val typed = lastTyped
                BracketAutoClose.afterTyped(text, caret, typed)?.let { applyEdit(data, text, it) }
                if (settingsManager.editorSettings.signatureHelp) signatureHints.typed(typed)
                val now = data.buf
                val nowCaret = charOffset(now, data.cursorPos)
                val language = tabs.active?.language ?: ScriptLanguage.PLAIN
                if (settingsManager.editorSettings.completionAutoPopup && session == null &&
                    CompletionSession.shouldAutoPopup(now, nowCaret, typed, language)
                ) {
                    autoRequestAt = ImGui.getTime() + settingsManager.editorSettings.completionDelayMs / 1000.0
                }
            }
            moveRequested = 0
            lastTyped = 0.toChar()
            val finalText = data.buf
            val finalCaret = charOffset(finalText, data.cursorPos)
            session?.let { if (!it.update(finalText, finalCaret)) session = null }
            cursorPos = finalCaret
            lastCaret = finalCaret
            lastText = finalText
        }
    }

    init {
        events.subscribe<CodeEvent.StateChanged> {
            codeErrors = it.state.errors
            codeErrorsChanged = true
        }
        events.subscribe<ScriptErrorEvent> {
            pendingRuntime.add(
                ScriptEditorUpdate(it.error.path, DiagnosticSource.RUNTIME, listOf(ScriptDiagnostic.from(it.error, DiagnosticSource.RUNTIME)))
            )
        }
    }

    override fun imgui() {
        drainPending()
        diskSync.poll(tabs.documents, ImGui.getTime())
        if (!isOpen.get()) return
        ImGui.setNextWindowSize(760f, 520f, imgui.flag.ImGuiCond.FirstUseEver)
        if (beginWindow(strings)) {
            header(strings) { toolbar() }
            tabBar()
            val doc = active
            if (doc == null) {
                when (emptyState(projectManager.getProjectDirectory() != null)) {
                    EmptyKind.NO_PROJECT -> EmptyState.noProject(strings)
                    EmptyKind.NO_SCRIPT -> EmptyState.nothingYet(strings, Icons.FILE_CODE, "lbl.script_editor.no_script", "lbl.script_editor.empty")
                }
            } else {
                shortcuts(doc)
                if (doc.isConflicting) MImGui.warningText(strings.getString("lbl.script_editor.changed_on_disk"))
                findBar(doc)
                editor(doc)
                diagnosticsList(doc)
                goToLinePopup(doc)
            }
            closeConfirmPopup()
        }
        ImGui.end()
    }

    override fun onBroughtToFront() {
        refocus = active != null
    }

    private fun drainPending() {
        while (true) {
            val (file, line) = pendingOpen.poll() ?: break
            openTab(file)
            line?.let { jumpToLine = it }
        }
        if (codeErrorsChanged) {
            codeErrorsChanged = false
            tabs.documents.filter { it.isModuleSource }.forEach(::showCodeErrors)
        }
        while (true) {
            val update = pendingRuntime.poll() ?: break
            tabs.documents.filter { it.matchesPath(update.path) }.forEach {
                it.setDiagnostics(update.source, update.errors)
            }
        }
    }

    private fun showReloaded(doc: ScriptDocument) {
        if (bufferOwner === doc) {
            bufferOwner = null
            bufferVersion++
            session = null
            if (focusedLast) {
                pendingCaret = cursorPos
                refocus = true
            }
        }
        check(doc)
        EditorToast.show(strings.getString("toast.script_editor.reloaded", doc.name))
    }

    fun open(file: File, line: Int? = null) {
        pendingOpen.add(file to line)
        EditorViews.windows.show(NAME)
    }

    private fun openTab(requested: File) {
        val file = if (requested.isFile) requested else ScriptDocument.resolve(requested.path, projectManager.getProjectDirectory())
        if (!file.isFile) return
        val existing = tabs.find(file)
        val doc = tabs.open(existing ?: ScriptDocument.load(file))
        if (existing == null) check(doc)
    }

    private fun toolbar() {
        if (strings.tipped(ImGui.button(strings.getString("btn.script_editor.save")), "btn.script_editor.save")) {
            active?.let(::save)
        }
        ImGui.sameLine()
        if (strings.tipped(ImGui.button(strings.getString("btn.script_editor.check")), "btn.script_editor.check")) check(active)
        ImGui.sameLine()
        ImGui.setNextItemWidth(160f)
        ImGui.inputTextWithHint("##new_script", strings.getString("hint.script_editor.new_name"), newName)
        ImGui.sameLine()
        val problem = newScriptProblem(newName.get(), projectManager.getProjectDirectory() != null)
        if (problem != null) ImGui.beginDisabled()
        if (strings.tipped(ImGui.button(strings.getString("btn.script_editor.new")), "btn.script_editor.new")) {
            scriptsDirectory()?.let { create(it, newName.get()) }
            newName.set("")
        }
        if (problem != null) {
            ImGui.endDisabled()
            Tooltips.always(strings.getString(problem))
        }
    }

    private fun scriptsDirectory(): File? =
        projectManager.getProjectDirectory()?.let { File(it, ScriptTemplates.SCRIPTS_DIRECTORY) }

    private fun tabBar() {
        if (tabs.documents.isEmpty()) return
        active?.let { syncBuffer(it) }
        if (ImGui.beginTabBar("##script_tabs", imgui.flag.ImGuiTabBarFlags.Reorderable)) {
            val request = tabs.selectRequest?.takeIf { it in tabs.documents }
            if (request == null) tabs.selectRequest = null
            for (doc in tabs.documents.toList()) {
                val flags = if (doc === request) imgui.flag.ImGuiTabItemFlags.SetSelected else 0
                val keepOpen = ImBoolean(true)
                if (ImGui.beginTabItem(tabs.label(doc), keepOpen, flags)) {
                    if (request == null || request === doc) {
                        tabs.select(doc)
                        if (doc === request) tabs.selectRequest = null
                    }
                    ImGui.endTabItem()
                }
                Tooltips.always(doc.file.path)
                if (!keepOpen.get() && !tabs.requestClose(doc)) openCloseConfirm = true
            }
            ImGui.endTabBar()
        }
    }

    private fun closeConfirmPopup() {
        val id = strings.label("lbl.script_editor.unsaved_title")
        if (openCloseConfirm) {
            openCloseConfirm = false
            ImGui.openPopup(id)
        }
        if (!ModalPopup.begin(id, ImGuiWindowFlags.AlwaysAutoResize) { tabs.cancelPending() }) return
        val doc = tabs.pendingClose
        if (doc == null) {
            ImGui.closeCurrentPopup()
        } else {
            ImGui.text(strings.getString("lbl.script_editor.unsaved_message", doc.name))
            if (strings.tipped(ImGui.button(strings.getString("btn.script_editor.discard")), "btn.script_editor.discard")) {
                discard(doc)
                ImGui.closeCurrentPopup()
            }
            ImGui.sameLine()
            if (ImGui.button(strings.getString("btn.cancel"))) {
                tabs.cancelPending()
                ImGui.closeCurrentPopup()
            }
        }
        ImGui.endPopup()
    }

    private fun shortcuts(doc: ScriptDocument) {
        if (!ImGui.isWindowFocused(imgui.flag.ImGuiFocusedFlags.RootAndChildWindows)) return
        EditorFocus.claim(*CLAIMED)
        val ctrl = ImGui.getIO().keyCtrl
        if (ctrl && ImGui.isKeyPressed(ImGuiKey.F, false)) openFind(doc, replace = false)
        if (ctrl && ImGui.isKeyPressed(ImGuiKey.H, false)) openFind(doc, replace = true)
        if (ctrl && ImGui.isKeyPressed(ImGuiKey.G, false)) openGoTo = true
        if (findOpen && ImGui.isKeyPressed(ImGuiKey.F3, false)) findNext(doc, backwards = ImGui.getIO().keyShift)
        if (findOpen && session == null && ImGui.isKeyPressed(ImGuiKey.Escape, false)) findOpen = false
    }

    private fun openFind(doc: ScriptDocument, replace: Boolean) {
        findOpen = true
        replaceOpen = replace
        focusFind = true
        currentMatch = -1
        selectedText(doc)?.takeIf { '\n' !in it }?.let { findText.set(it) }
    }

    private fun selectedText(doc: ScriptDocument): String? {
        val caret = cursorPos.coerceIn(0, doc.text.length)
        val start = CompletionSession.wordStart(doc.text, caret)
        var end = caret
        while (end < doc.text.length && (doc.text[end].isLetterOrDigit() || doc.text[end] == '_')) end++
        return doc.text.substring(start, end).ifEmpty { null }
    }

    private fun findNext(doc: ScriptDocument, backwards: Boolean = false) {
        syncBuffer(doc)
        val from = when {
            currentMatch < 0 -> cursorPos
            backwards -> currentMatch
            else -> currentMatch + 1
        }
        currentMatch = TextSearch.next(doc.text, findText.get(), from, matchCase.get(), backwards) ?: -1
        if (currentMatch >= 0) jumpToLine = doc.lineOfOffset(currentMatch)
    }

    private fun setText(doc: ScriptDocument, text: String) {
        doc.edit(text)
        buffer.set(text, true)
        bufferOwner = doc
    }

    private fun findBar(doc: ScriptDocument) {
        if (!findOpen) return
        val query = findText.get()
        val matches = TextSearch.findAll(doc.text, query, matchCase.get())
        if (currentMatch >= 0 && currentMatch !in matches) currentMatch = -1

        if (focusFind) { ImGui.setKeyboardFocusHere(); focusFind = false }
        ImGui.setNextItemWidth(200f)
        if (EnterField.input("##find", findText, strings.getString("hint.script_editor.find"))) {
            findNext(doc, backwards = ImGui.getIO().keyShift)
            focusFind = true
        }
        ImGui.sameLine()
        if (strings.tipped(ImGui.button(strings.getString("btn.script_editor.find_previous")), "btn.script_editor.find_previous")) findNext(doc, backwards = true)
        ImGui.sameLine()
        if (strings.tipped(ImGui.button(strings.getString("btn.script_editor.find_next")), "btn.script_editor.find_next")) findNext(doc)
        ImGui.sameLine()
        ImGui.checkbox(strings.label("lbl.script_editor.match_case"), matchCase)
        ImGui.sameLine()
        val index = matches.indexOf(currentMatch)
        val count = if (index >= 0) {
            strings.getString("lbl.script_editor.match_index", index + 1, matches.size)
        } else {
            strings.getString("lbl.script_editor.match_count", matches.size)
        }
        if (query.isNotEmpty()) ImGui.textDisabled(count)
        ImGui.sameLine()
        if (strings.tipped(ImGui.button(strings.getString("btn.script_editor.close_find")), "btn.script_editor.close_find")) findOpen = false

        if (!replaceOpen) return
        ImGui.setNextItemWidth(200f)
        ImGui.inputTextWithHint("##replace", strings.getString("hint.script_editor.replace"), replaceText)
        ImGui.sameLine()
        if (strings.tipped(ImGui.button(strings.getString("btn.script_editor.replace")), "btn.script_editor.replace")) {
            if (currentMatch < 0) findNext(doc)
            TextSearch.replaceAt(doc.text, query, replaceText.get(), currentMatch, matchCase.get())?.let { edit ->
                setText(doc, edit.apply(doc.text))
                currentMatch = TextSearch.next(doc.text, query, edit.caretAfter, matchCase.get()) ?: -1
                if (currentMatch >= 0) jumpToLine = doc.lineOfOffset(currentMatch)
            }
        }
        ImGui.sameLine()
        if (strings.tipped(ImGui.button(strings.getString("btn.script_editor.replace_all")), "btn.script_editor.replace_all")) {
            val (text, replaced) = TextSearch.replaceAll(doc.text, query, replaceText.get(), matchCase.get())
            if (replaced > 0) setText(doc, text)
            currentMatch = -1
        }
    }

    private fun goToLinePopup(doc: ScriptDocument) {
        val id = strings.label("lbl.script_editor.go_to_line")
        if (openGoTo) {
            openGoTo = false
            goToText.set((doc.lineOfOffset(cursorPos)).toString())
            ImGui.openPopup(id)
        }
        if (!ImGui.beginPopup(id)) return
        ImGui.text(strings.getString("lbl.script_editor.go_to_line_range", doc.lineCount))
        if (ImGui.isWindowAppearing()) ImGui.setKeyboardFocusHere()
        ImGui.setNextItemWidth(120f)
        if (ImGui.inputText("##goto", goToText, ImGuiInputTextFlags.EnterReturnsTrue or ImGuiInputTextFlags.AutoSelectAll)) {
            GoToLine.parse(goToText.get(), doc.lineCount)?.let { target ->
                jumpToLine = target.line
                pendingCaret = GoToLine.offset(doc.text, target)
                refocus = true
            }
            ImGui.closeCurrentPopup()
        }
        ImGui.endPopup()
    }

    fun unsavedAssets(): List<UnsavedAsset> {
        active?.let(::syncBuffer)
        return tabs.documents.filter { it.isDirty }.map { doc ->
            UnsavedAsset(
                UnsavedKind.SCRIPT, doc.file.absolutePath, doc.name,
                save = { save(doc) }, discard = { discard(doc) },
            )
        }
    }

    private fun save(doc: ScriptDocument) {
        syncBuffer(doc)
        diskSync.save(doc)
    }

    private fun discard(doc: ScriptDocument) {
        if (bufferOwner === doc) bufferOwner = null
        tabs.discard(doc)
    }

    internal fun write(file: File, text: String): Boolean {
        if (EditorViews.run(ScriptOps.save, ScriptOps.Save(Ref.live(file), text)) !is OpResult.Ok) return false
        tabs.documents.filter { it.file.absoluteFile == file.absoluteFile && it.text == text }
            .forEach { it.markSaved() }
        events.publish(ScriptSaved(file, text))
        return true
    }

    internal fun create(directory: File, input: String) {
        val name = ScriptTemplates.fileName(input) ?: run {
            engine.logger.logEditor("Invalid script name: $input")
            events.publish(EditorError("error.create_script.title", input, "error.create_script.invalid_name"))
            return
        }
        val file = File(directory, name)
        if (file.exists()) {
            engine.logger.logEditor("Script already exists: ${file.name}")
            events.publish(EditorError("error.create_script.title", file.absolutePath, "error.create_script.exists"))
            return
        }
        if (write(file, ScriptTemplates.template(name))) open(file)
    }

    private fun syncBuffer(doc: ScriptDocument) {
        if (bufferOwner === doc && buffer.get() != doc.text) doc.edit(buffer.get())
    }

    private fun check(doc: ScriptDocument?) {
        doc ?: return
        if (doc.isModuleSource) return showCodeErrors(doc)
        if (!doc.isCompiled) {
            doc.clearDiagnostics(DiagnosticSource.COMPILE)
            return
        }
        val source = ScriptSource(doc.file.path, doc.text)
        compiler.execute {
            pendingRuntime.add(ScriptEditorUpdate(doc.file.path, DiagnosticSource.COMPILE, checker.check(source)))
        }
    }

    private fun showCodeErrors(doc: ScriptDocument) {
        doc.setDiagnostics(DiagnosticSource.COMPILE, codeErrors.filter { doc.matchesPath(it.path) }.map { ScriptDiagnostic.from(it, DiagnosticSource.COMPILE) })
    }

    private fun editor(doc: ScriptDocument) {
        if (bufferOwner !== doc) {
            buffer.set(doc.text, true)
            bufferOwner = doc
            cursorPos = 0
        }
        val footer = ImGui.getTextLineHeightWithSpacing() * 6f
        val avail = ImGui.getContentRegionAvailY() - footer
        ImGui.beginChild("##script_scroll", 0f, avail.coerceAtLeast(80f), false, ImGuiWindowFlags.HorizontalScrollbar)

        val lineHeight = ImGui.getTextLineHeight()
        val pad = ImGui.getStyle().framePaddingX
        val padY = ImGui.getStyle().framePaddingY
        val lineCount = doc.lineCount
        val gutter = ImGui.calcTextSize(lineCount.toString().padStart(3, '0')).x + 16f
        val totalHeight = lineCount * lineHeight + padY * 2 + lineHeight
        val width = maxOf(ImGui.getContentRegionAvailX() - gutter, 200f)

        val origin = ImGui.getCursorScreenPos()
        val dl = ImGui.getWindowDrawList()
        ImGui.setCursorScreenPos(origin.x + gutter, origin.y)

        if (refocus) ImGui.setKeyboardFocusHere()
        val tabInput = if (refocus) ImGuiInputTextFlags.None else ImGuiInputTextFlags.AllowTabInput
        if (session != null && focusedLast) {
            if (ImGui.isKeyPressed(ImGuiKey.UpArrow)) {
                moveRequested = -1
            } else if (ImGui.isKeyPressed(ImGuiKey.DownArrow)) moveRequested = 1
            if (ImGui.isKeyPressed(ImGuiKey.Escape)) session = null
        } else if (focusedLast && signatureHints.isTracking && ImGui.isKeyPressed(ImGuiKey.Escape, false)) {
            signatureHints.dismiss()
        }
        ImGui.pushStyleColor(ImGuiCol.Text, 0)
        ImGui.pushStyleColor(ImGuiCol.FrameBg, 0)
        ImGui.inputTextMultiline(
            "##script_text$bufferVersion", buffer, width, totalHeight,
            ImGuiInputTextFlags.CallbackAlways or ImGuiInputTextFlags.CallbackCharFilter or tabInput,
            callback,
        )
        ImGui.popStyleColor(2)
        val focused = ImGui.isItemActive()
        focusedLast = focused
        if (focused) refocus = false
        completionFrame(doc, focused)
        if (buffer.get() != doc.text) doc.edit(buffer.get())
        signatureFrame(doc, focused)

        val textX = origin.x + gutter + pad
        val textY = origin.y + padY
        val scrollY = ImGui.getScrollY()
        val viewH = ImGui.getWindowHeight()
        val first = ((scrollY - padY) / lineHeight).toInt().coerceAtLeast(0)
        val last = minOf(lineCount, first + (viewH / lineHeight).toInt() + 2)
        val lines = doc.text.split('\n')
        val tokens = ScriptSyntax.tokenize(doc.text, doc.language)
        val colors = SyntaxColors
        val markers = doc.gutterMarkers()
        val query = if (findOpen) findText.get() else ""
        val matches = TextSearch.findAll(doc.text, query, matchCase.get())
        var lineStart = doc.offsetOfLine(first + 1)
        for (i in first until last) {
            val y = textY + i * lineHeight
            val line = lines.getOrElse(i) { "" }.removeSuffix("\r")
            val marker = markers[i + 1]
            if (marker != null) {
                dl.addRectFilled(origin.x, y, origin.x + gutter + width, y + lineHeight, colors.errorLine)
                val color = if (marker.source == DiagnosticSource.COMPILE) colors.errorText else colors.runtimeMarker
                dl.addCircleFilled(origin.x + 6f, y + lineHeight / 2f, lineHeight / 4f, color)
                if (ImGui.isMouseHoveringRect(origin.x, y, origin.x + gutter, y + lineHeight)) Tooltips.set(Tooltips.Kind.ALWAYS, marker.tooltip)
            }
            val number = (i + 1).toString()
            val nx = origin.x + gutter - 8f - ImGui.calcTextSize(number).x
            dl.addText(nx, y, if (marker != null) colors.errorText else colors.lineNumber, number)
            for (m in matches) {
                val col = m - lineStart
                if (col < 0 || col + query.length > line.length) continue
                val x0 = textX + ImGui.calcTextSize(line.substring(0, col)).x
                val x1 = textX + ImGui.calcTextSize(line.substring(0, col + query.length)).x
                dl.addRectFilled(x0, y, x1, y + lineHeight, if (m == currentMatch) colors.currentMatch else colors.match)
            }
            lineStart += lines.getOrElse(i) { "" }.length + 1
            var pos = 0
            var x = textX
            for (t in tokens.getOrElse(i) { emptyList() }) {
                if (t.start > pos) x = drawText(dl, x, y, line.substring(pos, t.start), colors.plain)
                x = drawText(dl, x, y, line.substring(t.start, t.end), colors.of(t.kind))
                pos = t.end
            }
            if (pos < line.length) x = drawText(dl, x, y, line.substring(pos), colors.plain)
            if (marker != null) {
                dl.addText(x + 24f, y, colors.errorText, marker.diagnostics.first().message.lineSequence().first())
            }
        }

        if (focused || ImGui.isItemFocused()) {
            val caretLine = doc.lineOfOffset(cursorPos) - 1
            val lineStart = doc.offsetOfLine(caretLine + 1)
            val beforeCaret = lines.getOrElse(caretLine) { "" }.take((cursorPos - lineStart).coerceAtLeast(0))
            val cx = textX + ImGui.calcTextSize(beforeCaret).x
            val cy = textY + caretLine * lineHeight
            caretScreenX = cx - ImGui.getScrollX()
            caretScreenY = cy - scrollY + lineHeight
            signatureWidget.render(signatureHints.current?.takeIf { session == null }, cx, cy)
            if ((ImGui.getTime() * 2).toLong() % 2L == 0L) dl.addLine(cx, cy, cx, cy + lineHeight, colors.caret, 1.5f)
        }

        if (jumpToLine > 0) {
            ImGui.setScrollY(((jumpToLine - 3) * lineHeight).coerceAtLeast(0f))
            jumpToLine = -1
        }
        ImGui.endChild()

        if (ImGui.isWindowFocused(imgui.flag.ImGuiFocusedFlags.RootAndChildWindows)) {
            EditorFocus.claim(EditorShortcuts.SAVE_SCENE.combo(), EditorShortcuts.SAVE_SCENE_AS.combo())
            if (ImGui.getIO().keyCtrl && ImGui.isKeyPressed(ImGuiKey.S, false)) save(doc)
        }
    }

    private var focusedLast = false

    private fun signatureFrame(doc: ScriptDocument, focused: Boolean) {
        if (!settingsManager.editorSettings.signatureHelp || !doc.isCompiled) { signatureHints.dismiss(); return }
        val io = ImGui.getIO()
        if (focused && io.keyCtrl && io.keyShift && ImGui.isKeyPressed(ImGuiKey.Space, false)) signatureHints.invoke()
        if (!focused) { signatureHints.dismiss(); return }
        signatureHints.update(doc.file.path, doc.text, cursorPos.coerceIn(0, doc.text.length), signatures)
    }

    private fun completionFrame(doc: ScriptDocument, focused: Boolean) {
        if (!doc.isCompiled) { autoRequestAt = -1.0; return }
        if (!focused) { autoRequestAt = -1.0; if (pendingRequest == null) return }
        val ctrlSpace = focused && ImGui.getIO().keyCtrl && !ImGui.getIO().keyShift && ImGui.isKeyPressed(ImGuiKey.Space, false)
        val auto = autoRequestAt in 0.0..ImGui.getTime()
        if (ctrlSpace || auto) {
            autoRequestAt = -1.0
            pendingRequest?.cancel()
            explicitRequest = ctrlSpace
            pendingRequest = completionService.request(
                CompletionRequest(doc.file.path, doc.text, cursorPos.coerceIn(0, doc.text.length), explicit = ctrlSpace)
            )
        }
        val request = pendingRequest
        if (request != null && request.result.isDone) {
            pendingRequest = null
            val items = if (request.result.isCancelled) emptyList() else runCatching { request.result.get() }.getOrDefault(emptyList())
            items.forEach { c -> c.signature?.let { signatures[c.label] = it } }
            val caret = cursorPos.coerceIn(0, doc.text.length)
            val created = if (items.isEmpty()) null else CompletionSession(items, CompletionSession.wordStart(doc.text, caret), doc.text, caret)
            session = created?.takeIf { it.filtered.isNotEmpty() }
        }
        session?.let { popup(doc, it) }
    }

    private fun popup(doc: ScriptDocument, active: CompletionSession) {
        ImGui.setNextWindowPos(caretScreenX + 40f, caretScreenY)
        val flags = ImGuiWindowFlags.NoTitleBar or ImGuiWindowFlags.AlwaysAutoResize or ImGuiWindowFlags.NoSavedSettings or
            ImGuiWindowFlags.NoFocusOnAppearing or ImGuiWindowFlags.NoNav or ImGuiWindowFlags.NoMove
        if (ImGui.begin("##script_completion", flags)) {
            val shown = active.filtered.take(MAX_ROWS)
            val first = (active.selected - MAX_ROWS + 1).coerceAtLeast(0)
            val rows = active.filtered.drop(first).take(MAX_ROWS)
            rows.forEachIndexed { row, c ->
                val index = first + row
                val label = "${icon(c.kind)} ${c.label}${c.type?.let { "  : $it" }.orEmpty()}##c$index"
                if (ImGui.selectable(label, index == active.selected)) {
                    applyByClick(doc, active, index)
                }
            }
            active.current()?.let { c ->
                if (c.signature != null || c.documentation != null) {
                    ImGui.separator()
                    c.signature?.let { ImGui.textColored(0.6f, 0.8f, 1f, 1f, it) }
                    c.documentation?.let { ImGui.textWrapped(it) }
                }
            }
            if (shown.isEmpty()) ImGui.textDisabled(strings.getString("lbl.script_editor.no_completions"))
        }
        ImGui.end()
    }

    private fun applyByClick(doc: ScriptDocument, active: CompletionSession, index: Int) {
        while (active.selected != index) active.move(1)
        val edit = active.accept(cursorPos) ?: return
        val updated = edit.apply(doc.text)
        buffer.set(updated, true)
        doc.edit(updated)
        pendingCaret = edit.caretAfter
        refocus = true
        session = null
    }

    private fun icon(kind: CompletionKind) = when (kind) {
        CompletionKind.PROPERTY -> "[P]"
        CompletionKind.METHOD -> "[M]"
        CompletionKind.VARIABLE -> "[V]"
        CompletionKind.KEYWORD -> "[K]"
        CompletionKind.SNIPPET -> "[S]"
    }

    private fun drawText(dl: imgui.ImDrawList, x: Float, y: Float, text: String, color: Int): Float {
        if (text.isEmpty()) return x
        dl.addText(x, y, color, text)
        return x + ImGui.calcTextSize(text).x
    }

    private fun diagnosticsList(doc: ScriptDocument) {
        ImGui.separator()
        if (doc.diagnostics.isEmpty()) {
            ImGui.textDisabled(strings.getString("lbl.script_editor.no_errors"))
            return
        }
        ImGui.text(strings.getString("lbl.script_editor.errors", doc.diagnostics.size))
        ImGui.beginChild("##script_errors", 0f, 0f, true)
        doc.diagnostics.forEachIndexed { index, d ->
            val where = d.line?.let { ":$it" + (d.column?.let { c -> ":$c" } ?: "") }.orEmpty()
            val tag = strings.getString(if (d.source == DiagnosticSource.COMPILE) "lbl.script_editor.compile" else "lbl.script_editor.runtime")
            if (ImGui.selectable("[$tag] ${doc.name}$where  ${d.message.lineSequence().first()}##err$index", false) && d.line != null) {
                jumpToLine = d.line
            }
        }
        ImGui.endChild()
    }

    private object SyntaxColors {
        val plain = ImGui.colorConvertFloat4ToU32(0.86f, 0.86f, 0.86f, 1f)
        val keyword = ImGui.colorConvertFloat4ToU32(0.80f, 0.47f, 0.76f, 1f)
        val string = ImGui.colorConvertFloat4ToU32(0.60f, 0.78f, 0.45f, 1f)
        val comment = ImGui.colorConvertFloat4ToU32(0.45f, 0.52f, 0.45f, 1f)
        val number = ImGui.colorConvertFloat4ToU32(0.82f, 0.68f, 0.40f, 1f)
        val annotation = ImGui.colorConvertFloat4ToU32(0.90f, 0.80f, 0.40f, 1f)
        val lineNumber = ImGui.colorConvertFloat4ToU32(0.5f, 0.5f, 0.5f, 1f)
        val errorText = ImGui.colorConvertFloat4ToU32(1f, 0.35f, 0.35f, 1f)
        val errorLine = ImGui.colorConvertFloat4ToU32(0.8f, 0.1f, 0.1f, 0.18f)
        val caret = ImGui.colorConvertFloat4ToU32(1f, 1f, 1f, 1f)
        val runtimeMarker = ImGui.colorConvertFloat4ToU32(1f, 0.6f, 0.2f, 1f)
        val match = ImGui.colorConvertFloat4ToU32(0.9f, 0.8f, 0.2f, 0.25f)
        val currentMatch = ImGui.colorConvertFloat4ToU32(0.9f, 0.6f, 0.1f, 0.55f)

        fun of(kind: TokenKind) = when (kind) {
            TokenKind.KEYWORD -> keyword
            TokenKind.STRING -> string
            TokenKind.COMMENT -> comment
            TokenKind.NUMBER -> number
            TokenKind.ANNOTATION -> annotation
            TokenKind.PLAIN -> plain
        }
    }

    enum class EmptyKind { NO_PROJECT, NO_SCRIPT }

    companion object {
        fun newScriptProblem(name: String, hasProject: Boolean): String? = when {
            !hasProject -> "tooltip.script_editor.new.no_project"
            name.isBlank() -> "tooltip.script_editor.new.no_name"
            ScriptTemplates.fileName(name) == null -> "error.create_script.invalid_name"
            else -> null
        }

        const val NAME = "window.script_editor"

        fun emptyState(hasProject: Boolean): EmptyKind = if (hasProject) EmptyKind.NO_SCRIPT else EmptyKind.NO_PROJECT

        private const val BUFFER_SIZE = 1 shl 20
        private const val MAX_ROWS = 10
        private val CLAIMED = arrayOf(
            KeyCombo(GLFW.GLFW_KEY_F, ctrl = true), KeyCombo(GLFW.GLFW_KEY_H, ctrl = true), KeyCombo(GLFW.GLFW_KEY_G, ctrl = true),
            KeyCombo(GLFW.GLFW_KEY_F3), KeyCombo(GLFW.GLFW_KEY_F3, shift = true),
        )
    }
}
