package com.pafoid.skate.editor.operations

import com.pafoid.skate.editor.commands.project.EditAchievementsCommand
import com.pafoid.skate.editor.commands.project.ResetAchievementCommand
import com.pafoid.skate.editor.commands.project.UnlockAchievementCommand
import com.pafoid.skate.engine.gameplay.achievements.AchievementDefinition
import com.pafoid.skate.engine.gameplay.achievements.AchievementService
import com.pafoid.skate.engine.gameplay.achievements.AchievementSet
import com.pafoid.skate.engine.platform.Platform
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.add
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import java.io.File

object AchievementOps {
    private val idParam =
        OpParam("id", OpParamType.STRING, required = true, doc = "Achievement id, as listed by achievements.list")

    @OptIn(ExperimentalSerializationApi::class)
    private val definitionJson = Json {
        encodeDefaults = true
        explicitNulls = false
    }

    fun file(session: EditorSession): File = AchievementSetFile.of(session)

    fun service(session: EditorSession): AchievementService {
        val set = AchievementSetFile.loadValid(file(session))
        val achievements = session.engine.achievements
        if (achievements.all != set.achievements) achievements.define(set)
        return achievements
    }

    private fun defined(achievements: AchievementService, id: String): String {
        if (achievements.all.none { it.id == id }) {
            val known = achievements.all.joinToString { it.id }.ifEmpty { "none" }
            throw OpFailure("Achievement '$id' is not defined (defined: $known)")
        }
        return id
    }

    private fun describe(achievements: AchievementService, definition: AchievementDefinition) = buildJsonObject {
        definitionJson.encodeToJsonElement(AchievementDefinition.serializer(), definition).jsonObject
            .forEach { (key, value) -> put(key, value) }
        put("progress", achievements.progress(definition.id))
        put("unlocked", achievements.isUnlocked(definition.id))
    }

    private fun warnings(session: EditorSession, achievements: List<AchievementDefinition>): List<String> =
        achievements.mapNotNull { definition ->
            definition.steamName?.takeUnless(session.project.steam::hasAchievement)?.let {
                "Achievement '${definition.id}' unlocks the Steam achievement '$it', which the project's Steam " +
                    "settings do not list"
            }
        }

    val list = object : Operation<Unit>(
        "achievements.list",
        "The game's achievements with their progress and whether each is unlocked; also the Steam achievements of " +
            "the project settings, which an achievement links to by steamName, and the platform that holds their state",
        OpKind.QUERY,
    ) {
        override fun parse(args: OpArgs) = Unit

        override fun run(session: EditorSession, args: Unit): OpResult {
            val services = Platform.services
            val achievements = service(session)
            return OpResult.Ok(buildJsonObject {
                put("file", file(session).name)
                putJsonArray("achievements") { achievements.all.forEach { add(describe(achievements, it)) } }
                put("platform", services.name)
                put("platformAvailable", services.isPlatformAvailable)
                putJsonArray("steam") {
                    session.project.steam.achievements.forEach {
                        add(buildJsonObject {
                            put("id", it.id)
                            put("note", it.note)
                            put("unlocked", services.achievements.isUnlocked(it.id))
                        })
                    }
                }
                putJsonArray("warnings") { warnings(session, achievements.all).forEach { add(it) } }
            })
        }
    }

    val define = definitionSetOperation(
        "achievements.define",
        "Replaces the game's achievement definitions with a whole achievement set ({\"achievements\": [{id, " +
            "titleKey, descriptionKey, icon, hidden, goal, stat, points, steamName}]}, as the .achievements file " +
            "holds it) and writes the file; refused when invalid; one undo step",
        "achievement set",
        AchievementSet.serializer(),
        AchievementOps::replace,
    )

    fun replace(session: EditorSession, set: AchievementSet): OpResult {
        val problems = set.validate()
        if (problems.isNotEmpty()) throw OpFailure("Invalid achievements: ${problems.joinToString("; ")}")
        val file = file(session)
        val before = AchievementSetFile.load(file).set
        val command = EditAchievementsCommand(file, session.engine.achievements, before, set)
        return session.edit(command.takeUnless { it.isNoOp })
    }

    val unlock = object : Operation<String>(
        "achievements.unlock",
        "Unlocks an achievement of the game, as game code would, with the Steam achievement it links to; one undo step",
        OpKind.EDIT, listOf(idParam),
    ) {
        override fun parse(args: OpArgs) = args.string("id")

        override fun run(session: EditorSession, args: String): OpResult {
            val achievements = service(session)
            val command =
                UnlockAchievementCommand(achievements, Platform.services.achievements, defined(achievements, args))
            return session.edit(command.takeUnless { it.isNoOp })
        }
    }

    val reset = object : Operation<String?>(
        "achievements.reset",
        "Clears the progress of an achievement and locks it again, with the Steam achievement it links to, or every " +
            "achievement when no id is given; one undo step",
        OpKind.EDIT,
        listOf(idParam.copy(required = false, doc = "Achievement id; omit to reset all")),
    ) {
        override fun parse(args: OpArgs) = args.optString("id")

        override fun run(session: EditorSession, args: String?): OpResult {
            val achievements = service(session)
            args?.let { defined(achievements, it) }
            val command = ResetAchievementCommand(achievements, Platform.services.achievements, args)
            return session.edit(command.takeUnless { it.isNoOp })
        }
    }

    val all: List<Operation<*>> = listOf(list, define, unlock, reset)
}
