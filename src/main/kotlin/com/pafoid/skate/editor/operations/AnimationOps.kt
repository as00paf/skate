package com.pafoid.skate.editor.operations

import com.pafoid.skate.editor.animation.clipeditor.ClipDocument
import com.pafoid.skate.editor.animation.controllereditor.ControllerDocument
import com.pafoid.skate.editor.commands.Command
import com.pafoid.skate.editor.commands.CompositeCommand
import com.pafoid.skate.editor.commands.animation.ClipEditCommand
import com.pafoid.skate.editor.commands.animation.ControllerAction
import com.pafoid.skate.editor.commands.animation.ControllerEditCommand
import com.pafoid.skate.editor.commands.animation.CreateAnimationClipCommand
import com.pafoid.skate.editor.commands.animation.CreateControllerCommand
import com.pafoid.skate.editor.commands.animation.SaveAnimationClipCommand
import com.pafoid.skate.editor.commands.animation.SaveControllerCommand
import com.pafoid.skate.editor.commands.objects.ApplyAnimationCommand
import com.pafoid.skate.editor.commands.objects.CreateIkTargetCommand
import com.pafoid.skate.editor.commands.objects.SetAnimatorControllerCommand
import com.pafoid.skate.editor.commands.objects.SetAnimatorLodCommand
import com.pafoid.skate.editor.commands.objects.SetAnimatorMaskCommand
import com.pafoid.skate.editor.commands.objects.SetAnimatorRootMotionCommand
import com.pafoid.skate.editor.operations.OpTargets.ENTITY
import com.pafoid.skate.editor.operations.OpTargets.SCENE
import com.pafoid.skate.editor.operations.OpTargets.componentRef
import com.pafoid.skate.editor.operations.OpTargets.entityRef
import com.pafoid.skate.editor.operations.OpTargets.projectFile
import com.pafoid.skate.engine.animation.AnimationLodSettings
import com.pafoid.skate.engine.animation.RootMotionSettings
import com.pafoid.skate.engine.animation.edit.SkAnimFormat
import com.pafoid.skate.engine.animation.edit.SkClip
import com.pafoid.skate.engine.animation.graph.AnimationControllerAsset
import com.pafoid.skate.engine.animation.graph.AnimatorMaskDef
import com.pafoid.skate.engine.animation.graph.animationControllerFromJson
import com.pafoid.skate.engine.assets.data.models.animations.Animation
import com.pafoid.skate.engine.assets.defaults.EngineDefaults
import com.pafoid.skate.engine.assets.loaders.AnimationLoader
import com.pafoid.skate.engine.core.LoggerService
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.components.Animator
import com.pafoid.skate.engine.ecs.components.IkSetup
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import java.io.File

object AnimationOps {
    private val PATH = OpParam("path", OpParamType.PATH, required = true, doc = "File, absolute or relative to the project folder")

    data class SetController(val animator: Ref<Animator>, val path: Ref<String?>)

    val setController = object : Operation<SetController>(
        "animation.setController", "Assigns an animator controller to an entity's Animator, or clears it", OpKind.EDIT,
        listOf(SCENE, ENTITY, OpParam("controller", OpParamType.PATH, required = false, doc = "Controller asset path; omit to clear")),
    ) {
        override fun parse(args: OpArgs) = SetController(
            componentRef(args),
            args.optString("controller").let { path -> Ref { session -> path?.let { controllerPath(session, it) } } },
        )
        override fun run(session: EditorSession, args: SetController): OpResult {
            val path = args.path.resolve(session)
            val command = SetAnimatorControllerCommand(
                args.animator.resolve(session),
                path,
                session.engine.logger,
                session.engine.assetsManager::loadAnimationSync,
            )
            if (command.isNoOp) return edited(false)
            session.execute(command)
            return edited(true)
        }
    }

    data class AnimatorValue<T>(val animator: Ref<Animator>, val value: T)

    val setMask = object : Operation<AnimatorValue<AnimatorMaskDef>>(
        "animation.setMask", "An Animator's bone mask (bones outside it keep the base pose)", OpKind.EDIT,
        listOf(SCENE, ENTITY, OpParam("mask", OpParamType.JSON, required = true, doc = "The mask, as entity.get shows it; missing fields take their defaults")),
    ) {
        override fun parse(args: OpArgs) = AnimatorValue(componentRef<Animator>(args), args.decode("mask", AnimatorMaskDef.serializer()))
        override fun run(session: EditorSession, args: AnimatorValue<AnimatorMaskDef>): OpResult {
            val command = SetAnimatorMaskCommand(args.animator.resolve(session), args.value)
            if (command.isNoOp) return edited(false)
            session.execute(command)
            return edited(true)
        }
    }

