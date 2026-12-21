package com.pafoid.skate.editor.operations

import com.pafoid.skate.editor.commands.project.EditQuestsCommand
import com.pafoid.skate.editor.commands.project.QuestStateCommand
import com.pafoid.skate.engine.assets.project.AssetFolder
import com.pafoid.skate.engine.assets.project.ProjectLayout
import com.pafoid.skate.engine.gameplay.quests.QuestDefinition
import com.pafoid.skate.engine.gameplay.quests.QuestService
import com.pafoid.skate.engine.gameplay.quests.QuestSet
import com.pafoid.skate.engine.gameplay.quests.QuestState
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.add
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import java.io.File

/**
 * The game's quests (`Assets/Data/game.quests`, one per game): their definitions and, while the engine runs them,
 * their state and objective progress. The Quests window runs these too.
 */
object QuestOps {
    const val FILE_NAME = "game.quests"

    private val questParam =
        OpParam("quest", OpParamType.STRING, required = true, doc = "Quest id, as quests.list shows it")
    private val objectiveParam =
        OpParam("objective", OpParamType.STRING, required = true, doc = "Objective id of the quest")

    data class ObjectiveArgs(val quest: String, val objective: String)

    fun file(session: EditorSession): File =
        File(ProjectLayout.assetsDir(session.project.getProjectDirectory()), "${AssetFolder.DATA.dirName}/$FILE_NAME")

    private data class Loaded(val file: File, val stamp: Long, val length: Long, val set: QuestSet)

    private var loaded: Loaded? = null

    private val setJson = Json { ignoreUnknownKeys = true }

    fun load(session: EditorSession): QuestSet {
        val file = file(session)
        if (!file.isFile) return QuestSet()
        val cached = loaded?.takeIf {
            it.file == file && it.stamp == file.lastModified() && it.length == file.length()
        }
        return cached?.set ?: decode(file).also { loaded = Loaded(file, file.lastModified(), file.length(), it) }
    }

    private fun decode(file: File): QuestSet = try {
        QuestSet.decode(file.readText())
    } catch (e: SerializationException) {
        throw OpFailure("${file.name} is not a valid quest set: ${e.message}").apply { initCause(e) }
    }

    /** The service holding [load]'s definitions, so state operations work before any run defined them. */
    fun service(session: EditorSession): QuestService {
        val quests = session.engine.quests
        val set = load(session)
        if (quests.all != set.quests) quests.define(set)
        return quests
    }

    private fun known(quests: QuestService, id: String): QuestDefinition =
        quests.all.firstOrNull { it.id == id }
            ?: throw OpFailure(
                "Quest '$id' is not defined (defined: ${quests.all.joinToString { it.id }.ifEmpty { "none" }})",
            )

    private fun describe(quests: QuestService, quest: QuestDefinition) = buildJsonObject {
        put("id", quest.id)
        put("title", quest.titleKey)
        put("state", quests.state(quest.id).name)
        put("ordered", quest.ordered)
        put("autoStart", quest.autoStart)
        put("hidden", quest.hidden)
        putJsonArray("requires") { quest.requires.forEach { add(it) } }
        putJsonArray("objectives") {
            quest.objectives.forEach {
                add(buildJsonObject {
                    put("id", it.id)
                    put("goal", it.goal)
                    put("progress", quests.progress(quest.id, it.id))
                    put("done", quests.isObjectiveDone(quest.id, it.id))
                    put("optional", it.optional)
                    it.stat?.let { stat -> put("stat", stat) }
                })
            }
        }
    }

    val list = object : Operation<Unit>(
        "quests.list",
        "The game's quests with their state (LOCKED|AVAILABLE|ACTIVE|COMPLETED|FAILED) and objective progress",
        OpKind.QUERY,
    ) {
        override fun parse(args: OpArgs) = Unit

        override fun run(session: EditorSession, args: Unit): OpResult {
            val quests = service(session)
            return OpResult.Ok(buildJsonObject {
                put("file", file(session).name)
                putJsonArray("quests") { quests.all.forEach { add(describe(quests, it)) } }
            })
        }
    }

