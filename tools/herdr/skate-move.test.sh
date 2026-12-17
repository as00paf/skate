#!/usr/bin/env bash
# Offline test of tools/herdr/skate-move.py (TLG-90) on a small fixture repo: plan, mv, rewrite, idempotent re-run.
set -euo pipefail
here="$(cd "$(dirname "$0")" && pwd)"
script="$here/skate-move.py"
tmp=$(mktemp -d); [[ -n "${KEEP:-}" ]] && echo "fixture: $tmp"
trap '[[ -n "${KEEP:-}" ]] || rm -rf "$tmp"' EXIT
fail=0
check() { if eval "$2"; then echo "ok   $1"; else echo "FAIL $1"; fail=1; fi; }

mkdir "$tmp/repo" && cd "$tmp/repo"
git init -q . && git config user.email t@t && git config user.name t
M=engine-runtime/src/main/kotlin/com/pafoid/skate
T=src/test/kotlin/com/pafoid/skate
mkdir -p $M/game/player $M/game/prefabs $M/game/samples $M/engine/core $T/game/player $T/game/ui $T/architecture \
  engine-runtime/src/main/resources/META-INF/services docs/design
cat > $M/game/player/SkateStateComponent.kt <<'EOF'
package com.pafoid.skate.game.player

class SkateStateComponent(var state: SkateState = SkateState.IDLE)
EOF
cat > $M/game/player/SkateControllerConfig.kt <<'EOF'
package com.pafoid.skate.game.player

import com.pafoid.skate.engine.core.Engine

enum class SkateState { IDLE, RIDE }

private val HIDDEN = 1

fun SkateControllerConfig.tuned(): Int = 2

data class SkateControllerConfig(val speed: Float = Engine.SPEED)
EOF
cat > $M/game/player/SkateSystems.kt <<'EOF'
package com.pafoid.skate.game.player

import com.pafoid.skate.engine.core.Engine

// SkateControllerConfig in a comment, "SkateCharacter" in a string
class SkateStateSystem(val config: SkateControllerConfig) {
    fun run(c: SkateStateComponent) = "${config.tuned()} ${Engine.SPEED}"
}
EOF
cat > $M/game/prefabs/PrefabCatalog.kt <<'EOF'
package com.pafoid.skate.game.prefabs

object PrefabCatalog { const val FLOOR = "floor" }
EOF
cat > $M/game/prefabs/Skater.kt <<'EOF'
package com.pafoid.skate.game.prefabs

import com.pafoid.skate.game.player.SkateStateComponent

class Skater(val id: String = PrefabCatalog.FLOOR, val state: SkateStateComponent = SkateStateComponent())
EOF
cat > $M/game/samples/FeatureShowcase.kt <<'EOF'
package com.pafoid.skate.game.samples

import com.pafoid.skate.game.player.*
import com.pafoid.skate.game.prefabs.Skater

val showcase = Skater(com.pafoid.skate.game.prefabs.PrefabCatalog.FLOOR).state.state == SkateState.IDLE
EOF
cat > $M/engine/core/Engine.kt <<'EOF'
package com.pafoid.skate.engine.core

import kotlin.math.max
import com.pafoid.skate.game.player.SkateState

object Engine { const val SPEED = 1f; val s = SkateState.IDLE; val m = max(1, 2) }
EOF
cat > $T/game/player/SkateSystemsTest.kt <<'EOF'
package com.pafoid.skate.game.player

class SkateSystemsTest { val s = SkateStateSystem(SkateControllerConfig()) }
EOF
cat > $T/game/player/SkaterRigs.kt <<'EOF2'
package com.pafoid.skate.game.player

internal val SkateStateComponent.skater: Int get() = 1
EOF2
cat > $M/game/player/SkateSurfaceSystem.kt <<'EOF2'
package com.pafoid.skate.game.player

class SkateSurfaceSystem { fun run() = listOf(1).map { skater -> skater + 1 } + SkateState.IDLE.ordinal }
EOF2
cat > $T/game/ui/PauseMenuParityTest.kt <<'EOF'
package com.pafoid.skate.game.ui

class PauseMenuParityTest
EOF
# A test already in an engine module's test sources (TLG-106 phase A) moves inside that module
RT=engine-runtime/src/test/kotlin/com/pafoid/skate
mkdir -p $RT/game/player
cat > $RT/game/player/SkateInputTest.kt <<'EOF'
package com.pafoid.skate.game.player

class SkateInputTest
EOF
cat > $M/game/prefabs/Skater.kt <<'EOF'
package com.pafoid.skate.game.prefabs

import com.pafoid.skate.game.player.SkateStateComponent
import com.pafoid.skate.game.samples.showcase

