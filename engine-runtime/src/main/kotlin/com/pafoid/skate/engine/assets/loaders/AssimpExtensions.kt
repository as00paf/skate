package com.pafoid.skate.engine.assets.loaders

import org.joml.Matrix4f
import org.lwjgl.assimp.AIMatrix4x4
import org.lwjgl.assimp.Assimp

/** `major.minor.revision` of the native Assimp, or `unknown` when it cannot be loaded. */
val assimpVersion: String by lazy {
    runCatching { "${Assimp.aiGetVersionMajor()}.${Assimp.aiGetVersionMinor()}.${Assimp.aiGetVersionRevision()}" }
        .getOrDefault("unknown")
}

fun AIMatrix4x4.toJomlMatrix(): Matrix4f {
    return Matrix4f(
        this.a1(), this.b1(), this.c1(), this.d1(),
        this.a2(), this.b2(), this.c2(), this.d2(),
        this.a3(), this.b3(), this.c3(), this.d3(),
        this.a4(), this.b4(), this.c4(), this.d4()
    )
}
