package com.pafoid.skate.engine.gameplay.skate.player
import com.pafoid.skate.engine.assets.Assets
import com.pafoid.skate.engine.assets.serialization.engineJson
import com.pafoid.skate.engine.ecs.components.locomotionOf
import com.pafoid.skate.engine.gameplay.CharacterConfigs
import com.pafoid.skate.engine.gameplay.LocomotionPresets
import com.pafoid.skate.testing.orFail
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

class SkaterLocomotionPresetTest {

    @Test
    fun SkaterConfig_OnFootSectionLoadsAsAPreset() {
        val text = CharacterConfigs.readText(Assets.Configs.SKATER_CHARACTER).orFail()
        val skater = engineJson.decodeFromString(SkateControllerConfig.serializer(), text)
        assertEquals(skater.onFoot, LocomotionPresets.read(text))
    }

    @Test
    fun SkaterPrefab_HasALocomotionComponentFilledFromThePreset() {
        val onFoot = CharacterConfigs.load(Assets.Configs.SKATER_CHARACTER) { SkateControllerConfig() }.onFoot
        val component = locomotionOf(onFoot)
        assertEquals(onFoot, component.toPreset(onFoot.ground))
    }
}
