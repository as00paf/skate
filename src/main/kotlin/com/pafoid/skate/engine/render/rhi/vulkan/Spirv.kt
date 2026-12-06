package com.pafoid.skate.engine.render.rhi.vulkan

/** SPIR-V opcodes, decorations, storage classes and dimensions read by [SpirvReflection]. */
object Spirv {
    const val MAGIC = 0x07230203

    const val OP_NAME = 5
    const val OP_MEMBER_NAME = 6
    const val OP_TYPE_BOOL = 20
    const val OP_TYPE_INT = 21
    const val OP_TYPE_FLOAT = 22
    const val OP_TYPE_VECTOR = 23
    const val OP_TYPE_MATRIX = 24
    const val OP_TYPE_IMAGE = 25
    const val OP_TYPE_SAMPLED_IMAGE = 27
    const val OP_TYPE_ARRAY = 28
    const val OP_TYPE_STRUCT = 30
    const val OP_TYPE_POINTER = 32
    const val OP_CONSTANT = 43
    const val OP_VARIABLE = 59
    const val OP_DECORATE = 71
    const val OP_MEMBER_DECORATE = 72

    const val DECORATION_ARRAY_STRIDE = 6
    const val DECORATION_MATRIX_STRIDE = 7
    const val DECORATION_BUILT_IN = 11
    const val DECORATION_LOCATION = 30
    const val DECORATION_BINDING = 33
    const val DECORATION_OFFSET = 35

    const val STORAGE_UNIFORM_CONSTANT = 0
    const val STORAGE_INPUT = 1
    const val STORAGE_UNIFORM = 2
    const val DIM_CUBE = 3
}
