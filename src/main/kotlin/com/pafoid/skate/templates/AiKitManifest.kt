package com.pafoid.skate.templates

import com.pafoid.skate.editor.operations.EditorOperations
import com.pafoid.skate.editor.operations.OpKind
import com.pafoid.skate.engine.ecs.components.ComponentCategory

/** A generated file in a skill's `references/` folder: [placeholder] rendered under [title]. */
data class AiReference(val file: String, val title: String, val placeholder: String)

/**
 * [areas]: operation areas this skill documents; each area belongs to exactly one skill. [ops]: single operations of
 * another skill's area that this skill lists too. [components]: component groups of the catalog, each in one skill.
 */
data class AiSkill(
    val name: String,
    val areas: List<String> = emptyList(),
    val ops: List<String> = emptyList(),
    val components: List<ComponentCategory> = emptyList(),
    val extraReferences: List<AiReference> = emptyList(),
) {
    val folder: String get() = "${AiKit.SKILLS_DIR}/$name"

    val references: List<AiReference>
        get() = buildList {
            if (areas.isNotEmpty() || ops.isNotEmpty()) {
                add(AiReference("operations.md", "Operations", "{{ops:${(areas + ops).joinToString(",")}}}"))
            }
            if (components.isNotEmpty()) {
                add(AiReference("components.md", "Components", "{{components:${components.joinToString(",") { it.id }}}}"))
            }
            addAll(extraReferences)
        }
}

/** What an agent may do; [AiTool] maps each to the tool's own names. */
enum class AiCapability(val id: String) {
    READ("read"),
    EDIT("edit"),
    SHELL("shell"),
    MCP("mcp:skate"),

    /** The query operations and opening a project, one tool at a time: no MCP tool that changes the project. */
    MCP_READ("mcp:skate:read"),
}

/** [description] says when the main session delegates to the agent; the job and rules are in its body. */
data class AiAgent(val name: String, val description: String, val skills: List<String>, val capabilities: List<AiCapability>)

/** The AI tools that load project agents, and where and how each one reads them. */
enum class AiTool(val agentsDir: String, val agentSuffix: String) {
    CLAUDE_CODE(".claude/agents", ".md"),
    COPILOT(".github/agents", ".agent.md");

    fun tools(capabilities: List<AiCapability>): List<String> = capabilities.flatMap { capability ->
        when (this) {
            CLAUDE_CODE -> when (capability) {
                AiCapability.READ -> listOf("Read", "Grep", "Glob")
                AiCapability.EDIT -> listOf("Edit", "Write")
                AiCapability.SHELL -> listOf("Bash")
                AiCapability.MCP -> listOf("mcp__${AiKit.MCP_SERVER}__*")
                AiCapability.MCP_READ -> AiKitManifest.readOnlyTools.map { "mcp__${AiKit.MCP_SERVER}__$it" }
            }
            COPILOT -> when (capability) {
                AiCapability.READ -> listOf("read", "search")
                AiCapability.EDIT -> listOf("edit")
                AiCapability.SHELL -> listOf("execute")
                AiCapability.MCP -> listOf("${AiKit.MCP_SERVER}/*")
                AiCapability.MCP_READ -> AiKitManifest.readOnlyTools.map { "${AiKit.MCP_SERVER}/$it" }
            }
        }
    }.distinct()
}

object AiKitManifest {
    /** The MCP server's own tools that change nothing in the project (`tools/mcp` checks the names). */
    val readOnlySessionTools = listOf("project_open", "project_close")

    val readOnlyTools: List<String>
        get() = readOnlySessionTools + EditorOperations.all.filter { it.kind == OpKind.QUERY }.map { it.toolName }.sorted()

