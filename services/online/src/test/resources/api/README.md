# Online service API fixtures

Golden JSON bodies of the Skate online service routes (docs/design/NET-22.md §5.4). The service tests (NET-22e) and
the engine's client tests (`engine-runtime`, `com.pafoid.skate.engine.net.online`) both read these files, so a change
to a body on one side fails the other side's tests. Change a fixture only together with both sides.

| File | Route |
|---|---|
| `codes-register-request.json` | `POST /v1/games/{g}/codes` request (`code` is optional: the code asked back after it expired) |
| `codes-register-response.json` | `POST /v1/games/{g}/codes` response |
| `codes-lookup-response.json` | `GET /v1/games/{g}/codes/{code}` response |
| `installs-request.json` | `POST /v1/installs` request |
| `installs-response.json` | `POST /v1/installs` response (`201`) |
| `name-request.json` | `PUT /v1/installs/me/name` request (the response is `{"name": ...}`) |
| `boards-response.json` | `GET /v1/games/{g}/boards` response |
| `scores-submit-request.json` | `POST /v1/games/{g}/boards/{b}/scores` request (`details`: at most 8 integers, optional) |
| `scores-submit-response.json` | `POST /v1/games/{g}/boards/{b}/scores` response |
| `scores-clear-response.json` | `DELETE /v1/admin/games/{g}/boards/{b}/scores` response |
| `entries-response.json` | `GET /v1/games/{g}/boards/{b}/top` and `/around` response |
| `error-response.json` | Body of every error status (`400`, `401`, `403`, `404`, `413`, `422`, `429` with `Retry-After`) |
