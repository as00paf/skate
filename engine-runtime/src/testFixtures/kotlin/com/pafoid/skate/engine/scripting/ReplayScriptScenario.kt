package com.pafoid.skate.engine.scripting

import com.pafoid.skate.engine.scripting.host.ScriptHost
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue

/**
 * `ctx.replay` in one game, for every host: after a second of play the Director exports the last half second, is
 * refused twice, cancels an export and opens the Replay screen.
 */
class ReplayScriptScenario(private val host: ScriptHost, private val path: String, private val source: String) {
    fun run() = ReplayRig(host, path, source).use { rig ->
        rig.run(60)
        val live = rig.walked.translation.x
        rig.run(40)

        assertEquals(emptyList<String>(), rig.errors)
        assertEquals(
            listOf(
                "true true false share,smooth,small",
                "exporting true",
                "preparing,sound,picture,saving",
                "saved true named, updates 0",
                "Replay preset 'huge' is unknown: use one of share, smooth, small",
                "invalid_preset false",
                "invalid_clip false",
                "cancel true",
                "cancelled false",
                "open true",
            ),
            rig.logs,
        )
        assertEquals(1, rig.videos.size)
        assertTrue(rig.passes.frames.first() in 30..32, "the last half second at 60 fps: ${rig.passes.frames}")
        assertTrue(rig.passes.requests.first().ui)
        assertTrue(rig.screen.isOpen)

        rig.screen.close()
        rig.run(2)
        assertNull(rig.scene.replay)
        assertEquals(live, rig.walked.translation.x, 0.2f, "the game resumed where it was")
        rig.run(60)
        assertEquals("updating", rig.logs.last(), "the script updates again")
    }

    companion object {
        const val KOTLIN = """
            var updates = 0
            val stages = ArrayList<String>()

            onUpdate { ctx, _ ->
                updates++
                val replay = ctx.replay
                if (updates == 90) ctx.log.info("updating")
                if (updates != 60) return@onUpdate
                ctx.log.info(
                    listOf(replay.isAvailable, replay.canExport, replay.isOpen, replay.presets.joinToString(","))
                        .joinToString(" "),
                )
                replay.export(
                    preset = "smooth", start = replay.seconds - 0.5f, hud = true,
                    onProgress = { _, stage -> if (stage !in stages) stages += stage },
                ) { video ->
                    ctx.log.info(stages.joinToString(","))
                    val named = if (video.uri.endsWith(video.name)) "named" else video.uri
                    ctx.log.info(video.code + " " + video.ok + " " + named + ", updates " + (updates - 60))
                    replay.export(preset = "huge") { a ->
                        ctx.log.info(a.code + " " + a.ok)
                        replay.export(start = 0.5f, end = 0.6f) { b ->
                            ctx.log.info(b.code + " " + b.ok)
                            replay.export { c ->
                                ctx.log.info(c.code + " " + c.ok)
                                ctx.log.info("open " + replay.open())
                            }
                            ctx.log.info("cancel " + replay.cancel())
                        }
                    }
                }
                ctx.log.info("exporting " + replay.isExporting)
            }
        """

        const val LUA = """
            local updates = 0
            local stages = {}
            local seen = {}

            local function say(ctx, ...)
              local words = {}
              for i, word in ipairs({...}) do words[i] = tostring(word) end
              ctx.log.info(table.concat(words, " "))
            end

            function onUpdate(ctx, dt)
              updates = updates + 1
              local replay = ctx.replay
              if updates == 90 then say(ctx, "updating") end
              if updates ~= 60 then return end
              say(ctx, replay.isAvailable, replay.canExport, replay.isOpen, table.concat(replay.presets, ","))
              replay.export({
                preset = "smooth", start = replay.seconds - 0.5, hud = true,
                onProgress = function(progress, stage)
                  if not seen[stage] then seen[stage] = true; stages[#stages + 1] = stage end
                end,
              }, function(video)
                say(ctx, table.concat(stages, ","))
                local named = string.sub(video.uri, -#video.name) == video.name and "named" or video.uri
                say(ctx, video.code, video.ok, named .. ", updates", updates - 60)
                replay.export({preset = "huge"}, function(a)
                  say(ctx, a.code, a.ok)
                  replay.export({start = 0.5, ["end"] = 0.6}, function(b)
                    say(ctx, b.code, b.ok)
                    replay.export(function(c)
                      say(ctx, c.code, c.ok)
                      say(ctx, "open", replay.open())
                    end)
                    say(ctx, "cancel", replay.cancel())
                  end)
                end)
              end)
              say(ctx, "exporting", replay.isExporting)
            end
        """

        const val TYPESCRIPT = """
            let updates = 0;
            const stages: string[] = [];

            export function onUpdate(ctx: any, dt: number) {
              updates++;
              const replay = ctx.replay;
              const say = (...words: any[]) => ctx.log.info(words.join(" "));
              if (updates === 90) say("updating");
              if (updates !== 60) return;
              say(replay.isAvailable, replay.canExport, replay.isOpen, replay.presets.join(","));
              replay.export({
                preset: "smooth", start: replay.seconds - 0.5, hud: true,
                onProgress: (progress: number, stage: string) => { if (!stages.includes(stage)) stages.push(stage); },
              }, (video: any) => {
                say(stages.join(","));
                say(video.code, video.ok, (video.uri.endsWith(video.name) ? "named" : video.uri) + ", updates", updates - 60);
                replay.export({ preset: "huge" }, (a: any) => {
                  say(a.code, a.ok);
                  replay.export({ start: 0.5, end: 0.6 }, (b: any) => {
                    say(b.code, b.ok);
                    replay.export((c: any) => {
                      say(c.code, c.ok);
                      say("open", replay.open());
                    });
                    say("cancel", replay.cancel());
                  });
                });
              });
              say("exporting", replay.isExporting);
            }
        """
    }
}
