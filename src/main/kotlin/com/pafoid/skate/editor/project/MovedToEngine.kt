package com.pafoid.skate.editor.project

import com.pafoid.skate.engine.project.Project as EngineProject
import com.pafoid.skate.engine.project.GameplaySettings as EngineGameplaySettings

/* These types moved to the engine so the runtime imports no editor package. */

typealias Project = EngineProject
typealias GameplaySettings = EngineGameplaySettings
