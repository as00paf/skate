package com.pafoid.skate.editor.ui.windows

import com.pafoid.skate.editor.commands.objects.AddAudioComponentCommand
import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.assets.AssetMeta
import com.pafoid.skate.engine.assets.AssetRegistry
import com.pafoid.skate.engine.audio.BusId
import com.pafoid.skate.engine.audio.SoundImportSettings
import com.pafoid.skate.engine.audio.StreamMode
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.components.AudioComponent
import com.pafoid.skate.engine.getComponent
import io.mockk.mockk
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.io.File
import kotlin.io.path.createTempDirectory

/** AUD-14: the sound import settings section of the Properties window, their sidecar and the default bus. */
class SoundImportPanelTest {

    private val dir = createTempDirectory("aud14-editor").toFile()
    private val sound = File(dir, "theme.ogg").apply { writeBytes(ByteArray(1)) }

    @AfterEach
    fun tearDown() {
        dir.deleteRecursively()
    }

    @Test
    fun `saving creates the sidecar with a guid and the settings read back`() {
        val value = SoundImportSettings(StreamMode.ALWAYS, BusId.MUSIC, 2f, 30f)
        assertTrue(saveSoundImportSettings(AssetRegistry(dir), sound, value))
        val meta = AssetMeta.read(sound)!!
        assertEquals("sound", meta.importer)
        assertEquals(value, SoundImportSettings.read(sound))
    }

    @Test
    fun `saving again keeps the guid`() {
        val registry = AssetRegistry(dir)
        saveSoundImportSettings(registry, sound, SoundImportSettings(loopStart = 1f))
        val guid = AssetMeta.read(sound)!!.guid
        saveSoundImportSettings(registry, sound, SoundImportSettings(loopStart = 2f))
        assertEquals(guid, AssetMeta.read(sound)!!.guid)
        assertEquals(2f, SoundImportSettings.read(sound).loopStart)
    }

    @Test
    fun `nothing is saved without a project`() {
        assertFalse(saveSoundImportSettings(null, sound, SoundImportSettings(loopStart = 1f)))
        assertNull(AssetMeta.read(sound))
    }

    @Test
    fun `the panel handles sound files only`() {
        val panel = SoundImportPanel(mockk(relaxed = true)) { _, _ -> true }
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
}
