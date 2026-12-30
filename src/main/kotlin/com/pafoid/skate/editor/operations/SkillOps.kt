package com.pafoid.skate.editor.operations

import com.pafoid.skate.editor.commands.project.EditSkillsCommand
import com.pafoid.skate.editor.commands.project.IdChange
import com.pafoid.skate.editor.commands.project.SceneIds
import com.pafoid.skate.editor.commands.project.SkillProgressCommand
import com.pafoid.skate.editor.commands.project.definingFrom
import com.pafoid.skate.engine.gameplay.skills.DEFAULT_SKILL_PROFILE
import com.pafoid.skate.engine.gameplay.skills.PRIVATE_SKILL_PROFILE
import com.pafoid.skate.engine.gameplay.skills.SkillDefinition
import com.pafoid.skate.engine.gameplay.skills.SkillProgress
import com.pafoid.skate.engine.gameplay.skills.SkillRefusal
import com.pafoid.skate.engine.gameplay.skills.SkillService
import com.pafoid.skate.engine.gameplay.skills.SkillSet
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonObjectBuilder
import kotlinx.serialization.json.add
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.encodeToJsonElement
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import java.io.File

object SkillOps {
    data class SkillArgs(val skill: String, val profile: String = DEFAULT_SKILL_PROFILE)

    data class GrantArgs(
        val profile: String = DEFAULT_SKILL_PROFILE,
        val xp: Int = 0,
        val points: Int = 0,
        val skill: String? = null,
    )

    private val definitionJson = Json { encodeDefaults = true }

    private val skillParam =
        OpParam("skill", OpParamType.STRING, required = true, doc = "Skill id, as skills.list shows it")
    private val profileParam = OpParam(
        "profile", OpParamType.STRING, required = false,
        doc = "Whose progress, as a Skills component names it (default: $DEFAULT_SKILL_PROFILE)",
    )

    fun file(session: EditorSession): File = SkillSetFile.of(session)

    fun service(session: EditorSession): SkillService {
        val set = SkillSetFile.loadValid(file(session))
        val skills = session.engine.skills
        if (skills.set != set) skills.define(set)
        return skills
    }

    fun warnings(session: EditorSession, set: SkillSet): List<String> =
        set.warnings(quests = QuestOps.service(session).all.map { it.id }.toSet())

    fun codeOf(refusal: SkillRefusal): String = refusal.name.lowercase()

    private fun known(skills: SkillService, id: String): SkillDefinition =
        skills.definition(id) ?: throw OpFailure(
            "Skill '$id' is not defined (defined: ${skills.set.skills.joinToString { it.id }.ifEmpty { "none" }})",
        )

    private fun profile(name: String): String {
        val trimmed = name.trim()
        if (trimmed.isEmpty()) throw OpFailure("The profile is blank")
        if (trimmed.startsWith(PRIVATE_SKILL_PROFILE)) {
            throw OpFailure("Profile '$trimmed' belongs to one object and lasts only while its scene runs")
        }
        return trimmed
    }

    private fun profileArg(args: OpArgs) = args.optString("profile") ?: DEFAULT_SKILL_PROFILE

    private fun describe(skills: SkillService, profile: String, skill: SkillDefinition): JsonObject {
        val definition = definitionJson.encodeToJsonElement(SkillDefinition.serializer(), skill).jsonObject
        return buildJsonObject {
            definition.forEach { (key, value) -> put(key, value) }
            put("rank", skills.progress(profile).rank(skill.id))
            skills.canUnlock(profile, skill.id)?.let { put("refusal", codeOf(it)) }
            put("refundable", skills.canRefund(profile, skill.id))
        }
    }

    private fun JsonObjectBuilder.progress(skills: SkillService, name: String) {
        val progress = skills.progress(name)
        put("profile", name)
        put("level", progress.level)
        put("xp", progress.xp)
        put("xpToNext", progress.xpToNext)
        put("points", progress.points)
    }

    val list = object : Operation<String>(
        "skills.list",
        "The game's skill trees and skills, with a profile's level, XP, points and ranks; 'refusal' says why the " +
            "next rank cannot be unlocked (${SkillRefusal.entries.joinToString("|", transform = ::codeOf)}) and is " +
            "left out when it can",
        OpKind.QUERY,
        listOf(profileParam),
    ) {
        override fun parse(args: OpArgs) = profileArg(args)

        override fun run(session: EditorSession, args: String): OpResult {
            val skills = service(session)
            val name = profile(args)
            val set = skills.set
            return OpResult.Ok(buildJsonObject {
                put("file", file(session).name)
                progress(skills, name)
                put("levels", definitionJson.encodeToJsonElement(set.levels))
                put("refunds", set.refunds)
                put("trees", definitionJson.encodeToJsonElement(set.trees))
                putJsonArray("skills") { set.skills.forEach { add(describe(skills, name, it)) } }
                putJsonArray("warnings") { warnings(session, set).forEach { add(it) } }
            })
        }
    }

    val define = definitionSetOperation(
        "skills.define",
        "Replaces the game's skill trees with a whole skill set ({\"trees\": [...], \"skills\": [...], \"levels\": " +
            "{...}}, as the .skills file holds it) and writes the file; refused with the reasons when invalid; " +
            "ranks of a removed skill are dropped and their points returned; one undo step",
        "skill set",
        SkillSet.serializer(),
        SkillOps::replace,
    )

    fun replace(session: EditorSession, set: SkillSet): OpResult {
        val problems = set.validate()
        if (problems.isNotEmpty()) throw OpFailure("Invalid skills: ${problems.joinToString("; ")}")
        val file = file(session)
        val command = EditSkillsCommand(file, session.engine.skills, SkillSetFile.load(file).set, set)
        return session.edit(command.takeUnless { it.isNoOp })
    }

