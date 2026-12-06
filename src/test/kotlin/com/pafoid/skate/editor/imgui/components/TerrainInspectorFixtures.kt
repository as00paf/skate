package com.pafoid.skate.editor.imgui.components

import com.pafoid.skate.engine.procedural.FractalKind
import com.pafoid.skate.engine.procedural.NoiseKind
import com.pafoid.skate.engine.procedural.NoiseSettings
import com.pafoid.skate.engine.procedural.WarpKind
import com.pafoid.skate.engine.terrain.TerrainRecipe
import com.pafoid.skate.engine.terrain.TerrainStep

/** REN-51: a recipe with every kind of step, and noise that shows every conditional field (cellular, ping-pong, warp). */
internal fun everyStepRecipe(): TerrainRecipe = TerrainRecipe(
    listOf(
        TerrainStep.DomainWarp(strength = 4f),
        TerrainStep.Noise(
            "cells",
            NoiseSettings(kind = NoiseKind.CELLULAR, fractal = FractalKind.PING_PONG, warp = WarpKind.OPEN_SIMPLEX2, frequency = 0.02f),
            amplitude = 0.2f, offset = 0.1f,
        ),
        TerrainStep.Falloff(),
        TerrainStep.Terrace(),
        TerrainStep.Curve(),
        TerrainStep.Clamp(),
    ),
)
