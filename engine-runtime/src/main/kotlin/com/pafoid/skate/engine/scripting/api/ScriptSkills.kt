package com.pafoid.skate.engine.scripting.api

/**
 * `ctx.skills`: the skills of the script's own entity, from its Skills component and the game's skills asset. Nothing
 * here throws: without that component, or for an undeclared skill, numbers read 0, nothing changes, and it logs once.
 */
@Suppress("TooManyFunctions")
interface ScriptSkills {
    val level: Int

    /** XP gained since the current level was reached. */
    val xp: Long

    /** XP still missing to the next level; 0 at the last one. */
    val xpToNext: Long

    /** Points left to spend. */
    val points: Int

    /** The rank of [skill]; 0 while it is locked. */
    fun rank(skill: String): Int

    /** Empty when the next rank of [skill] can be bought, else why not: one of [ScriptSkillRefusals]. */
    fun canUnlock(skill: String): String

    /** Buys the next rank of [skill]; false, with no change, when [canUnlock] refuses it. */
    fun unlock(skill: String): Boolean

    /** Takes back the last bought rank of [skill] for its points; false when refused or another skill needs it. */
    fun refund(skill: String): Boolean

    /** Takes back every bought rank of [tree], or of every tree when empty; false when nothing changed. */
    fun respec(tree: String = ""): Boolean

    /** Gives one rank of [skill] for free, whatever it requires. A refund never takes it back. */
    fun grant(skill: String)

    fun addXp(amount: Long)

    fun addPoints(amount: Int)

    /** Uses the active [skill]; false, with no change, when [canActivate] refuses it. */
    fun activate(skill: String): Boolean

    /** Empty when the active [skill] can be used now, else why not: one of [ScriptSkillRefusals]. */
    fun canActivate(skill: String): String

    /** Seconds until [skill] can be used again. */
    fun cooldown(skill: String): Float

    /** Puts [skill] on the input action [slot] (`skill.slot1`); an empty [skill] clears the player's choice. */
    fun setSlot(slot: String, skill: String)

    /** The skills of another [entity], same rules. */
    fun of(entity: ScriptEntity): ScriptSkills

    /** Calls [handler] with each skill that gains a rank, and its new rank, before a script update. */
    fun onUnlocked(handler: (skill: String, rank: Int) -> Unit)

    /** Calls [handler] with each level reached and the points it gave, before a script update. */
    fun onLevelUp(handler: (level: Int, points: Int) -> Unit)

    /**
     * Calls [handler] with each skill this entity uses and its rank, before a script update: give the skill its effect
     * here.
     */
    fun onActivated(handler: (skill: String, rank: Int) -> Unit)
}

/** Why [ScriptSkills.canUnlock] or [ScriptSkills.canActivate] refuses. */
object ScriptSkillRefusals {
    /** The entity has no Skills component. */
    const val NO_SKILLS = "no_skills"
    const val UNKNOWN = "unknown"

    const val MAX_RANK = "max_rank"

    /** A skill that excludes it is unlocked. */
    const val EXCLUDED = "excluded"
    const val LOCKED_BY_SKILL = "locked_by_skill"
    const val LEVEL = "level"
    const val QUEST = "quest"
    const val POINTS = "points"

    /** A passive skill cannot be used. */
    const val PASSIVE = "passive"

    /** It has no rank yet. */
    const val LOCKED = "locked"
    const val COOLDOWN = "cooldown"
    const val COST = "cost"
}

/** No skills (tests, tools). */
@Suppress("TooManyFunctions")
object NoScriptSkills : ScriptSkills {
    override val level: Int = 0
    override val xp: Long = 0
    override val xpToNext: Long = 0
    override val points: Int = 0
    override fun rank(skill: String): Int = 0
    override fun canUnlock(skill: String): String = ScriptSkillRefusals.NO_SKILLS
    override fun unlock(skill: String): Boolean = false
    override fun refund(skill: String): Boolean = false
    override fun respec(tree: String): Boolean = false
    override fun grant(skill: String) = Unit
    override fun addXp(amount: Long) = Unit
    override fun addPoints(amount: Int) = Unit
    override fun activate(skill: String): Boolean = false
    override fun canActivate(skill: String): String = ScriptSkillRefusals.NO_SKILLS
    override fun cooldown(skill: String): Float = 0f
    override fun setSlot(slot: String, skill: String) = Unit
    override fun of(entity: ScriptEntity): ScriptSkills = this
    override fun onUnlocked(handler: (skill: String, rank: Int) -> Unit) = Unit
    override fun onLevelUp(handler: (level: Int, points: Int) -> Unit) = Unit
    override fun onActivated(handler: (skill: String, rank: Int) -> Unit) = Unit
}
