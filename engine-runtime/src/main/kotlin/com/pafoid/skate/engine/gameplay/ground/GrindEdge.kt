package com.pafoid.skate.engine.gameplay.ground

import org.joml.Vector3f

/**
 * The bar or edge under the feet of a rider who can grind it: [aside] is the way to it, level, and [below] how far down
 * it is, in metres. It is [narrow] when the wheels hang free on both sides of it while the trucks lie on it, and
 * [fitsDeck] when both trucks hang free while the board lies across it.
 */
class GrindEdge(val aside: Vector3f, val below: Float, val narrow: Boolean, val fitsDeck: Boolean)
