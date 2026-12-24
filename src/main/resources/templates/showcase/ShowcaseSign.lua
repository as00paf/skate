-- Feature Showcase: a script changes the World Text of its own entity, "[World text] Script sign".
-- Every 2 seconds it switches between a string key with an argument (green, follows the language) and plain text
-- (yellow). Plain text shows only while the key is empty.
local PERIOD = 2
local time = 0
local shown = -1

function onUpdate(ctx, dt)
  time = time + dt
  local step = math.floor(time / PERIOD)
  if step == shown then return end
  shown = step
  local sign = ctx.entity.getComponent("WorldText")
  if step % 2 == 0 then
    sign.key = "showcase.worldtext.script"
    sign.args = { step / 2 + 1 }
    sign.color = { x = 0.4, y = 1, z = 0.5 }
  else
    sign.key = ""
    sign.text = step * PERIOD .. " s"
    sign.color = { x = 1, y = 0.85, z = 0.3 }
  end
end
