package com.pafoid.skate.editor.events

import com.pafoid.skate.engine.events.Event

data class VcsAuthenticationFailed(val host: String) : Event("vcs.authentication_failed")

data class VcsCommitted(val commitId: String) : Event("vcs.committed")
