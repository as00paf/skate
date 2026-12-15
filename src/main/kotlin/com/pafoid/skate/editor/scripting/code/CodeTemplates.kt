package com.pafoid.skate.editor.scripting.code

import com.pafoid.skate.editor.scripting.ScriptSyntax
import com.pafoid.skate.engine.scripting.modules.CODE_DIR
import java.io.File

/** What *New > Code file* creates in the project's `Code/` folder. */
enum class CodeFileKind(val labelKey: String, val icon: String) {
    MODULE("context.project.new_code.module", ""),
    COMPONENT("context.project.new_code.component", ""),
    SYSTEM("context.project.new_code.system", ""),
}

/**
 * Templates for the project's game code. Each one compiles as it is. The first code file of a project also gets the
 * module (`Code/Game.kt`), which registers that file's component or installs its system, so it works right away.
 */
object CodeTemplates {
    const val EXTENSION = "kt"
    const val PACKAGE = "game"
    const val MODULE_NAME = "Game"

    private val identifier = Regex("[A-Za-z_][A-Za-z0-9_]*")
    private val moduleDeclaration = Regex("""\b(object|class)\s+\w+[^{]*:\s*[^{]*\bGameModule\b""")

    /** The class name typed by the user ([input] may end with `.kt`), or null when it is not a Kotlin class name. */
    fun className(input: String): String? {
        val base = input.trim().removeSuffix(".$EXTENSION")
        if (!base.matches(identifier) || base in ScriptSyntax.KEYWORDS) return null
        return base.replaceFirstChar(Char::uppercaseChar)
    }

    fun template(kind: CodeFileKind, name: String, registered: String? = null): String = when (kind) {
        CodeFileKind.MODULE -> module(name, registered)
        CodeFileKind.COMPONENT -> component(name)
        CodeFileKind.SYSTEM -> system(name)
    }

    /** True when a `.kt` file under [codeDir] already declares a `GameModule` (a project has only one). */
    fun hasModule(codeDir: File): Boolean = kotlinFiles(codeDir).any { moduleDeclaration.containsMatchIn(it.readText()) }

    /** True when [file] is in the project's `Code/` folder (or below it). */
    fun isCodeFile(file: File, projectDir: File?): Boolean {
        projectDir ?: return false
        val code = File(projectDir, CODE_DIR).absoluteFile.normalize()
        return file.absoluteFile.normalize().toPath().startsWith(code.toPath())
    }

    sealed interface Plan {
        /** Files to write, in order; the last one is the one the user asked for (it opens in the script editor). */
        data class Write(val files: List<Pair<File, String>>) : Plan
        data class Refused(val reasonKey: String) : Plan
    }

    /**
     * What creating a [kind] file named [input] in [directory] (inside [codeDir]) writes. A second module is refused,
     * an existing file is never overwritten, and the project's first component or system also gets the module.
     */
    fun plan(codeDir: File, directory: File, kind: CodeFileKind, input: String): Plan {
        val name = className(input) ?: return Plan.Refused("error.new_code.invalid_name")
        val file = File(directory, "$name.$EXTENSION")
        if (file.exists()) return Plan.Refused("error.new_code.exists")
        val hasModule = hasModule(codeDir)
        if (kind == CodeFileKind.MODULE && hasModule) return Plan.Refused("error.new_code.module_exists")
        val files = mutableListOf<Pair<File, String>>()
        if (kind != CodeFileKind.MODULE && !hasModule) {
            val module = File(codeDir, "$MODULE_NAME.$EXTENSION")
            if (module.exists() || name == MODULE_NAME) return Plan.Refused("error.new_code.exists")
            files += module to module(MODULE_NAME, registration(kind, name))
        }
        files += file to template(kind, name)
        return Plan.Write(files)
    }

    private fun kotlinFiles(codeDir: File): Sequence<File> =
        if (codeDir.isDirectory) codeDir.walkTopDown().filter { it.isFile && it.extension == EXTENSION } else emptySequence()

    private fun registration(kind: CodeFileKind, name: String): String? = when (kind) {
        CodeFileKind.COMPONENT -> "hooks.component { $name() }"
        CodeFileKind.SYSTEM -> "hooks.system($name())"
        CodeFileKind.MODULE -> null
    }

    private fun module(name: String, registered: String?): String {
        val register = if (registered?.startsWith("hooks.component") == true) registered else "// hooks.component { MyComponent() }"
        val install = if (registered?.startsWith("hooks.system") == true) registered else "// hooks.system(MySystem())"
        return """
            |package $PACKAGE
            |
            |import com.pafoid.skate.engine.core.Engine
            |import com.pafoid.skate.engine.modules.EngineHooks
            |import com.pafoid.skate.engine.modules.GameHooks
            |import com.pafoid.skate.engine.modules.GameModule
            |import com.pafoid.skate.engine.modules.component
            |
            |/**
            | * The game's code. A project has one module: it registers the components the scenes save (edit mode and Play)
            | * and installs the systems that run during Play. Saving any file in Code/ reloads it.
            | */
            |object $name : GameModule {
            |    override fun register(hooks: GameHooks) {
            |        $register
            |    }
            |
            |    override fun install(engine: Engine, hooks: EngineHooks) {
            |        $install
            |    }
            |}
            |""".trimMargin()
    }

    private fun component(name: String): String = """
        |package $PACKAGE
        |
        |import com.pafoid.skate.engine.ecs.components.Component
        |import kotlinx.serialization.Serializable
        |
        |/**
        | * Saved with the scene and edited in the inspector. Register it in the module:
        | * `hooks.component { $name() }`. Every `var` with a default value is a saved field.
        | */
        |@Serializable
        |class $name(
        |    var speed: Float = 1f,
        |) : Component()
        |""".trimMargin()

    private fun system(name: String): String = """
        |package $PACKAGE
        |
        |import com.pafoid.skate.engine.ecs.components.Transform
        |import com.pafoid.skate.engine.ecs.systems.System
        |
        |/**
        | * Runs every frame during Play (never in edit mode). Install it in the module: `hooks.system($name())`.
        | */
        |class $name : System() {
        |    private val objects = query(Transform::class)
        |
        |    override fun update(dt: Float) {
        |        objects.forEach { gameObject ->
        |            // gameObject.getComponent<Transform>()?.rotation?.y += 90f * dt
        |        }
        |    }
        |}
        |""".trimMargin()
}
