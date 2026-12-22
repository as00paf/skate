package com.pafoid.skate.editor.ui.windows.scene

import com.pafoid.skate.engine.ecs.components.ComponentType
import com.pafoid.skate.engine.ecs.components.ComponentType as T

enum class ComponentCategory(val id: String) {
    GENERAL("general"),
    RENDERING("rendering"),
    LIGHTING("lighting"),
    CAMERA("camera"),
    PHYSICS("physics"),
    ANIMATION("animation"),
    AUDIO("audio"),
    INPUT("input"),
    GAMEPLAY("gameplay"),
    UI("ui"),
    SCRIPTING("scripting"),
    NETWORK("network"),
    SCENE("scene"),
    GAME("game");

    val nameKey: String get() = "lbl.component_category.$id"

    companion object {
        fun of(type: ComponentType): ComponentCategory = when (type) {
            T.TRANSFORM, T.NON_PICKABLE, T.REPLAY_IGNORED -> GENERAL
            T.RENDER, T.SPRITE_RENDERER, T.PARTICLE_EMITTER, T.GRID_LINES, T.WATER, T.TERRAIN, T.FOLIAGE, T.OCEAN -> RENDERING
            T.DIRECTIONAL_LIGHT, T.POINT_LIGHT, T.SPOT_LIGHT, T.DAY_NIGHT_CYCLE -> LIGHTING
            T.CAMERA, T.CAMERA_CYCLE, T.CAMERA_FOCUS, T.FIRST_PERSON_CAMERA, T.FOLLOW_CAMERA, T.FREE_FLY_CAMERA -> CAMERA
            T.BOX_COLLIDER_3D, T.CAPSULE_COLLIDER, T.COMPOUND_HULL_COLLIDER, T.CUSTOM_COLLIDER, T.CYLINDER_COLLIDER, T.MESH_COLLIDER,
            T.RIGID_BODY_3D, T.CHARACTER_BODY_3D, T.JOINT, T.RAGDOLL, T.DESTRUCTIBLE, T.VEHICLE, T.VEHICLE_WHEEL -> PHYSICS
            T.ANIMATOR, T.CHARACTER_ANIMATION, T.BONE_ATTACHMENT, T.FOOT_IK, T.IK_SETUP, T.IK_TARGET, T.SKELETON, T.WARP_TARGET -> ANIMATION
            T.AUDIO, T.AUDIO_LISTENER, T.REVERB_ZONE, T.SURFACE_ZONE -> AUDIO
            T.INPUT_CONTEXT, T.INPUT_STATE -> INPUT
            T.PLAYER_CONTROLLER, T.LOCOMOTION, T.MOTION_INTENT, T.MOUNT_RIDER, T.GROUND_STATE, T.FLICK, T.TRAVERSAL, T.SWIM, T.TRAIL_WRITER, T.CLIMBABLE, T.TAKE_CONTROL, T.NAVIGATION, T.NAV_AGENT, T.AI,
            T.HEALTH, T.STATS, T.WALLET, T.WEAPON_HOLDER, T.WEAPON_PICKUP, T.PROJECTILE,
            T.ATTACK, T.INVENTORY, T.INTERACTABLE, T.PICKUP, T.EQUIPMENT, T.APPEARANCE,
            T.SKATE_STATE, T.SKATE_COMBO, T.SKATE_TRICK_INPUT -> GAMEPLAY
            T.UI_BUTTON, T.UI_CANVAS, T.UI_ELEMENT, T.UI_IMAGE, T.UI_LIST, T.UI_MAP, T.UI_MAP_MARKER, T.UI_PROGRESS_BAR, T.UI_SLIDER,
            T.UI_TEXT, T.UI_TEXT_INPUT, T.PAUSE_MENU, T.INVENTORY_SCREEN, T.CONTAINER_SCREEN -> UI
            else -> lateCategory(type)
        }

        private fun lateCategory(type: ComponentType): ComponentCategory = when (type) {
            T.SCRIPT, T.NATIVE_SCRIPT -> SCRIPTING
            T.NETWORK_IDENTITY, T.NET_STATE, T.LOOPBACK_PREDICTION -> NETWORK
            T.ENVIRONMENT, T.SCENE_PHYSICS, T.REPLAY -> SCENE
            else -> ANIMATION
        }
    }
}