class Skater(val id: String = PrefabCatalog.FLOOR, val state: SkateStateComponent = SkateStateComponent(), val x: Boolean = showcase)
EOF
cat > $T/architecture/EngineGameBoundaryGuardTest.kt <<'EOF'
package com.pafoid.skate.architecture

val fixture = "import com.pafoid.skate.game.player.SkateState"
val GAME_PACKAGE_ALLOWED = setOf(
    "engine-runtime/src/main/kotlin/com/pafoid/skate/game/player/SkateSystems.kt",
    "engine-runtime/src/main/kotlin/com/pafoid/skate/game/samples/FeatureShowcase.kt",
)
val ENGINE_TO_GAME_ALLOWED: Set<String> = setOf(
    "engine-runtime/src/main/kotlin/com/pafoid/skate/engine/assets/prefab/PrefabsGenerator.kt",
)
EOF
echo "com.pafoid.skate.game.player.SkateStateSystem" > engine-runtime/src/main/resources/META-INF/services/x.Feature
echo "See game/player/SkateSystems.kt and com.pafoid.skate.game.player.SkateState." > docs/notes.md
echo "Old: com.pafoid.skate.game.player.SkateState" > docs/design/OLD.md
cat > engine-runtime/detekt-baseline.xml <<'EOF'
<SmellBaseline>
    <ID>ImportOrdering:Engine.kt$import kotlin.math.max import com.pafoid.skate.game.player.SkateState</ID>
    <ID>NoUnusedImports:SkateSystems.kt$com.pafoid.skate.game.player.SkateSystems.kt</ID>
</SmellBaseline>
EOF
touch detekt-baseline.xml
mkdir -p tools/herdr && cp "$script" tools/herdr/
git add -A && git commit -qm fixture

python3 tools/herdr/skate-move.py plan > $tmp/plan.txt
check "plan lists 10 moves and no errors" 'grep -q "^10 moves, .* 0 errors" $tmp/plan.txt'
check "plan writes nothing" '[[ -z "$(git status --porcelain -- engine-runtime src docs)" ]]'
check "rewrite refuses before mv" '! python3 tools/herdr/skate-move.py rewrite >/dev/null'

python3 tools/herdr/skate-move.py mv >/dev/null
check "components go to engine/ecs/components" '[[ -f $M/engine/ecs/components/SkateStateComponent.kt ]]'
check "systems go to engine/ecs/systems" '[[ -f $M/engine/ecs/systems/SkateSystems.kt ]]'
check "the rest of player goes to gameplay/skate/player" '[[ -f $M/engine/gameplay/skate/player/SkateControllerConfig.kt ]]'
check "the catalog goes to engine/assets/prefab" '[[ -f $M/engine/assets/prefab/PrefabCatalog.kt ]]'
check "skate prefabs go to gameplay/skate/prefabs" '[[ -f $M/engine/gameplay/skate/prefabs/Skater.kt ]]'
check "tests go to gameplay/skate" '[[ -f $T/engine/gameplay/skate/player/SkateSystemsTest.kt ]]'
check "samples stay" '[[ -f $M/game/samples/FeatureShowcase.kt ]]'
git commit -qam mv

python3 tools/herdr/skate-move.py rewrite > $tmp/rewrite.txt
sys=$M/engine/ecs/systems/SkateSystems.kt
check "package line follows the file" 'grep -q "^package com.pafoid.skate.engine.ecs.systems$" $sys'
check "split package: names seen without import get imports, ordered" \
  '[[ "$(grep ^import $sys | tr "\n" " ")" == "import com.pafoid.skate.engine.core.Engine import com.pafoid.skate.engine.ecs.components.SkateStateComponent import com.pafoid.skate.engine.gameplay.skate.player.SkateControllerConfig import com.pafoid.skate.engine.gameplay.skate.player.tuned " ]]'
