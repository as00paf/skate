-- Feature Showcase project script: it runs when the project opens, beside the game code (Spinner.kt).
-- It adds a data component, Coin, and a system that collects coins: when the Surfaces skater (on foot or
-- riding) comes within a coin's radius, the coin disappears, its value is added to the total, and the HUD's
-- CoinLabel (a UI Text with the key showcase.coins) shows the count.
local COLLECTORS = { "[Surfaces] Skater", "[Surfaces] Skateboard" }
local LABEL = "CoinLabel"

local function reaches(collector, coin, radius)
  local a, b = collector.transform.position, coin.transform.position
  local dx, dz = a.x - b.x, a.z - b.z
  return dx * dx + dz * dz <= radius * radius
end

local function showTotal(ctx, total, count)
  local label = ctx.scene.find(LABEL)
  if label == nil then return end
  local text = label.getComponent("UiText")
  text.args = { tostring(total), tostring(count) }
  text.visible = true
end

function register(hooks)
  hooks.component("Coin", { value = 1, radius = 0.9 })

  local total = 0
  local count = 0
  hooks.system("showcase.coins", { "Coin" }, function(ctx, dt)
    -- the system restarts with each Play (ctx.time.elapsed starts again): count the level's coins anew
    if ctx.time.elapsed <= dt then
      total = 0
      count = #ctx.entities
    end
    for _, coin in ipairs(ctx.entities) do
      local data = coin.data("Coin")
      for _, name in ipairs(COLLECTORS) do
        local collector = ctx.scene.find(name)
        if collector ~= nil and reaches(collector, coin, data.radius) then
          if ctx.scene.destroy(coin) then
            total = total + data.value
            ctx.log.info("coin collected: " .. total)
            showTotal(ctx, total, count)
          end
          break
        end
      end
    end
  end)
end
