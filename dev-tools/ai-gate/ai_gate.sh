#!/bin/bash
# TFR round 1062: the AI regression gate. A standing step of every engine merge (docs/tfr/build-and-deploy.md).
#
#   bash dev-tools/ai-gate/ai_gate.sh <base> <new> [out dir]
#
# Plays the same fixed 400 games (pairs-wide.txt: 200 enemy-deck pairs x 2 games, first seat swapped; Flat MC lite;
# both seats TFR seats with the rules forced on) on two builds, then prints the diff table and the verdict
# (gate_report.py; exit 0 PASS, 1 FAIL, 2 the gate itself broke).
#
# <base> and <new> are each one of:
#   repo          the repo's built jar (forge-gui-mobile-dev/target/*-jar-with-dependencies.jar) with forge-gui/res
#   <game folder> a packaged game: a folder holding *-jar-with-dependencies.jar and res\ (the agent game, a release)
#   <release zip> a release asset (release\v1.29\The-Forsaken-Realms-v1.29.zip), unpacked into the work folder
# A merge round runs:  ai_gate.sh "C:/CLAUDE/PROJECTS/TFR1/agent/The Forsaken Realms" repo
# (the agent game still holds the previous package until the merge is packaged). Never point it at live\.
#
# Every jar is copied, and a game folder's res too, so a package during the run changes nothing. The harness source
# (GateHarness.java) is compiled against each build's own jar: a compile failure means the merge changed an API the
# harness uses - fix the harness, not the build.
#
# Environment:
#   GATE_WORK   work folder (default: $TEMP/tfr-ai-gate/<stamp>); runs, profiles, copies. Delete it when done.
#   GATE_JVMS   JVMs for the whole machine (default 8). Java processes already running are subtracted.
#   GATE_PAIRS  pairs file (default: pairs-wide.txt here). Keep it fixed: the thresholds are set on it.
#   GATE_SECS   per-game cap in seconds (default 600; a capped game is a draw and shows as "stopped").
set -u
HERE="$(cd "$(dirname "$0")" && pwd)"
REPO="$(cd "$HERE/../.." && pwd)"
[ $# -ge 2 ] || { sed -n 2,26p "$0"; exit 2; }
STAMP=$(date +%Y%m%d-%H%M%S)
W="${GATE_WORK:-${TEMP:-/tmp}/tfr-ai-gate/$STAMP}"
W="$(cygpath -u "$W" 2>/dev/null || echo "$W")"
OUT="${3:-$W}"
PAIRS="${GATE_PAIRS:-$HERE/pairs-wide.txt}"
CHUNKS=8
mkdir -p "$W" "$OUT" || exit 2
T0=$(date +%s)
log() { echo "$(date +%T) $*" | tee -a "$W/gate.log"; }

case "$(cygpath -u "$1" 2>/dev/null)$(cygpath -u "$2" 2>/dev/null)" in
  */TFR1/live/*|*/TFR/live/*) echo "refusing: never bench the user's game in live\\"; exit 2 ;;
esac

# stage <spec> <name>: copy the jar (and res) into $W/<name>, compile the harness there. Prints nothing on success.
stage() {
  local spec="$1" d="$W/$2" jar res
  mkdir -p "$d"
  if [ "$spec" = repo ]; then
    jar=$(ls "$REPO"/forge-gui-mobile-dev/target/*-jar-with-dependencies.jar 2>/dev/null | head -1)
    [ -n "$jar" ] || { log "no built jar in forge-gui-mobile-dev/target: run mvn -pl forge-gui-mobile-dev -am package -DskipTests"; return 1; }
    cp -p "$jar" "$d/game.jar" || return 1
    echo "$REPO/forge-gui" > "$d/root.txt"   # the repo res is read in place: nothing writes to it during a run
    echo "repo $(git -C "$REPO" log -1 --format='%h %ci %s' | cut -c1-100); jar $(date -r "$jar" '+%F %T')" > "$d/build.txt"
  else
    local src
    src="$(cygpath -u "$spec" 2>/dev/null || echo "$spec")"
    if [ -f "$src" ] && [[ "$src" == *.zip ]]; then
      log "unpacking $src"
      mkdir -p "$d/unz" && unzip -q -o "$src" -d "$d/unz" || return 1
      src=$(dirname "$(find "$d/unz" -maxdepth 3 -name '*-jar-with-dependencies.jar' | head -1)")
      [ -d "$src/res" ] || { log "no game folder in the zip"; return 1; }
      cp -p "$src"/*-jar-with-dependencies.jar "$d/game.jar" || return 1
      echo "$src" > "$d/root.txt"
    else
      jar=$(ls "$src"/*-jar-with-dependencies.jar 2>/dev/null | head -1)
      [ -n "$jar" ] && [ -d "$src/res" ] || { log "$spec: not a game folder (no jar or res)"; return 1; }
      log "copying $src res"
      cp -p "$jar" "$d/game.jar" && mkdir -p "$d/game" && cp -r "$src/res" "$d/game/res" || return 1
      echo "$d/game" > "$d/root.txt"
    fi
    echo "jar $(date -r "$d/game.jar" '+%F %T'); build.txt $(head -c 40 "$src/build.txt" 2>/dev/null)" > "$d/build.txt"
  fi
  mkdir -p "$d/classes"
  javac -nowarn -encoding UTF-8 -cp "$(cygpath -w "$d/game.jar")" -d "$(cygpath -w "$d/classes")" "$(cygpath -w "$HERE/GateHarness.java")" > "$d/javac.txt" 2>&1 \
    || { log "$2: the harness does not compile against this jar (an API changed); see $d/javac.txt"; cat "$d/javac.txt" | head -20; return 1; }
}

log "AI gate: base=$1 new=$2 work=$W"
stage "$1" base || exit 2
stage "$2" new || exit 2

others=$(tasklist //FI "IMAGENAME eq java.exe" //NH 2>/dev/null | grep -ci '^java.exe')
others=$((others + $(tasklist //FI "IMAGENAME eq javaw.exe" //NH 2>/dev/null | grep -ci '^javaw.exe')))
P=$(( ${GATE_JVMS:-8} - others )); [ $P -lt 1 ] && P=1
NP=$(grep -c '|' "$PAIRS"); PER=$(( (NP + CHUNKS - 1) / CHUNKS ))
log "$others other JVMs running: $P at a time; $NP pairs in $CHUNKS jobs a build"

# one job = one build, one slice of the pairs, its own profile; the seed is the slice's, the same on both builds
: > "$W/jobs.txt"
for b in base new; do for c in $(seq 0 $((CHUNKS - 1))); do echo "$b $c" >> "$W/jobs.txt"; done; done
export W PAIRS PER
export GATE_SECS="${GATE_SECS:-600}"
job() {
  local b=$1 c=$2 d="$W/$1" root tag="$1-$2"
  root="$(cat "$d/root.txt")"
  mkdir -p "$d/prof/$c/appdata" "$d/prof/$c/local" "$d/runs/$c"
  cd "$root" || exit 1
  APPDATA="$(cygpath -w "$d/prof/$c/appdata")" LOCALAPPDATA="$(cygpath -w "$d/prof/$c/local")" timeout 14400 \
    java -Xmx2500m -Djava.awt.headless=true -XX:-OmitStackTraceInFastThrow -Dflatmc.veto=true \
    -Duser.home="$(cygpath -w "$d/prof/$c")" -Dbench.from=$((c * PER)) -Dbench.to=$(((c + 1) * PER)) -Dbench.gameSecs=$GATE_SECS \
    -cp "$(cygpath -w "$d/classes");$(cygpath -w "$d/game.jar")" GateHarness \
    "$(cygpath -w "$root/res/adventure")" "$(cygpath -w "$PAIRS")" 2 lite "$(cygpath -w "$d/runs/$c")" $((100 + c)) \
    > "$d/runs/$c.out" 2>&1
  echo "$(date +%T) $tag exit $?"
}
export -f job
xargs -P "$P" -L 1 bash -c 'job "$0" "$1"' < "$W/jobs.txt" | tee -a "$W/gate.log"

SECS=$(( $(date +%s) - T0 ))
log "games done in $((SECS / 60)) min $((SECS % 60)) s"
python "$HERE/gate_report.py" "$W" --thresholds "$HERE/thresholds.json" --wall "$SECS" --games $((NP * 2)) --base-name "$1" --new-name "$2" \
  | tee "$OUT/gate-report.md"
rc=${PIPESTATUS[0]}
log "verdict exit $rc (0 PASS, 1 FAIL, 2 broken); report $OUT/gate-report.md; work folder $W"
exit $rc
