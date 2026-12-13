package com.pafoid.skate.editor.events

import com.pafoid.skate.editor.vcs.Resolution
import com.pafoid.skate.engine.events.Event

sealed class VcsAction(eventName: String) : Event(eventName) {
    data class Initialize(val firstMessage: String) : VcsAction("vcs.initialize")
    data class Commit(val message: String, val paths: List<String>) : VcsAction("vcs.commit")
    data class CreateBranch(val name: String, val from: String? = null, val checkout: Boolean = true) : VcsAction("vcs.create_branch")
    data class SwitchBranch(val name: String) : VcsAction("vcs.switch_branch")
    data class DeleteBranch(val name: String) : VcsAction("vcs.delete_branch")
    data class Discard(val paths: List<String>) : VcsAction("vcs.discard")
    data class Resolve(val paths: List<String>, val resolution: Resolution) : VcsAction("vcs.resolve")

    /** Sets `origin`. Credentials in [url] are moved to the OS store, never saved in the URL. */
    data class SetRemote(val url: String) : VcsAction("vcs.set_remote")
    object Fetch : VcsAction("vcs.fetch")
    object Pull : VcsAction("vcs.pull")
    object Push : VcsAction("vcs.push")

    data class Merge(val branch: String) : VcsAction("vcs.merge")

    object AbortMerge : VcsAction("vcs.abort_merge")

    data class SignIn(val host: String, val username: String, val token: String) : VcsAction("vcs.sign_in") {
        override fun toString(): String = "SignIn($host, $username, ***)"
    }
    data class SignOut(val host: String) : VcsAction("vcs.sign_out")
}

data class VcsSignInRequested(val host: String) : Event("vcs.sign_in_requested")

data class VcsCommitted(val commitId: String) : Event("vcs.committed")
