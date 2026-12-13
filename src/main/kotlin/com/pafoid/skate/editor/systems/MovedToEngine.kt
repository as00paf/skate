package com.pafoid.skate.editor.systems

import com.pafoid.skate.engine.ecs.ScenePlaySnapshot as EngineScenePlaySnapshot
import com.pafoid.skate.engine.assets.project.FbxClassifier as EngineFbxClassifier

/* These types moved to the engine so the runtime imports no editor package. */

typealias ScenePlaySnapshot = EngineScenePlaySnapshot
typealias FbxClassifier = EngineFbxClassifier
