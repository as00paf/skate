-- Feature Showcase project script: it runs when the project opens, beside the game code (Spinner.kt).
-- It adds a data component, Coin, and a system that collects coins: when the Surfaces skater (on foot or
-- riding) comes within a coin's radius, the coin jumps up out of reach and its value is added to the
-- total, which the console logs.
local COLLECTORS = { "[Surfaces] Skater", "[Surfaces] Skateboard" }
local JUMP = 2

local function reaches(collector, coin, radius)
  local a, b = collector.transform.position, coin.transform.position
  local dx, dz = a.x - b.x, a.z - b.z
  return dx * dx + dz * dz <= radius * radius
end

function register(hooks)
  hooks.component("Coin", { value = 1, radius = 0.9, collected = false })

  local total = 0
  hooks.system("showcase.coins", { "Coin" }, function(ctx, dt)
    for _, coin in ipairs(ctx.entities) do
      local data = coin.data("Coin")
      if not data.collected then
        for _, name in ipairs(COLLECTORS) do
          local collector = ctx.scene.find(name)
          if collector ~= nil and reaches(collector, coin, data.radius) then
            data.collected = true
            coin.transform.position.y = coin.transform.position.y + JUMP
            total = total + data.value
            ctx.log.info("coin collected: " .. total)
            break
          end
        end
      end
    end
  end)
end
