-- Feature Showcase project script: the Online station's data component, Racer, on both racers of the race.
-- lane is the racer's lane (1 or 2), progress the metres it ran, finishMs its time at the finish line (0 until then).
-- progress and finishMs are replicated: in an online game the host's values reach every player, reliably and only
-- when they change, because each racer has a Network Identity. Assets/Scripts/ShowcaseOnline.kts sets them on the
-- host and reads them everywhere (each game submits its own player's time to the leaderboard when it arrives).
function register(hooks)
  hooks.component("Racer", { lane = 1, progress = 0, finishMs = 0 }, { "progress", "finishMs" })
end
