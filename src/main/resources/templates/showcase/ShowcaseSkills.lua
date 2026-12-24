-- Feature Showcase: Skills station (ctx.skills). The game declares one tree in Assets/Data/game.skills: Quick feet
-- (passive, 3 ranks, x1.25 on the stat "moveSpeed" each), then Dash (4 mana, 3 s cooldown) or Focus (5 mana, twice the
-- speed for 5 s); Dash and Focus exclude each other. This script is on "[Skills] Runner", which holds the Stats and
-- Skills components.
-- - 9 gives 50 XP (100 XP is a level, a level is a point), 0 unlocks the next skill, - takes them all back.
-- - 5 uses Dash and 6 uses Focus: the engine reads the slots of the Skills component. Dash itself is the code below.
-- - = opens the engine's skill tree screen. The area list's Skills button opens the panel.
local QUICK_FEET, DASH, FOCUS = "showcase.quickfeet", "showcase.dash", "showcase.focus"
-- Dash is refused until Quick feet has a rank, so the first press unlocks Quick feet and the second one Dash.
local ORDER = { DASH, QUICK_FEET }
local XP = 50
local MAX_MANA, MANA_PER_SECOND = 10, 0.5
local LANE = 2
local DASH_SPEED, DASH_SECONDS = 8, 0.3
local GOLD, GREY = { x = 1, y = 0.82, z = 0.2 }, { x = 0.5, y = 0.5, z = 0.55 }
local NORMAL, FAST = { x = 0.2, y = 0.75, z = 0.85 }, { x = 1, y = 0.55, z = 0.15 }

local center
local direction = 1
local dashLeft = 0

local function name(skill)
  return "@showcase.skills." .. string.sub(skill, #"showcase." + 1)
end

local function rounded(value, steps)
  return tostring(math.floor(value * steps + 0.5) / steps)
end

local function show(ctx, entity, args)
  local text = ctx.scene.find(entity)
  if text then text.getComponent("UiText").args = args end
end

local function say(ctx, key, args)
  local text = ctx.scene.find("SkillsLast").getComponent("UiText")
  text.key = "showcase.skills." .. key
  text.args = args or {}
end

local function showPanel(ctx, visible)
  ctx.scene.find("[Skills] Panel canvas").getComponent("UiElement").visible = visible
end

local function pip(ctx, entity, unlocked)
  local box = ctx.scene.find(entity)
  box.transform.position.y = unlocked and 0.3 or 0.05
  box.getComponent("Material").color = unlocked and GOLD or GREY
end

local function refresh(ctx)
  local skills, stats = ctx.skills, ctx.stats
  local mana, speed = stats.get("mana"), stats.get("moveSpeed")
  show(ctx, "Skills_level", { tostring(skills.level), string.format("%d", skills.xpToNext) })
  show(ctx, "Skills_points", { tostring(skills.points) })
  show(ctx, "Skills_speed", { rounded(speed, 100) })
  show(ctx, "Skills_mana", { rounded(mana, 10), tostring(MAX_MANA) })
  for rank = 1, 3 do pip(ctx, "[Skills] Quick feet rank " .. rank, skills.rank(QUICK_FEET) >= rank) end
  pip(ctx, "[Skills] Dash", skills.rank(DASH) > 0)
  pip(ctx, "[Skills] Focus", skills.rank(FOCUS) > 0)
  local tank = ctx.scene.find("[Skills] Mana tank").transform
  tank.scale.y = math.max(0.02, 0.5 * mana / MAX_MANA)
  tank.position.y = tank.scale.y
end

local function unlockNext(ctx)
  for _, skill in ipairs(ORDER) do
    if ctx.skills.unlock(skill) then return end
  end
  say(ctx, "nopoints")
end

local function run(ctx, dt)
  local speed = ctx.stats.get("moveSpeed")
  dashLeft = math.max(0, dashLeft - dt)
  local position = ctx.entity.transform.position
  local x = position.x + direction * dt * (dashLeft > 0 and DASH_SPEED or speed)
  if math.abs(x - center) >= LANE then
    direction = x > center and -1 or 1
    x = center - direction * LANE
  end
  position.x = x
  ctx.entity.getComponent("Material").color = (dashLeft > 0 or speed > 2) and FAST or NORMAL
end

function onCreate(ctx)
  center = ctx.scene.find("[Skills] Lane").transform.position.x
  ctx.skills.onUnlocked(function(skill, rank) say(ctx, "unlocked", { name(skill), tostring(rank) }) end)
  ctx.skills.onLevelUp(function(level, points) say(ctx, "levelup", { tostring(level), tostring(points) }) end)
  ctx.skills.onActivated(function(skill)
    if skill == DASH then dashLeft = DASH_SECONDS end
    say(ctx, "used", { name(skill) })
  end)
  ctx.events.on("ui.clicked", function(click)
    local button = click.entity.name
    if button == "Focus_skills" then
      showPanel(ctx, true)
    elseif button == "SkillsClose" or string.sub(button, 1, 6) == "Focus_" then
      showPanel(ctx, false)
    end
  end)
end

function onUpdate(ctx, dt)
  if ctx.input.wasActionPressed("showcase.skills.xp") then ctx.skills.addXp(XP) end
  if ctx.input.wasActionPressed("showcase.skills.unlock") then unlockNext(ctx) end
  if ctx.input.wasActionPressed("showcase.skills.respec") and ctx.skills.respec() then say(ctx, "respec") end
  ctx.stats.setBase("mana", math.min(MAX_MANA, ctx.stats.base("mana") + MANA_PER_SECOND * dt))
  run(ctx, dt)
  refresh(ctx)
end
