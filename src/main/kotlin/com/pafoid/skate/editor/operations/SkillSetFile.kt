package com.pafoid.skate.editor.operations

import com.pafoid.skate.engine.gameplay.skills.SkillSet

internal object SkillSetFile : GameDataFile<SkillSet>(
    GameDataFormat(
        SkillSet.FILE_NAME, "skill set", SkillSet(), SkillSet::decode, SkillSet::encode, SkillSet::validate,
    ),
)
