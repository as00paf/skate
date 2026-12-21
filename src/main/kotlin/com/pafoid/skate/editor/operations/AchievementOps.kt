package com.pafoid.skate.editor.operations

import com.pafoid.skate.editor.commands.project.ResetAchievementCommand
import com.pafoid.skate.editor.commands.project.UnlockAchievementCommand
import com.pafoid.skate.engine.platform.Platform
import kotlinx.serialization.json.add
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray

/**
 * The project's achievements (Project Settings > Steam) and whether each is unlocked on the current platform
 * services: Steam while a run has started it, the in-memory fallback otherwise. The Achievements window runs
 * these too.
 */
object AchievementOps {
    private val idParam =
        OpParam("id", OpParamType.STRING, required = true, doc = "Achievement id, as listed by achievements.list")

    private fun defined(session: EditorSession, id: String): String {
        if (!session.project.steam.hasAchievement(id)) {
            val known = session.project.steam.achievements.joinToString { it.id }.ifEmpty { "none defined" }
            throw OpFailure("Achievement '$id' is not defined in the project (defined: $known)")
        }
        return id
    }

    val list = object : Operation<Unit>(
        "achievements.list",
        "The project's achievements (id, note) with whether each is unlocked, and the platform that holds the state",
        OpKind.QUERY,
    ) {
        override fun parse(args: OpArgs) = Unit

        override fun run(session: EditorSession, args: Unit): OpResult {
            val services = Platform.services
            return OpResult.Ok(buildJsonObject {
                put("platform", services.name)
                put("platformAvailable", services.isPlatformAvailable)
                putJsonArray("achievements") {
                    session.project.steam.achievements.forEach {
                        add(buildJsonObject {
                            put("id", it.id)
                            put("note", it.note)
                            put("unlocked", services.achievements.isUnlocked(it.id))
                        })
                    }
                }
            })
        }
    }

    val unlock = object : Operation<String>(
        "achievements.unlock", "Unlocks a defined achievement on the current platform services; one undo step",
        OpKind.EDIT, listOf(idParam),
    ) {
        override fun parse(args: OpArgs) = args.string("id")

        override fun run(session: EditorSession, args: String) =
            session.edit(
                UnlockAchievementCommand(Platform.services.achievements, listOf(defined(session, args)))
                    .takeUnless { it.isNoOp },
            )
    }

    val reset = object : Operation<String?>(
        "achievements.reset",
        "Locks a defined achievement again, or every defined achievement when no id is given; one undo step",
        OpKind.EDIT,
        listOf(idParam.copy(required = false, doc = "Achievement id; omit to reset all")),
    ) {
        override fun parse(args: OpArgs) = args.optString("id")

        override fun run(session: EditorSession, args: String?): OpResult {
            val ids = args?.let { listOf(defined(session, it)) } ?: session.project.steam.achievements.map { it.id }
            val command = ResetAchievementCommand(Platform.services.achievements, ids)
            return session.edit(command.takeUnless { it.isNoOp })
        }
    }

    val all: List<Operation<*>> = listOf(list, unlock, reset)
}
