# START HERE — read this first, every session

**You do NOT need to read previous chat threads.** They are expensive and they are not the source
of truth. This file holds the standing rules and the current state; `MOD_CHANGELOG.md` holds what
every round built. If you find something missing, fix the docs rather than going back to chat history.

## NOW (rewrite this block each round; never append a new one)

**v1.32 "Iron Will" is RELEASED** (2026-12-02 05:28 UTC, round 1123): tag `tfr-v1.32` @ `c797b1c792f` (annotated),
Latest, title "v1.32 Iron Will", https://github.com/TheSAguy/The-Forsaken-Realms/releases/tag/tfr-v1.32, with the three
files in `C:\CLAUDE\PROJECTS\TFR1\release\v1.32` (sizes and SHA-256 in `docs/tfr/releases.md`'s 1.32 STATE block;
GitHub's digests match). `origin/master` = `c797b1c792f` plus round 1123's docs follow-up (a fast-forward from
`5cdd6c4dd69`; `origin/main` is a stale round-159 branch, never push to it). Rounds 1108-1122 plus the version, notes,
guide and FAQ; checklist `C:\CLAUDE\PROJECTS\TFR1\notes\release-1.32-rc-checklist.md`, notes `RELEASE_NOTES_v1.32.md`,
posts `C:\CLAUDE\PROJECTS\TFR1\notes\release-1.32-posts.md` (the user posts Discord and itch.io). Unreleased (for 1.33, rounds 1124-1137):
round 1124, a mid-duel quit left in Android's background and then ended by a `LOW_MEMORY` kill is forgiven on the next
load (logs-1202b P3-55, the user: "Yes, forgive it"; `Main.ExitReasons` stamps the exit on ReloadJab's duel record via
`onAndroidExits`; `USER_REQUESTED`, no record and a quit in front stay charged; Iron-man: the same rule, no lost duel, the run resumes at its pre-duel save). Round 1125 (the user: "Yes, add crashes"): a `CRASH` or `CRASH_NATIVE` as that first exit after the leave is forgiven the same way, Iron-man too, unless `Main.onDestroy`'s teardown (a swipe, Exit) had started first (`ReloadJab.onAndroidTeardown`, `duel.teardownAt`: the only crash ever repeatable was a native one in that teardown, not seen since 1.28); `SIGNALED` stays charged. Round 1126 (Art thread): `Vampire_f` 4's mismatched eyes repainted from a ChatGPT edit (`vampire.png` only, atlas unchanged; the user: "C, ChatGPT eyes"). Round 1127: the AI's game copy no longer throws `Couldn't map The Monarch` after the Monarch (or the Initiative) changed hands, so the AI keeps its Flat Monte Carlo look-ahead and `etb-drawback-allow` its verdict (logs-1203 P3-59; stock `Player.mapEffectCard` skips an effect card no longer in its zone, upstream issue #13092, open). Round 1128: a save that keeps its own rule unlike the choice made in Settings with no game running (Disable Notoriety, leveling, the reload promise; not the promise in an Iron-man run) asks once on load, Apply to this save or Keep (logs-1204 P3-61, the user: "Yes, with Apply button"; `util/RuleNotice`; the no-game switch's time in ReloadJab's store, due only for a save last written before it, a Keep recorded per world and switch; Apply goes through `SettingsScene.applyRule`, the rows' own path). Round 1129: a reward that names a banned card (`cardName`, a `cardNames` pool, a `cardUnion` entry) pays a substitute in every payout - the same rarity, colors and types from the reward's sets, else gold, one `[TFR-RestrictedCards]` line naming the payer (gnomedoom's Discord screenshot, 2026-12-05: Gaea's Cradle from Garruk; the user: "Yes, fix in code"); a shop's stock (`RewardData.generateShopStock`, all seven sites) and a dialog's pick-one choice (the Warden's five-key Mox trade) keep it by design, deck building keeps its list (round 387), owned cards stay. Round 1129 (follow-up): the user's "Yes, your picks" - Meloku and Jodah keep substitutes, the Warden's trade keeps real Moxen, the High Roller's Club stays unplaced and the GUIDE names only the Warden's trade as the exception. Rounds 1130-1132 (Art thread): the Blinded Grimlock's eyepatch (1130), the Hoarder Beetle's walk (1131), the four Behemoths' breathing (1132). Round 1133: the engine to the 12.09 daily (upstream `909943efef7`, #13282; notes `C:\CLAUDE\PROJECTS\TFR1\notes\r1133\conflicts.md`): upstream's map features (tooltips, notes, star and track, search, navigate to a place or objective) on TFR's map behind its fog gate, cleared marks inert (no `Cleared` cell in TFR's atlas); upstream's removal of the classic duplicate Settings rows (#13225) not taken; clickable quest-log stages with TFR's stage text; the Map button inside towns and dungeons; the auto save's slot preview is a minimap crop; the duel menu's Repeat Actions macros; upstream's stale `FSkinFontStyleTest` moved to the shipped API; full suite 0 failures, puzzles 188/188 ok, AI gate PASS. Round 1134: finished research rebuilds the reward pool and printing index once per call, after the loop, not once per set (logs-1210 P3-66, gnomedoom: 98 sets in one day tick froze the desktop game 11.5 s; `AdventurePlayer.completeFinishedResearch`, one `[TFR-Research] research batch:` line; `ResearchBatchRebuildTest`). Round 1135: a swipe or tap that ends after the card zoom closed does nothing; it threw a `NullPointerException` in `CardZoom.getCardView` and showed the bug-report dialog at a duel's start (logs-1210 P3-65, Android; stock `CardZoom.tap`/`fling` ignore input while hidden, `incrementCard` while closed; upstream has the bug, a candidate to offer; `CardZoomClosedInputTest`). Round 1136: the engine to the 12.16 daily (upstream `da421d4c337`, #13354; notes `C:\CLAUDE\PROJECTS\TFR1\notes\r1136\conflicts.md`): upstream's quest fixes (#13251) taken inside TFR's stabilization loop (a stage checks its condition after each quest event; the Dig Site waits for its sketchbook; advanced flags count), its board-tag rule, board-only cap and accept-time dungeon reset not taken (TFR's boards and round 973's reset stay); place gates gain an op (#13286, old saves converted); upstream's backfill of places into older worlds (#13350) off on TFR's plane (`keepWorldPlacesOnLoad`); one shared copy of each tileset (#13300, round 888's ownership retired); UI Scaling and World Scale rows (#13269); the map tooltip's picture and kind; upstream's launcher and incremental downloads not taken; full suite 0 failures, puzzles 188/188 ok, AI gate FAIL on two Flat MC veto kinds (`pump-outside-combat`, `gift-exceeds-target`) read as noise from a few long games; the user ("Yes, my picks"): keep TFR's job boards and dungeon reset, the place backfill off, the UI Scaling row kept, the gate FAIL accepted as noise. Round 1137: a beaten Arena champion's card from its deck and the Temple's pool (the weekly offering and the Wrath Hunt's prize) skip banned names, so the champion pays its next rarest card (logs-1216 P3-68: 3ccfa9a6's Recaller of Ancestry paid a Mox Emerald; the Temple paid the commander-only Guild Artisan and Scion of Halaster; `CommanderCards.restricted()` already holds the commander-only group; owned cards stay; one `[TFR-RestrictedCards]` line a skip; `BeatenChampionBanTest`, `TemplePoolBanTest`).

**v1.31 "Second Chances" is RELEASED** (2026-11-29 18:55 UTC, round 1107): tag `tfr-v1.31` @ `2adb1594d58`
(annotated), Latest, https://github.com/TheSAguy/The-Forsaken-Realms/releases/tag/tfr-v1.31, with the three files in
`C:\CLAUDE\PROJECTS\TFR1\release\v1.31` (sizes and SHA-256 in `docs/tfr/releases.md`'s 1.31 STATE block; GitHub's
digests match). `origin/master` = `2adb1594d58` plus round 1107's docs follow-up (a fast-forward from `7aea9107681`;
`origin/main` is a stale round-159 branch, never push to it). Notes `RELEASE_NOTES_v1.31.md`, posts
`C:\CLAUDE\PROJECTS\TFR1\notes\release-1.31-posts.md` (the user posts Discord and itch.io). Unreleased (for 1.32): round 1108, the gold Undo's prompt-bar `[TFR-Undo]`
line only when what is shown changes (logs-1129b P3-48, log only); round 1109, the three per-save rule rows in Settings
say "Applies to your next new game; load a save to change it there" when no game runs (P3-49, wording only). Round 1111: a full
heap drops duel undo only when the memory is held (the minute's low at 78%, or the last 8 s at 90%), not on garbage
(logs-1130 P3-51, mobile `MemoryWatch` only). Round 1110: `[TFR-PickupFog]` prints only real fog flips, not every
rebuild of the lit pickups (logs-1130 P3-50, 57% of one 1.31 log; log only). Round 1112: a token's random printing no longer
counts as duel randomness, so a token maker keeps Undo (logs-1130 P3-52, the user: "Yes, token art only"; stock `TokenDb`
picks off `MyRandom`; every other draw, AI evaluation included, stays a barrier). Round 1116 (Art thread): a ruined town's town hall is drawn as one of the user's eight ruins (`HallRuinActor`, `hall_broken.atlas`; the old wash never showed, the Job Board is invisible). Round 1117: a Defeat stage that counts no world-map kill (`worldMapOK` false; today only quest 45's "Defeat the mine captain") sends no creature onto the world map (logs-1201 P3-53, `AdventureQuestController.worldMapSpawnCanCount`, TFR plane only). Round 1118: `[TFR-Stall]`, a desktop freeze watchdog that logs (never acts) the render thread's stack, the lock owner, deadlocks and busy threads when a frame runs past 10 s (world generation gets 120 s; measured 25.7 s), written straight to forge.log's file past a blocked console; the `[TFR-Session] start` line ends with launcher= jvm= maxHeap= excludedSets= excludedEditions= (logs-1201b P2-8/P3-54, `util/StallWatch`, one stock line in `Forge.render`; the `.cmd` launcher's QuickEdit finding is `C:\CLAUDE\PROJECTS\TFR1\notes\r1118\launcher-cmd-finding.md`). Round 1119: the packaged `.cmd` is TFR's own (`standalone-packaging/launcher/tfr-launcher.cmd.in`, the user: "Yes, change it"): `start "" javaw`, so its console closes at once; the Java checks print and pause; `java` in the console when no `javaw` is on PATH; `TFR_LAUNCHER` keeps `launcher=cmd`. Only stock's JVM options and jar name are read, and the package fails if stock's launch line changes shape. Round 1120: a win (and an Intimidating flee) no longer freezes the game when Excluded Sets hold the Funny tag ("Exclude Un-cards and playtest cards", or upstream's migration of `UI_LOAD_NONLEGAL_CARDS=false`): `CardUtil.CardPredicate.anyPrintingAllowed` read `CardDb.getAllCards().size()` per card, and since the 1.31 engine that call copies every print while cards are hidden (227 s on one payout, `[TFR-Stall]` stack in the changelog); the size is now read once per predicate (gnomedoom, logs-1201b P2-8). Round 1121: the engine to the 12.01 daily (upstream `b6f011636d5`, #13167; notes `C:\CLAUDE\PROJECTS\TFR1\notes\r1121\conflicts.md`): two conflicts - round 720's regenerate guard retired for upstream's own fix (#13121), and an import; upstream's Display Mode list (Windowed / Fullscreen / Borderless Fullscreen, #12981) replaces the Fullscreen checkbox; the card grid in prompts (#13114); AI loop planners and report fixes (#13117, #13132); Ghalta's boss intro loses its stray `<i>` (ported from #12679); puzzles 182/182 ok, AI gate PASS. Round 1122 (round 1121's three follow-ups): the `newGame.ironman` tip in three lines (`TfrTipsTest` passes); `[TFR-Stall]`'s New Game phase (`StallWatch.beginNewGame` in `World.generateNew`, ended by `adventureFrame` in `Forge.render` at the frame after the first one drawn) gives the whole New Game frame - generation, the start place's map, the first draw - the 120 s allowance, a normal freeze still reports at 10 s (idle agent PC: 22.96 s generation, 23.5 s the whole New Game); an Iron-man run's first save stays claimed until a write of its slot lands, so leaving the start place before its in-map save writes it on the world map (it was skipped until the next duel, menu or pause; Continue could open a pre-run game). Rounds 1113-1115, Iron-man mode (`C:\CLAUDE\PROJECTS\TFR1\notes\design-ironman.md`, the user: "Yes, all three"; rules in `util/Ironman`, `ConfigData.ironmanEnabled`): 1113 the New Game / New Game+ box, the run's own slot 1-10 (`auto_save.sav` never written in a run), Save/F5/F8 refused, the slot marker (a 4th header segment); 1114 saves the run after every duel result (`DuelScene`'s end, the file work off the game thread), when the menu opens and on the app's pause; 1115 counts a mid-duel quit as the lost duel on the next load (ReloadJab's judge, its penalties off in a run), ends the run when the realm falls (the ended slot loads to the defeat dialog only), marks a won run, and marks "Iron-man (console)" on a typed console command or a load older than the run's last write (record in the cache folder, out of reach of both restores). Open for the user: the judge's 20 s stall rule lets a quit after a long think escape. `modVersion` 1.32 / `modVersionDate` 12.01, Android
`tfr.version` 1.32 / versionCode 13200, GUIDE's What's New in 1.32, the Discord FAQ at v1.32 (`EDITED` {1, 9}; round 1123).
1.31 holds rounds 1055-1106 on top of v1.30 (`tfr-v1.30` @ `369834d40fd`, published 2026-11-19): AI fixes and enemy
deck swaps (1055, 1059, 1060, 1064, 1070, 1071, 1073), log lines (1061-1063, 1065, 1067, 1068), the AI regression gate
(1062), the best-of-3 ante fix (1066), credits (1069), every race's start-game portraits as original paintings
(1072-1094), the week-1 invasion cap (1080), the in-dungeon auto save (1095), two engine merges (1096 to the 11.23
daily, 1104 to the 11.28 daily with Excluded Sets), two-step Undo and its button (1097-1099), the Discord log fetcher
(1100), quest dungeons that stay (1101), entrances (1102), the week-1 Concede words (1103), saved auto-yields (1105)
and a stale test fixed (1106); each round's detail is in `MOD_CHANGELOG.md`. Engine = the 12.16 daily (round 1136,
upstream `da421d4c337`, Forge 2.0.17-SNAPSHOT; round 769's R1-R4 still keep TFR's synchronous auto save, eager shops,
Inn events and place entry; bosses keep the player's AI setting through `bossAiFollowsSetting`; the TFR AI rules and
their stock hooks, round 1018); next merge from upstream after `da421d4c337` (#13354, upstream's
tip on 2026-12-16); BASE_INSTALL is that daily, so packages need no
`--allow-base-mismatch`. Version in the tree: 1.32 / 13200 (released); next version: 1.33 / 13300. Next free round: 1138 (1058 was the misplay hunt, notes only; the
main thread hands them out). The agent profile's window is
1280x720 - at 3840x2160 it covered the screen, got minimized, and a minimized game stops (the bridge times out, shots
come back 1x1). Agent games keep their own LOCALAPPDATA cache (round 860). Log sharing (round 698) posts to Discord
through a webhook kept OUT of git in `C:\TFR\secrets\discord_log_webhook.txt` - never commit it; the packager and
ANDROID_RELEASE.md step 2b put it into builds. Fetch the shared zips with `python -I dev-tools/log-fetch/fetch_discord_logs.py`
(`--dry-run` first; its README has the config and ledger, both in `C:\CLAUDE\PROJECTS\TFR1\notes`). Release ledger (assets, versionCode, signer): `docs/tfr/releases.md`.
Round history before 2026-10-18: `docs/tfr/history/claude-md-rounds.md`.

## How the user wants me to work (supplied 2026-09-07)

**The TFR 1 main thread works through sub-threads** (the user, 2026-10-22: "Do all work in Sub-threads, and you should
auto select the correct level of effort needed, depending on the request"). In the user's main TFR 1 session, each
request's work runs in its own session (`start_session`, a self-contained brief) at an effort picked for the request -
high for balance, core rules, AI, engine merges and debugging; medium for UI, art, data, menus, save edits, docs and
packaging; low for lookups and log reads; xhigh only for a stubborn bug after one failed fix. The main thread
coordinates: it briefs, checks each result and reports to the user. A sub-thread does its own work and follows the rest
of this file.

Co-author, not an execution service. Their input is a **proposal to evaluate**, not an instruction
to obey - they are explicit that they are often "wrong, half-informed, or describing a solution
when I should be describing a problem".

**Before writing code** on anything non-trivial: restate the actual goal behind the request and say
so if the goal and the proposed method do not line up; state load-bearing assumptions and CHECK
them in the codebase rather than guessing; say what I do not know.

**Analyze before agreeing.** Give the unintended consequences (what else touches this, what breaks
downstream, the edge cases they did not mention - empty, first run, mid-game state). Say whether
their approach is the right one and lead with a better one if I have it, including its cost.
Correct a mistaken premise **at the top of the reply**, never after implementing on top of it.
Genuine agreement is one line and move on - but a conclusion, not a default.

**Opinions, not menus.** Multiple viable approaches get a pick and a reason. Volunteer
recommendations about things that actually matter. Disagree out loud and hold the position under
repetition; say what changed my mind if they convince me. No flattery openers.

**Mod-specific checks** whenever relevant: upstream merge burden (prefer a hook to a core edit -
see the merge-friction notes below); save/state compatibility; data formats confirmed against a
working example in the repo rather than inferred, because a wrong field name fails silently at
runtime; data over Java where possible; balance second-order effects; and **blast radius stated
before starting**, with a smaller first step proposed.

**Calibration**: a rename or one-line tweak just gets done. The full analysis is for behaviour
changes, shared systems, core/upstream edits, and anything hard to undo.

**Afterwards**: what changed and why for any judgment call they did not specify; what I
deliberately did NOT do; anything I could not verify and how to test it; and anything concerning
noticed outside the task, raised separately rather than silently fixed or silently ignored.

## Standing rules

**Commit locally; push only at a release (the user, 2026-09-20: "Let's not update the online repo until we are ready
to release").** Every round ends with a local commit; the push and the tag happen together at release time, when the
user calls the release.

**Docs travel in the same commit as the code.** Each round adds its entry to `MOD_CHANGELOG.md` (and to
`CORE_ENGINE_CHANGES.md` when it touches a stock engine file) and rewrites the NOW block above. Round narrative goes in
the changelog, never into this file; a release's block goes in `docs/tfr/releases.md`.

**Releases take the upstream engine update FIRST** (standing user preference, 2026-09-01), as its own round planned
ahead of the release: merge upstream -> reinstall BASE_INSTALL -> rebuild -> user re-tests -> then tag and publish. Why,
and what the merge clobbers: `docs/tfr/build-and-deploy.md`.

**Engine updates - conflicts go to the user (standing user rule, 2026-09-26: "If ever there is a real conflict when
updating to the latest Official game, please make me aware of it and the impact when merging.")** When a merge of
official Forge hits a REAL conflict - upstream changed or removed something our code depends on or also changed (a
behavior, a contract, a file both sides reworked), not whitespace or import noise - tell the user, as part of the merge
round and before it is packaged: each conflict (file and feature), what upstream changed, what we kept vs took, and the
impact on the game (what players will notice, saves, risk, what to test). Trivial textual conflicts get one line. If a
conflict forces a choice between upstream's behavior and ours, ask before choosing.

**Every engine merge runs the AI checks before it is packaged (round 1062).** `TfrAiPuzzleTest` at off, lite and
max, then the AI regression gate (`bash dev-tools/ai-gate/ai_gate.sh "<agent game, still the previous package>" repo
<notes dir>`, about 40 minutes): the same 400 enemy-deck games on both builds. The gate fails on a new exception kind, a
new 999-pass loop, or a veto kind or the hold count past `dev-tools/ai-gate/thresholds.json`. Report every gate FAIL
and every puzzle RULES ON / RULES OFF FAILS to the user with the merge's conflicts (the rule above). Steps:
`docs/tfr/build-and-deploy.md`, "Engine merge: the AI checks".

**The TFR AI rules take priority over Forge's AI, and survive every merge (round 1018; the user: "an amended set of rules
we use that take priority").** Forge decides; the rules in `forge-gui/res/ai/tfr-rules.json` (code in
`forge-ai/src/main/java/forge/ai/tfr/`) review the decision and log every change as `[TFR-AiRule]`. Fix a dumb AI
decision there, not in Forge's AI files: one rule per pattern, with a proving puzzle in `forge-gui/res/ai/tfr-puzzles/`
and a `retireWhen` note. An engine merge keeps the stock hooks (`GamePlayerUtil.createAiPlayer`, the two temporary lines in `AiController`
(`saSideEffects`, round 1018; `refineAttackWithFlatMonteCarlo`, round 1019), the temporary line in
`ChangeZoneAi.willPayCosts` (round 1034), the temporary lines in `TargetOnlyAi.generic` and
`DestroyAllAi.chkDrawback` (round 1070), the `DuelScene` difficulty line) and runs `TfrAiPuzzleTest` before packaging: "RULES ON
FAILS" blocks the package, "RETIRE?" means upstream fixed it (delete the rule in that round), and the changelog says
which rules are still live. The full protocol, and TFR 2's part in it, is in `CORE_ENGINE_CHANGES.md` round 1018.

**Every in-game display of a resource amount uses the resource glyph, never a word or letter suffix (standing user rule, 2026-10-30, widening the 2026-08-12 cost rule: "That should be a rule for all display of resources.")** `[+Gold]`, `[+Shards]`, `[+Wood]`, `[+Stone]`, `[+Reputation]` in anything a TextraLabel or TypingLabel draws (the laurel is in this plane's atlas only, so shared code takes `ResourceGlyphs.reputation()`); `ResourceGlyphs.amount` (`{Gold}`) in an FOptionPane or FButton. In a comma list of amounts the icon goes first ("[+Wood] +50, [+Stone] +50"), so a comma never follows an icon. Stat labels ("Reputation: 6") and the word itself stay. Not forge.log, the debug console, or text read outside the game.

**Every piece of art also goes into the Art Library (standing user rule, 2026-10-16: "All art that we share, please make sure to put a copy also in the Art-Library repo we created. Make a rule of that please.")** Finished art made, imported, edited or shared in a round - sprites and atlas pages, icons, card faces, edited sprites (before and after) - gets a copy in the user's private art library (its own repository, outside this one; its location is in the user's local project notes, and its `README.md` has the filing rules) in the same round, committed and pushed there: TFR's own art in `Projects/The Forsaken Realms/` (`Game Art/<kind>`, `Key Art`, `LPC/...`), creature work in `Projects/The Forsaken Realms/Creatures/<Creature>` (with its Pixelate stills, clips and sheets), third-party packs and game rips as the library's `README.md` files them, and art the user hands over with its source. Finished art only: no development shots, screenshots or review sheets (the user, 2026-10-21). The game repository keeps the working originals; the library holds copies.

**World-map entrances carry a 1px black outline (standing user rule, 2026-10-16: "I like the 1px outline more ... Let's also make that the rule for entrances moving forward.")** Every cave, dungeon and side-boss place sprite has a 1px black outline round its silhouette, drawn inside its own atlas region (size, position and footprint unchanged). New or changed entrance art: run `python dev-tools/poi_outline.py --audit <repo>` - it lists entrances with no outline (exit 1); outline them with `--apply` (add them to dev-tools/entrance_outlines.json "outline"), or, when the score is in the 0.30-0.65 band and the sprite does carry a dark outline (a soft drop shadow lowers the score), add it to "reviewed_ok". Never edit an adventure/common page: copy the sprite onto the plane (`--apply` does that) and repoint its places.

**Importing from Realm of Legends or any other plane (standing user rule, 2026-10-16)**: no Commander, no quest lines
that are not ours, no promised gifts our game does not deliver, every reference resolves in our plane, and the import
is seen in the agent game before packaging; the round's changelog says it passed. Read the full checklist,
`docs/tfr/cross-plane-imports.md`, before the first edit of any import.

**Every duel runs at 50x, the fastest speed (standing user rule, 2026-10-17, restated 2026-10-23: "Remember to always duel on the fastest setting. Please make that a rule.")** Any duel a session plays - agent tests, console-started fights, arena brackets, quick checks - runs at 50x. Sit duels out with `dev-tools/agent/tfr_agent.py settle` (its `duel_at_50x` taps the speed button until it reads "1/3x speed"), never a bare `/wait` loop; a duel started any other way gets 50x set before the first wait.

**Check the code graph before changing a shared method (standing user rule, 2026-10-18).** Before renaming, deleting or
changing the signature or behavior of a method or class that other code calls, list its callers from the local
graphify code graph and say in the round how many you found:
`C:/Users/User/.claude/Tools/graphify/venv/Scripts/python.exe C:/Users/User/.claude/Tools/graphify/gfy.py --repo tfr
affected Class.method --depth 2` (`explain Class` for a class). The `code-graph` skill has the details. It is not proof:
confirm with Grep before deleting anything; use Grep for text, config keys and data files (the graph covers code only).
`graphify-out/` is local (in `.git/info/exclude`) - never commit it, and never run `graphify install`,
`graphify claude install` or `graphify hook install`.

## Where to read

This is a fork of [Card-Forge/forge](https://github.com/Card-Forge/forge) (the open-source MTG engine) used to build
the Adventure-mode mod **"The Forsaken Realms"**. A prior session may have changed things this one does not remember,
so read in this order, and stop when you have what you need:

| Read | For |
|---|---|
| **this file (`CLAUDE.md`)** | standing rules, current state, ground rules, build summary |
| **`MOD_SCOPE.md`** | the feature list with live status per item. Start at the Currency line |
| **`MOD_CHANGELOG.md`** | the engineering log, ~40k lines, the source of truth for what is built. **Order**: rounds up to 121c run oldest-first; from round 122 on every new round is inserted NEWEST-FIRST right after 121c, so the newest round sits mid-file and the file's bottom is round 122. `grep -n "^## Round" MOD_CHANGELOG.md` lists them in file order; read the newest few, then grep by keyword |
| **`CORE_ENGINE_CHANGES.md`** | every stock-engine file this mod edits, for upstream-merge conflict work |
| **`ANDROID_RELEASE.md`** | the authoritative Android release procedure. Read before ANY Android work |
| **`docs/tfr/build-and-deploy.md`** | the deploy loop, the packager's guards, BASE_INSTALL, the release order in full |
| **`docs/tfr/cross-plane-imports.md`** | the full import checklist |
| **`docs/tfr/releases.md`** | the release ledger: assets, versionCode, signer, notes per release |
| **`docs/tfr/custom-difficulty.md`** | custom difficulty (rounds 822-833, 839): the knob file, sources, per-save copies, scopes, the `[TFR-Custom]` log lines |
| **`docs/tfr/history/claude-md-rounds.md`** | frozen round history (rounds ~83-697) moved out of this file on 2026-10-18 |
| **`docs/design/`** | feature designs |

Then run `git log --oneline -15` and `git status` — those two tell you the rest.

## Ground rules for mod work

- All mod features are **opt-in per-plane config flags** on `ConfigData.java`
  (`forge-gui-mobile/src/forge/adventure/data/ConfigData.java`), defaulting to `false`, turned
  on only in `forge-gui/res/adventure/The Forsaken Realms/config.json`. Never make a mod
  feature apply unconditionally - it must not affect Shandalar or any other stock plane.
- `The Forsaken Realms/config.json` is a **full standalone copy** of `common/config.json`, not
  a small override - Forge does not merge per-plane config with common's. See
  `MOD_CHANGELOG.md` for details.
- Mod code changes live under `forge-gui-mobile/src/forge/adventure/`. Mod plane data/assets
  live under `forge-gui/res/adventure/The Forsaken Realms/`. Both need to travel together
  (e.g. via git) for the mod to actually work on another machine - copying just one half is not
  enough.
- **Prefer storing custom/edited assets and data under `forge-gui/res/adventure/The Forsaken
  Realms/`, not `common/`, whenever the engine's plane-aware file resolution makes that possible**
  (the same "full copy, not merge" override pattern already used for `config.json`,
  `points_of_interest.json`, `world.json`, the biome jsons, and every custom `.png`/`.atlas` this
  mod has added) - keeps the mod self-contained in one folder, which matters when it's eventually
  shared. Only touch a genuinely shared file (like `forge-gui/res/languages/en-US.properties` -
  Forge's localization strings have no per-plane override mechanism) when there's truly no
  plane-scoped alternative, and note it as an exception in `CORE_ENGINE_CHANGES.md` when you do.
- **Any edit to an existing engine file outside `forge-gui/res/adventure/The Forsaken Realms/`
  (or a new file added outside that folder) needs a matching entry in `CORE_ENGINE_CHANGES.md` in
  the same round** - same standing requirement as keeping `MOD_CHANGELOG.md` current, just scoped
  to upstream-conflict-relevant changes specifically.
- `origin` is the user's own fork, **`TheSAguy/The-Forsaken-Realms`** (renamed from
  `The-Forgotten-Realms` on 2026-08-27 with the game's rebrand; GitHub still redirects the old
  URLs). Local branch is `main` but the remote default is `master` - push with
  `git push origin main:master`. `upstream` is the original `Card-Forge/forge` project, for
  pulling in engine updates only - never push mod work there. Note `gh` in this repo resolves to
  UPSTREAM by default, so always pass `-R TheSAguy/The-Forsaken-Realms`.
- **Add a greppable diagnostic log line for any mechanic that's hard to observe by just playing**
  (standing practice, user request 2026-08-13) - anything probabilistic, AI-driven, or that fires
  rarely/off-screen (combat odds, AI targeting decisions, scaling formulas, timers). Follow the
  established `[TFR-<Name>]` tag convention already used by `[TFR-GuardFight]` (attacker tier,
  guard tier, computed chance, outcome), `[TFR-DayNight]`, and `[TFR-CaptureOdds]` - one line per
  relevant event, with enough values printed to verify the mechanic's actual behavior from
  `forge.log` alone, without needing to catch it live on screen. Add this as part of building the
  feature, not as an afterthought - it's what lets a future session validate a change the user
  can't easily reproduce themselves.

## Build, package, deploy

Maven + JDK are installed portably on each machine (not tracked in git). Verify with
`mvn -pl forge-gui-mobile -am compile -DskipTests -o` (add `-o` once dependencies are already
cached locally) before considering a change done.

- **The user plays `C:\TFR\live\The Forsaken Realms\`.** Build the jar with `mvn -pl forge-gui-mobile-dev -am package
  -DskipTests`, then package with `python standalone-packaging/build_standalone.py` (`--zip` only for a release asset).
- **`E:\GAMES\Forge_2` is BASE_INSTALL**: the stock Forge the packager reads. Read-only for us - never write to it. An
  engine merge also needs the user to reinstall it at the matching daily, or the packager refuses to build.
- **Read `PACKAGE_OK.txt`** in the live folder before telling the user it is safe to play. Never substitute
  file-existence checks for reading this marker.
- **After a live package, refresh the agent game** (`C:\TFR\agent`, a mirror of live with its own profile) with
  `dev-tools\agent\agent_sync.cmd`, run from PowerShell; check the agent jar's timestamp, not the exit code. Test new
  features there on copies of the user's saves (the `tfr-play` skill), never in the user's own profile.
- **Packaging**, a packager refusal (jar freshness, game-running lock), `--full`, or the retired `E:\GAMES\FORGE`
  target: read `docs/tfr/build-and-deploy.md` first.
- Release order: build + update the live folder, **user tests it**, and only after their explicit pass does anything
  get pushed or published.

## Hard-won lessons that will bite you again

- **Every class that goes into a `.sav` needs an explicit `serialVersionUID`, and changing one is a
  save-format change.** Round 88 added a field to `EffectData` (embedded in every inventory
  `ItemData`); Java's derived UID changed and EVERY existing save loaded with an empty inventory
  behind a "Data Migration completed" dialog. All ten save-bound classes are pinned since round 90.
  Before packaging a build that touches `forge/adventure/data`, `player`, `pointofintrest`, `world`
  or the two controllers, LOAD a v1.0x save and check the inventory.
- **Read Maven's own exit code, never a pipe's.** `mvn ... | grep ...; echo $?` reports *grep's*
  status. A round-78 compile reported success while Maven had failed. Redirect to a file and read
  `$?` immediately.
- **The Android release build leaves the desktop build unable to compile.** `mvn -pl
  forge-gui-android -am clean install -P android-release-build -Dmaven.repo.local=C:/m2` cleans the
  shared modules and rebuilds them against a different local repo, leaving `forge-game` /
  `forge-core` `target/classes` partial. The next ordinary compile then fails with `cannot find
  symbol` / `cannot access ... NoSuchFileException` in files nobody edited. Round 81 blamed this
  exact symptom on two concurrent Maven builds; that was wrong (reproduced 2026-09-02 with ONE
  Maven, right after the v1.04 Android release). Fix: `mvn -pl forge-gui-mobile -am clean compile
  -DskipTests` - the `clean` is load-bearing. Still never run two builds at once, but when untouched
  files stop compiling, suspect a stale `target/` first.
- **A Java COMMENT edited after `MVN EXIT 0` trips the packager's jar-freshness guard** (round 241) - rebuild the jar
  after any `.java` edit, comments included.
- **Another Claude session may be live on this same checkout.** On 2026-09-02 two sessions worked
  the tree at once; the tells were a `java.exe` running Maven that this session had not started, and
  doc edits appearing in `git status` unbidden. Before committing, merging or building, run
  `ListAgents`; if a peer session is listed, message it to stand down and wait for its build to
  exit. Never kill a build you did not start. With a peer on the checkout (an art
  session often is), claim a round number and the write window by message before writing, commit by explicit
  pathspec only (never `git add -A`, never `git stash`), and run `git status` right before packaging - the packager
  ships whatever uncommitted files are in the tree.
- **`--zip` packaging always does the full stock-asset copy** and takes well over ten minutes. Do
  not give it a short timeout — killing it mid-run strips `PACKAGE_OK.txt` and leaves the live
  folder in the half-rebuilt state that marker exists to catch.
- **Edit saves with Java, never Python.** See `dev-tools/save-editing/README.md`.
- **A second game must not share the player's `%LOCALAPPDATA%`** (fonts, card art, skins, db under
  `ForsakenRealms\Cache` and `Forge\Cache`). Until round 860 the agent games overrode only `APPDATA`; the player's
  game hung in card loading twice on 2026-10-29 while an agent game rebuilt the shared font cache. `agent_launch.cmd`
  now sets `LOCALAPPDATA=<root>\localappdata`; launch any agent copy through it with `TFR_AGENT_ROOT`, never a
  hand-edited copy, and never seed that cache from or link it to the player's.
- **Write the changelog entry in the SAME action as the code commit.** Rounds 73-76 and then round
  78 all shipped with detail only in commit messages and had to be backfilled. A thorough commit
  message is not a substitute and reads as done when it is not.
- **An "empty set means everything" convention must be read through its predicate at every site.**
  A raw `Set.contains()` near one is a latent bug — that pattern was a save-corrupting release
  blocker caught in round 78.
- **Any `Set.of` fed plane data needs a null guard** (round 194: one null quest tag in enemies.json threw in
  `loadMap()` and left the player stuck on "Autosaving").
- **Singleton state that must not outlive a save resets in `WorldStage.clearCache()`** - both a load and a new game
  reach it (`load()` calls it first, World generation calls it last).