    val skills: List<AiSkill> = listOf(
        AiSkill(
            "skate-project",
            areas = listOf("project", "asset", "file", "input", "achievements", "cache"),
            components = listOf(ComponentCategory.INPUT),
            extraReferences = listOf(AiReference("templates.md", "Project templates", "{{templates}}")),
        ),
        AiSkill(
            "skate-scenes",
            areas = listOf(
                "scene", "entity", "component", "prefab", "environment", "terrain", "water", "material", "postprocess",
                "render", "navigation", "editor", "stats", "quests", "skills", "currency", "shop", "weapon",
            ),
            components = listOf(
                ComponentCategory.GENERAL, ComponentCategory.RENDERING, ComponentCategory.LIGHTING, ComponentCategory.CAMERA,
                ComponentCategory.GAMEPLAY, ComponentCategory.SCENE,
            ),
        ),
        AiSkill(
            "skate-scripting",
            areas = listOf("script", "code"),
            components = listOf(ComponentCategory.SCRIPTING),
            extraReferences = listOf(AiReference("script-api.md", "Script API", "{{scriptApi}}")),
        ),
        AiSkill(
            "skate-operations",
            areas = listOf("operations"),
            extraReferences = listOf(AiReference("operation-index.md", "Operation index", "{{opIndex}}")),
        ),
        AiSkill(
            "skate-physics",
            areas = listOf("physics", "fracture", "cloth"),
            components = listOf(ComponentCategory.PHYSICS),
        ),
        AiSkill(
            "skate-game-ui",
            ops = listOf(
                "entity.createUi", "entity.setUiRect",
                "project.setPauseMenuEntryShown", "project.setPauseMenuOptionShown",
            ),
            components = listOf(ComponentCategory.UI),
        ),
        AiSkill("skate-animation", areas = listOf("animation"), components = listOf(ComponentCategory.ANIMATION)),
        AiSkill("skate-audio", areas = listOf("audio"), ops = listOf("asset.setSoundImport"), components = listOf(ComponentCategory.AUDIO)),
        AiSkill(
            "skate-ship",
            ops = listOf(
                "project.export", "project.pack", "project.installAndroid", "project.setAndroidSettings", "project.setIcon",
                "project.setSplash", "project.setSteamSettings",
            ),
        ),
        AiSkill(
            "skate-online",
            areas = listOf("online"),
            ops = listOf("project.setNetConfig", "project.setOnlineSettings", "scene.run"),
            components = listOf(ComponentCategory.NETWORK),
        ),
        AiSkill(
            "skate-testing",
            areas = listOf("logs", "scenario", "viewport", "replay"),
            ops = listOf("project.validate", "scene.run", "scene.capture", "scene.record", "project.play"),
        ),
    )

    private val all = listOf(AiCapability.READ, AiCapability.EDIT, AiCapability.SHELL, AiCapability.MCP)

    val agents: List<AiAgent> = listOf(
        AiAgent(
            "skate-gameplay-programmer",
            "Game rules and behaviour in scripts: player and vehicle control, game modes, scoring, timers, AI opponents, saves, input actions. Delegate gameplay code to it.",
            listOf(
                "skate-scripting", "skate-scenes", "skate-physics", "skate-project", "skate-online", "skate-testing",
            ),
            all,
        ),
        AiAgent(
            "skate-level-designer",
            "Levels: terrain, track layout, obstacles, prefab placement, spawn points, checkpoints, lighting and environment, navigation bake. Delegate level building to it; it changes scenes only through operations.",
            listOf("skate-scenes", "skate-operations", "skate-physics", "skate-testing"),
            listOf(AiCapability.READ, AiCapability.SHELL, AiCapability.MCP),
        ),
        AiAgent(
            "skate-ui-designer",
            "HUD, menus, pause menu, results screens, tutorial prompts, localization strings, gamepad navigation. Delegate game UI to it.",
            listOf("skate-game-ui", "skate-project", "skate-scripting", "skate-testing"),
            all,
        ),
        AiAgent(
            "skate-technical-artist",
            "Look and sound: materials, textures and import settings, shaders, post-processing, animation setup, audio buses and sources, performance budgets. Delegate visual and audio polish to it.",
            listOf("skate-scenes", "skate-animation", "skate-audio", "skate-project", "skate-testing"),
            all,
        ),
        AiAgent(
            "skate-playtester",
            "Plays the game and reports what is broken or no fun, without fixing anything. Delegate a playtest or a check of finished work to it.",
            listOf("skate-testing", "skate-operations"),
            listOf(AiCapability.READ, AiCapability.SHELL, AiCapability.MCP_READ),
        ),
        AiAgent(
            "skate-release-engineer",
            "Ships the game: exports for each target, Android APK and App Bundle, Steam settings, multiplayer server build, icons and splash. Delegate builds and releases to it.",
            listOf("skate-ship", "skate-online", "skate-project", "skate-testing"),
            listOf(AiCapability.READ, AiCapability.SHELL, AiCapability.MCP),
        ),
    )
}
