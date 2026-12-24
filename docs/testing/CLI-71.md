# CLI-71: `skate` and `skate-mcp` write UTF-8 when a program reads them

1. In the engine folder run `tools/herdr/build.sh dist`; `skate` below is the `skate.bat` it prints. Use PowerShell 7, in an
   empty folder.
2. `skate create "Café Rider 2"`: the terminal shows `Café` in the JSON line.
3. `cmd /c "skate op project.info ""Café Rider 2"" > info.json"`, then `Get-Content info.json -Encoding utf8 |
   ConvertFrom-Json`: `name` is `Café Rider 2`.
4. `skate-mcp`: put this line in a UTF-8 file `in.jsonl`, with the project's own folder:
   `{"jsonrpc":"2.0","id":1,"method":"tools/call","params":{"name":"project_info","arguments":{"project":"C:/tmp/Café Rider 2"}}}`.
   `cmd /c "skate-mcp < in.jsonl > out.jsonl"`: `out.jsonl` is UTF-8 and holds `Café Rider 2`.
