package com.pafoid.skate.engine.net.session

/** Names of the events a [NetSession] raises; scripts see them on `ctx.events`. */
const val HOSTED = "net.hosted"
const val CONNECTED = "net.connected"

/** Hosting or joining failed: `{cause, reason}`, a stable [com.pafoid.skate.engine.net.NetCause] and its text. */
const val FAILED = "net.failed"

/** The game ended for this player: `{cause, reason}` as [FAILED]. */
const val DISCONNECTED = "net.disconnected"
const val PLAYER_JOINED = "net.playerJoined"
const val PLAYER_LEFT = "net.playerLeft"
const val PLAYER_CHANGED = "net.playerChanged"
const val SHARED_CHANGED = "net.shared"
const val SCENE_READY = "net.sceneReady"

/** The hosted game's join code: `{code}`, or `{code: null, cause, reason}` when there is none. */
const val CODE = "net.code"

/** The player accepted a platform invite (or joined a friend) in the platform's UI: `{id, joined}`. */
const val INVITE_ACCEPTED = "net.inviteAccepted"
