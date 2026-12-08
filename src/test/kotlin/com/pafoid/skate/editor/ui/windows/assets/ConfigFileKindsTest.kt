package com.pafoid.skate.editor.ui.windows.assets

import com.pafoid.skate.engine.assets.serialization.engineJson
import com.pafoid.skate.engine.gameplay.appearance.SkeletonConfig
import com.pafoid.skate.engine.input.ActionBinding
import com.pafoid.skate.engine.input.ProjectAction
import com.pafoid.skate.engine.input.ProjectActionSet
import com.pafoid.skate.engine.input.ProjectContext
import com.pafoid.skate.game.samples.FeatureShowcase
import kotlinx.serialization.json.JsonPrimitive
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.File

/** GPL-44: skeleton configs and action sets open in the config-file inspector, and an edit saves a loadable file. */
class ConfigFileKindsTest {

    private val skeletonFile = File("Assets/Data/humanoid.skeleton.json")
    private val actionsFile = File("Assets/Data/input.actions.json")

    @Test
    fun `skeleton configs and action sets are config files, with their own hint`() {
        assertEquals(ConfigFileKind.SKELETON, ConfigFileKind.of(skeletonFile))
        assertEquals(ConfigFileKind.ACTIONS, ConfigFileKind.of(File("My.Actions.JSON")))
        assertEquals(ConfigFileKind.CHARACTER, ConfigFileKind.of(File("skater.character.json")))
        assertTrue(ConfigFileDraft.handles(skeletonFile))
        assertTrue(ConfigFileDraft.handles(actionsFile))
        assertNull(ConfigFileKind.of(File("strings.json")))
        assertFalse(ConfigFileDraft.handles(File("skeleton.json")), "only the suffix counts")
        assertEquals("lbl.config.applies_on_play", ConfigFileKind.SKELETON.hintKey)
        assertEquals("lbl.config.actions_reload", ConfigFileKind.ACTIONS.hintKey)
    }

    @Test
    fun `a skeleton config's sockets are labelled by name and its slots by id, and an edit loads back`() {
        val text = engineJson.encodeToString(SkeletonConfig.serializer(), SkeletonConfig.HUMANOID)
        val draft = ConfigFileDraft().apply { show(skeletonFile, text) }
        val headBone = draft.fields.single { it.path == "sockets.0.bone" }
        assertEquals("sockets", headBone.section)
        assertEquals("head › bone", headBone.label)
        val hatSocket = draft.fields.single { it.path == "slots.0.socket" }
        assertEquals("HEAD › socket", hatSocket.label, "slots have an id, not a name")

        draft.set("slots.0.socket", JsonPrimitive("eyes"))
        val edited = engineJson.decodeFromString(SkeletonConfig.serializer(), draft.text())
        assertEquals("eyes", edited.slot("HEAD")!!.socket)
        assertEquals(SkeletonConfig.HUMANOID.sockets, edited.sockets, "untouched values kept")
    }

    @Test
    fun `an action set's actions are labelled by name, else id, and an edit loads back`() {
        val set = ProjectActionSet(
            contexts = listOf(ProjectContext("menu", "Menu", priority = 2)),
            actions = listOf(
                ProjectAction("dance", "Dance", defaults = listOf(ActionBinding.Key('G'.code))),
                ProjectAction("wave"),
            ),
        )
        val draft = ConfigFileDraft().apply { show(actionsFile, set.toJson()) }
        assertEquals("Dance › category", draft.fields.single { it.path == "actions.0.category" }.label)
        assertEquals("wave › category", draft.fields.single { it.path == "actions.1.category" }.label, "a blank name: the id")

        draft.set("actions.0.category", JsonPrimitive("Fun"))
        draft.set("contexts.0.priority", ConfigField.number(5.0))
        val edited = ProjectActionSet.fromJson(draft.text())
        assertEquals("Fun", edited.action("dance")!!.category)
        assertEquals(5, edited.context("menu")!!.priority)
        assertEquals(set.action("dance")!!.defaults, edited.action("dance")!!.defaults, "bindings kept")
    }

    @Test
    fun `the feature showcase writes a skeleton config to open, once`(@TempDir assets: File) {
        FeatureShowcase.writeSkeletonConfig(assets)
        val file = File(assets, FeatureShowcase.SKELETON_CONFIG_FILE)
        assertTrue(ConfigFileDraft.handles(file))
        assertEquals(SkeletonConfig.HUMANOID, engineJson.decodeFromString(SkeletonConfig.serializer(), file.readText()))

        file.writeText("{}")
        FeatureShowcase.writeSkeletonConfig(assets)
        assertEquals("{}", file.readText(), "the project's own copy is kept")
    }
}