    val setRootMotion = object : Operation<AnimatorValue<RootMotionSettings>>(
        "animation.setRootMotion", "An Animator's root motion settings", OpKind.EDIT,
        listOf(SCENE, ENTITY, OpParam("rootMotion", OpParamType.JSON, required = true, doc = "The settings, as entity.get shows them; missing fields take their defaults")),
    ) {
        override fun parse(args: OpArgs) = AnimatorValue(componentRef<Animator>(args), args.decode("rootMotion", RootMotionSettings.serializer()))
        override fun run(session: EditorSession, args: AnimatorValue<RootMotionSettings>): OpResult {
            val command = SetAnimatorRootMotionCommand(args.animator.resolve(session), args.value)
            if (command.isNoOp) return edited(false)
            session.execute(command)
            return edited(true)
        }
    }

    val setLod = object : Operation<AnimatorValue<AnimationLodSettings>>(
        "animation.setLod", "An Animator's update-rate LOD by distance", OpKind.EDIT,
        listOf(SCENE, ENTITY, OpParam("lod", OpParamType.JSON, required = true, doc = "The LOD settings, as entity.get shows them; missing fields take their defaults")),
    ) {
        override fun parse(args: OpArgs) = AnimatorValue(componentRef<Animator>(args), args.decode("lod", AnimationLodSettings.serializer()))
        override fun run(session: EditorSession, args: AnimatorValue<AnimationLodSettings>): OpResult {
            val command = SetAnimatorLodCommand(args.animator.resolve(session), args.value)
            if (command.isNoOp) return edited(false)
            session.execute(command)
            return edited(true)
        }
    }

    data class IkTarget(val setup: Ref<IkSetup>, val chain: String)

    val createIkTarget = object : Operation<IkTarget>(
        "animation.createIkTarget", "Adds an IK target child at an IK chain's end bone and points the chain at it", OpKind.EDIT,
        listOf(SCENE, ENTITY, OpParam("chain", OpParamType.STRING, required = true, doc = "IK chain name in the entity's IkSetup")),
    ) {
        override fun parse(args: OpArgs) = IkTarget(componentRef(args), args.string("chain"))
        override fun run(session: EditorSession, args: IkTarget): OpResult {
            val command = CreateIkTargetCommand(args.setup.resolve(session), args.chain, session.engine.gameObjectManager)
            val target = command.target ?: throw OpFailure("No IK target created: '${args.chain}' has no bones on this rig")
            session.execute(command)
            return OpResult.Ok(buildJsonObject {
                put("changed", true)
                put("target", target.name)
            })
        }
    }

    class ClipOffer(val clip: Animation, val targets: List<GameObject>, val missingBones: List<String>)

    fun offers(targets: List<GameObject>, clips: List<Animation>, logger: LoggerService): List<ClipOffer> =
        clips.mapNotNull { clip ->
            val checks = targets.associateWith { ApplyAnimationCommand(it, clip, logger, skipMissingBones = true) }
                .filterValues { it.wouldApply() }
            val refused = checks.filterKeys { !ApplyAnimationCommand(it, clip, logger).wouldApply() }
            val missing = refused.values.flatMap { it.missingBones }.distinct()
            if (checks.isEmpty()) null else ClipOffer(clip, checks.keys.toList(), missing)
        }

    data class Apply(
        val entities: Ref<List<GameObject>>,
        val animation: Ref<Animation>,
        val skipMissingBones: Boolean = false,
    )

