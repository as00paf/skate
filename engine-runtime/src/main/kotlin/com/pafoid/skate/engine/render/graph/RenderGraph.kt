package com.pafoid.skate.engine.render.graph

import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.render.EngineStats
import com.pafoid.skate.engine.render.renderer.passes.RenderPass
import com.pafoid.skate.engine.render.renderer.passes.StagedRenderPass
import com.pafoid.skate.engine.render.rhi.RhiContext
import com.pafoid.skate.engine.render.rhi.RhiDevice
import com.pafoid.skate.engine.render.rhi.RhiTimer
import java.util.IdentityHashMap

/**
 * GPU times come from an [RhiTimer], read a few frames late without stalling (-1 while unknown or when the device has
 * no timer queries). A null [device] (unit tests) skips GPU timing.
 */
class RenderGraph(private val device: () -> RhiDevice? = { RhiContext.device }) {
    private val passes = mutableListOf<RenderPass>()

    fun addPass(pass: RenderPass) {
        passes.add(pass)
        structureChanged = true
    }

    fun getAllPasses(): List<RenderPass> = passes.toList()

    fun getPassByName(name: String): RenderPass? {
        return passes.find { it.name == name }
    }

    private val gpuTimers = IdentityHashMap<RenderPass, RhiTimer>()
    private var passDraws = IntArray(0)

    fun execute(scene: Scene) {
        val d = device()
        val cmd = d?.commandList()

        for (pass in passes) if (pass.isEnabled) pass.prepare()

        if (passDraws.size < passes.size) passDraws = IntArray(passes.size)
        for (i in passes.indices) {
            val pass = passes[i]
            passDraws[i] = 0
            if (!pass.isEnabled) {
                pass.gpuTimeNs = -1
                continue
            }
            val timer = d?.let { gpuTimers.getOrPut(pass) { it.createTimer() } }
            timer?.let { cmd?.beginTimer(it) }
            val drawsBefore = EngineStats.drawCalls.get()
            try {
                pass.executeWithTiming(scene)
            } finally {
                timer?.let { cmd?.endTimer(it) }
                passDraws[i] = EngineStats.drawCalls.get() - drawsBefore
            }
        }

        // Disabled passes may need cleanup too
        passes.forEach { it.cleanup() }

        // Read once, after the frame's commands
        for ((pass, timer) in gpuTimers) if (pass.isEnabled) pass.gpuTimeNs = timer.latestNs
    }

    fun clear() {
        gpuTimers.values.forEach { it.close() }
        gpuTimers.clear()
        passes.clear()
        structureChanged = true
    }

    private var info: RenderGraphInfo? = null
    private var version = 0
    private var structureChanged = true

    /** The cached [info] is current while this matches. */
    private var signature = LongArray(1)
    private var scratch = LongArray(1)

    /**
     * Rebuilt (with a new version) only when the pass list or any pass/stage enabled flag changed, whoever changed it
     * (`isEnabled` is a public var). Checking costs one bit per pass and stage and allocates nothing.
     */
    fun info(): RenderGraphInfo {
        val bits = signatureBits()
        val words = (bits + 63) / 64
        if (scratch.size < words) scratch = LongArray(words)
        scratch.fill(0L)
        var bit = 0
        for (i in passes.indices) {
            val pass = passes[i]
            if (pass.isEnabled) setBit(bit)
            bit++
            if (pass is StagedRenderPass) {
                for (s in 0 until pass.stageCount) {
                    if (pass.isStageEnabled(s)) setBit(bit)
                    bit++
                }
            }
        }
        val cached = info
        if (cached != null && !structureChanged && sameSignature(words)) return cached

        if (signature.size < scratch.size) signature = LongArray(scratch.size)
        signature.fill(0L)
        scratch.copyInto(signature, 0, 0, words)
        signatureWords = words
        structureChanged = false
        return build(++version).also { info = it }
    }

    private var signatureWords = 0

    private fun signatureBits(): Int {
        var bits = 0
        for (i in passes.indices) {
            val pass = passes[i]
            bits += 1 + ((pass as? StagedRenderPass)?.stageCount ?: 0)
        }
        return maxOf(bits, 1)
    }

    private fun setBit(bit: Int) {
        scratch[bit ushr 6] = scratch[bit ushr 6] or (1L shl (bit and 63))
    }

    private fun sameSignature(words: Int): Boolean {
        if (words != signatureWords) return false
        for (w in 0 until words) if (scratch[w] != signature[w]) return false
        return true
    }

    private fun build(version: Int) = RenderGraphInfo(version, passes.map { pass ->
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
        )
    })

    /**
     * Indexed like the passes of [info]. Allocates nothing once [into] is large enough. On-demand passes stay out of
     * the frame totals.
     */
    fun readTimings(into: PassTimings) {
        into.version = info().version
        into.resize(passes.size)
        var frameGpu = 0L
        var frameCpu = 0L
        var anyGpu = false
        for (i in passes.indices) {
            val pass = passes[i]
            val enabled = pass.isEnabled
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
