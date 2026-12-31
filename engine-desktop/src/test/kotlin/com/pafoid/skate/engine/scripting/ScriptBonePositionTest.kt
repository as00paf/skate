package com.pafoid.skate.engine.scripting

import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.assets.data.models.animations.Bone
import com.pafoid.skate.engine.assets.data.models.animations.Skeleton
import com.pafoid.skate.engine.assets.data.models.animations.SkeletonPose
import com.pafoid.skate.engine.core.EventSystem
import com.pafoid.skate.engine.core.LoggerService
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.components.Animator
import com.pafoid.skate.engine.ecs.components.BoneAttachment
import com.pafoid.skate.engine.ecs.components.ScriptComponent
import com.pafoid.skate.engine.ecs.components.SkeletonComponent
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.ecs.systems.BoneAttachmentSystem
import com.pafoid.skate.engine.ecs.systems.ScriptingSystem
import com.pafoid.skate.engine.scripting.host.KotlinScriptHost
import com.pafoid.skate.engine.scripting.host.LuaScriptHost
import com.pafoid.skate.engine.scripting.host.ScriptHost
import com.pafoid.skate.engine.scripting.host.ScriptHostRegistry
import com.pafoid.skate.engine.scripting.host.TypeScriptHost
import org.joml.Matrix4f
import org.joml.Vector3f
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.EnumSource
import java.util.concurrent.Executor
import kotlin.test.assertEquals

/** Scripts read where a bone, and an entity attached to one, is in the world. */
class ScriptBonePositionTest {

    enum class Language(val path: String, val source: String, val host: () -> ScriptHost) {
        KOTLIN(
            "where.kts",
            """
            fun say(ctx: ScriptContext, what: String, p: Vector3f, q: org.joml.Quaternionfc) = ctx.log.info(
                what + listOf(p.x, p.y, p.z, q.y() * 100, q.w() * 100).joinToString("") { " " + Math.round(it) })
            onUpdate { ctx, _ ->
                val animator = ctx.scene.find("Hero")?.getComponent(ScriptAnimator::class) ?: return@onUpdate
                for (bone in listOf("mixamorig:RightHand", "RIGHT_HAND")) {
                    val at = animator.bonePosition(bone) ?: continue
                    say(ctx, "bone", at, animator.boneOrientation(bone) ?: continue)
                }
                ctx.log.info("tail ${'$'}{animator.bonePosition("Tail") == null && animator.boneOrientation("Tail") == null}")
                val sword = ctx.scene.find("Sword")?.transform ?: return@onUpdate
                say(ctx, "sword", sword.worldPosition, sword.worldOrientation)
            }
            """.trimIndent(),
            ::KotlinScriptHost,
        ),
        LUA(
            "where.lua",
            """
            local function say(ctx, what, p, q)
              for _, v in ipairs({ p.x, p.y, p.z, q.y * 100, q.w * 100 }) do
                what = what .. " " .. string.format("%d", math.floor(v + 0.5))
              end
              ctx.log.info(what)
            end
            function onUpdate(ctx, dt)
              local animator = ctx.scene.find("Hero").getComponent("Animator")
              for _, bone in ipairs({ "mixamorig:RightHand", "RIGHT_HAND" }) do
                say(ctx, "bone", animator.bonePosition(bone), animator.boneOrientation(bone))
              end
              ctx.log.info("tail " .. tostring(animator.bonePosition("Tail") == nil and animator.boneOrientation("Tail") == nil))
              local sword = ctx.scene.find("Sword").transform
              say(ctx, "sword", sword.worldPosition, sword.worldOrientation)
            end
            """.trimIndent(),
            ::LuaScriptHost,
        ),
        TYPESCRIPT(
            "where.ts",
            """
            const say = (ctx: any, what: string, p: any, q: any) =>
              ctx.log.info([what, ...[p.x, p.y, p.z, q.y * 100, q.w * 100].map((v) => Math.round(v))].join(" "));
            export function onUpdate(ctx: any, dt: number) {
              const animator = ctx.scene.find("Hero").getComponent("Animator");
              for (const bone of ["mixamorig:RightHand", "RIGHT_HAND"]) {
                say(ctx, "bone", animator.bonePosition(bone), animator.boneOrientation(bone));
              }
              ctx.log.info("tail " + (animator.bonePosition("Tail") === null && animator.boneOrientation("Tail") === null));
              const sword = ctx.scene.find("Sword").transform;
              say(ctx, "sword", sword.worldPosition, sword.worldOrientation);
            }
            """.trimIndent(),
            ::TypeScriptHost,
        ),
    }

    /** At (10, 0, 0), turned 90 degrees and twice the size: the hand, at (1, 1, 0) in the model, is at (10, 2, -2). */
    private fun hero(): GameObject {
        val hips = Bone(0, "mixamorig:Hips", Matrix4f().translation(0f, 1f, 0f))
        hips.addChild(Bone(1, "mixamorig:RightHand", Matrix4f().translation(1f, 0f, 0f)))
        val transform = Transform(Vector3f(10f, 0f, 0f), rotation = Vector3f(0f, 90f, 0f), scale = Vector3f(2f))
        val hero = GameObject("Hero").addComponent(transform).addComponent(Animator())
            .addComponent(SkeletonComponent(SkeletonPose(Skeleton(hips, 2))))
        hero.addChild(GameObject("Sword").addComponent(Transform()).addComponent(BoneAttachment("rightHand")))
        return hero
    }

    @ParameterizedTest
    @EnumSource
    fun AScript_ReadsWhereABoneAndAnAttachedEntityAre(language: Language) {
        val logger = LoggerService()
        val scene = Scene("Level1")
        scene.addChild(hero())
        scene.addChild(GameObject("Watcher").addComponent(Transform()).addComponent(ScriptComponent(language.path)))
        val host = language.host()
        val scripting = ScriptingSystem(
            logger, EventSystem(),
            compileExecutor = Executor(Runnable::run),
            readBytes = { if (it == language.path) language.source.toByteArray() else null },
            hosts = ScriptHostRegistry().apply { register(host) },
        )
        val systems = listOf(BoneAttachmentSystem(), scripting)
        systems.forEach { it.init(scene) }
        scene.isRunning = true
        systems.forEach { it.update(1f / 60f) }
        host.close()

        val said = logger.logs.map { it.message.substringAfter("] ") }
        assertEquals(listOf("bone $HAND", "bone $HAND", "tail true", "sword $HAND"), said)
    }

    private companion object {
        const val HAND = "10 2 -2 71 71"
    }
}
