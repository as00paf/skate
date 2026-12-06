package com.pafoid.skate.editor.ui.windows.assets

import com.pafoid.skate.editor.commands.CommandNames
import com.pafoid.skate.editor.commands.objects.AddAudioComponentCommand
import com.pafoid.skate.editor.commands.project.SaveSoundImportSettingsCommand
import com.pafoid.skate.editor.systems.UndoRedoManager
import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.assets.meta.AssetMeta
import com.pafoid.skate.engine.assets.AssetRegistry
import com.pafoid.skate.engine.assets.Assets
import com.pafoid.skate.engine.assets.AssetsManager
import com.pafoid.skate.engine.assets.data.SoundBuffer
import com.pafoid.skate.engine.audio.AudioEngine
import com.pafoid.skate.engine.audio.BufferInfo
import com.pafoid.skate.engine.audio.BusId
import com.pafoid.skate.engine.audio.FakeAudioBackend
import com.pafoid.skate.engine.audio.SoundImportSettings
import com.pafoid.skate.engine.audio.readSoundImportSettings
import com.pafoid.skate.engine.audio.StreamMode
import com.pafoid.skate.engine.core.EventSystem
import com.pafoid.skate.engine.core.LoggerService
import com.pafoid.skate.engine.core.StringManager
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.components.AudioComponent
import com.pafoid.skate.engine.ecs.components.CameraComponent
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.ecs.systems.AudioSystem
import com.pafoid.skate.engine.ecs.systems.CameraManager
import com.pafoid.skate.engine.getComponent
import io.mockk.every
import io.mockk.mockk
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.io.File
import kotlin.io.path.createTempDirectory

/** AUD-14/AUD-16: the sound import settings section of the Properties window, their sidecar and the default bus. */
class SoundImportPanelTest {

    private val dir = createTempDirectory("aud14-editor").toFile()
    private val sound = File(dir, "theme.ogg").apply { writeBytes(ByteArray(1)) }

    @AfterEach
    fun tearDown() {
        dir.deleteRecursively()
    }

    private fun panel(history: UndoRedoManager, registry: AssetRegistry?) =
        SoundImportPanel(mockk(relaxed = true), history::executeCommand) { file, value -> SaveSoundImportSettingsCommand(file, value, registry) }

    private fun strings(locale: String) = StringManager(mockk(relaxed = true), "en").apply {
        loadStrings(Assets.Strings.EDITOR_STRINGS)
        if (locale != "en") setLocale(locale)
    }

    private var lastStamp = 0L

    /**
     * Moves the sidecar's timestamp on, as the time between two clicks does; the play-time cache keys on it. Always
     * past the last stamp: two writes in the same millisecond would otherwise get the same one and hit the cache.
     */
    private fun later() {
        val sidecar = AssetMeta.sidecarOf(sound)
        if (!sidecar.exists()) return
        lastStamp = maxOf(sidecar.lastModified(), lastStamp) + 2_000
        sidecar.setLastModified(lastStamp)
    }

    @Test
    fun `Apply loops the region on the next play and undo and redo take it out and back from Command History`() {
        // The editor path: select the sound in the Project window, set loop points, press Apply, play; then Ctrl+Z, Ctrl+Y.
        val al = FakeAudioBackend().apply { bufferInfo[BUFFER] = BufferInfo(sampleRate = 100, frames = 1000) }
        val logger = mockk<LoggerService>(relaxed = true)
        val cameraManager = mockk<CameraManager>(relaxed = true).also {
            every { it.camera } returns CameraComponent()
            every { it.transform } returns Transform()
        }
        val assets = mockk<AssetsManager>(relaxed = true).also {
            every { it.getSound(any()) } answers { SoundBuffer(firstArg()).apply { bufferId = BUFFER } }
        }
        val scene = Scene("aud16").apply { isRunning = true }
        val system = AudioSystem(AudioEngine(logger, al.backend), logger, assets, cameraManager).also { it.init(scene) }
        val ac = AudioComponent(sound.path, is3D = false, loops = true, streamMode = StreamMode.NEVER)
        scene.addChild(GameObject("Speaker").addComponent(Transform()).addComponent(ac))
        fun replay() {
            ac.stopPlayback(); system.update(1f / 60f); ac.play(); system.update(1f / 60f)
        }

        val history = UndoRedoManager(EventSystem(), LoggerService())
        val panel = panel(history, AssetRegistry(dir))
        panel.editing.show(sound, readSoundImportSettings(sound))
        panel.editing.value = SoundImportSettings(StreamMode.NEVER, BusId.MUSIC, loopStart = 2f, loopEnd = 5f)
        assertTrue(panel.apply(sound))
        assertFalse(panel.editing.dirty)
        assertEquals(1, history.getUndoCount())
        assertEquals("command.SaveSoundImportSettingsCommand", CommandNames.key(history.getUndoHistory().single()))
        val guid = AssetMeta.read(sound)!!.guid
        system.update(1f / 60f)
        assertEquals(200L to 500L, al.loopPoints[BUFFER], "the next play loops the region")

        history.undo()
        later()
        assertEquals(SoundImportSettings(), readSoundImportSettings(sound))
        assertEquals(guid, AssetMeta.read(sound)!!.guid, "the GUID made on the first Apply stays")
        replay()
        assertEquals(0L to 1000L, al.loopPoints[BUFFER], "the whole sound loops again")

        history.redo()
        later()
        assertEquals(BusId.MUSIC, readSoundImportSettings(sound).defaultBus)
        replay()
        assertEquals(200L to 500L, al.loopPoints[BUFFER])
    }

