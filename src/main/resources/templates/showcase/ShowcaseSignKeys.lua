-- Feature Showcase: writes the keys on a station's sign. World Text does not replace "{action:<id>}" as the game UI
-- does, so this script gives the text its arguments: the first key of each action named in "actions", as the player
-- has bound it now (ctx.controls). Change a key in Key Bindings or in a rebind menu and the sign follows.
-- @param actions: String = ""
local PERIOD = 0.5
local wait = 0

local function keyOf(ctx, id)
  local action = ctx.controls.action(id)
  local first = action and action.bindings[1]
  return first and first.name or "-"
end

function onUpdate(ctx, dt)
  wait = wait - dt
  if wait > 0 then return end
  wait = PERIOD
  local keys = {}
  for id in string.gmatch(ctx.properties.actions or "", "%S+") do keys[#keys + 1] = keyOf(ctx, id) end
  ctx.entity.getComponent("WorldText").args = keys
end
