package com.pafoid.skate.editor.animation.controllereditor

import com.pafoid.skate.engine.animation.graph.NodePos
import com.pafoid.skate.engine.animation.graph.StateDef
import com.pafoid.skate.engine.animation.graph.TransitionDef

data class CopiedStates(val states: List<StateDef>, val transitions: List<TransitionDef>, val positions: Map<String, NodePos>)
