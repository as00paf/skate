-- Feature Showcase: a character whose root motion moves it walks on for ever. This script puts it back where it
-- started, facing the way it did, once it is "metres" away.
-- @param metres: Float = 4
local METRES = 4
local start, yaw

function onCreate(ctx)
  local transform = ctx.entity.transform
  start = { x = transform.position.x, z = transform.position.z }
  yaw = transform.rotation.y
end

function onUpdate(ctx, dt)
  local transform = ctx.entity.transform
  local x, z = transform.position.x - start.x, transform.position.z - start.z
  local metres = tonumber(ctx.properties.metres) or METRES
  if x * x + z * z < metres * metres then return end
  transform.position.x, transform.position.z = start.x, start.z
  transform.rotation.y = yaw
end
