package com.pafoid.skate.editor.ui.windows.rendergraph

import com.pafoid.skate.engine.render.graph.PassInfo
import com.pafoid.skate.engine.render.graph.RenderGraphInfo
import com.pafoid.skate.engine.render.graph.StageInfo
import com.pafoid.skate.testing.orFail
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import kotlin.math.abs

class RenderGraphLayoutTest {
    private val measure = { text: String -> text.length * 7f }
    private val label = { key: String -> key.substringAfterLast('.') }

    private fun pass(id: String, reads: List<String> = emptyList(), writes: List<String> = emptyList(), required: Boolean = false,
                     enabled: Boolean = true, onDemand: Boolean = false, stages: List<StageInfo> = emptyList()) =
        PassInfo(id, "lbl.render_pass.$id", "lbl.render_pass.$id.desc", reads, writes, required, enabled, onDemand, stages)

    private val effects = listOf("SSAO", "BLOOM", "TONEMAPPING", "GAMMA_CORRECTION", "FXAA")
        .map { StageInfo(it, "lbl.post_process.${it.lowercase()}", it == "FXAA", true, true) }

    private fun realGraph(shadowWrites: List<String> = listOf("ShadowMap", "LocalShadowMap"), version: Int = 1, debugEnabled: Boolean = true) =
        RenderGraphInfo(version, listOf(
            pass("ShadowPass", writes = shadowWrites),
            pass("PickingPass", writes = listOf("PickingIds"), onDemand = true),
            pass("GeometryPass", listOf("ShadowMap", "LocalShadowMap"), listOf("SceneColor", "SceneDepth"), required = true),
            pass("ParticlePass", listOf("SceneColor", "SceneDepth"), listOf("SceneColor")),
            pass("PostProcessPass", listOf("SceneColor", "SceneDepth"), listOf("SceneColor"), stages = effects),
            pass("DebugPass", listOf("SceneDepth"), listOf("SceneColor"), enabled = debugEnabled),
            pass("UiPass", writes = listOf("SceneColor")),
        ))

    private fun layout(info: RenderGraphInfo = realGraph(), expanded: Set<String> = emptySet()) =
        RenderGraphLayout.candidates(info, measure, label, expanded).first()

    private fun longGraph() = RenderGraphInfo(1, List(17) { i ->
        val reads = listOfNotNull("r${i - 1}", "r${i - 5}".takeIf { i % 2 == 0 }, "r0".takeIf { i % 3 == 0 })
        pass("Pass$i", reads.distinct(), listOf("r$i", "extra$i"))
    })

    @Test
    fun Columns_FollowExecutionOrder() {
        val nodes = layout().nodes
        assertEquals(realGraph().passes.map { it.id }, nodes.map { it.pass.id })
        nodes.zipWithNext().forEach { (a, b) -> assertTrue(a.rect.right < b.rect.x, "${a.pass.id} before ${b.pass.id}") }
    }

    @Test
    fun Nodes_DoNotOverlap_AndFitInTheGraph_WhateverTheRows() {
        RenderGraphLayout.candidates(longGraph(), measure, label).forEach { l ->
            val rects = l.nodes.map { it.rect }
            rects.forEachIndexed { i, a ->
                rects.drop(i + 1).forEach { b -> assertFalse(a.overlaps(b), "${l.rows} rows") }
            }
            assertTrue(rects.all { it.right <= l.width && it.bottom <= l.height }, "${l.rows} rows")
            assertEquals(l.rows, rects.map { it.y }.distinct().size)
        }
    }

    @Test
    fun Edges_GoAroundTheNodes_WhateverTheRows() {
        RenderGraphLayout.candidates(longGraph(), measure, label).forEach { l ->
            l.edges.forEach { e ->
                e.points.zipWithNext().forEach { (a, b) ->
                    val line = GraphRect(
                        minOf(a.first, b.first), minOf(a.second, b.second),
                        abs(a.first - b.first), abs(a.second - b.second),
                    )
                    val crossed = l.nodes.filter { it.rect.overlaps(line) }.map { it.pass.id }
                    assertEquals(emptyList<String>(), crossed, "${l.rows} rows: ${e.fromNode}->${e.toNode} at $a to $b")
                    assertTrue(minOf(a.first, a.second) >= 0f && a.first <= l.width && a.second <= l.height)
                }
            }
        }
    }