    val apply = object : Operation<Apply>(
        "animation.apply", "Adds an animation to an entity's Animator (and the Animator if it has none); the entity needs a skeleton", OpKind.EDIT,
        listOf(
            SCENE, ENTITY,
            OpParam("animation", OpParamType.PATH, required = true, doc = "Animation file (.skanim, .fbx, .glb...), absolute or relative to the project folder"),
            OpParam(
                "name", OpParamType.STRING, required = false,
                doc = "Which animation of a file with several, by its name in the file (default: the first)",
            ),
            OpParam(
                "skipMissingBones", OpParamType.BOOL, required = false,
                doc = "Apply it even if it moves bones the skeleton lacks; their tracks are left out (default: false)",
            ),
        ),
    ) {
        override fun parse(args: OpArgs): Apply {
            val path = args.string("animation")
            val name = args.optString("name")
            val animation = Ref { session: EditorSession ->
                val file = projectFile(session, path)
                if (!file.isFile) throw OpFailure("Animation file not found: ${file.path}")
                val animations = AnimationLoader().loadAnimations(file.path)
                val names = animations.joinToString { it.name }
                (if (name == null) animations.firstOrNull() else animations.firstOrNull { it.name == name })
                    ?: throw OpFailure("No animation${name?.let { " '$it'" }.orEmpty()} in ${file.name} (has: $names)")
            }
            val entity = entityRef(args)
            return Apply(Ref { listOf(entity.resolve(it)) }, animation, args.optBool("skipMissingBones") ?: false)
        }
        override fun run(session: EditorSession, args: Apply): OpResult {
            val entities = args.entities.resolve(session)
            val animation = args.animation.resolve(session)
            val logger = session.engine.logger
            val commands = entities.map { ApplyAnimationCommand(it, animation, logger, args.skipMissingBones) }
            val steps = commands.map { command -> { command } }
            val all = commands.singleOrNull() ?: CompositeCommand("command.CompositeCommand.apply_animation", steps)
            session.execute(all)
            val skipped = commands.flatMap { it.missingBones }.distinct()
            return OpResult.Ok(buildJsonObject {
                put("changed", true)
                if (skipped.isNotEmpty()) put("skippedBones", JsonArray(skipped.map(::JsonPrimitive)))
            })
        }
    }

    fun createClip(clip: SkClip, file: File, execute: (Command) -> Unit): CreateAnimationClipCommand =
        CreateAnimationClipCommand(clip, file).also(execute)

    data class NewClip(val clip: Ref<SkClip>, val file: Ref<File>)

    val createClipOp = object : Operation<NewClip>(
        "animation.createClip", "Writes a new .skanim clip, from its JSON or converted from another animation file", OpKind.FILE,
        listOf(
            PATH,
            OpParam("clip", OpParamType.JSON, required = false, doc = "The clip, as a .skanim file holds it"),
            OpParam("source", OpParamType.PATH, required = false, doc = "Or: an animation file to convert (its first animation)"),
        ),
    ) {
        override fun parse(args: OpArgs): NewClip {
            val path = args.string("path")
            val json = args.json("clip")
            val source = args.optString("source")
            val clip: Ref<SkClip> = when {
                json != null && source == null -> Ref.live(clipFrom(json.toString(), "clip"))
                json == null && source != null -> Ref { session ->
                    val file = projectFile(session, source)
                    if (!file.isFile) throw OpFailure("Animation file not found: ${file.path}")
                    val animation = AnimationLoader().loadAnimations(file.path).firstOrNull() ?: throw OpFailure("No animation in ${file.name}")
                    SkAnimFormat.fromAnimation(animation).copy(name = File(path).nameWithoutExtension)
                }
                else -> throw OpFailure("animation.createClip needs either 'clip' or 'source'")
            }
            return NewClip(clip, Ref { projectFile(it, path) })
        }
        override fun run(session: EditorSession, args: NewClip): OpResult {
            val file = args.file.resolve(session)
            if (file.exists()) throw OpFailure("${file.name} already exists")
            createClip(args.clip.resolve(session), file, session::execute)
            return edited(true)
        }
    }

    fun editClip(doc: ClipDocument, before: SkClip, after: SkClip, action: String, execute: (Command) -> Unit) =
        execute(ClipEditCommand(doc, before, after, action))

    val editClipOp = object : Operation<Pair<String, SkClip>>(
        "animation.editClip", "Replaces a .skanim clip's content (keys, events, properties) and writes the file", OpKind.EDIT,
        listOf(PATH, OpParam("clip", OpParamType.JSON, required = true, doc = "The whole edited clip, as a .skanim file holds it")),
    ) {
        override fun parse(args: OpArgs) = args.string("path") to clipFrom((args.json("clip") ?: throw OpFailure("Missing 'clip'")).toString(), "clip")
        override fun run(session: EditorSession, args: Pair<String, SkClip>): OpResult {
            val (path, after) = args
            val doc = openClip(projectFile(session, path))
            if (doc.clip == after) return edited(false)
            editClip(doc, doc.clip, after, "edit_clip", session::execute)
            saveClip(doc, session::execute)
            return edited(true)
        }
    }

    fun saveClip(doc: ClipDocument, execute: (Command) -> Unit): SaveAnimationClipCommand =
        SaveAnimationClipCommand(doc).also(execute)

    val saveClipOp = object : Operation<String>(
        "animation.saveClip", "Rewrites a .skanim clip in the editor's format (validates it)", OpKind.FILE, listOf(PATH),
    ) {
        override fun parse(args: OpArgs) = args.string("path")
        override fun run(session: EditorSession, args: String): OpResult {
            saveClip(openClip(projectFile(session, args)), session::execute)
            return edited(true)
        }
    }

