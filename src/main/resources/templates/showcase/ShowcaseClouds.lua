-- Feature Showcase: Clouds station (ctx.scene.clouds, the scene root's Cloud Layer). The area list's Clouds button
-- opens the panel; its four buttons ease the clouds to a weather preset. Only the clouds change: the sky, the sun and
-- the fog are the Environment's (the toolbar's Cycle fog button steps the fog).
local SECONDS = 6
local BUTTON = "Clouds_"

local function showPanel(ctx, visible)
  ctx.scene.find("[Clouds] Panel canvas").getComponent("UiElement").visible = visible
end

function onCreate(ctx)
  ctx.events.on("ui.clicked", function(click)
    local button = click.entity.name
    if string.sub(button, 1, #BUTTON) == BUTTON then
      local clouds = ctx.scene.clouds
      if clouds then clouds.transitionTo(string.sub(button, #BUTTON + 1), SECONDS) end
    elseif button == "Focus_clouds" then
      showPanel(ctx, true)
    elseif button == "CloudsClose" or string.sub(button, 1, 6) == "Focus_" then
      showPanel(ctx, false)
    end
  end)
end

function onUpdate(ctx, dt)
  local clouds = ctx.scene.clouds
  if clouds == nil then return end
  local status = ctx.scene.find("CloudsStatus").getComponent("UiText")
  status.key = clouds.transitioning and "showcase.clouds.changing" or "showcase.clouds.status"
  local tenths = math.floor(clouds.density * 10 + 0.5)
  local density = string.format("%d.%d", math.floor(tenths / 10), tenths % 10)
  status.args = { string.format("%d", math.floor(clouds.coverage * 100 + 0.5)), density }
end
