# Online service API fixtures

Golden JSON bodies of the Skate online service routes (docs/design/NET-22.md §5.4). The service tests (NET-22e) and
the engine's client tests (`engine-runtime`, `com.pafoid.skate.engine.net.online`) both read these files, so a change
to a body on one side fails the other side's tests. Change a fixture only together with both sides.

| File | Route |
|---|---|
| `codes-register-request.json` | `POST /v1/games/{g}/codes` request (`code` is optional: the code asked back after it expired) |
| `codes-register-response.json` | `POST /v1/games/{g}/codes` response |
| `codes-lookup-response.json` | `GET /v1/games/{g}/codes/{code}` response |
