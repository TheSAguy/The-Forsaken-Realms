# AI regression gate (round 1062)

A standing step of every engine merge (`docs/tfr/build-and-deploy.md`, "Engine merge: the AI checks"). Rounds 1050 and
1052 were merge regressions found by luck in player logs, and round 1058's hunt found two more from the 11.13 merge
that shipped in 1.29 and 1.30. This gate plays the same 400 games on the previous package and on the merged build and
fails when the merged AI throws, loops, vetoes or holds cards in a way the previous one did not.

## Run it

From Git Bash, before the merge is packaged (the agent game still holds the previous package), after
`mvn -pl forge-gui-mobile-dev -am package -DskipTests` (under `locks\build`):

```bash
bash dev-tools/ai-gate/ai_gate.sh "C:/CLAUDE/PROJECTS/TFR1/agent/The Forsaken Realms" repo C:/CLAUDE/PROJECTS/TFR1/notes/r<round>
```

- Each build is `repo` (the built jar plus `forge-gui/res`), a game folder (a jar and `res\`), or a release zip.
  Never `live\`: the script refuses it.
- The jars, and a game folder's `res`, are copied into the work folder (`GATE_WORK`, default `%TEMP%\tfr-ai-gate\<stamp>`),
  so a package during the run changes nothing. Delete the work folder afterwards (about 1.5 GB a run).
- It uses 8 JVMs for the whole machine (`GATE_JVMS`), less the Java processes already running. Read
  `C:\CLAUDE\PROJECTS\TFR2\heavy.lock` first: an mc batch there means wait.
- **Run time on this machine:** about 40 minutes for the 800 games at 5 to 8 JVMs, 62 minutes at 4, 143 minutes at 1
  (round 1062's runs, in `C:\CLAUDE\PROJECTS\TFR1\notes\r1062\`). The JVM count is fixed when the games start, so a
  busy machine makes a slow run: wait for other benches to finish first.
- Exit code: 0 PASS, 1 FAIL, 2 the run broke (a build that does not start, the harness not compiling against a jar,
  under 90% of the games played). The report is `gate-report.md` in the out folder.

## What it compares

The 400 games: `pairs-wide.txt` (200 random pairs of the TFR plane's enemy decks, `pick_pairs.py` seed 1058; since round
1071 a tier-family enemy (round 642) counts as playing its adept tier deck, `decks/tiers/*_adept.dck`, as it does in
game, where before about 40% of the seats were enemies.json base decks no enemy is dealt), 2 games a pair with the first seat swapped, Flat MC lite, both seats TFR seats with the AI rules forced on, 8 jobs per
build with seeds 100-107 (the same on both builds). `GateHarness.java` is round 1058's HuntHarness cut down and made
version-proof: a do-nothing GUI proxy instead of the desktop classes, compiled against each build's own jar. If it no
longer compiles against a merged jar, an API it uses changed: fix the harness.

| Shown | Judged (`thresholds.json`) |
|---|---|
| games, draws, games stopped at the 600 s cap, mean turns, mean seconds a game | broken run: under 90% of the games |
| stock 999-pass loops (`AI looped too much`, keyed by the looping ability's text), `[TFR-LoopBreak]` lines | **FAIL** on a looping ability the base never looped on |
| exceptions: each `Caused by:` keyed by its class, top frame and first `forge.ai.` frame (method names, no line numbers) | **FAIL** on a kind the base never threw; a warning past 3x + 10 |
| Flat MC vetoes by `reason@site` per 100 games (`-Dflatmc.veto=true`) | **FAIL** when a kind rises past base x1.25 + 10 per 100 games (skipped when the base has no veto log, before round 1052) |
| hold streaks: a card castable at sorcery speed when the AI passes priority in its own main 2 with an empty stack, 3+ own turns in a row (round 1063's `AiDuelWatch` timing; at the end step Forge refuses every sorcery-speed card on timing; since round 1071 an X spell counts only when X can be at least 1) | **FAIL** past max(base x1.3 + 5, 85); a warning past base x1.3 + 5 under that (round 1071) |
| `[TFR-AiRule]` / `[TFR-AiFix]` counts | shown only: they change when the rules change |
| critic flags after round 1022's false-positive filters (SUICIDE_ATTACK, NO_BLOCK_DIES, MISSED_LETHAL, WEAK_TARGET) | a warning past base x2 + 5 |

The pairs and seeds are fixed but the play is not repeatable: Flat MC and the rules see timing, so two runs of one
build play different games. The thresholds were set on round 1062's A/A run (HEAD `18234e8f0d3` against itself):
the big veto kinds moved up to 6% (a small one 5.6 per 100 games), holds 65 vs 59 (58 on a third run), nothing threw
or looped. `C:\CLAUDE\PROJECTS\TFR1\notes\r1062\` holds it. The gate compares two builds, so it flags any AI change
between them: run it on the merge alone (base = the package just before the merge), or a FAIL may be an intended
rule change rather than a regression.

Round 1064 then found the hold count is mostly seed noise: one build reads 36 to 73 streaks on other seeds of the same
pairs (`C:\CLAUDE\PROJECTS\TFR1\notes\r1064\held-scan.md`). So round 1071 made holds fail only past
max(base x1.3 + 5, 85), 85 being the highest count seen plus about 15% (`floor` in `thresholds.json`).

**Round 1071 changed the pairs and the hold detector.** Each run still plays both builds, so one run compares like with
like, but a gate report from before round 1071 does not compare with a later one, and the limits were set on the old
pairs. The first gate run after round 1071 should be an A/A run (one build against itself, as round 1062's) to re-check
the hold floor and the veto limits on the new pairs.

## On a FAIL

Report each FAIL line to the user with the merge's conflicts, before packaging (the repo `CLAUDE.md` merge rule). The
report's tables name the card or frame; `<work>\<base|new>\runs\<n>.out` has each game's console after
`=== BEGIN gNNN`, and `runs\<n>\gNNN.log` its game log. A new exception or loop is usually an upstream regression: fix
it the TFR way (a rule or guard, a puzzle, an upstream PR draft), as rounds 1050, 1052 and 1059 did.

## Files

- `ai_gate.sh`: the one command (stage, compile, `xargs -P`, report).
- `GateHarness.java`: the game runner.
- `gate_report.py`: the diff table and the verdict.
- `thresholds.json`: the limits.
- `pairs-wide.txt`: the fixed pair list. Do not regenerate it casually: the thresholds are set on it. Round 1071
  regenerated it once, for the tier-deck mapping.
- `pick_pairs.py`: how it was made (`python -I pick_pairs.py forge-gui/res <out dir> 1058`, then copy
  `<out dir>\pairs-wide.txt` here).
- `player_decks.py` (round 1067): the players' duel decks from log zips (`[TFR-PlayerDeck]` lines) as
  `player-<hash>.dck` files plus `index.tsv` (duels, wins, losses per deck):
  `python -I player_decks.py <out dir> C:/Users/User/Pictures/Screenshots/LOG`. Not part of the gate. A bench loads them
  like any enemy deck: put the `.dck` files and the enemy decks under one folder and pass it as `GateHarness`'s deck
  folder with a pairs file of `player-<hash>.dck | <enemy>.dck` lines.
