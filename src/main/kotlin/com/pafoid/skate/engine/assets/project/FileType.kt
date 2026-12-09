package com.pafoid.skate.engine.assets.project

/**
 * Categorized file types for icon display and filtering.
 */
enum class FileType(val extensions: List<String>) {
    FOLDER(listOf()),
    PROJECT_FILE(listOf("skateproject")),
    SCENE(listOf("scene")),
    SCRIPT_KOTLIN(listOf("kt", "kts")),
    SCRIPT_JAVA(listOf("java")),
    TEXTURE(listOf("jpg", "jpeg", "png", "webp", "tga", "bmp", "psd", "gif", "hdr", "pic", "pnm")),
    MODEL_3D(listOf("obj", "glb", "dae", "gltf", "fbx")),
    ANIMATION(listOf("fbx", "skanim")),
    SOUND(listOf("wav", "ogg", "mp3")),
    PREFAB(listOf("prefab")),
    JSON(listOf("json")),
    CONFIG(listOf("config")),
    SHADER(listOf("glsl")),
    MATERIAL(listOf("mat", "material", "skmat")),
    TEXT(listOf("txt", "properties")),
    FONT(listOf("ttf", "otf")),
    /** Pieces of a breakable model (PHY-29 `.skfracture`, AST-61); kept beside its model. */
    FRACTURE(listOf("skfracture")),
    UNKNOWN(listOf());
}

val FileType.SUPPORTED by lazy { FileType.entries.flatMap { it.extensions } }