check "names only in comments and strings are not imported" '! grep -q "SkateCharacter;\|import .*SkateCharacter" $sys'
check "own package needs no import" '! grep -q "import com.pafoid.skate.engine.gameplay.skate.player" $M/engine/gameplay/skate/player/SkateControllerConfig.kt'
check "private names are not imported" '! grep -rq "HIDDEN" $M/engine/ecs'
check "explicit imports follow the name" 'grep -q "^import com.pafoid.skate.engine.ecs.components.SkateStateComponent$" $M/engine/gameplay/skate/prefabs/Skater.kt'
check "the catalog is imported where the package split" 'grep -q "^import com.pafoid.skate.engine.assets.prefab.PrefabCatalog$" $M/engine/gameplay/skate/prefabs/Skater.kt'
fs=$M/game/samples/FeatureShowcase.kt
check "wildcard imports go to the packages of the used names" 'grep -q "^import com.pafoid.skate.engine.gameplay.skate.player.\*$" $fs && ! grep -q "game.player" $fs'
check "qualified names in code follow" 'grep -q "com.pafoid.skate.engine.assets.prefab.PrefabCatalog.FLOOR" $fs'
check "main sources never import test-only names" '! grep -q "import .*\.skater$" $M/engine/ecs/systems/SkateSurfaceSystem.kt && grep -q "^import com.pafoid.skate.engine.gameplay.skate.player.SkateState$" $M/engine/ecs/systems/SkateSurfaceSystem.kt'
check "test sees main names through imports" 'grep -q "^import com.pafoid.skate.engine.ecs.systems.SkateStateSystem$" $T/engine/gameplay/skate/player/SkateSystemsTest.kt'
check "unordered import block keeps its order, baseline ID follows" \
  'grep -q "^import kotlin.math.max$" <(head -3 $M/engine/core/Engine.kt | tail -1) && grep -q "ImportOrdering:Engine.kt\$import kotlin.math.max import com.pafoid.skate.engine.gameplay.skate.player.SkateState<" engine-runtime/detekt-baseline.xml'
check "file-level baseline IDs follow the package" 'grep -q "\$com.pafoid.skate.engine.ecs.systems.SkateSystems.kt<" engine-runtime/detekt-baseline.xml'
check "services file follows" 'grep -q "^com.pafoid.skate.engine.ecs.systems.SkateStateSystem$" engine-runtime/src/main/resources/META-INF/services/x.Feature'
check "living docs follow (path and name)" 'grep -q "engine/ecs/systems/SkateSystems.kt and com.pafoid.skate.engine.gameplay.skate.player.SkateState" docs/notes.md'
check "design notes keep the old names" 'grep -q "game.player.SkateState" docs/design/OLD.md'
g=$T/architecture/EngineGameBoundaryGuardTest.kt
check "guard: moved files leave the allowlist, fixtures and samples stay" \
  '! grep -q SkateSystems.kt $g && grep -q "game/samples/FeatureShowcase.kt" $g && grep -q "import com.pafoid.skate.game.player.SkateState" $g'
check "the game/ui test moves and its package follows" 'grep -q "^package com.pafoid.skate.engine.gameplay.skate$" $T/engine/gameplay/skate/PauseMenuParityTest.kt'
check "a module's tests move within the module" \
  'grep -q "^package com.pafoid.skate.engine.gameplay.skate.player$" $RT/engine/gameplay/skate/player/SkateInputTest.kt'
check "guard: moved engine files still using game join ENGINE_TO_GAME_ALLOWED" \
  'grep -q "\"$M/engine/gameplay/skate/prefabs/Skater.kt\"," $g && grep -q "PrefabsGenerator.kt" $g'
git add -A && git commit -qm rewrite

python3 tools/herdr/skate-move.py mv > $tmp/again.txt
python3 tools/herdr/skate-move.py rewrite >> $tmp/again.txt
check "second run moves nothing and rewrites nothing" 'grep -q "^0 files moved" $tmp/again.txt && grep -q "^0 files rewritten" $tmp/again.txt && [[ -z "$(git status --porcelain)" ]]'

# After the move merged, the allowlist is `emptySet()`; a later rewrite (a branch adding old names) leaves it alone.
cat > $g <<'EOF2'
package com.pafoid.skate.architecture

val fixture = "import com.pafoid.skate.game.player.SkateState"
val ENGINE_TO_GAME_ALLOWED: Set<String> = emptySet()
fun f() = listOf(
    "kept",
)
EOF2
cp $g $tmp/guard.kt
mkdir -p $M/engine/x
printf 'package com.pafoid.skate.engine.x\n\nimport com.pafoid.skate.game.player.SkateState\n' > $M/engine/x/Late.kt
git add -A && git commit -qm late
python3 tools/herdr/skate-move.py rewrite > $tmp/late.txt
check "late rewrite fixes the branch's old names" 'grep -q "^import com.pafoid.skate.engine.gameplay.skate.player.SkateState$" $M/engine/x/Late.kt'
check "late rewrite leaves an emptySet() allowlist and the code after it alone" 'cmp -s $g $tmp/guard.kt'

