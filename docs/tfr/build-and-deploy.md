# Build, package, deploy, and the release order

The full reference behind `CLAUDE.md`'s "Build, package, deploy" summary. Read it before packaging, before a
release, and before debugging a packager refusal. Android: `ANDROID_RELEASE.md`.

## Release rule: take the upstream engine update FIRST

**Standing user preference (2026-09-01): always merge the latest `upstream/master` before cutting a
release.** It has to be its own round, planned ahead of the release rather than bolted onto it:

- An engine merge is large - measured 2026-09-01 at 34 commits / 1,812 files / 174 `.java` - and it
  swaps the rules engine underneath whatever was just playtested. **Everything must be re-tested
  after it.** Round 58 was the last one, and round 59 immediately after it was a playtest-fix round.
- **It blocks packaging until `E:\GAMES\Forge_2` is reinstalled** at the matching engine version.
  `build_standalone.py`'s first step verifies its jar version against the repo's and aborts on a
  mismatch. Only the user can do that step - flag it early, do not discover it mid-build.
- **Upstream clobbers our Android branding and version stamps** - `forge-gui-android/pom.xml`, the
  launcher icons, the splash art, `Zone.java`. `ANDROID_RELEASE.md` carries the revert-watch list;
  read it as part of the merge, not afterwards.
- **Bump `engineBuildVersion`** in `forge-gui/res/adventure/The Forsaken Realms/config.json` to the merged daily
  (`<ver>-SNAPSHOT-MM.DD`) in the merge round. The packager checks it against BASE_INSTALL, the start screen shows it,
  and the automatic save backup (`WorldSave.backupOnVersionChange`, round 1031) is keyed on `modVersion` +
  `engineBuildVersion`: a merge that forgets it skips that backup when no release bumps `modVersion` with it.
- Resolve `README.md` conflicts to OURS (it is the game's readme, not upstream Forge's).
  `CORE_ENGINE_CHANGES.md` exists to make the conflict pass fast - grep it per conflicting file.

So the release order is: **merge upstream -> reinstall BASE_INSTALL -> rebuild -> the AI checks (below) ->
user re-tests -> then tag and publish.** v1.04 shipped WITHOUT the merge by explicit user decision, because the merge
would have invalidated a full day of playtesting; it is the first work of v1.05.

**Android download sizes (round 792):** after building the release `assets.zip` and APK, compare their sizes with
`packageSize` and `apkSize` in `forge-gui-mobile/src/forge/assets/AssetsDownloader.java` (the first-launch and update
prompts; decimal MB, v1.24: "430MB" / "16MB"). If either changed noticeably (10% or so), update the constant, its
comment and the "about N MB" line in the release notes and `dev-tools/discord_faq/messages.py`, then rebuild.

## Engine merge: the AI checks

Every engine merge runs two AI checks after the merged build compiles and before it is packaged (round 1062). Rounds
1050 and 1052 were merge regressions found by luck in player logs, and round 1058's hunt found two more from the 11.13
merge that shipped in 1.29 and 1.30.

1. **The puzzles:** `TfrAiPuzzleTest` with the rules on and off at `off`, `lite` and `max`
   (`mvn -pl forge-gui-desktop -am test -Dtest=TfrAiPuzzleTest -Dsurefire.failIfNoSpecifiedTests=false`, under a
   minute, under `locks\build`). Read the verdicts in `forge-gui-desktop/target/tfr-ai-puzzles.txt` as
   `CORE_ENGINE_CHANGES.md`'s "The AI rules merge protocol" says: RULES ON FAILS is fixed before packaging, RETIRE?
   retires the rule or says why it stays, RULES OFF FAILS goes to the user.
2. **The AI regression gate** (`dev-tools/ai-gate/`, its `README.md`): the same fixed 400 enemy-deck games on the
   previous package and on the merged build, then a diff table and a verdict. After
   `mvn -pl forge-gui-mobile-dev -am package -DskipTests` (under `locks\build`), while the agent game still holds the
   previous package, from Git Bash:

   ```bash
   bash dev-tools/ai-gate/ai_gate.sh "C:/CLAUDE/PROJECTS/TFR1/agent/The Forsaken Realms" repo C:/CLAUDE/PROJECTS/TFR1/notes/r<round>
   ```

   Read `C:\CLAUDE\PROJECTS\TFR2\heavy.lock` first; the gate uses 8 JVMs for the whole machine less the Java already
   running. About 40 minutes at 5 to 8 JVMs; 62 minutes at 4, 143 at 1 (round 1062).
   **It fails (exit 1) on:** an exception kind the previous package never threw, an ability that hits Forge's 999-pass
   loop the previous package never looped on, a Flat Monte Carlo veto kind past `thresholds.json` (set on round 1062's
   A/A run), or the hold-streak count past max(base x 1.3 + 5, 85) (round 1071: one build alone reads 36 to 73 streaks,
   so a rise under 85 is only a warning). Round 1071 changed the pairs (tier-family enemies' adept tier decks in place
   of base decks no enemy is dealt) and stopped counting X spells at X=0 as held: older gate reports do not compare
   with newer ones, and the first gate run after it should be an A/A run to re-check the limits. Exit 2 means the gate itself broke (a build that does not start,
   the harness not compiling against the merged jar, under 90% of the games played): fix the gate and rerun.

