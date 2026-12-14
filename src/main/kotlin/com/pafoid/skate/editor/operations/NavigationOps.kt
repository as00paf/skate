package com.pafoid.skate.editor.operations

import com.pafoid.skate.editor.commands.objects.SetComponentFieldCommand
import com.pafoid.skate.editor.navigation.NavBakeJob
import com.pafoid.skate.editor.navigation.NavBakes
import com.pafoid.skate.engine.core.LoggerService
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.components.NavigationComponent
import com.pafoid.skate.engine.getComponent
import com.pafoid.skate.engine.physics3d.ScenePhysicsQueries
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import java.util.concurrent.TimeUnit

/**
 * Navigation bakes. The editor's Navigation inspector bakes with the [NavBakes] from [bakes] (a worker thread, served
 * each frame); `navigation.bake` starts the same bakes and serves them until they end. Either way the grid is saved to
 * `Scenes/<scene>.nav` and the component's `navData` is set through one undoable field edit on the session.
 */
object NavigationOps {
    /** The editor's and the tools' bakes on [session]: [queries] answers them, saving sets `navData` with [setNavData]. */
    fun bakes(
        session: EditorSession,
        queries: () -> ScenePhysicsQueries?,
        report: (String, Throwable?) -> Unit = { _, _ -> },
        launch: (Runnable) -> Unit = NavBakeJob.THREAD,
    ): NavBakes = NavBakes(
        queries = queries,
        paths = { session.engine.assetsManager.paths },
        setNavData = { navigation, guid -> setNavData(session, navigation, guid) },
        report = report,
        launch = launch,
    )

    /** Points [navigation] at the baked grid [guid]: one undoable edit, which marks its scene changed. */
    fun setNavData(session: EditorSession, navigation: NavigationComponent, guid: String) {
        session.execute(SetComponentFieldCommand(navigation, NavBakes.NAV_DATA, guid))
    }

    class BakeArgs(val scene: String, val entity: String?)

    val bake = object : Operation<BakeArgs>(
        "navigation.bake",
        "Bakes a scene's navigation on its colliders: writes Scenes/<scene>.nav (or the component's own .nav) and sets navData",
        OpKind.ASYNC,
        listOf(
            OpParam("scene", OpParamType.STRING, required = true, doc = "Scene name"),
            OpParam("entity", OpParamType.ENTITY, required = false, doc = "Object with the Navigation component; default every enabled Navigation of the scene"),
        ),
    ) {
        override fun parse(args: OpArgs) = BakeArgs(args.string("scene"), args.optString("entity"))

        override fun run(session: EditorSession, args: BakeArgs): OpResult {
            val scene = session.scene(args.scene)
            if (scene.isRunning) throw OpFailure("Scene '${scene.name}' is playing: stop it to bake")
            val owners = args.entity?.let { path ->
                val owner = session.entity(scene, path)
                if (owner.getComponent<NavigationComponent>() == null) throw OpFailure("'$path' has no Navigation component")
                listOf(owner)
            } ?: navigationOwners(scene).ifEmpty { throw OpFailure("Scene '${scene.name}' has no enabled Navigation component") }
            val queries = session.physicsQueries(scene)
            val logger = session.engine.logger
            val bakes = bakes(session, { queries }, report = { message, e ->
                if (e != null) logger.logError(message, e, source = "navigation") else logger.log(message, LoggerService.LogLevel.WARN, source = "navigation")
            })
            val baked = owners.map { owner ->
                when (val outcome = bakeNow(bakes, scene, owner)) {
                    is NavBakes.Outcome.Saved -> {
                        val navigation = owner.getComponent<NavigationComponent>()!!
                        JsonObject(
                            mapOf(
                                "entity" to JsonPrimitive(pathOf(owner)),
                                "file" to JsonPrimitive(outcome.path),
                                "navData" to JsonPrimitive(navigation.navData),
                                "cells" to JsonPrimitive(navigation.bakedCells),
                                "millis" to JsonPrimitive(outcome.millis),
                            ),
                        )
                    }
                    is NavBakes.Outcome.Failed -> return OpResult.Failed("Navigation bake of '${pathOf(owner)}' failed: ${outcome.reason}")
                    NavBakes.Outcome.Cancelled, null -> return OpResult.Failed("Navigation bake of '${pathOf(owner)}' was cancelled")
                }
            }
            return OpResult.Ok(JsonObject(mapOf("baked" to JsonArray(baked))))
        }
    }

    val all: List<Operation<*>> = listOf(bake)

    /** Starts [owner]'s bake and serves its physics queries on this thread until it ends. */
    fun bakeNow(bakes: NavBakes, scene: Scene, owner: GameObject, timeoutMillis: Long = BAKE_TIMEOUT_MILLIS): NavBakes.Outcome? {
        val navigation = owner.getComponent<NavigationComponent>() ?: return null
        if (!bakes.start(scene, owner)) throw OpFailure("Navigation bake of '${pathOf(owner)}' could not start")
        val deadline = System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(timeoutMillis)
        while (bakes.job(navigation) != null) {
            if (System.nanoTime() > deadline) bakes.cancel(navigation)
            bakes.update(scene)
        }
        return bakes.outcome(navigation)
    }

    /** Every enabled Navigation of [scene], depth first. */
    fun navigationOwners(scene: Scene): List<GameObject> {
        val found = ArrayList<GameObject>()
        fun walk(go: GameObject) {
            if (go.getComponent<NavigationComponent>()?.enabled == true) found += go
            go.children.forEach(::walk)
        }
        scene.children.forEach(::walk)
        return found
    }

    /** [go]'s `Parent/Child` path from its scene, as `--entity` takes it. */
    private fun pathOf(go: GameObject): String =
        generateSequence(go) { it.parent }.takeWhile { it !is Scene }.map { it.name }.toList().asReversed().joinToString("/")

    /** A bake that has not ended after this is cancelled (ms). */
    const val BAKE_TIMEOUT_MILLIS = 10 * 60 * 1000L
}
