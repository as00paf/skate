package com.pafoid.skate.engine.render.rhi.opengl

import com.pafoid.skate.engine.render.rhi.glcommon.GpuQueryApi
import org.lwjgl.opengl.GL15.GL_QUERY_RESULT
import org.lwjgl.opengl.GL15.GL_QUERY_RESULT_AVAILABLE
import org.lwjgl.opengl.GL15.glBeginQuery
import org.lwjgl.opengl.GL15.glDeleteQueries
import org.lwjgl.opengl.GL15.glEndQuery
import org.lwjgl.opengl.GL15.glGenQueries
import org.lwjgl.opengl.GL15.glGetQueryObjecti
import org.lwjgl.opengl.GL33.GL_TIME_ELAPSED
import org.lwjgl.opengl.GL33.glGetQueryObjectui64

/** GL 3.3 `GL_TIME_ELAPSED` queries (REN-22). */
internal object GlTimerQueries : GpuQueryApi {
    override fun create() = glGenQueries()
    override fun begin(query: Int) = glBeginQuery(GL_TIME_ELAPSED, query)
    override fun end() = glEndQuery(GL_TIME_ELAPSED)
    override fun isAvailable(query: Int) = glGetQueryObjecti(query, GL_QUERY_RESULT_AVAILABLE) != 0
    override fun resultNs(query: Int) = glGetQueryObjectui64(query, GL_QUERY_RESULT)
    override fun delete(query: Int) = glDeleteQueries(query)
}
