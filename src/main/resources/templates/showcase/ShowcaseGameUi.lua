-- Feature Showcase: Game UI station. The area list's Game UI button opens a panel with one of each widget: a text
-- field, a list, texts, a button, a progress bar and a slider. Close or another area hides it.
local function showPanel(ctx, visible)
  ctx.scene.find("[Game UI] Panel canvas").getComponent("UiElement").visible = visible
end

function onCreate(ctx)
  ctx.events.on("ui.clicked", function(click)
    local button = click.entity.name
    if button == "Focus_gameui" then
      showPanel(ctx, true)
    elseif button == "GameUiClose" or string.sub(button, 1, 6) == "Focus_" then
      showPanel(ctx, false)
    end
  end)
end
