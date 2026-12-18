package com.pafoid.skate.engine.net.session

/** Names of the events a [NetSession] raises; scripts see them on `ctx.events`. */
const val HOSTED = "net.hosted"
const val CONNECTED = "net.connected"
const val FAILED = "net.failed"
const val DISCONNECTED = "net.disconnected"
const val PLAYER_JOINED = "net.playerJoined"
const val PLAYER_LEFT = "net.playerLeft"
const val PLAYER_CHANGED = "net.playerChanged"
const val SHARED_CHANGED = "net.shared"
const val SCENE_READY = "net.sceneReady"
const val CODE = "net.code"

/** The player accepted a platform invite (or joined a friend) in the platform's UI: `{id, joined}`. */
const val INVITE_ACCEPTED = "net.inviteAccepted"
