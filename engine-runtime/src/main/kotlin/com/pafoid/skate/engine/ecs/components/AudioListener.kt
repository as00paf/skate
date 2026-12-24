package com.pafoid.skate.engine.ecs.components

import kotlinx.serialization.Serializable

/**
 * Marks the entity (honours `Component.enabled`) whose transform is the audio listener. The first enabled listener in the scene
 * is used, but one on a camera only while that camera is the active one; with none, the active camera hears.
 */
@Serializable
class AudioListener : Component()
