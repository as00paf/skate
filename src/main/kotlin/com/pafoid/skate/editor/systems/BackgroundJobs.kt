package com.pafoid.skate.editor.systems

import com.pafoid.skate.engine.core.JobSystem

class BackgroundJobs(val io: (() -> Unit) -> Unit, val main: (() -> Unit) -> Unit) {
    companion object {
        val immediate = BackgroundJobs({ it() }, { it() })

        fun of(jobs: JobSystem) = BackgroundJobs({ job -> jobs.runIO { job() } }, { job -> jobs.runOnMain { job() } })
    }
}
