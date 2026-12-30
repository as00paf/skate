package com.pafoid.skate.editor.operations

import com.pafoid.skate.engine.gameplay.quests.QuestSet

internal object QuestSetFile : GameDataFile<QuestSet>(
    GameDataFormat(
        QuestSet.FILE_NAME, "quest set", QuestSet(), QuestSet::decode, QuestSet::encode, QuestSet::validate,
    ),
)
