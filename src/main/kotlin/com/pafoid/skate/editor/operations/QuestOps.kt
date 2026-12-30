package com.pafoid.skate.editor.operations

import com.pafoid.skate.editor.commands.project.EditQuestsCommand
import com.pafoid.skate.editor.commands.project.IdChange
import com.pafoid.skate.editor.commands.project.QuestStateCommand
import com.pafoid.skate.engine.gameplay.quests.QuestDefinition
import com.pafoid.skate.engine.gameplay.quests.QuestService
import com.pafoid.skate.engine.gameplay.quests.QuestSet
import com.pafoid.skate.engine.gameplay.quests.QuestState
import kotlinx.serialization.json.add
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import java.io.File

object QuestOps {
    private val questParam =
        OpParam("quest", OpParamType.STRING, required = true, doc = "Quest id, as quests.list shows it")
    private val objectiveParam =
        OpParam("objective", OpParamType.STRING, required = true, doc = "Objective id of the quest")

    data class ObjectiveArgs(val quest: String, val objective: String)

    fun file(session: EditorSession): File = QuestSetFile.of(session)

    fun service(session: EditorSession): QuestService {
        val quests = session.engine.quests
        val set = QuestSetFile.loadValid(file(session))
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
        putJsonArray("rewards") {
            quest.rewards.forEach {
                add(buildJsonObject {
                    put("kind", it.kind)
                    put("id", it.id)
                    put("amount", it.amount)
                })
            }
        }
    }

    val list = object : Operation<Unit>(
        "quests.list",
        "The game's quests with their state (LOCKED|AVAILABLE|ACTIVE|COMPLETED|FAILED), objective progress and rewards",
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

    val define = definitionSetOperation(
        "quests.define",
        "Replaces the game's quest definitions with a whole quest set ({\"quests\": [...]}, as the .quests file " +
            "holds it) and writes the file; refused when invalid; one undo step",
        "quest set",
        QuestSet.serializer(),
        QuestOps::replace,
    )

    fun replace(session: EditorSession, set: QuestSet): OpResult {
        val problems = set.validate()
        if (problems.isNotEmpty()) throw OpFailure("Invalid quests: ${problems.joinToString("; ")}")
        val file = file(session)
        val command = EditQuestsCommand(file, session.engine.quests, QuestSetFile.load(file).set, set)
        return session.edit(command.takeUnless { it.isNoOp })
    }

    data class RenameArgs(val quest: String, val id: String, val objective: String? = null)

    val rename = object : Operation<RenameArgs>(
        "quests.rename",
        "Changes the id of a quest, or of one of its objectives, and the quests and skills that require it. " +
            "${DefinitionRename.SCRIPTS_DOC}; one undo step",
        OpKind.EDIT,
        listOf(
            questParam,
            DefinitionRename.newIdParam,
            objectiveParam.copy(required = false, doc = "Objective id; omit to rename the quest"),
        ),
    ) {
        override fun parse(args: OpArgs) =
            RenameArgs(args.string("quest"), args.string("id"), args.optString("objective"))

        override fun run(session: EditorSession, args: RenameArgs): OpResult {
            val file = file(session)
            val before = QuestSetFile.loadValid(file)
            val quest = known(service(session), args.quest)
            if (args.objective != null) {
                val change = IdChange(args.objective, args.id)
                val after = QuestSet(before.quests.map { if (it.id == quest.id) it.withObjective(change) else it })
                return DefinitionRename("Objective", change, quest.objectives.map { it.id })
                    .run(session, listOf(QuestSetFile.change(file, before, after, session.engine.quests::define)))
            }
            val change = IdChange(args.quest, args.id)
            val after = QuestSet(
                before.quests.map { it.copy(id = change.of(it.id), requires = change.of(it.requires)) },
            )
            val skillFile = SkillSetFile.of(session)
            val skills = SkillSetFile.load(skillFile).set
            val skillsAfter = skills.copy(
                skills = skills.skills.map { it.copy(requiresQuests = change.of(it.requiresQuests)) },
            )
            return DefinitionRename("Quest", change, before.quests.map { it.id }).run(
                session,
                listOf(
                    QuestSetFile.change(file, before, after, session.engine.quests::define),
                    SkillSetFile.change(skillFile, skills, skillsAfter, session.engine.skills::define),
                ),
            )
        }

        private fun QuestDefinition.withObjective(change: IdChange) =
            copy(objectives = objectives.map { it.copy(id = change.of(it.id)) })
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

    val all: List<Operation<*>> = listOf(list, define, rename, start, complete, fail, reset)
}
