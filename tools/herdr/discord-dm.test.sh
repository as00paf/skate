#!/usr/bin/env bash
# Offline test of discord-dm.sh (TLG-11): a fake curl on PATH serves canned Discord responses, so no network or real
# token is needed. Run: tools/herdr/discord-dm.test.sh
set -euo pipefail

here=$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)
work=$(mktemp -d)
trap 'rm -rf "$work"' EXIT
mkdir -p "$work/bin"

token="test-token-$RANDOM$RANDOM"
owner=111
cat >"$work/bin/curl" <<'EOF'
#!/usr/bin/env bash
# Fake curl: records argv and the auth header it was given, answers by URL.
log=$FAKE_DIR/calls.log
[[ $* == *"$FAKE_TOKEN"* ]] && echo "TOKEN_IN_ARGV" >>"$log"
out=""; url=""; auth=""
while [ $# -gt 0 ]; do
  case "$1" in
    -o) out=$2; shift ;;
    -H) if [[ $2 == @* ]]; then auth=$(cat "${2#@}"); fi; shift ;;
    -X|-d) shift ;;
    http*) url=$1 ;;
  esac
  shift
done
printf 'ARGV %s | AUTH %s\n' "$url" "$auth" >>"$log"
case "$url" in
  */users/@me/channels) echo '{"id":"900"}' ;;
  */channels/900/messages/5) cat <<JSON
{"id":"5","author":{"id":"$FAKE_OWNER","username":"owner"},"content":"see",
 "attachments":[{"filename":"shot.png","size":3,"url":"https://cdn.discordapp.com/a/shot.png"},
                {"filename":"../../evil name.txt","size":4,"url":"https://cdn.discordapp.com/a/evil.txt"},
                {"filename":"x.sh","size":1,"url":"https://example.com/x.sh"}]}
JSON
  ;;
  */channels/900/messages/6) echo '{"id":"6","author":{"id":"222","username":"stranger"},"content":"","attachments":[{"filename":"a","size":1,"url":"https://cdn.discordapp.com/a"}]}' ;;
  */channels/900/messages\?*) cat <<JSON
[{"id":"6","author":{"id":"222","username":"stranger"},"content":"hi","attachments":[]},
 {"id":"5","author":{"id":"$FAKE_OWNER","username":"owner"},"content":"see\tthis","attachments":[{"filename":"shot.png"},{"filename":"log.txt"}]}]
JSON
  ;;
  https://cdn.discordapp.com/*) printf 'data' >"$out" ;;
  *) echo "unexpected url $url" >&2; exit 22 ;;
esac
EOF
chmod +x "$work/bin/curl"

export PATH="$work/bin:$PATH" FAKE_DIR=$work FAKE_TOKEN=$token FAKE_OWNER=$owner
export DISCORD_TOKEN=$token DISCORD_USER_ID=$owner SKATE_DISCORD_ENV=/nonexistent
fail() { echo "FAIL: $*" >&2; exit 1; }

# read: attachment names are shown, tabs in the text do not split columns.
read_out=$("$here/discord-dm.sh" read 5)
grep -qF $'5\t111\towner\tsee this [files: shot.png, log.txt]' <<<"$read_out" || fail "read: $read_out"

# files: owner message -> safe names, only CDN hosts, saved in the given dir.
files_out=$("$here/discord-dm.sh" files 5 "$work/out" 2>"$work/err")
[ -f "$work/out/shot.png" ] || fail "shot.png not downloaded"
[ -f "$work/out/evil_name.txt" ] || fail "unsafe name not sanitized: $(ls "$work/out")"
[ ! -e "$work/out/x.sh" ] || fail "non-CDN attachment downloaded"
grep -q "unexpected url host" "$work/err" || fail "non-CDN skip not reported"
grep -qF $'shot.png\t3\t'"$work/out/shot.png" <<<"$files_out" || fail "files: $files_out"

# files: a stranger's message is refused with exit 3 and nothing is written.
set +e; "$here/discord-dm.sh" files 6 "$work/stranger" 2>/dev/null; code=$?; set -e
[ "$code" -eq 3 ] || fail "stranger message: exit $code"
[ ! -e "$work/stranger" ] || fail "stranger attachments written"

# files: the id must be a snowflake.
set +e; "$here/discord-dm.sh" files '../x' 2>/dev/null; code=$?; set -e
[ "$code" -eq 2 ] || fail "bad id: exit $code"

