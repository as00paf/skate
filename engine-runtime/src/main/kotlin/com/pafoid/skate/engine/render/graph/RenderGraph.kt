package com.pafoid.skate.engine.render.graph

import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.render.EngineStats
import com.pafoid.skate.engine.render.renderer.passes.RenderPass
import com.pafoid.skate.engine.render.renderer.passes.StagedRenderPass
import com.pafoid.skate.engine.render.rhi.RhiCommandList
import com.pafoid.skate.engine.render.rhi.RhiContext
import com.pafoid.skate.engine.render.rhi.RhiDevice
import com.pafoid.skate.engine.render.rhi.RhiTimer
import java.util.IdentityHashMap

/**
 * GPU times come from an [RhiTimer], read a few frames late without stalling (-1 while unknown or when the device has
 * no timer queries). A null [device] (unit tests) skips GPU timing.
 */
class RenderGraph(
    /** Resources read outside the graph: what the frame is for. Culling keeps the passes these need. */
    private val outputs: Set<String> = RenderResourceIds.GRAPH_OUTPUTS,
    private val device: () -> RhiDevice? = { RhiContext.device },
) {
    /** Declaration order. */
    private val passes = mutableListOf<RenderPass>()

    /** Execution order, compiled from the declared reads and writes. */
    private var ordered: List<RenderPass> = emptyList()
    private var declarations: List<PassDeclaration> = emptyList()
    private var order = IntArray(0)
    private var problems: List<String> = emptyList()
    private var orderDirty = true

    /** By declaration index: enabled, but no running pass needs its outputs. */
    private var skippedByDeclaration = BooleanArray(0)

    /** By execution position. */
    private var skipped = BooleanArray(0)

    fun addPass(pass: RenderPass) {
        passes.add(pass)
        orderDirty = true
    }

    /** In execution order. */
    fun getAllPasses(): List<RenderPass> {
        refresh()
        return ordered.toList()
    }

    fun getPassByName(name: String): RenderPass? {
        return passes.find { it.name == name }
    }

    /**
     * Empty when every read has a writer (or is optional), no read-modify-write pass precedes the first writer of its
     * resource, and there is no cycle. Looks at every declared pass, enabled or not.
     */
    fun validate(): List<String> {
        refresh()
        return problems
    }

    /** True when the graph skips [pass] this frame: enabled, but nothing that runs reads what it writes. */
    fun isSkipped(pass: RenderPass): Boolean {
        refresh()
        val k = ordered.indexOf(pass)
        return k >= 0 && skipped[k]
    }

    private val gpuTimers = IdentityHashMap<RenderPass, RhiTimer>()
    private var passDraws = IntArray(0)

    fun execute(scene: Scene) {
        refresh()
        val d = device()
        val cmd = d?.commandList()

        for (k in ordered.indices) {
            val pass = ordered[k]
            if (pass.isEnabled && !skipped[k]) pass.prepare()
        }

        if (passDraws.size < ordered.size) passDraws = IntArray(ordered.size)
        for (k in ordered.indices) {
            val pass = ordered[k]
            passDraws[k] = 0
            if (pass.isEnabled && !skipped[k]) runPass(k, pass, scene, d, cmd) else pass.gpuTimeNs = -1
        }

        // Disabled passes may need cleanup too
        for (k in ordered.indices) ordered[k].cleanup()

        // Read once, after the frame's commands
        for (k in ordered.indices) {
            val pass = ordered[k]
            if (pass.isEnabled && !skipped[k]) gpuTimers[pass]?.let { pass.gpuTimeNs = it.latestNs }
        }
    }

    private fun runPass(k: Int, pass: RenderPass, scene: Scene, d: RhiDevice?, cmd: RhiCommandList?) {
        val timer = d?.let { gpuTimers.getOrPut(pass) { it.createTimer() } }
        timer?.let { cmd?.beginTimer(it) }
        val drawsBefore = EngineStats.drawCalls.get()
        try {
            pass.executeWithTiming(scene)
        } finally {
            timer?.let { cmd?.endTimer(it) }
            passDraws[k] = EngineStats.drawCalls.get() - drawsBefore
        }
    }

    fun clear() {
        gpuTimers.values.forEach { it.close() }
        gpuTimers.clear()
        passes.clear()
        orderDirty = true
    }

    private var info: RenderGraphInfo? = null
    private var version = 0

    /** Signature the culling was computed for, and the one the cached [info] was built for. */
    private val cullSignature = Signature()
    private val infoSignature = Signature()
    private var scratch = LongArray(1)
    private var scratchWords = 0

    /**
     * Rebuilt (with a new version) only when the pass list or any pass/stage enabled flag changed, whoever changed it
     * (`isEnabled` is a public var). Checking costs one bit per pass and stage and allocates nothing.
     */
    fun info(): RenderGraphInfo {
        val structureChanged = refresh()
        val cached = info
        if (cached != null && !structureChanged && infoSignature.matches(scratch, scratchWords)) return cached
        infoSignature.store(scratch, scratchWords)
        return build(++version).also { info = it }
    }

    /**
     * Recompiles the order when the pass list changed and the culling when any enabled flag changed; leaves the
     * current signature in [scratch]. True when the order was recompiled.
     */
    private fun refresh(): Boolean {
        val recompiled = orderDirty
        if (orderDirty) compileOrder()
        computeSignature()
        if (recompiled || !cullSignature.matches(scratch, scratchWords)) {
            cullSignature.store(scratch, scratchWords)
            cull()
        }
        return recompiled
    }

    private fun compileOrder() {
        orderDirty = false
        declarations = passes.map { pass ->
            val reads = pass.inputs.toList()
            val optional = pass.optionalInputs.filterTo(HashSet()) { it in reads }
            PassDeclaration(pass.name, reads, optional, pass.outputs.toList())
        }
        val compiled = RenderGraphCompiler.order(declarations)
        order = compiled.order
        problems = compiled.problems
        ordered = order.map { passes[it] }
        skippedByDeclaration = BooleanArray(passes.size)
        skipped = BooleanArray(passes.size)
        infoSignature.invalidate()
    }

    private fun cull() {
        RenderGraphCompiler.cull(declarations, order, { passes[it].isEnabled }, outputs, skippedByDeclaration)
        for (k in order.indices) skipped[k] = skippedByDeclaration[order[k]]
    }

    private fun computeSignature() {
        val words = (signatureBits() + 63) / 64
        if (scratch.size < words) scratch = LongArray(words)
        scratch.fill(0L)
        scratchWords = words
        var bit = 0
        for (k in ordered.indices) {
            val pass = ordered[k]
            if (pass.isEnabled) setBit(bit)
            bit++
            if (pass is StagedRenderPass) bit = setStageBits(pass, bit)
        }
    }

    private fun setStageBits(pass: StagedRenderPass, first: Int): Int {
        var bit = first
        for (s in 0 until pass.stageCount) {
            if (pass.isStageEnabled(s)) setBit(bit)
            bit++
        }
        return bit
    }

    private fun signatureBits(): Int {
        var bits = 0
        for (k in ordered.indices) {
            val pass = ordered[k]
            bits += 1 + ((pass as? StagedRenderPass)?.stageCount ?: 0)
        }
        return maxOf(bits, 1)
    }

    private fun setBit(bit: Int) {
        scratch[bit ushr 6] = scratch[bit ushr 6] or (1L shl (bit and 63))
    }

    private class Signature {
        private var words = LongArray(1)
        private var count = -1

        fun matches(scratch: LongArray, scratchWords: Int): Boolean {
            var same = scratchWords == count
            var w = 0
            while (same && w < scratchWords) {
                same = scratch[w] == words[w]
                w++
            }
            return same
        }

        fun store(scratch: LongArray, scratchWords: Int) {
            if (words.size < scratchWords) words = LongArray(scratchWords)
            scratch.copyInto(words, 0, 0, scratchWords)
            count = scratchWords
        }

        fun invalidate() {
            count = -1
        }
    }

    private fun build(version: Int) = RenderGraphInfo(version, ordered.mapIndexed { k, pass ->
        val staged = pass as? StagedRenderPass
        PassInfo(
            id = pass.name,
            labelKey = pass.labelKey,
            descriptionKey = pass.descriptionKey,
            reads = pass.inputs.toList(),
            writes = pass.outputs.toList(),
            required = !pass.canDisable,
            enabled = pass.isEnabled,
            onDemand = pass.onDemand,
            stages = if (staged == null) emptyList() else (0 until staged.stageCount).map { s ->
                StageInfo(staged.stageId(s), staged.stageLabelKey(s), staged.isStageEnabled(s), true, staged.stagesActive)
            },
            skipped = skipped[k],
        )
    }, problems)

    /**
     * Indexed like the passes of [info] (execution order); a skipped pass reads like a disabled one. Allocates nothing
     * once [into] is large enough. On-demand passes stay out of the frame totals.
     */
    fun readTimings(into: PassTimings) {
        into.version = info().version
        into.resize(ordered.size)
        var frameGpu = 0L
        var frameCpu = 0L
        var anyGpu = false
        for (i in ordered.indices) {
            val pass = ordered[i]
            val enabled = pass.isEnabled && !skipped[i]
            val gpu = if (enabled) pass.gpuTimeNs else -1L
            val cpu = if (enabled) pass.executionTimeNs else -1L
            into.cpuNs[i] = cpu
            into.gpuNs[i] = gpu
            into.draws[i] = if (enabled && i < passDraws.size) passDraws[i] else 0
            if (pass.onDemand) {
                // GPU results arrive frames late and mostly time idle frames, so keep the CPU time of real renders.
                if (enabled && pass.ranThisFrame && cpu >= 0L) into.lastMeasuredNs[i] = cpu
                continue
            }
            if (gpu >= 0L) into.lastMeasuredNs[i] = gpu else if (cpu >= 0L) into.lastMeasuredNs[i] = cpu
            if (!enabled) continue
            if (gpu >= 0L) { frameGpu += gpu; anyGpu = true }
            if (cpu > 0L) frameCpu += cpu
        }
        into.frameGpuNs = if (anyGpu) frameGpu else -1L
        into.frameCpuNs = frameCpu
        into.gpuTimersAvailable = anyGpu
    }

    /** False when there is no such pass or it is required. */
    fun setEnabled(passId: String, enabled: Boolean): Boolean {
        val pass = getPassByName(passId) ?: return false
        if (!pass.canDisable) return false
        pass.isEnabled = enabled
        return true
    }

    fun setStageEnabled(passId: String, stageId: String, enabled: Boolean): Boolean {
        val pass = getPassByName(passId) as? StagedRenderPass ?: return false
        for (s in 0 until pass.stageCount) {
            if (pass.stageId(s) == stageId) return pass.setStageEnabled(s, enabled)
        }
        return false
    }
}