    data class RenameArgs(val skill: String, val id: String)

    val rename = object : Operation<RenameArgs>(
        "skills.rename",
        "Changes the id of a skill, the skills that require or exclude it, and the starting skills and slots of the " +
            "Skills components in scenes and prefabs. ${DefinitionRename.SCRIPTS_DOC}; one undo step",
        OpKind.EDIT,
        listOf(skillParam, DefinitionRename.newIdParam),
    ) {
        override fun parse(args: OpArgs) = RenameArgs(args.string("skill"), args.string("id"))

        override fun run(session: EditorSession, args: RenameArgs): OpResult {
            val change = IdChange(args.skill, args.id)
            val skills = service(session)
            val before = skills.set
            val after = before.copy(skills = before.skills.map { it.renamed(change) })
            return DefinitionRename("Skill", change, before.skills.map { it.id }, SceneIds.SKILL).run(
                session,
                listOf(SkillSetFile.change(file(session), before, after, skills.definingFrom(before))),
            )
        }

        private fun SkillDefinition.renamed(change: IdChange) = copy(
            id = change.of(id),
            requires = requires.map { it.copy(skill = change.of(it.skill)) },
            excludes = change.of(excludes),
        )
    }

    val unlock = object : Operation<SkillArgs>(
        "skills.unlock",
        "Buys the next rank of a skill with a profile's points, under the rules of the game; one undo step",
        OpKind.EDIT,
        listOf(skillParam, profileParam),
    ) {
        override fun parse(args: OpArgs) = SkillArgs(args.string("skill"), profileArg(args))

        override fun run(session: EditorSession, args: SkillArgs): OpResult {
            val skills = service(session)
            known(skills, args.skill)
            val profile = profile(args.profile)
            skills.canUnlock(profile, args.skill)?.let {
                throw OpFailure("Skill '${args.skill}' cannot be unlocked: ${codeOf(it)}")
            }
            return session.edit(SkillProgressCommand(skills, args.skill) { it.unlock(profile, args.skill) })
        }
    }

    val refund = object : Operation<SkillArgs>(
        "skills.refund",
        "Takes back the last bought rank of a skill for the points it cost; refused for a granted rank and while " +
            "another unlocked skill needs it; one undo step",
        OpKind.EDIT,
        listOf(skillParam, profileParam),
    ) {
        override fun parse(args: OpArgs) = SkillArgs(args.string("skill"), profileArg(args))

        override fun run(session: EditorSession, args: SkillArgs): OpResult {
            val skills = service(session)
            known(skills, args.skill)
            val profile = profile(args.profile)
            if (!skills.canRefund(profile, args.skill)) {
                val reason = refundRefusal(skills, profile, args.skill)
                throw OpFailure("Skill '${args.skill}' cannot be refunded: $reason")
            }
            return session.edit(SkillProgressCommand(skills, args.skill) { it.refund(profile, args.skill) })
        }

        private fun refundRefusal(skills: SkillService, profile: String, skill: String) = when {
            !skills.set.refunds -> "the game has no refunds"
            skills.progress(profile).boughtRanks(skill) == 0 -> "it has no bought rank"
            else -> "another unlocked skill needs it"
        }
    }

    val reset = object : Operation<String>(
        "skills.reset",
        "Clears a profile: its level, XP, points, ranks, slots and cooldowns; one undo step",
        OpKind.EDIT,
        listOf(profileParam),
    ) {
        override fun parse(args: OpArgs) = profileArg(args)

        override fun run(session: EditorSession, args: String): OpResult {
            val skills = service(session)
            val profile = profile(args)
            return session.edit(SkillProgressCommand(skills, profile) { it.reset(profile) })
        }
    }

    val grant = object : Operation<GrantArgs>(
        "skills.grant",
        "Gives a profile XP, points, or one rank of a skill for free and without its requirements; at least one of " +
            "them; one undo step",
        OpKind.EDIT,
        listOf(
            OpParam("xp", OpParamType.INT, required = false, doc = "XP to add; it can pass several levels"),
            OpParam("points", OpParamType.INT, required = false, doc = "Skill points to add"),
            skillParam.copy(required = false, doc = "Skill id that gets one free rank"),
            profileParam,
        ),
    ) {
        override fun parse(args: OpArgs) =
            GrantArgs(profileArg(args), args.int("xp", 0), args.int("points", 0), args.optString("skill"))

        override fun run(session: EditorSession, args: GrantArgs): OpResult {
            val skills = service(session)
            val profile = profile(args.profile)
            val skill = args.skill?.let { known(skills, it) }
            grantRefusal(skills.progress(profile), skill, args)?.let { throw OpFailure(it) }
            return session.edit(SkillProgressCommand(skills, args.skill ?: profile) {
                if (args.xp > 0) it.addXp(profile, args.xp.toLong())
                if (args.points > 0) it.addPoints(profile, args.points)
                if (args.skill != null) it.grant(profile, args.skill)
            })
        }

        private fun grantRefusal(progress: SkillProgress, skill: SkillDefinition?, args: GrantArgs): String? = when {
            args.xp < 0 || args.points < 0 -> "'xp' and 'points' cannot be negative"
            args.xp == 0 && args.points == 0 && skill == null -> "Give 'xp', 'points' or 'skill'"
            args.xp > 0 && progress.xpToNext == 0L ->
                "Profile '${args.profile}' is at the last level, ${progress.level}: raise levels.maxLevel"
            skill != null && progress.rank(skill.id) >= skill.maxRank ->
                "Skill '${skill.id}' is at its last rank, ${skill.maxRank}"
            else -> null
        }
    }

    val all: List<Operation<*>> = listOf(list, define, rename, unlock, refund, reset, grant)
}
