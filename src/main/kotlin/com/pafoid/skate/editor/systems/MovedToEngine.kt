package com.pafoid.skate.editor.systems

import com.pafoid.skate.engine.ecs.ScenePlaySnapshot as EngineScenePlaySnapshot
import com.pafoid.skate.engine.assets.project.FbxClassifier as EngineFbxClassifier

/*
 * These types moved to the engine so the runtime imports no editor package. The aliases keep branches written before
 * the move compiling; new code imports the engine types. Remove once those branches have merged. Runtime code (engine/,
 * game/) may not use them: RuntimeEditorIndependenceGuardTest.
 */

typealias ScenePlaySnapshot = EngineScenePlaySnapshot
typealias FbxClassifier = EngineFbxClassifier
