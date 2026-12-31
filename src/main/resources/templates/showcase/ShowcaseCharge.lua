-- Feature Showcase (SCR-78): a thrown C4 goes off by itself, 3 seconds after the last throw. The script counts from the
-- shooter's own ctx.weapons.onFired and sets the charges off with ctx.weapons.detonate(). The aim button still does it
-- at once.

local FUSE = 3
local left = 0

function onCreate(ctx)
  ctx.weapons.onFired(function(weapon)
    if weapon == "c4" then left = FUSE end
  end)
end

function onUpdate(ctx, dt)
  if left <= 0 then return end
  left = left - dt
  if left <= 0 then ctx.weapons.detonate() end
end