# TLG-106: `tests --to MODULE` moves root test files into a module, with their list entries and baseline IDs.
mkdir -p $T/engine/events $T/engine/core $T/engine/ui src/test/resources/architecture engine-runtime/src/main/kotlin
printf 'package com.pafoid.skate.engine.events\n\nclass EventTest\n' > $T/engine/events/EventTest.kt
printf 'package com.pafoid.skate.engine.events\n\nclass EventHelper\n' > $T/engine/events/EventHelper.kt
printf 'package com.pafoid.skate.engine.core\n\nclass StringsTest\n' > $T/engine/core/StringsTest.kt
printf 'package com.pafoid.skate.engine.ui\n\nclass StringsTest\n' > $T/engine/ui/StringsTest.kt
printf 'engine/core/StringsTest.kt\nengine/events/EventHelper.kt\nengine/events/EventTest.kt\nengine/ui/StringsTest.kt\n' \
  > src/test/resources/architecture/root-engine-tests.txt
cat > detekt-baseline.xml <<'EOF2'
<?xml version="1.0" ?>
<SmellBaseline>
  <ManuallySuppressedIssues/>
  <CurrentIssues>
    <ID>MaxLineLength:EventTest.kt$EventTest$val x = 1</ID>
    <ID>MaxLineLength:Other.kt$Other$val y = 2</ID>
    <ID>MaxLineLength:StringsTest.kt$StringsTest$val z = 3</ID>
  </CurrentIssues>
</SmellBaseline>
EOF2
rm -f engine-runtime/detekt-baseline.xml
git add -A && git commit -qm tests-fixture
python3 tools/herdr/skate-move.py tests --to engine-runtime --dry-run engine/events > $tmp/tdry.txt
check "tests --dry-run lists the moves and writes nothing" \
  'grep -q "^MOVE $T/engine/events/EventTest.kt -> engine-runtime/$T/engine/events/EventTest.kt$" $tmp/tdry.txt && [[ -z "$(git status --porcelain)" ]]'
python3 tools/herdr/skate-move.py tests --to engine-runtime engine/events engine/core/StringsTest.kt > $tmp/tmove.txt
check "tests: a folder and a file move, packages unchanged" \
  '[[ -f engine-runtime/$T/engine/events/EventTest.kt && -f engine-runtime/$T/engine/events/EventHelper.kt && -f engine-runtime/$T/engine/core/StringsTest.kt && ! -e $T/engine/events ]] && grep -q "^package com.pafoid.skate.engine.events$" engine-runtime/$T/engine/events/EventTest.kt'
check "tests: their root-engine-tests.txt lines go, the others stay" \
  '[[ "$(cat src/test/resources/architecture/root-engine-tests.txt)" == "engine/ui/StringsTest.kt" ]]'
check "tests: baseline IDs move to the module's (new) baseline" \
  'grep -q "EventTest.kt\$EventTest" engine-runtime/detekt-baseline.xml && ! grep -q "EventTest.kt" detekt-baseline.xml && grep -q "Other.kt" detekt-baseline.xml && grep -q "</CurrentIssues>" engine-runtime/detekt-baseline.xml'
check "tests: an ID whose file name a staying root file shares is copied, with a warning" \
  'grep -q "StringsTest.kt" detekt-baseline.xml && grep -q "StringsTest.kt" engine-runtime/detekt-baseline.xml && grep -q "^WARN StringsTest.kt" $tmp/tmove.txt'
python3 tools/herdr/skate-move.py tests --to engine-runtime:fixtures engine/ui/StringsTest.kt >/dev/null
check "tests: --to engine-runtime:fixtures moves into testFixtures" '[[ -f engine-runtime/src/testFixtures/kotlin/com/pafoid/skate/engine/ui/StringsTest.kt ]]'
# TLG-114: the architecture guards go to :guards, their shared helpers to its testFixtures
mkdir -p $T/architecture
printf 'package com.pafoid.skate.architecture\n\nclass LayerGuardTest\n' > $T/architecture/LayerGuardTest.kt
printf 'package com.pafoid.skate.architecture\n\nobject Sources\n' > $T/architecture/Sources.kt
git add -A && git commit -qm guards-fixture
python3 tools/herdr/skate-move.py tests --to guards architecture/LayerGuardTest.kt >/dev/null
python3 tools/herdr/skate-move.py tests --to guards:fixtures architecture/Sources.kt >/dev/null
check "tests: --to guards and guards:fixtures move into :guards' test and testFixtures sources" \
  '[[ -f guards/$T/architecture/LayerGuardTest.kt && -f guards/src/testFixtures/kotlin/com/pafoid/skate/architecture/Sources.kt && ! -e $T/architecture/LayerGuardTest.kt && ! -e $T/architecture/Sources.kt ]]'
check "tests: a path with no root test file is refused" '! python3 tools/herdr/skate-move.py tests --to engine-runtime engine/nothing >/dev/null'
check "tests: an unknown module is refused" '! python3 tools/herdr/skate-move.py tests --to android engine/ui >/dev/null'

exit $fail
