package com.pafoid.skate.editor.imgui.components

import com.pafoid.skate.editor.automation.UiItem
import com.pafoid.skate.editor.automation.UiProbe
import com.pafoid.skate.editor.imgui.ImGuiTestHarness
import com.pafoid.skate.editor.imgui.MImGui
import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.assets.Assets
import com.pafoid.skate.engine.assets.data.models.animations.Bone
import com.pafoid.skate.engine.assets.data.models.animations.Skeleton
import com.pafoid.skate.engine.assets.data.models.animations.SkeletonPose
import com.pafoid.skate.engine.assets.project.AssetPaths
import com.pafoid.skate.engine.core.Engine
import com.pafoid.skate.engine.core.LoggerService
import com.pafoid.skate.engine.core.StringManager
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.components.Component
import com.pafoid.skate.engine.ecs.components.ComponentRegistry
import com.pafoid.skate.engine.ecs.components.SceneComponent
import com.pafoid.skate.engine.ecs.components.SkeletonComponent
import com.pafoid.skate.engine.ecs.systems.InputSystem
import io.mockk.every
import io.mockk.mockk
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.extension.RegisterExtension
import kotlin.reflect.KClass

class ComponentInspectorFieldsTest {

    @JvmField
    @RegisterExtension
    val imGuiContext = ImGuiTestHarness.PerTest(1600f, 4000f, themes = false)

    private val logged = mutableListOf<String>()
    private val errors = LoggerService().apply {
        consoleSink = { text, level -> if (level == LoggerService.LogLevel.ERROR) logged += text }
    }
    private val strings = StringManager(errors, "en").apply { check(loadStrings(Assets.Strings.EDITOR_STRINGS)) }
    private val engine = mockk<Engine>(relaxed = true) {
        every { stringManager } returns strings
        every { logger } returns errors
        every { systemManager.systems } returns listOf(InputSystem(mockk(relaxed = true), mockk(relaxed = true)))
        every { assetsManager.paths } returns AssetPaths()
    }

    @AfterEach
    fun teardown() {
        UiProbe.active = false
        MImGui.strings = null
    }

    private fun build(entry: ComponentRegistry.Entry<*>): Component = when (entry.type) {
        SkeletonComponent::class -> SkeletonComponent(SkeletonPose(Skeleton(Bone(0, "root"), 1)))
        else -> checkNotNull(entry.create) { "${entry.type.simpleName} has no factory" }()
    }

    private fun drawn(component: Component): List<UiItem> {
        val holder = if (component is SceneComponent) Scene("scene") else GameObject("object")
        @Suppress("UNCHECKED_CAST")
        holder.addComponent(component::class as KClass<Component>, component)
        repeat(2) {
            ImGuiTestHarness.windowFrame("Properties", 0f, 0f, width = 600f, height = 3900f) { component.imgui(engine) }
            UiProbe.endFrame()
        }
        return UiProbe.lastFrame
    }

    private fun unsavedFields(type: Class<*>): Set<String> {
        val saved = FieldKind.savedFields(type).map { it.name }.toSet()
        return type.declaredFields.filterNot { it.name in saved || Readouts.isReadout(it) }.map { it.name }.toSet()
    }

    @Test
    fun EveryComponent_ShowsOnlySavedFields_OnceEach_AndLogsNoError() {
        MImGui.strings = strings
        UiProbe.active = true
        val problems = mutableListOf<String>()
        var rows = 0
        for (entry in ComponentRegistry.all) {
            val name = entry.type.simpleName
            logged.clear()
            val items = drawn(build(entry))
            val keys = items.flatMap { it.node.keys }
            rows += keys.size
            val unsaved = unsavedFields(entry.type.java)
            keys.filter { it in unsaved }.forEach { problems += "$name.$it is shown but not saved" }
            items.filter { "!!" in it.node.text }.forEach { problems += "$name shows ${it.node.text}" }
            val fields = entry.type.java.declaredFields.map { it.name }.toSet()
            keys.filter { it in fields }.groupingBy { it }.eachCount().filterValues { it > 1 }
                .forEach { (field, count) -> problems += "$name shows $field $count times" }
            logged.distinct().forEach { problems += "$name logs: $it" }
        }
        assertTrue(rows > 300, "only $rows rows were seen")
        assertEquals("", problems.joinToString("\n"))
    }
}
