---
name: skate-audio
description: "Audio: sound sources, the listener, mixer buses, reverb zones, spatial (3D) sound, music, sound import settings and playing sounds from scripts. Use for sound sources, music, the mixer buses, reverb zones and sound imports. Not for animation timing (skate-animation) or gameplay code (skate-scripting)."
---

# Skate Audio

Sound comes from **Audio Source** entities (`AudioComponent`) and is heard at the active game camera, or at the
first top-level entity with an enabled **Audio Listener** (`AudioListener`) when the scene has one (a third-person
game puts it on the player, so sounds pan around the character, not the camera). A listener on a camera entity counts only while that camera is active. Every source is routed to one mixer **bus**: `MASTER`, `MUSIC`, `SFX`
or `UI`. Bus volumes are project settings; the pause menu's Volume row changes them for the player.

## Sound files

- WAV, OGG or MP3 under `Assets/Sounds/` (subfolders are fine: `Assets/Sounds/Music/`, `Assets/Sounds/Sfx/`).
  Copy the file in with your shell or file tools; the engine writes its `.meta` file (keep the two together).
- Import settings live in the sound's `.meta` sidecar and are changed with `asset.setSoundImport --path <file>
  --settings '{...}'`:
  - `"sound.streamMode"`: `AUTO` (stream Music-bus sounds and files over 1 MB), `ALWAYS`, `NEVER`. WAV is never
    streamed.
  - `"sound.defaultBus"`: the bus a source gets when this sound is assigned to it.
  - `"sound.loopStart"`, `"sound.loopEnd"`: seconds; a looping sound plays the intro once, then repeats the region.
    `loopEnd` 0 is the end of the file. Music with an intro uses this.
- Engine sounds (`engine:Sounds/...`: surfaces, water, destruction, weapons, skate) can be used directly as references.

## Sources

- `audio.addComponent --entity <path> --sound Assets/Sounds/x.ogg [--bus SFX]` adds a source (or retargets the
  one the entity has). `audio.editComponent --fields '{...}'` changes the rest:
  - `is3D` (positional, attenuated and panned; off for music and UI), `loops`, `volume` (0..1, before the bus),
    `pitch` (0.1 to 4, also the speed), `playOnAwake` (plays when the scene starts; turn it off for sounds a script triggers).
  - 3D: `attenuationModel` (`INVERSE_CLAMPED` default, `NONE` keeps the volume), `minDistance` (full volume within),
    `maxDistance` (stops getting quieter beyond), `rolloff`, `dopplerFactor` (0 turns Doppler off).
  - `clips`: a list of sounds; when not empty a random one plays each time, never the same twice in a row. Use it for
    impacts, footsteps and voices so repeats do not sound mechanical.
  - `priority` 0..255: when every voice is busy, higher priority keeps playing. Music and dialogue high, debris low.
  - `streamMode` overrides the import setting.
- Weapons and `AttackComponent` attacks (enemies, traps) make their own sounds, with no source needed. Replace them
  with the weapon's `sounds`, or the attack's `attackClip` and `hitClip`; `none` mutes one.
- One-shot effects: one entity per effect with `playOnAwake` off, played from a script. A sound at a place: put the
  source on (or as a child of) the entity that makes it, so it moves with it.

## Playing sounds from scripts

A source is a `ScriptAudioSource` with `play()`, `stop()`, `pause()`, `fadeTo(target, seconds)`,
`isPlaying`, `volume`, `loops`, `position` (seconds into the sound) and `pitch` (speed and pitch, 1 = as the file, 0.1 to
4: raise it with speed for a motor or a sliding runner).
Lua and TypeScript get it with `getComponent("AudioSource")` and use the same names.

```kotlin
fun play(ctx: ScriptContext, name: String) = ctx.scene.find(name)?.getComponent(ScriptAudioSource::class)?.play()