**A FAIL, a RULES ON FAILS or a RULES OFF FAILS is reported to the user with the merge's conflicts** (the repo
`CLAUDE.md` rule "Engine updates - conflicts go to the user"): each failing line, what it points to (the card, the
frame, the ability), what was fixed and what remains, before the merge is packaged. Put both outputs in the merge round's
notes folder and say the verdicts in its changelog entry.

## Build/toolchain

Maven + JDK are installed portably on each machine (not tracked in git). Verify with
`mvn -pl forge-gui-mobile -am compile -DskipTests -o` (add `-o` once dependencies are already
cached locally) before considering a change done.

## Deploy (live game folder at `C:\TFR\live\The Forsaken Realms\`)

**This is the folder the user actually plays.** The old `E:\GAMES\FORGE` three-jar splice-deploy
target is **retired** (since round 26, 2026-08-19) - don't touch it, and don't reintroduce `jar uf`
splicing: the standalone packaging script rebuilds the whole folder instead.

**Do not confuse the retired folder with `E:\GAMES\Forge_2`, which is very much live.** That is
`BASE_INSTALL` - where the user installs the latest **stock** Forge whenever we take an upstream
engine update. The packaging script *reads* the launcher shells and the installer-shaped `res/`
tree from it (`cardsfolder.zip` etc., which this repo does not hold in that shape), and its very
first step refuses to build if `BASE_INSTALL`'s jar version does not match the repo-built jar's.
So an upstream engine merge is **two** steps, not one: merge the engine code here, *and* have the
user install stock Forge at that same version into `E:\GAMES\Forge_2`. A version mismatch also
auto-forces the full stock-asset re-copy, so the first package after an engine update is slow by
design. Read-only input for us - never write to it.

Deploy loop, in order:
1. **Compile check** - `mvn -pl forge-gui-mobile -am compile -DskipTests -o -q`. Fast; catches
   errors and checkstyle before the slow step. Don't skip it - a Maven build that fails unnoticed
   is a real failure mode here (see the freshness guard below).
2. **Build the jar** - `mvn -pl forge-gui-mobile-dev -am package -DskipTests`. Produces the
   `forge-gui-mobile-dev-<ver>-SNAPSHOT-jar-with-dependencies.jar` *and* the launch4j exe carrying
   the TFR icon. This is the only jar the game ships - the three-jar problem is gone with the old
   deploy target.
3. **Package** - `python standalone-packaging/build_standalone.py`. Assembles
   `C:\TFR\live\The Forsaken Realms\` from `BASE_INSTALL` (stock engine shell) + the
   repo-built jar + `forge-gui/res/adventure/The Forsaken Realms/` + a git-derived overlay of the
   mod's non-adventure `res` edits (so future rounds' res edits are picked up automatically).
   The plane folder is **always** rebuilt fresh, so a changed resource needs no separate copy step -
   and unlike the old `cp -r` mirror, files deleted from the repo really do disappear from the live
   folder.
   - `--zip` **only** when building a release asset; it also forces the full stock-asset copy. No
     local zips are kept - upload it, then delete it from `C:\TFR\live\`.
   - `--full` forces the stock-asset re-copy on a local build - needed only for suspected local
     corruption. An engine-version change forces it automatically without the flag.
   - Round 946: the stock files only Classic reads (`classic_only()` in the script) never ship - skipped by the full
     copy, removed on a fast-path run, ignored by the overlay. The Android pom's `assets.zip` fileset carries the same
     list as `<exclude>` lines; change both together.
4. **Read `PACKAGE_OK.txt`** in the live folder before telling the user it is safe to play. The
   script deletes it first and writes it only after full verification, so its presence is the
   playability contract. **Never substitute file-existence checks for reading this marker** - a
   half-rebuilt folder looks complete right up until the game hangs forever on the stock splash
   (2026-08-21 incident).

Two guards the script enforces - know them before debugging a refusal:
- **Jar freshness**: it refuses to package a jar older than any `.java` under the built modules.
  Added 2026-08-30 after a failed Maven build got silently packaged and declared "safe to play".
  Plane resources are deliberately exempt - they are copied, not compiled, so a resource newer than
  the jar is legitimate.
- **Game-running lock probe**: it refuses to start if a jar in the live folder is locked, i.e. the
  game is open. It aborts *before* removing `PACKAGE_OK.txt`, so a refusal leaves the folder exactly
  as it was and still playable - just close the game and re-run.

The Windows `.cmd` launcher is TFR's own (round 1119). The packager writes `The Forsaken Realms.cmd` from
`standalone-packaging/launcher/tfr-launcher.cmd.in`, never by copying stock's `forge-adventure.cmd`. It runs the
game with `start "" javaw`, so the console closes once the game starts: a click in a classic console window pauses
every log write and froze the game (QuickEdit), and closing that window killed it. The rest of the launcher:
- the `java -version` and Java 17 checks, which print the error and `pause`;
- `java` in the console when no `javaw` is on PATH;
- `TFR_LAUNCHER=cmd` (or `cmdjava`), so the `[TFR-Session] start` line reads `launcher=cmd`.

Only the JVM options and the jar name come from stock's one `java ... -jar <jar>` line. New stock options still ship,
and an engine merge or a new BASE_INSTALL cannot bring the console launcher back. The package fails when that line is
missing, appears more than once, names another jar, or the result is not the `javaw` launcher. When it fails, read
what stock changed and update the template. The macOS `.command` and Linux `.sh` are still stock's, copied as they
are.

Release order is unchanged and still applies on top of this: build + update the live folder, **user
tests it**, and only after their explicit pass does anything get pushed or published.
