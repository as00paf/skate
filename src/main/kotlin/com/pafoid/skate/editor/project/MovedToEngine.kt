package com.pafoid.skate.editor.project

import com.pafoid.skate.engine.project.Project as EngineProject
import com.pafoid.skate.engine.project.GameplaySettings as EngineGameplaySettings

/*
 * ECS-48 (TLG-12 §6 slice 1): these types moved to the engine so the runtime imports no editor package. The aliases
 * keep branches written before the move compiling; new code imports the engine types. Remove once those branches have
 * merged. Runtime code (engine/, game/) may not use them: RuntimeEditorIndependenceGuardTest.
 */

typealias Project = EngineProject
typealias GameplaySettings = EngineGameplaySettings
