# CLI-47: testing `ctx.leaderboards` in `skate run` (headless `scene.run`)

Before CLI-47 a headless run (`skate run`, MCP `scene_run`) started no online client: a script's leaderboard callbacks
never ran. Now the run starts one from the project's Online settings, **never against the project's own service**:
with `SKATE_ONLINE_URL` set it talks to that test service, otherwise a local board kept in the run's temporary folder
answers (`online = false`). Each answer reaches its script the frame after the call. In `skate run --clients N`, the
host's engine owns the client and the clients share it.

Build the tools first: `gradlew.bat :tools:cli:installDist :tools:mcp:installDist`. Run each command from the
repository root with `tools\cli\build\install\skate\bin\skate.bat` (written `skate` below). No GPU or window is needed.
Python 3 is needed for the fake service (step 3).

1. **Make a project with a board.** Run `skate create Boards --dir C:\tmp\cli47`. Then, in an MCP client on
   `tools\mcp\build\install\skate-mcp\bin\skate-mcp.bat`, call:
   - `project_open` with `{"project": "C:\\tmp\\cli47\\Boards"}`;
   - `project_setOnlineSettings` with `{"settings": {"serviceUrl": "https://online.example.com", "gameId": "boards",
     "leaderboards": [{"id": "laps", "order": "ascending", "minScore": 1000, "maxScore": 600000, "display": "timeMs"}]}}`
     (`online.example.com` stands for the live service: no run may call it);
   - `script_save` with `{"path": "Assets/Scripts/Board.lua", "text": "function onCreate(ctx) ctx.leaderboards.top('laps', 3, function(page) local rows = {} for i, e in ipairs(page.entries) do rows[i] = e.rank .. ':' .. e.name .. ':' .. e.score end ctx.log.info('TOP ' .. tostring(page.online) .. ' ' .. table.concat(rows, ',')) end) end"}`;
   - `project_info` gives the default scene (written `<S>`); `scene_entities` with `{"scene": "<S>"}` gives a root
     entity (written `<E>`). Then `component_add` with `{"scene": "<S>", "entity": "<E>", "type": "ScriptComponent"}`
     and `script_setPath` with `{"scene": "<S>", "entity": "<E>", "path": "Assets/Scripts/Board.lua"}`;
   - `project_save`, then `scene_save` with `{"scene": "<S>"}`, then `project_close`.
2. **No test service: the local board answers.** In a new `cmd` window with no `SKATE_ONLINE_URL`, run
   `skate run C:\tmp\cli47\Boards --frames 5`. Expected: exit code 0 and a log line `TOP false ` (an empty local board,
   offline). No request leaves the machine.
3. **A fake service.** Save this as `C:\tmp\cli47\fake_online.py` and start it with `python C:\tmp\cli47\fake_online.py`
   (it prints every request):

   ```python
   import json
   from http.server import BaseHTTPRequestHandler, HTTPServer

   TOP = {"entries": [{"rank": 1, "name": "Ada", "score": 41250, "details": [], "isMe": False},
                      {"rank": 2, "name": "Bjorn", "score": 47800, "details": [], "isMe": False}]}

   class Fake(BaseHTTPRequestHandler):
       def answer(self, status, body):
           data = json.dumps(body).encode()
           self.send_response(status)
           self.send_header("Content-Type", "application/json")
           self.send_header("Content-Length", str(len(data)))
           self.end_headers()
           self.wfile.write(data)

       def do_POST(self):
           self.rfile.read(int(self.headers.get("Content-Length", 0)))
           if self.path == "/v1/installs":
               self.answer(201, {"installId": "i1", "token": "t1", "name": "Tester"})
           else:
               self.answer(404, {"error": "No route."})

       def do_GET(self):
           if self.path.startswith("/v1/games/boards/boards/laps/top"):
               self.answer(200, TOP)
           elif self.path == "/v1/games/boards/boards":
               self.answer(200, {"boards": [{"id": "laps", "order": "ascending", "minScore": 1000,
                                             "maxScore": 600000, "display": "timeMs"}]})
           else:
               self.answer(404, {"error": "No route."})

   HTTPServer(("127.0.0.1", 8765), Fake).serve_forever()
   ```

4. **The test service answers.** In the `cmd` window, run `set SKATE_ONLINE_URL=http://127.0.0.1:8765`, then
   `skate run C:\tmp\cli47\Boards --frames 5`. Expected: exit code 0, a log line `TOP true 1:Ada:41250,2:Bjorn:47800`,
   and the fake prints `GET /v1/games/boards/boards/laps/top?count=3`. Nothing is sent to `online.example.com`.
5. Stop the fake (Ctrl+C) and `set SKATE_ONLINE_URL=`.

Automated: `SceneRunOnlineTest` runs steps 1 to 4 headless with two in-process fakes (the test service, and one
standing for the project's live service that must get no request).
