package com.pafoid.skate.engine.assets.defaults

import com.pafoid.skate.engine.ecs.components.WaterMaterials
import com.pafoid.skate.engine.render.vegetation.FoliageType
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class EngineDefaultsBuiltInTest {

    @Test
    fun BuiltInGrass_IsResolvedInCode_SoExportsDoNotLookForAFile() {
        assertTrue(EngineDefaults.isBuiltIn(FoliageType.DEFAULT_GRASS_ID))
    }

    @Test
    fun WaterPresets_StayBuiltIn_AndFileDefaultsDoNot() {
        WaterMaterials.ALL.forEach { assertTrue(EngineDefaults.isBuiltIn(it), it) }
        assertFalse(EngineDefaults.isBuiltIn(EngineDefaults.Models.JAMES))
    }
}
