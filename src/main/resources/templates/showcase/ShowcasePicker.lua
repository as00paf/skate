-- Feature Showcase (SCR-18): the [Terrain] Hills mound scatters "ScatterCrate" prefab entities (REN-68).
-- In Play, press T: every crate still on the mound is detached from the terrain (recorded as taken, the same as
-- gameplay's ScatterItem.detach()) and lifted 2 m. Taken crates are ordinary scene objects afterwards.
local KEY_T = 84

function onUpdate(ctx, dt)
  if not ctx.input.isKeyPressed(KEY_T) then return end
  local taken = 0
  for _, crate in ipairs(ctx.scene.findAll("ScatterCrate")) do
    local item = crate.getComponent("ScatterItem")
    if item ~= nil then
      ctx.log.info(item.ruleId .. " recording " .. tostring(item.isRecording) .. " detached " .. tostring(item.detach()))
      local p = crate.transform.position
      p.y = p.y + 2
      taken = taken + 1
    end
  end
  ctx.log.info("took " .. taken .. " crates")
end