    @Test
    fun Edges_LinkTheLatestEarlierWriterToEachReader() {
        val info = realGraph()
        val l = layout(info)
        l.edges.forEach { e ->
            assertTrue(e.fromNode < e.toNode)
            assertTrue(e.resource in info.passes[e.fromNode].writes)
            assertTrue(e.resource in info.passes[e.toNode].reads)
            val later = (e.fromNode + 1 until e.toNode).filter { e.resource in info.passes[it].writes }
            assertTrue(later.isEmpty(), "${e.resource}: a later writer exists between ${e.fromNode} and ${e.toNode}")
        }
        val sceneColor = l.edges.filter { it.resource == "SceneColor" }.map { it.fromNode to it.toNode }
        assertEquals(listOf(2 to 3, 3 to 4), sceneColor)
        l.edges.forEach { e ->
            val from = l.nodes[e.fromNode].outputs.first { it.resource == e.resource }
            val to = l.nodes[e.toNode].inputs.first { it.resource == e.resource }
            assertEquals(from.x to from.y, e.points.first())
            assertEquals(to.x to to.y, e.points.last())
        }
    }

    @Test
    fun Neighbours_LinkDirectly_AndLongerLinksOfTwoResourcesNeverShareALane() {
        val l = layout()
        l.edges.forEach { e ->
            assertEquals(e.toNode - e.fromNode == 1, e.lane == 0, "${e.resource} ${e.fromNode}->${e.toNode}")
        }
        val lanes = l.edges.filter { it.lane > 0 }.groupBy({ it.resource }, { it.lane })
        assertEquals(setOf("ShadowMap", "LocalShadowMap", "SceneDepth"), lanes.keys)
        assertNotEquals(lanes["ShadowMap"], lanes["LocalShadowMap"])
        assertEquals(1, lanes.getValue("SceneDepth").distinct().size, "links of one output run together")
    }

    @Test
    fun NoShadowMaps_ReadsWithoutAWriterGetNoEdgeAndADimmedPin() {
        val l = layout(realGraph(shadowWrites = emptyList()))
        assertTrue(l.nodes[0].outputs.isEmpty(), "NoShadowPass writes nothing (R3)")
        val geometry = l.nodes[2]
        assertEquals(listOf(false, false), geometry.inputs.map { it.hasWriter })
        assertTrue(l.edges.none { it.resource == "ShadowMap" || it.resource == "LocalShadowMap" })
        assertTrue(l.nodes[3].inputs.all { it.hasWriter })
    }

    @Test
    fun Nodes_GrowWithTheirLabels() {
        val short = layout().nodes[2].rect.w
        val longLabel = { key: String -> if (key == "lbl.render_pass.GeometryPass") "x".repeat(60) else label(key) }
        val long = RenderGraphLayout.candidates(realGraph(), measure, longLabel).first().nodes[2].rect.w
        assertTrue(long > short)
        assertTrue(long >= 60 * 7f)
    }

    @Test
    fun ExpandingPostProcess_AddsOneRowPerEffect() {
        val closed = layout().nodes[4]
        val open = layout(expanded = setOf("PostProcessPass")).nodes[4]
        assertTrue(closed.stageRows.isEmpty())
        assertEquals(5, open.stageRows.size)
        assertEquals(5 * GraphLayoutStyle().lineHeight, open.rect.h - closed.rect.h, 0.01f)
        assertTrue(open.expander != null && layout().nodes[2].expander == null)
    }

    @Test
    fun RequiredPassHasNoToggle() {
        val nodes = layout().nodes
        assertEquals(null, nodes[2].toggle)
        assertTrue(nodes.filter { it.index != 2 }.all { it.toggle != null })
    }

    @Test
    fun DisablingAPass_DoesNotMoveAnything() {
        val on = layout(realGraph(debugEnabled = true))
        val off = layout(realGraph(debugEnabled = false))
        assertEquals(on.nodes.map { it.rect }, off.nodes.map { it.rect })
        assertEquals(on.edges.map { it.points }, off.edges.map { it.points })
    }