    val define = object : Operation<JsonElement>(
        "quests.define",
        "Replaces the game's quest definitions with a whole quest set ({\"quests\": [...]}, as the .quests file " +
            "holds it) and writes the file; refused when invalid; one undo step",
        OpKind.EDIT,
        listOf(OpParam("set", OpParamType.JSON, required = true, doc = "The whole quest set")),
    ) {
        override fun parse(args: OpArgs) = args.json("set") ?: throw OpFailure("Missing 'set'")

        override fun run(session: EditorSession, args: JsonElement): OpResult {
            val set = try {
                setJson.decodeFromJsonElement(QuestSet.serializer(), args)
            } catch (e: IllegalArgumentException) {
                throw OpFailure("'set' is not a valid quest set: ${e.message}").apply { initCause(e) }
            }
            return replace(session, set)
        }
    }

    /** One edit of the definitions; the window calls it through [define]. */
    fun replace(session: EditorSession, set: QuestSet): OpResult {
        val problems = set.validate()
        if (problems.isNotEmpty()) throw OpFailure("Invalid quests: ${problems.joinToString("; ")}")
        val before = load(session)
        val command = EditQuestsCommand(file(session), session.engine.quests, before, set)
        return session.edit(command.takeUnless { it.isNoOp })
    }

    val start = object : Operation<String>(
        "quests.start", "Starts an available quest; one undo step", OpKind.EDIT, listOf(questParam),
    ) {
        override fun parse(args: OpArgs) = args.string("quest")

        override fun run(session: EditorSession, args: String): OpResult {
            val quests = service(session)
            known(quests, args)
            val state = quests.state(args)
            if (state != QuestState.AVAILABLE) {
                throw OpFailure("Quest '$args' is $state: only an AVAILABLE quest starts")
            }
            return session.edit(QuestStateCommand(quests, args) { it.start(args) })
        }
    }

    val complete = object : Operation<ObjectiveArgs>(
        "quests.complete",
        "Completes an objective of an active quest; the quest completes with its last required objective; " +
            "one undo step",
        OpKind.EDIT, listOf(questParam, objectiveParam),
    ) {
        override fun parse(args: OpArgs) = ObjectiveArgs(args.string("quest"), args.string("objective"))

        override fun run(session: EditorSession, args: ObjectiveArgs): OpResult {
            val quests = service(session)
            val quest = known(quests, args.quest)
            if (quest.objectives.none { it.id == args.objective }) {
                throw OpFailure("Quest '${args.quest}' has no objective '${args.objective}'")
            }
            val state = quests.state(args.quest)
            if (state != QuestState.ACTIVE) {
                throw OpFailure("Quest '${args.quest}' is $state: only an ACTIVE quest takes progress")
            }
            if (quests.isObjectiveDone(args.quest, args.objective)) return edited(false)
            return session.edit(QuestStateCommand(quests, args.quest) { it.complete(args.quest, args.objective) })
        }
    }

    val fail = object : Operation<String>(
        "quests.fail", "Fails an active quest; one undo step", OpKind.EDIT, listOf(questParam),
    ) {
        override fun parse(args: OpArgs) = args.string("quest")

        override fun run(session: EditorSession, args: String): OpResult {
            val quests = service(session)
            known(quests, args)
            val state = quests.state(args)
            if (state != QuestState.ACTIVE) throw OpFailure("Quest '$args' is $state: only an ACTIVE quest fails")
            return session.edit(QuestStateCommand(quests, args) { it.fail(args) })
        }
    }

    val reset = object : Operation<String?>(
        "quests.reset",
        "Clears the state and progress of a quest, or of every quest when no id is given; one undo step",
        OpKind.EDIT,
        listOf(questParam.copy(required = false, doc = "Quest id; omit to reset all")),
    ) {
        override fun parse(args: OpArgs) = args.optString("quest")

        override fun run(session: EditorSession, args: String?): OpResult {
            val quests = service(session)
            args?.let { known(quests, it) }
            return session.edit(QuestStateCommand(quests, args ?: "*") { it.reset(args) })
        }
    }

    val all: List<Operation<*>> = listOf(list, define, start, complete, fail, reset)
}
