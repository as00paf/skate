-- Feature Showcase: Replay station (ctx.replay, the scene root's Replay component keeps the last 20 seconds). The area
-- list's Replay button opens the panel: throw the ball at the boxes, watch it in the Replay screen, or save the last 5
-- seconds as a video. While a video is saved the game stands still: onUpdate does not run, but clicks and the callbacks
-- of export do, so the progress line and Cancel work.
local CLIP_SECONDS = 5
local KEPT_SECONDS = 20
local THROW = { x = 0, y = 3.6, z = -9 }
local FAILURES = { cancelled = "cancelled", unsupported = "unsupported", not_enough_space = "nospace", disk_full = "nospace" }

local bodies = {}
-- True while the status line keeps the result of the last video.
local showsResult = false

local function say(ctx, key, args)
  local text = ctx.scene.find("ReplayStatus").getComponent("UiText")
  text.key = "showcase.replay." .. key
  text.args = args or {}
end

local function show(ctx, entity, visible)
  ctx.scene.find(entity).getComponent("UiElement").visible = visible
end

local function remember(ctx, name)
  local entity = ctx.scene.find(name)
  if entity == nil then return end
  local at = entity.transform.position
  bodies[#bodies + 1] = { body = entity.getComponent("RigidBody"), start = { x = at.x, y = at.y, z = at.z } }
end

local function throw(ctx)
  if ctx.replay.isExporting then return end
  showsResult = false
  for _, it in ipairs(bodies) do it.body.teleport(it.start, { x = 0, y = 0, z = 0 }) end
  bodies[1].body.linearVelocity = THROW
end

local function finished(ctx, video)
  show(ctx, "ReplayCancel", false)
  showsResult = true
  if video.ok then
    say(ctx, "saved", { video.name })
  else
    say(ctx, FAILURES[video.code] or "failed", { video.code })
  end
end

local function save(ctx)
  if ctx.replay.isExporting then return end
  ctx.replay.export({
    start = ctx.replay.seconds - CLIP_SECONDS,
    onProgress = function(progress, stage)
      say(ctx, "progress", { string.format("%d", math.floor(progress * 100)), "@showcase.replay." .. stage })
    end,
  }, function(video) finished(ctx, video) end)
  show(ctx, "ReplayCancel", ctx.replay.isExporting)
end

function onCreate(ctx)
  remember(ctx, "[Replay] Ball")
  for i = 1, 6 do remember(ctx, "[Replay] Box " .. i) end
  show(ctx, "ReplayCancel", false)
  ctx.events.on("ui.clicked", function(click)
    local button = click.entity.name
    if button == "ReplayThrow" then
      throw(ctx)
    elseif button == "ReplayOpen" then
      ctx.replay.open()
    elseif button == "ReplaySave" then
      save(ctx)
    elseif button == "ReplayCancel" then
      ctx.replay.cancel()
    elseif button == "Focus_replay" then
      show(ctx, "[Replay] Panel canvas", true)
    elseif button == "ReplayClose" or string.sub(button, 1, 6) == "Focus_" then
      show(ctx, "[Replay] Panel canvas", false)
    end
  end)
end

function onUpdate(ctx, dt)
  if ctx.input.wasActionPressed("showcase.replay.throw") then throw(ctx) end
  if ctx.input.wasActionPressed("showcase.replay.save") then save(ctx) end
  if showsResult or ctx.replay.isExporting then return end
  say(ctx, "ready", { string.format("%d", math.floor(math.min(KEPT_SECONDS, ctx.replay.seconds))) })
end
