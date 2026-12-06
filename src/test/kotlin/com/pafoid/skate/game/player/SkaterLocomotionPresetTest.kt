package com.pafoid.skate.game.player

import com.pafoid.skate.engine.assets.Assets
import com.pafoid.skate.engine.ecs.components.locomotionOf
import com.pafoid.skate.engine.gameplay.CharacterConfigs
import com.pafoid.skate.engine.gameplay.LocomotionPresets
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

/** GPL-40c: the skater's character config is the on-foot preset its LocomotionComponent starts from. */
class SkaterLocomotionPresetTest {

    @Test
    fun SkaterConfig_OnFootSectionLoadsAsAPreset() {
        val text = CharacterConfigs.readText(Assets.Configs.SKATER_CHARACTER)!!
        val skater = CharacterConfigs.json.decodeFromString(SkateControllerConfig.serializer(), text)
        assertEquals(skater.onFoot, LocomotionPresets.read(text))
    }

    @Test
    fun SkaterPrefab_HasALocomotionComponentFilledFromThePreset() {
        val onFoot = CharacterConfigs.load(Assets.Configs.SKATER_CHARACTER) { SkateControllerConfig() }.onFoot
        val component = locomotionOf(onFoot)
        assertEquals(onFoot, component.toPreset(onFoot.ground))
    }
}