# send with files (TLG-204): the real curl posts to a local server, reached through a curl shim that swaps the host.
real_curl=$(PATH=${PATH#"$work/bin:"} command -v curl)
mkdir -p "$work/send-bin" "$work/home/skate-refs" "$work/home/crashbang-refs" "$work/pics"
cat >"$work/send-bin/curl" <<'EOF'
#!/usr/bin/env bash
[[ $* == *"$FAKE_TOKEN"* ]] && echo TOKEN_IN_ARGV >>"$FAKE_DIR/calls.log"
exec "$REAL_CURL" "${@/#https:\/\/discord.com/http://127.0.0.1:$(cat "$FAKE_DIR/port")}"
EOF
chmod +x "$work/send-bin/curl"
cat >"$work/server.py" <<'EOF'
import email, http.server, json, os, sys
from email.policy import HTTP

work = sys.argv[1]


class Handler(http.server.BaseHTTPRequestHandler):
    def do_POST(self):
        body = self.rfile.read(int(self.headers["Content-Length"]))
        kind = self.headers["Content-Type"]
        seen = {"path": self.path, "auth": self.headers["Authorization"], "type": kind.split(";")[0], "files": []}
        if seen["type"] == "multipart/form-data":
            for part in email.message_from_bytes(b"Content-Type: " + kind.encode() + b"\r\n\r\n" + body, policy=HTTP).iter_parts():
                name, data = part.get_param("name", header="content-disposition"), part.get_payload(decode=True)
                if name == "payload_json":
                    seen["content"] = json.loads(data)["content"]
                else:
                    seen["files"].append([name, part.get_filename(), len(data), data[:3].hex()])
        else:
            seen["content"] = json.loads(body).get("content")
        with open(work + "/requests.jsonl", "a") as f:
            f.write(json.dumps(seen) + "\n")
        self.send_response(200)
        self.end_headers()
        self.wfile.write(b'{"id":"900"}')

    def log_message(self, *args):
        pass


server = http.server.HTTPServer(("127.0.0.1", 0), Handler)
with open(work + "/port.tmp", "w") as f:
    f.write(str(server.server_port))
os.rename(work + "/port.tmp", work + "/port")
server.serve_forever()
EOF
python3 "$work/server.py" "$work" & server=$!
trap 'kill "$server" 2>/dev/null; rm -rf "$work"' EXIT
for _ in $(seq 100); do [ -e "$work/port" ] && break; sleep 0.1; done
[ -e "$work/port" ] || fail "the fake server did not start"
python3 - "$work" <<'EOF'
import os, sys
from PIL import Image
pics = sys.argv[1] + "/pics/"
Image.new("RGB", (30, 20), "red").save(pics + "a; b.jpg")
Image.frombytes("RGB", (2400, 2400), os.urandom(2400 * 2400 * 3)).save(pics + "big.png")
for ref in ("skate-refs", "crashbang-refs"):
    Image.new("RGB", (3, 2)).save(f"{sys.argv[1]}/home/{ref}/face.png")
EOF
big_before=$(sha256sum "$work/pics/big.png")
echo "all good" >"$work/pics/notes.txt"
dm() { HOME="$work/home" REAL_CURL=$real_curl PATH="$work/send-bin:$PATH" "$here/discord-dm.sh" "$@"; }

message='Hi "you"; <@1>'
dm send "$message" "$work/pics/a; b.jpg" "$work/pics/big.png" "$work/pics/notes.txt" || fail "send with files"
dm send "only text" || fail "send without files"
python3 - "$work" "$message" "$token" <<'EOF' || fail "the requests: $(cat "$work/requests.jsonl")"
import json, sys
work, message, token = sys.argv[1:]
_, files, _, text = [json.loads(line) for line in open(work + "/requests.jsonl")]
assert files["path"] == text["path"] == "/api/v10/channels/900/messages"
assert files["auth"] == text["auth"] == "Bot " + token
assert files["type"] == "multipart/form-data" and files["content"] == message
assert [f[:2] for f in files["files"]] == [["files[0]", "a__b.jpg"], ["files[1]", "big.jpg"], ["files[2]", "notes.txt"]]
assert files["files"][1][2] <= 10 * 1024 * 1024 and files["files"][1][3] == "ffd8ff"
assert text["type"] == "application/json" and text["content"] == "only text"
EOF
[ "$big_before" = "$(sha256sum "$work/pics/big.png")" ] || fail "the original picture changed"

# send: one refused file sends nothing, and the answer never holds the token.
ln -s "$work/home/skate-refs/face.png" "$work/pics/link.png"
printf '#!/bin/sh\n' >"$work/pics/run.sh"
printf 'MZ\0\0' >"$work/pics/fake.png"
echo "x $token" >"$work/pics/leak.txt"
echo "DISCORD_USER_ID=1" >"$work/pics/discord.env"
echo "a" >"$work/pics/secrets.txt"
head -c 11000000 /dev/zero | tr '\0' a >"$work/pics/long.txt"
: >"$work/requests.jsonl"
refuse() {
  set +e; dm send "text" "$@" >"$work/refused" 2>&1; code=$?; set -e
  [ "$code" -eq 2 ] || fail "not refused (exit $code): $*"
  grep -q '^refused: ' "$work/refused" || fail "no reason given: $(cat "$work/refused")"
  ! grep -qF "$token" "$work/refused" || fail "token printed"
}
for bad in "$work"/pics/{link.png,run.sh,fake.png,leak.txt,discord.env,secrets.txt,long.txt,missing.png} \
           "$work"/home/{skate-refs,crashbang-refs}/face.png; do
  refuse "$work/pics/notes.txt" "$bad"
done
eleven=(); for _ in $(seq 11); do eleven+=("$work/pics/notes.txt"); done
refuse "${eleven[@]}"
[ ! -s "$work/requests.jsonl" ] || fail "a refused send reached the server"

# The token never appears in argv or output, and is only sent to discord.com.
! grep -q TOKEN_IN_ARGV "$work/calls.log" || fail "token on a curl command line"
! grep -qF "$token" <<<"$read_out$files_out$(cat "$work/err")" || fail "token printed"
grep 'ARGV https://cdn' "$work/calls.log" | grep -qF "$token" && fail "token sent to the CDN"
grep 'ARGV https://discord.com' "$work/calls.log" | grep -qF "Authorization: Bot $token" || fail "API calls not authenticated"

echo "discord-dm.sh: all tests passed"
