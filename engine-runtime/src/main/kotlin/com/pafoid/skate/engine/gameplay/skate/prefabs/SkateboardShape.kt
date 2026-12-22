package com.pafoid.skate.engine.gameplay.skate.prefabs
import com.pafoid.skate.engine.assets.procedural.MeshBuilder
import org.joml.Matrix4f
import org.joml.Vector2f
import org.joml.Vector3f
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

/** Metres, same frame as [Skateboard]: origin at the wheels' ground contact. Parts are told apart by vertex colour. */
object SkateboardShape {

    const val LENGTH = 0.81f
    const val HALF_WIDTH = 0.1f
    const val DECK_BOTTOM = 0.084f
    const val DECK_THICKNESS = 0.012f
    /** The rider's feet ([MountTuning.rideHeight]). */
    const val DECK_TOP = DECK_BOTTOM + DECK_THICKNESS
    /** Where the kicktails start to bend up, and how much they rise at the tips. */
    const val KICK_START = 0.27f
    const val KICK_RISE = 0.035f
    const val CONCAVE = 0.005f
    const val TRUCK_Z = 0.23f
    const val WHEEL_RADIUS = 0.03f
    const val WHEEL_WIDTH = 0.032f
    const val WHEEL_X = 0.08f

    private const val ACROSS = 8
    private const val ALONG = 32
    private const val TIP_STEPS = 8
    private const val WHEEL_SECTORS = 20

    private val GRIP_COLOR = Vector3f(0.035f, 0.035f, 0.04f)
    private val MAPLE = Vector3f(0.72f, 0.5f, 0.28f)
    private val GRAPHIC = Vector3f(0.65f, 0.1f, 0.06f)
    private val METAL = Vector3f(0.55f, 0.56f, 0.58f)
    private val URETHANE = Vector3f(0.92f, 0.86f, 0.68f)

    fun mesh(): MeshBuilder {
        val mesh = MeshBuilder()
        deck(mesh)
        for (z in listOf(-TRUCK_Z, TRUCK_Z)) {
            truck(mesh, z)
            for (x in listOf(-WHEEL_X, WHEEL_X)) mesh.append(wheel(), wheelAt(x, z))
        }
        return mesh
    }

    /** The board's parts, each with the linear colour it has in [mesh]. */
    enum class Part(private val linear: Vector3f) {
        GRIP(GRIP_COLOR), EDGE(MAPLE), ART(GRAPHIC), TRUCKS(METAL), WHEELS(URETHANE);

        val color: Vector3f get() = Vector3f(linear)
    }

    /** The same geometry as [mesh], one mesh per [Part]; their vertex colours are not meant to be drawn. */
    fun parts(): Map<Part, MeshBuilder> {
        val parts = Part.entries.associateWith { MeshBuilder() }
        deckTop(parts.getValue(Part.GRIP))
        deckBottom(parts.getValue(Part.ART))
        deckSides(parts.getValue(Part.EDGE))
        for (z in listOf(-TRUCK_Z, TRUCK_Z)) {
            truck(parts.getValue(Part.TRUCKS), z)
            for (x in listOf(-WHEEL_X, WHEEL_X)) parts.getValue(Part.WHEELS).append(wheel(), wheelAt(x, z))
        }
        return parts
    }

    private val wheelAt = { x: Float, z: Float -> Matrix4f().translate(x, WHEEL_RADIUS, z).rotateZ(-PI.toFloat() / 2f) }

    fun kick(z: Float): Float {
        val a = abs(z) - KICK_START
        if (a <= 0f) return 0f
        val t = a / (LENGTH / 2f - KICK_START)
        return KICK_RISE * t * t
    }

    /** (z, half width) rows: straight sides, then quarter circles round to the tips. */
    fun outline(): List<Vector2f> {
        val straight = LENGTH / 2f - HALF_WIDTH
        val tip = (1..TIP_STEPS).map { i ->
            val angle = (PI / 2 * i / TIP_STEPS).toFloat()
            Vector2f(straight + HALF_WIDTH * sin(angle), HALF_WIDTH * cos(angle))
        }
        val middle = (0..ALONG).map { i -> Vector2f(-straight + 2f * straight * i / ALONG, HALF_WIDTH) }
        return tip.reversed().map { Vector2f(-it.x, it.y) } + middle + tip
    }

    private fun deck(mesh: MeshBuilder) {
        mesh.color = GRIP_COLOR
        deckTop(mesh)
        mesh.color = GRAPHIC
        deckBottom(mesh)
        mesh.color = MAPLE
        deckSides(mesh)
        mesh.color = Vector3f(1f)
    }

    private val deckTopAt = { z: Float, x: Float ->
        Vector3f(x, DECK_TOP + kick(z) + CONCAVE * (x / HALF_WIDTH) * (x / HALF_WIDTH), z)
    }

    private val deckBottomAt = { z: Float, x: Float -> deckTopAt(z, x).sub(0f, DECK_THICKNESS, 0f) }

    private val across = { row: Vector2f, point: (Float, Float) -> Vector3f ->
        (0..ACROSS).map { c -> point(row.x, row.y * (2f * c / ACROSS - 1f)) }
    }

    private fun deckTop(mesh: MeshBuilder) {
        mesh.grid(outline().map { across(it, deckTopAt) }) { MeshBuilder.UP }
    }

    private fun deckBottom(mesh: MeshBuilder) {
        mesh.grid(outline().map { across(it, deckBottomAt) }) { MeshBuilder.DOWN }
    }

    private fun deckSides(mesh: MeshBuilder) {
        val rows = outline()
        val straight = LENGTH / 2f - HALF_WIDTH
        val outward = { p: Vector3f -> Vector3f(p.x, 0f, p.z - p.z.coerceIn(-straight, straight)) }
        for (side in listOf(-1f, 1f)) {
            mesh.grid(rows.map { r -> listOf(deckBottomAt(r.x, side * r.y), deckTopAt(r.x, side * r.y)) }, outward)
        }
    }

    private fun truck(mesh: MeshBuilder, z: Float) {
        mesh.color = METAL
        mesh.box(Vector3f(-0.03f, 0.076f, z - 0.032f), Vector3f(0.03f, DECK_BOTTOM + 0.0005f, z + 0.032f))
        mesh.box(Vector3f(-0.012f, 0.045f, z - 0.014f), Vector3f(0.012f, 0.076f, z + 0.014f))
        mesh.tube(Vector3f(-0.062f, 0.04f, z), Vector3f(0.062f, 0.04f, z), 0.011f, sides = 10)
        mesh.tube(Vector3f(-0.045f, 0.04f, z), Vector3f(0f, 0.054f, z), 0.009f, sides = 8)
        mesh.tube(Vector3f(0.045f, 0.04f, z), Vector3f(0f, 0.054f, z), 0.009f, sides = 8)
        mesh.tube(Vector3f(-HALF_WIDTH, WHEEL_RADIUS, z), Vector3f(HALF_WIDTH, WHEEL_RADIUS, z), 0.004f, sides = 8)
        mesh.color = Vector3f(1f)
    }

    private fun wheel(): MeshBuilder {
        val r = WHEEL_RADIUS; val h = WHEEL_WIDTH / 2f; val lip = 0.006f
        val profile = listOf(
            Vector2f(0f, h), Vector2f(r - lip, h), Vector2f(r, h - lip),
            Vector2f(r, -h + lip), Vector2f(r - lip, -h), Vector2f(0f, -h),
        )
        return MeshBuilder().apply { color = URETHANE }.revolve(profile, WHEEL_SECTORS)
    }
}
