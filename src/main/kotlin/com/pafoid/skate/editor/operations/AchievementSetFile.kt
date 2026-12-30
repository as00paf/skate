package com.pafoid.skate.editor.operations

import com.pafoid.skate.engine.gameplay.achievements.AchievementSet

internal object AchievementSetFile : GameDataFile<AchievementSet>(
    GameDataFormat(
        AchievementSet.FILE_NAME, "achievement set", AchievementSet(),
        AchievementSet::decode, AchievementSet::encode, AchievementSet::validate,
    ),
)
