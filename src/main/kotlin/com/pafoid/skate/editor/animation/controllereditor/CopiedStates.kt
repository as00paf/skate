package com.pafoid.skate.editor.animation.controllereditor

import com.pafoid.skate.engine.animation.graph.NodePos
import com.pafoid.skate.engine.animation.graph.StateDef
import com.pafoid.skate.engine.animation.graph.TransitionDef

/** States copied with Ctrl+C (ANI-21 Q8): pasted into this or another controller open in the window. */
data class CopiedStates(val states: List<StateDef>, val transitions: List<TransitionDef>, val positions: Map<String, NodePos>)