    fun createController(
        asset: AnimationControllerAsset, file: File, projectRoot: File?, execute: (Command) -> Unit,
    ): CreateControllerCommand = CreateControllerCommand(asset, file, projectRoot).also(execute)

    val createControllerOp = object : Operation<Pair<String, AnimationControllerAsset>>(
        "animation.createController", "Writes a new animator controller asset (.controller.json)", OpKind.FILE,
        listOf(PATH, OpParam("controller", OpParamType.JSON, required = true, doc = "The controller, as a .controller.json file holds it")),
    ) {
        override fun parse(args: OpArgs) = args.string("path") to controllerFrom(args.json("controller") ?: throw OpFailure("Missing 'controller'"))
        override fun run(session: EditorSession, args: Pair<String, AnimationControllerAsset>): OpResult {
            createController(args.second, projectFile(session, args.first), projectRoot(session), session::execute)
            return edited(true)
        }
    }

    fun editController(doc: ControllerDocument, before: AnimationControllerAsset, after: AnimationControllerAsset, action: ControllerAction, execute: (Command) -> Unit) =
        execute(ControllerEditCommand(doc, before, after, action))

    val editControllerOp = object : Operation<Pair<String, AnimationControllerAsset>>(
        "animation.editController", "Replaces an animator controller's content (states, transitions, parameters, layers) and writes the file", OpKind.EDIT,
        listOf(PATH, OpParam("controller", OpParamType.JSON, required = true, doc = "The whole edited controller, as a .controller.json file holds it")),
    ) {
        override fun parse(args: OpArgs) = args.string("path") to controllerFrom(args.json("controller") ?: throw OpFailure("Missing 'controller'"))
        override fun run(session: EditorSession, args: Pair<String, AnimationControllerAsset>): OpResult {
            val (path, controller) = args
            val doc = openController(session, path)
            val after = controller.withClipReferences(projectRoot(session))
            if (doc.asset == after) return edited(false)
            editController(doc, doc.asset, after, ControllerAction.SET_CONTROLLER, session::execute)
            saveController(doc, projectRoot(session), session::execute)
            return edited(true)
        }
    }

    fun saveController(doc: ControllerDocument, projectRoot: File?, execute: (Command) -> Unit): SaveControllerCommand =
        SaveControllerCommand(doc, projectRoot).also(execute)

    val saveControllerOp = object : Operation<String>(
        "animation.saveController", "Rewrites an animator controller asset in the editor's format", OpKind.FILE, listOf(PATH),
    ) {
        override fun parse(args: OpArgs) = args.string("path")
        override fun run(session: EditorSession, args: String): OpResult {
            saveController(openController(session, args), projectRoot(session), session::execute)
            return edited(true)
        }
    }

    val all: List<Operation<*>> = listOf(
        setController, setMask, setRootMotion, setLod, createIkTarget, apply,
        createClipOp, editClipOp, saveClipOp, createControllerOp, editControllerOp, saveControllerOp,
    )

    private fun projectRoot(session: EditorSession): File? = session.project.getProjectDirectory()

    private fun controllerPath(session: EditorSession, path: String): String {
        val paths = session.engine.serializer.assetPaths
        val found = paths.resolveReference(path)
        return if (EngineDefaults.isReference(found)) found else paths.absolute(found)
    }

    private fun clipFrom(text: String, name: String): SkClip = try {
        SkAnimFormat.decode(text)
    } catch (e: IllegalArgumentException) {
        throw OpFailure("'$name' is not a valid clip: ${e.message}")
    }

    private fun controllerFrom(json: JsonElement): AnimationControllerAsset {
        if (json !is JsonObject) throw OpFailure("'controller' must be an object")
        return try {
            animationControllerFromJson(json.toString())
        } catch (e: IllegalArgumentException) {
            throw OpFailure("'controller' is not valid: ${e.message}")
        }
    }

    private fun openClip(file: File): ClipDocument {
        if (!file.isFile) throw OpFailure("Clip not found: ${file.path}")
        return ClipDocument(file, clipFrom(file.readText(), file.name))
    }

    private fun openController(session: EditorSession, path: String): ControllerDocument {
        val file = projectFile(session, path)
        if (!file.isFile) throw OpFailure("Controller not found: ${file.path}")
        val asset = try {
            animationControllerFromJson(file.readText())
        } catch (e: IllegalArgumentException) {
            throw OpFailure("${file.name} is not a valid controller: ${e.message}")
        }
        return ControllerDocument(path, file, asset)
    }
}