onUpdate { ctx, dt ->
    if (ctx.input.wasActionPressed("jump")) play(ctx, "SfxJump")
}
```

The engine already plays some sounds with no script: a footstep each time a foot of a walking
character comes down (or on animation events named `footstep...`, skate-animation), landing and surface contact sounds, splashes and swimming, breaking props. Do not add a second
sound for those.

## Music across a pause and a scene load

- While the game is paused, sources on the Music and UI buses go on and the others stop, then resume where they were.
  Music plays at half its volume meanwhile. The source's `whenPaused` (`AUTO`, `HOLD`, `PLAY`) and `pausedVolume` (0 to
  1, 1 = not lowered) change that.
- A paused game runs no `onUpdate`, but event handlers run (`game.pause_requested`, button clicks), and a source that
  goes on can be started, stopped and faded (`fadeTo`) from them.
- `keepAcrossScenes` on a source lets its sound go on when another scene loads or the scene restarts. In the new scene,
  the source with `keepAcrossScenes` and the same sound takes it over when it plays (`playOnAwake` or `play()`), with its
  own volume, and nothing is heard of the load. If none does in the first half second, the sound fades out.
- Before `play()`, `position` tells whether a song is there to take over: above 0, go on at full volume; 0, fade in.
- To go on with a song later instead, store its `position` in `ctx.saves.data` and set it before `play()`. This is quick
  for OGG files; other streamed files are read up to there first.

```kotlin
onCreate { ctx ->
    val song = ctx.entity.getComponent(ScriptAudioSource::class) ?: return@onCreate
    if (song.position == 0f) {
        song.volume = 0f
        song.fadeTo(0.8f, 1f)
    }
    song.play()
}
```

## Buses and the mix

`audio.editBuses --audio '{...}'` takes the project's whole audio block (as in the `.skateproject` file) and writes
the project at once. Fields: `masterVolume`, `musicVolume` (0.8 default), `sfxVolume`, `uiVolume`, the `*Muted`
flags, `*LowPass` (1 = open, lower = duller), `musicReverbSend`, `sfxReverbSend`, `uiReverbSend`, and
`underwaterEnabled` (muffle every bus but UI under water). Read the block first (`gameplaySettings.audio` in the `.skateproject`
file) and send it back changed; missing fields take their defaults.

These are the project's mix. The player's own volumes are `ctx.game.musicVolume`, `effectsVolume` and `uiVolume` in a
script (0 to 1, on top of the mix, saved for the next run), for the game's options menu. `effectsVolume` also lowers the
sounds the engine plays itself, so never multiply source volumes by an option of your own.

Mixing rules of thumb: music on `MUSIC` and 2D, menu clicks on `UI` and 2D, everything in the world on `SFX` and 3D.
Keep the master at 1 and balance with source volumes and the other buses.

## Reverb zones

A `ReverbZone` (add it with `component.add --type ReverbZone`) applies a reverb `preset` (`GENERIC`, `ROOM`, `HALL`, `CAVE`, `BATHROOM`, `OUTDOORS`)
while the listener is inside its `radius`. `sendLevel` is how much reverb, `lowPassGainHF` below 1 muffles, and
`priority` picks between overlapping zones (ties go to the nearest centre). Tune it with `audio.editReverbZone`.
Use one per distinct space (a tunnel, a hall), not one per room of the same kind.

## Surface sounds: replace, silence, create

What moves over a surface decides which sounds it plays: a character `footstep` and `land`; a skateboard `roll`, `slide`,
`land` and `grind`; a vehicle only `tyre` and `skid`. Silencing `roll` does nothing to a vehicle.

- **Replace or silence one file**: put yours (a silent WAV to mute it) at the engine's path in the project.
  `engine:Sounds/Surfaces/snow/tyre_01.wav` becomes `Assets/Sounds/Surfaces/snow/tyre_01.wav`, with the same file name.
  Every `engine:Sounds/...` file works this way. Footsteps have files `_01` to `_03`, landings `_01` and `_02`: replace them all. The
  engine gains sounds over time, so a project that copied the engine's sounds may lack some of them: they still play.
- **Replace or silence a whole kind**: `asset.saveSurface` with the built-in's id and `sounds`. Any number of clips; one
  is picked each time, and a loop (`roll`, `slide`, `grind`, `tyre`, `skid`) plays the first. `[]` is silent.
- **Create a surface**: the same operation with a new id. It writes `Assets/Data/Surfaces/<id>.sksurface`. `base` gives the
  values and sounds it starts from; then set `friction`, `rollingResistance`, `skateGrip`, `sounds`... Name its id in a
  material's `surface`, a terrain layer's `surface` or a `SurfaceZone`. Run it again to change only the fields given;
  `null` takes one out.

```jsonl
{"op": "asset.saveSurface", "args": {"id": "snow", "fields": {"sounds": {"tyre": [], "skid": []}}}}
{"op": "asset.saveSurface", "args": {"id": "moon_dust", "fields": {"base": "sand", "friction": 0.4, "sounds": {"footstep": ["engine:Sounds/Surfaces/snow/footstep_01.wav", "engine:Sounds/Surfaces/snow/footstep_02.wav"], "roll": []}}}}
```

## Surface zones

Footsteps, landings and wheel loops play the set of the surface under them (the mesh material's `surface`, the
terrain layer). A `SurfaceZone` changes that locally, as a volume sized by the entity's scale (a `BOX` of half-size
`scale`, or a `SPHERE` of radius the largest scale). `surface` is a surface id: a built-in, a project `.sksurface`, or
the zone-only `puddle` (splashes) and `glass_shards` (crunches). `mode` `LAYER` (the default) plays the zone's sounds on
top of the ground's (an asphalt step plus a splash); `REPLACE` plays them instead (a carpet in a concrete hall).
`falloff` (metres) fades the zone in from its sides, `priority` picks between overlapping zones of the same mode. It is
sound only: grip still comes from the ground.

```jsonl
{"op": "entity.create", "args": {"scene": "MainScene", "name": "Puddle", "position": "4,0,-2"}}
{"op": "component.add", "args": {"scene": "MainScene", "entity": "Puddle", "type": "SurfaceZone"}}
{"op": "component.set", "args": {"scene": "MainScene", "entity": "Puddle", "component": "SurfaceZone", "fields": {"surface": "puddle", "mode": "LAYER", "falloff": 0.3}}}
```

## Worked example

Background music and a jump sound for scripts to play (`skate batch . audio.jsonl`); the two files must exist in
`Assets/Sounds/` first.

```jsonl
{"op": "entity.create", "args": {"scene": "MainScene", "name": "Music"}}
{"op": "audio.addComponent", "args": {"scene": "MainScene", "entity": "Music", "sound": "Assets/Sounds/Music/theme.ogg", "bus": "MUSIC"}}
{"op": "audio.editComponent", "args": {"scene": "MainScene", "entity": "Music", "fields": {"is3D": false, "loops": true, "volume": 0.7, "priority": 250}}}
{"op": "entity.create", "args": {"scene": "MainScene", "name": "SfxJump"}}
{"op": "audio.addComponent", "args": {"scene": "MainScene", "entity": "SfxJump", "sound": "Assets/Sounds/Sfx/jump.wav", "bus": "SFX"}}
{"op": "audio.editComponent", "args": {"scene": "MainScene", "entity": "SfxJump", "fields": {"is3D": false, "playOnAwake": false}}}
{"op": "entity.create", "args": {"scene": "MainScene", "name": "Tunnel", "position": "0,0,40"}}
{"op": "component.add", "args": {"scene": "MainScene", "entity": "Tunnel", "type": "ReverbZone"}}
{"op": "audio.editReverbZone", "args": {"scene": "MainScene", "entity": "Tunnel", "fields": {"radius": 12.0, "sendLevel": 0.8}}}
{"op": "audio.editBuses", "args": {"audio": {"musicVolume": 0.6, "sfxVolume": 1.0}}}
```

## Common mistakes

- An `AudioListener` nested under another entity: only top-level listeners count, so the camera is used instead.
- Music left 3D: it fades as the player walks away from the music entity.
- `playOnAwake` left on for an effect: it plays once at scene start.
- A long music file loaded whole: set `"sound.streamMode"` to `ALWAYS` or put it on the Music bus (`AUTO` streams it).
- Hearing nothing in a headless run is normal: `skate run` has no audio output. Check the source settings with
  `entity.get` instead.

## References

- [`references/operations.md`](references/operations.md): Operations
- [`references/components.md`](references/components.md): Components
