package com.pafoid.skate.editor.project

import com.pafoid.skate.engine.project.GameplaySettings as EngineGameplaySettings
import com.pafoid.skate.engine.project.Project as EngineProject

/* These types moved to the engine so the runtime imports no editor package. */

typealias Project = EngineProject
typealias GameplaySettings = EngineGameplaySettings
