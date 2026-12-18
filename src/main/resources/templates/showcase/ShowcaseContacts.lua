-- Feature Showcase (SCR-45): this ball's script hears its collisions. In Play, the Console shows
-- "Ball hit <entity> (impulse N)" when the ball lands or hits something, and "Ball left <entity>" when it bounces off.
-- The impulse grows with how hard it hits; a resting touch is 0.

function onCollisionEnter(ctx, hit)
  ctx.log.info("Ball hit " .. hit.other.name .. " (impulse " .. math.floor(hit.impulse + 0.5) .. ")")
end

function onCollisionExit(ctx, other)
  ctx.log.info("Ball left " .. other.name)
end
