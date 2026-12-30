-- Feature Showcase: the "How to play" panel and a station's panel use the same place, so only one shows at a time.
-- Opening a station's panel hides the instructions; asking for the instructions (instructions.toggle) closes it.
local INSTRUCTIONS = "InstructionsPanel"
local STATIONS = {
  { "[Achievements] Panel canvas" },
  { "[Stats] Panel canvas" },
  { "[Quests] Panel canvas", "[Quests] Tracker canvas" },
  { "[Currency] Panel canvas", "[Currency] HUD canvas" },
  { "[Skills] Panel canvas" },
  { "[Online] Panel canvas" },
  { "[Ratios] Panel canvas", "[Ratios] HUD canvas" },
}

local instructions
local stations = {}
local shownBefore = false

local function element(ctx, name)
  local entity = ctx.scene.find(name)
  return entity and entity.getComponent("UiElement")
end

function onCreate(ctx)
  instructions = element(ctx, INSTRUCTIONS)
  for _, names in ipairs(STATIONS) do
    local canvases = {}
    for _, name in ipairs(names) do canvases[#canvases + 1] = element(ctx, name) end
    stations[#stations + 1] = canvases
  end
end

function onUpdate(ctx, dt)
  if not instructions then return end
  local shown = instructions.visible
  if shown then
    for _, canvases in ipairs(stations) do
      if canvases[1] and canvases[1].visible then
        if shownBefore then
          instructions.visible = false
          shown = false
        else
          for _, canvas in ipairs(canvases) do canvas.visible = false end
        end
      end
    end
  end
  shownBefore = shown
end
