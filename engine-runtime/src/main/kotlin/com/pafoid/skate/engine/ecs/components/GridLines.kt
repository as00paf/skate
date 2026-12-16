package com.pafoid.skate.engine.ecs.components

import kotlinx.serialization.Contextual
import kotlinx.serialization.Serializable
import org.joml.Vector3f

@Serializable
data class GridLines(
    var majorStep: Float = 10.0f,
    var minorStep: Float = 1.0f,
    @Contextual
    val majorColor: Vector3f = Vector3f(0.25f, 0.25f, 0.25f),
    @Contextual
    val minorColor: Vector3f = Vector3f(0.15f, 0.15f, 0.15f),
    var minExtent: Float = 50.0f,
    var maxExtent: Float = 500.0f,
    var showGrid: Boolean = true,
    var showOriginAxes: Boolean = true,
    var gridYOffset: Float = 0.0f,
    var showCenterMarker: Boolean = false,
    @Contextual
    val centerMarkerColor: Vector3f = Vector3f(1.0f, 1.0f, 0.0f),
    @Range(min = 0.0) var centerMarkerDistance: Float = 30.0f,
    var secondaryGridEnabled: Boolean = false,
    var secondaryGridY: Float = 2.0f,
    @Contextual
    val secondaryGridColor: Vector3f = Vector3f(0.0f, 0.8f, 0.8f),
    var snapVisualizationEnabled: Boolean = false,
    @Contextual
    val snapMarkerColor: Vector3f = Vector3f(0.0f, 1.0f, 0.0f),
    var originAxesThickness: Float = 0.04f
) : SceneComponent()