    @Test
    fun Best_WrapsIntoRowsUntilTheGraphIsAsLargeAsTheViewAllows() {
        val layouts = RenderGraphLayout.candidates(longGraph(), measure, label)
        fun rows(w: Float, h: Float) = RenderGraphLayout.best(layouts, w, h).rows
        assertEquals(1, rows(9000f, 900f), "fits at full size")
        assertTrue(rows(1800f, 900f) in 2..6, "${rows(1800f, 900f)}")
        assertEquals(17, rows(200f, 4000f))
    }

    @Test
    fun HitTest_FindsToggleExpanderStagePinAndNode() {
        val l = layout(expanded = setOf("PostProcessPass"))
        val shadow = l.nodes[0]
        val toggle = shadow.toggle.orFail()
        assertEquals(GraphHit.Toggle(0), GraphHitTest.at(l, toggle.x + 1, toggle.y + 1))
        val post = l.nodes[4]
        val expander = post.expander.orFail()
        assertEquals(GraphHit.Expander(4), GraphHitTest.at(l, expander.x + 1, expander.y + 1))
        assertEquals(GraphHit.Stage(4, 2), GraphHitTest.at(l, post.stageRows[2].x + 20, post.stageRows[2].y + 2))
        val pin = l.nodes[2].inputs[0]
        assertEquals(GraphHit.Pin(2, "ShadowMap", true), GraphHitTest.at(l, pin.x + 1, pin.y))
        assertEquals(GraphHit.Node(3), GraphHitTest.at(l, l.nodes[3].timingRow.x + 5, l.nodes[3].timingRow.y + 2))
        assertEquals(null, GraphHitTest.at(l, -50f, -50f))
    }

    @Test
    fun View_FitContainsTheGraphAndNeverZoomsPastOneToOne() {
        val l = layout()
        val view = RenderGraphView()
        view.fit(l.width, l.height, 600f, 250f)
        assertTrue(view.zoom < 1f)
        l.nodes.forEach { n ->
            assertTrue(view.toScreenX(n.rect.x) >= -0.01f && view.toScreenX(n.rect.right) <= 600.01f)
            assertTrue(view.toScreenY(n.rect.y) >= -0.01f && view.toScreenY(n.rect.bottom) <= 250.01f)
        }
        view.fit(100f, 50f, 600f, 250f)
        assertEquals(1f, view.zoom)
        assertEquals(250f, view.panX, 0.01f, "centred")
    }

    @Test
    fun View_ZoomKeepsThePointUnderTheCursorFixed() {
        val view = RenderGraphView()
        view.panBy(30f, -12f)
        val wx = view.toWorldX(200f)
        val wy = view.toWorldY(80f)
        view.zoomAt(1.6f, 200f, 80f)
        assertEquals(200f, view.toScreenX(wx), 0.01f)
        assertEquals(80f, view.toScreenY(wy), 0.01f)
        repeat(30) { view.zoomAt(2f, 0f, 0f) }
        assertEquals(RenderGraphView.MAX_ZOOM, view.zoom)
        repeat(30) { view.zoomAt(0.5f, 0f, 0f) }
        assertEquals(RenderGraphView.MIN_ZOOM, view.zoom)
    }

    @Test
    fun View_StaysFittedUntilTheUserMovesIt() {
        val view = RenderGraphView()
        view.fit(1000f, 100f, 500f, 100f)
        assertTrue(view.fitted)
        view.zoomAt(1.1f, 0f, 0f)
        assertFalse(view.fitted)
    }

    @Test
    fun Cache_RebuildsOnlyWhenVersionExpansionOrFontChange_AndKeepsTheRowsOnRequest() {
        val cache = RenderGraphLayoutCache { RenderGraphLayout.candidates(longGraph(), measure, label) }
        val wide = cache.get(1, emptySet(), 16f, 9000f, 900f)
        repeat(10) { cache.get(1, emptySet(), 16f, 9000f + it, 900f) }
        assertEquals(1, cache.computeCount)

        cache.keepRows = true
        assertEquals(wide.rows, cache.get(1, emptySet(), 16f, 200f, 4000f).rows)
        cache.keepRows = false
        assertEquals(17, cache.get(1, emptySet(), 16f, 200f, 4000f).rows)
        assertEquals(1, cache.computeCount)

        cache.get(2, emptySet(), 16f, 9000f, 900f)
        cache.get(2, setOf("Pass3"), 16f, 9000f, 900f)
        cache.get(2, setOf("Pass3"), 18f, 9000f, 900f)
        assertEquals(4, cache.computeCount)
    }
}