    @Test
    fun `the command name is translated in English and French`() {
        val command = SaveSoundImportSettingsCommand(sound, SoundImportSettings(), null)
        assertEquals("Sound Import Settings", CommandNames.displayName(command, strings("en")))
        assertEquals("Réglages d'import du son", CommandNames.displayName(command, strings("fr")))
    }

    @Test
    fun `Apply without a project saves nothing, keeps no history and keeps the edit`() {
        val history = UndoRedoManager(EventSystem(), LoggerService())
        val panel = panel(history, null)
        panel.editing.show(sound, SoundImportSettings())
        panel.editing.value = SoundImportSettings(loopStart = 1f)
        assertFalse(panel.apply(sound))
        assertEquals(0, history.getUndoCount())
        assertTrue(panel.editing.dirty)
        assertNull(AssetMeta.read(sound))
    }

    @Test
    fun `Apply saves the cleaned-up value`() {
        val panel = panel(UndoRedoManager(EventSystem(), LoggerService()), AssetRegistry(dir))
        panel.editing.show(sound, SoundImportSettings())
        panel.editing.value = SoundImportSettings(loopStart = 4f, loopEnd = 3f)
        assertTrue(panel.apply(sound))
        assertEquals(SoundImportSettings(loopStart = 4f), readSoundImportSettings(sound))
        assertEquals("sound", AssetMeta.read(sound)!!.importer)
    }

    @Test
    fun `the panel handles sound files only`() {
        val panel = panel(UndoRedoManager(EventSystem(), LoggerService()), null)
        assertTrue(panel.handles(sound))
        assertFalse(panel.handles(File(dir, "a.png")))
        assertFalse(panel.handles(AssetMeta.sidecarOf(sound)))
    }

    @Test
    fun `the draft keeps edits until applied or reverted and reloads for another file`() {
        val draft = SoundSettingsDraft()
        val stored = SoundImportSettings(defaultBus = BusId.UI)
        draft.show(sound, stored)
        draft.value = stored.copy(loopStart = 3f)
        assertTrue(draft.dirty)
        draft.show(sound, SoundImportSettings()) // a sidecar change does not overwrite an edit in progress
        assertEquals(3f, draft.value.loopStart)
        draft.revert()
        assertEquals(stored, draft.value)

        draft.value = stored.copy(loopEnd = 9f)
        draft.applied()
        assertFalse(draft.dirty)

        draft.show(File(dir, "other.wav"), SoundImportSettings())
        assertEquals(SoundImportSettings(), draft.value)
    }

    @Test
    fun `a dropped sound brings its default bus and undo restores the old one`() {
        val ac = AudioComponent("old.wav", bus = BusId.SFX)
        val go = GameObject("Speaker").addComponent(ac)
        val command = AddAudioComponentCommand(go, sound.path, BusId.MUSIC)
        command.execute()
        assertEquals(BusId.MUSIC, ac.bus)
        assertEquals(sound.path, ac.soundFilePath)
        command.undo()
        assertEquals(BusId.SFX, ac.bus)
        assertEquals("old.wav", ac.soundFilePath)
    }

    @Test
    fun `a sound without a default bus keeps the component's bus`() {
        val go = GameObject("Speaker").addComponent(AudioComponent("old.wav", bus = BusId.UI))
        AddAudioComponentCommand(go, sound.path, null).execute()
        assertEquals(BusId.UI, go.getComponent<AudioComponent>()!!.bus)
    }

    private companion object {
        const val BUFFER = 22
    }
}
