# Core Engine Changes — Upstream Update Tracking

This repo tracks two very different kinds of changes: content that lives entirely under
`forge-gui/res/adventure/The Forsaken Realms/` (safe — upstream Forge updates never touch that
folder, so nothing there can ever conflict), and edits to **existing, shared Forge engine files**
(risky — an upstream update could change the exact same file, method, or line).

This document exists for that second kind only: a maintained list of every stock engine file this
mod has modified, so that when Card-Forge/forge ships an update (a few times a week), it's fast to
check "did upstream touch anything I changed here?" instead of re-reading every diff from scratch.

## How to use this when pulling an upstream update

Don't rely on memory or this doc alone for the actual mechanics — git already has the ground
truth. This doc is the *index* into it (which files to even look at), git is the *proof* (what
actually changed, on both sides).

```bash
git fetch upstream
# See what upstream changed, scoped to just the files this doc lists below:
git log --oneline <old-upstream-ref>..upstream/master -- <file>
git diff <old-upstream-ref>..upstream/master -- <file>
```

If upstream's diff for a file overlaps the method/section this doc says we touched, that's a real
conflict to resolve by hand (re-apply our change on top of upstream's new version). If upstream
never touched the file, the merge/rebase should go through untouched. Standard `git merge upstream/
master` (or `git rebase`) will still flag textual conflicts either way — this doc just tells you
*where to expect them* and *why our side looks the way it does*, so reconciling isn't a cold read.

**Keeping this doc current is part of the workflow, not optional** (see `CLAUDE.md`'s ground
rules): any session that edits a file **outside** `forge-gui/res/adventure/The Forsaken Realms/`
or a wholly new file must add/update an entry here in the same round, the same way `MOD_CHANGELOG.
md` already gets updated after every change.

## Modified files (existing engine code, edited)

### Round 1137 - an Arena champion never pays a banned card (logs-1216 P3-68)
- `forge-gui-mobile/src/forge/adventure/scene/ArenaScene.java` (STOCK, already TFR-edited): TFR's own `BeatenChampion`
  (round 311) is now package-visible; its `rareFromDeck` calls the new static `rarestAllowed`, which skips names in
  `CommanderCards.restricted()` and logs one `[TFR-RestrictedCards]` line. No stock method touched. **On a merge:** a
  conflict here is in TFR's champion block; keep the ban check in the payout, not in the champion's deck.
- TFR files: `util/TempleOfferings.java` (`pool` skips banned names), tests `BeatenChampionBanTest`, `TemplePoolBanTest`
  (new).

### Round 1136 - the engine to the 12.16 daily (upstream `da421d4c337`, Forge 2.0.17-SNAPSHOT)
- Merge log and impact: `C:\CLAUDE\PROJECTS\TFR1\notes\r1136\conflicts.md`. The next merge starts after `da421d4c337`
  (upstream's tip on 2026-12-16).
- `forge-gui-mobile/src/forge/adventure/data/AdventureQuestData.java` (STOCK, TFR-edited): `activateNextStages()`'s
  stabilization loop calls upstream #13251's `completeIfConditionHolds()` on a stage as it activates (in place of the
  Fetch poll) and on every active stage; a completion repeats the loop. Upstream's `resetTargetDungeons()` kept,
  uncalled (round 973's `applyTargetEffects` resets at accept). Merge note: keep the retro-completions after it.
- `forge-gui-mobile/src/forge/adventure/data/AdventureQuestStage.java` (STOCK): upstream's `completeIfConditionHolds`
  and `conditionHolds` beside TFR's retro-completions.
- `forge-gui-mobile/src/forge/adventure/util/AdventureQuestController.java` (STOCK, TFR-reworked):
  `getQuestNPCResponse` keeps TFR's board pick; upstream #13251's `jobBoardQuests` (tagged quests only) and its
  early "no quest for this board" return NOT taken; `allSideQuests` is every side quest; `tooManyQuests` counts every
  side quest (upstream: board quests only). Merge note: #13251's filter auto-merges above TFR's code - keep it out.
- `forge-gui-mobile/src/forge/adventure/player/AdventurePlayer.java` (STOCK): `addQuest` does NOT call upstream's
  `resetTargetDungeons()`; upstream's `questsThatResetDungeons` field and save key kept (always empty on TFR).
- `forge-gui-mobile/src/forge/adventure/pointofintrest/PointOfInterest.java` (STOCK, TFR-edited): round 970's
  `gatesOf`, `closedBy` and `describe` take upstream #13286's `ConditionData.QueryQuestFlag` and test its op with
  `MapDialog.checkFlagCondition`; upstream's gate rebuild in `load()` dropped (round 970 does it); upstream #13297's
  `readObject` kept. `PointOfInterestData.questFlagsToActivate` is the new type.
- `forge-gui-mobile/src/forge/adventure/world/World.java` (STOCK, TFR-reworked): upstream #13350's
  `placeMissingPointsOfInterest` and its helpers (`randomPositionInBiome`, `isTown`, `nameTown`,
  `clearCollisionOnPath`, `placePointOfInterest`, `occupiedArea`) added before `clearTerrain`, called from `load()`
  after `loadBarrier`, and a no-op when `keepWorldPlacesOnLoad` (TFR's plane). TFR's generation keeps its own inline
  placing (upstream refactored its copy into the helpers). `dispose()` calls `data.disposeSprites()` (#13300).
- `forge-gui-mobile/src/forge/adventure/data/ConfigData.java` (TFR flag): `keepWorldPlacesOnLoad`.
- `forge-gui-mobile/src/forge/adventure/world/BiomeTexture.java` (STOCK): upstream's `isOpaque` calls TFR's round 528
  `isCenterOpaque`; upstream's non-transient `opaque` `IntMap` not taken (the class is saved).
- `forge-gui-mobile/src/forge/adventure/world/BiomeSprites.java` (STOCK): `getSprite` and TFR's `getFrames` draw the
  shared atlas from upstream's padded copy (`atlas()`), an entry's own atlas unpadded.
- `forge-gui-mobile/src/forge/adventure/util/TemplateTmxMapLoader.java` (STOCK): TFR round 888's per-map texture
  ownership removed for upstream #13300's shared cache (no map owns a tileset texture).
- `forge-gui-mobile/src/forge/adventure/scene/TileMapScene.java` (STOCK): `padTilesets(map)` after TFR's
  `resolveMapPath` load.
- `forge-gui-mobile/src/forge/adventure/scene/SettingsScene.java` (STOCK): upstream #13269's UI Scaling and World Scale
  rows after TFR's kept rows; TFR's `enter()` refreshes `worldScale`. Upstream's own `enter()` not taken.
- `forge-gui-mobile/src/forge/adventure/scene/MapViewScene.java` (STOCK, TFR-reworked): upstream's tooltip inset and
  type; `clearedMarksShown()` gates upstream's `progress` line; `enter()` refits for UI Scaling, then `refreshMap()`.
- `forge-gui-mobile/src/forge/adventure/stage/GameStage.java` (STOCK): TFR's zoom limits (0.3, 2.0) kept; upstream's
  `getWorldZoom` / `saveWorldZoom` and `enter()`'s saved zoom added.
- `forge-gui-mobile/src/forge/adventure/stage/GameHUD.java` (STOCK): upstream's UI-size viewport; TFR's ability
  buttons at `getWidth() - w`.
- `forge-gui/src/main/java/forge/download/AutoUpdater.java` (STOCK): upstream's `attemptToUpdate(cf, canExit)`
  signature; TFR's early `return false` before upstream's `Launcher` hand-off.
- `forge-gui-mobile/src/forge/assets/AssetsDownloader.java` (STOCK, TFR-reworked): TFR's file as before; upstream
  #13116 and #13347 (the launcher hand-off and the incremental resource update) NOT taken. Merge note: the next merge
  sees them again.
- `forge-gui-mobile/src/forge/adventure/scene/InventoryScene.java`, `RewardScene.java`, `UIScene.java`,
  `forge-gui-mobile/src/forge/screens/match/MatchController.java` (STOCK): both sides.
- `forge-gui-mobile/test/forge/adventure/pointofintrest/PointOfInterestGateTest.java` (TFR test): the new gate type.
- `forge-gui/res/adventure/The Forsaken Realms/config.json`: `engineBuildVersion` `2.0.17-SNAPSHOT-12.16`,
  `keepWorldPlacesOnLoad` true.
- The user, 2026-12-16 ("Yes, my picks"; the next merge keeps these without asking): TFR's job boards stay
  (#13251's tag filter and board-only cap untaken); round 973's dungeon reset stays (`resetTargetDungeons`
  uncalled); #13350's place backfill stays off on TFR's plane; upstream's UI Scaling row stays on TFR's plane.

### Round 1135 - a swipe that ends after the card zoom closed no longer throws (logs-1210 P3-65)
- `forge-gui-mobile/src/forge/card/CardZoom.java` (STOCK, first TFR edit): `tap` and `fling` start with
  `if (closing || !isVisible()) return true;` (stock had `if (closing)`), and `incrementCard` returns when `items` or
  `cardViewsToClearObject` is null. Why: `Forge.MainInputProcessor` sends a gesture to the listeners collected at
  touch-down, so a zoom that closed while the finger was down still got the fling after `finishHide` had set
  `cardViewsToClearObject` to null, and `getCardView` threw a `NullPointerException` (the bug-report dialog on Android
  1.32). Upstream has the same code (identical at `909943efef7`, no later commit on master `ebd5c068f1f`, 2026-12-10).
  **A candidate to offer upstream** (the user's call). **On a merge:** if upstream reworks the zoom's input or guards
  it its own way, take theirs and drop these lines; `CardZoomClosedInputTest` failing is the signal the guard was lost.
- TFR files: `forge-gui-mobile/test/forge/card/CardZoomClosedInputTest.java`.

### Round 1134 - finished research rebuilds the reward pool once per call (logs-1210 P3-66)
- `forge-gui-mobile/src/forge/adventure/player/AdventurePlayer.java` (STOCK, already TFR-edited): TFR's own
  `checkResearchCompletion` now calls the new static `completeFinishedResearch` (the loop), the new
  `onResearchCompleted` (one set's effects, unchanged) and the new `rebuildPoolAfterResearch` (invalidate and preload,
  once after the loop). No stock method touched. **On a merge:** a conflict here is in TFR's research block; keep the
  rebuild out of the per-set loop.
- TFR files: `ResearchBatchRebuildTest` (new).

### Round 1133 - the engine to the 12.09 daily (upstream `909943efef7`, Forge 2.0.17-SNAPSHOT)
- Merge log and impact: `C:\CLAUDE\PROJECTS\TFR1\notes\r1133\conflicts.md`. The next merge starts after `909943efef7`
  (upstream's next commit, `c900f0df1aa` #13251, is not in the daily).
- `forge-gui-mobile/src/forge/adventure/scene/MapViewScene.java` (STOCK, TFR-reworked): upstream #13240, #13244, #13253
  and #13260 ported onto TFR's map. `drawPins()` (TFR) rebuilds the quest pins (upstream's per-active-stage targets),
  the navigation-target marker, cleared pins (only when the plane's atlas has a `Cleared` sprite,
  `clearedMarksShown()`) and bookmark badges, then `layoutPins()`; upstream's `drawBookmarks()` and
  `drawQuestMarkers()` call it. `poiAt` skips a place whose centre tile is unexplored (fog gate). `peekChanges(poi)`
  replaces upstream's three peek calls (TFR's peek returns null). `enter()` keeps TFR's `refreshMap()`; upstream's grey
  cleared markers are not drawn. Merge note: upstream's map code lands in these methods; keep TFR's pins and fog gate.
- `forge-gui-mobile/src/forge/adventure/scene/SettingsScene.java` (STOCK): upstream #13225's removal of the classic
  duplicate rows NOT taken (TFR hides General Settings on its plane, round 1049); the file is TFR's as before. Merge
  note: the next merge sees the same removal as a conflict again; keep the rows while `isClassicLocked` hides the
  classic settings. The user, 2026-12-10: keep all of TFR's rows.
- `forge-gui-mobile/src/forge/adventure/scene/QuestLogScene.java` (STOCK): upstream's clickable `stageRow` takes
  `(quest, stage, target, marked, width)` and shows TFR's stage text (rounds 240, 749, 893).
- `forge-gui-mobile/src/forge/adventure/world/World.java` (STOCK, TFR-edited): upstream's `rebuildBiomeImage()` runs
  TFR's `refreshWorldMapMarkers()`; `getBiomeImagePng()` clears its cache first, because TFR repaints `biomeImage` in
  place; upstream's `drawTerrainMiniMap` not taken; one `getSeed()`.
- `forge-gui-mobile/src/forge/adventure/world/WorldSave.java` (STOCK): `autoSave()` calls upstream's
  `createAutoSavePreview()` before TFR's Iron-man slot line; TFR's `peekPointOfInterestChanges` (returns null) kept beside
  upstream's `isPointOfInterestCleared`.
- `forge-gui-mobile/src/forge/adventure/stage/MapStage.java` (STOCK): TFR's eager shops and `getShopSeed` kept
  (upstream's `initShopSeed` not used); `exitDungeon` calls upstream's `recordFloorProgress()` after TFR's
  `recordLevelLedger()`. `scene/TileMapScene.loadNext` likewise.
- `forge-gui-mobile/src/forge/adventure/stage/WorldStage.java` (STOCK): `loadPOI` calls upstream's
  `clearReachedDestination(poi)`.
- `forge-gui-mobile/src/forge/adventure/stage/MapSprite.java` (STOCK): upstream's cleared tick at TFR's `markerLeft()`,
  tinted with `markerTint`, before TFR's magnifier.
- `forge-gui-mobile/src/forge/adventure/util/RewardActor.java` (STOCK): round 920's `ownedBuffers` kept; upstream's
  `obtainBuffer` / `releaseBuffer` adapted to it; upstream's per-render warm-up and `useEditionLabel` false taken.
- `forge-gui-mobile/src/forge/adventure/util/MapDialog.java` (STOCK): one `removesSelf()`, TFR's round 1101 rule.
- `forge-gui-mobile/src/forge/assets/FSkinFont.java` (STOCK): upstream's styled draws inside round 995's
  `GlyphPoolGuard` catches.
- `forge-gui-mobile/src/forge/adventure/scene/PlayerStatisticScene.java` (STOCK): upstream #13184's buffer dispose in
  TFR's `addAchievementRow`.
- Combined: `PointOfInterestChanges`, `GameHUD`, `RewardData` (ours).
- `forge-gui-mobile/test/forge/assets/FSkinFontStyleTest.java` (STOCK test, upstream #13137): upstream's test called
  an earlier draft's API (`extraWidth(size, height)`, `accumulateYRange`, `shearVertices` without a start) and
  upstream compiles no mobile tests; TFR's pom does (`<testSourceDirectory>test`), so the test failed to compile.
  Its asserts now use the class as it shipped (`extraWidth(size, inkAbove, inkBelow)`, `accumulateInk`,
  `shearVertices(vertices, start, count, baselineY, skew)`). Merge note: if upstream fixes its test, take theirs.
- `forge-gui/res/adventure/The Forsaken Realms/ui/map.json`, `map_portrait.json`: upstream's `search` button.
- `forge-gui/res/adventure/The Forsaken Realms/config.json`: `engineBuildVersion` `2.0.17-SNAPSHOT-12.09`.

### Round 1129 - a named reward pays a substitute for a banned card (gnomedoom's Discord screenshot, 2026-12-05)
- `forge-gui-mobile/src/forge/adventure/data/RewardData.java` (STOCK, already TFR-edited): `namedCardOrSubstitute`
  takes `isForEnemy` and first asks the new static `namedBanVerdict(name, isForEnemy, banned)`; a SUBSTITUTE goes to
  the new `bannedCardSubstitute` (round 699's rule, the rarity a promo's "Special" maps to, gold last; one
  `[TFR-RestrictedCards]` line). Round 699's spec building moved unchanged into a static `substituteSpec`. The `Union`
  branch checks each pick the same way (both its loops). New statics: `NamedBan`, `honoringBannedNamedCards(where,
  body)` (a ThreadLocal scope), `honorScope()`, `generateShopStock(rewards, shopName)`, `substituteRarity`.
  **On a merge:** a conflict in `rollRewards` is in TFR's named-card lines; keep the verdict calls in the three named
  branches and the two `Union` loops, and keep deck building (`isForEnemy` true) out of the ban.
- `character/ShopActor.java`, `scene/RewardScene.java` (3 sites), `stage/MapStage.java` (3 sites) (STOCK): each
  shop-stock loop `for (rdata : ...) ret.addAll(rdata.generate(false, false))` is now
  `RewardData.generateShopStock(..., shopName)`, the same generation inside the honor scope. **On a merge:** a new
  upstream shop-generation site must go through `generateShopStock` too, or a shop's named banned card (the High
  Roller's Club) becomes a substitute.
- `util/MapDialog.java` (STOCK): `grantRewardsChoice` rolls inside `honoringBannedNamedCards("dialog choice", ...)`
  (the Warden's five keys for a Mox of the player's choice). `grantRewards` is unchanged (it substitutes).
- `util/CardUtil.java` (STOCK, already TFR-edited): `beginRewardPayout(String payer)` overload and
  `rewardPayoutName()`, so the swap line names the enemy; the no-argument form still works.
- `character/EnemySprite.java` (STOCK, already TFR-edited): `collectRewards` opens its payout with the enemy's name.
- TFR files: `BannedNamedRewardTest` (new), `dev-tools/guide_ban_list.py`, the plane's `restricted_cards.json`
  header, `GUIDE.md` / `GUIDE.html`.

### Round 1128 - a save asks once to take a rule switched in Settings with no game (logs-1204 P3-61)
- `forge-gui-mobile/src/forge/adventure/scene/SettingsScene.java` (STOCK, already TFR-edited): the three TFR rule rows
  (leveling, Disable Notoriety, the reload promise) call one new static `applyRule(field, value, source)` instead of
  each carrying its own body (moved unchanged: the save's rule via `setSaveRule`, the profile's copy, the Notoriety
  line or `ReloadJab.onSettingChanged`); `ruleRowName(field)` gives each row's label; `setSaveRule` takes the source
  and, with no game running, calls `RuleNotice.onNoGameSwitch`. All in TFR's own rule-row code, no stock row touched.
  **On a merge:** a conflict here is in TFR's block; keep `applyRule` as the rows' only path (the load notice's Apply
  depends on it).
- TFR files: `util/RuleNotice` (new), `util/ReloadJab` (`onLoaded` calls `RuleNotice.onLoaded`), `RuleNoticeTest`.

### Round 1127 - the AI's game copy maps no removed Monarch or Initiative card (logs-1203 P3-59, upstream #13092)
- `forge-game/src/main/java/forge/game/player/Player.java` (STOCK, already TFR-edited): `mapEffectCard` (used by
  `copyEffectCardsToSnapshot`, which `GameCopier.makeCopy` and `GameSnapshot` call) also returns null when the effect
  card is no longer in its recorded zone: `|| !effect.getZone().contains(effect)`. Why: `removeMonarchEffect` and
  `removeInitiativeEffect` take the card out of the command zone but keep it cached for reuse, and `Zone.remove` does
  not clear the card's zone, so after the Monarch or the Initiative changed hands the former holder's card was passed to
  `GameCopier.find` and every copy threw `Couldn't map The Monarch` (every Flat Monte Carlo rollout fell back to the
  heuristic, and `etb-drawback-allow` kept its veto, "simulation failed"). `GameSnapshot` is unchanged in effect (its
  `findBy` already returned null for that card). The fix is the one proposed in upstream issue #13092 (open, unfixed on
  upstream master `ed32da54c53`, 2026-12-04). **On a merge:** if upstream fixes #13092 its own way, take theirs and
  drop this line; `GameSimulationTest.testGameCopyAfterMonarchChangesPlayers` / `...InitiativeChangesPlayers` and
  puzzles P1c/P1d failing is the signal it was lost.
- TFR files: `GameSimulationTest` (two tests), `tfr-puzzles/P1c_crocodile_ai_monarch.pzl`,
  `P1d_crocodile_human_monarch.pzl`.

### Round 1125 - a mid-duel quit is also forgiven after a crash in the background
- `forge-gui-android/src/forge/app/Main.java` (STOCK, already TFR-edited): one line in `onDestroy`, right before
  `triggerDispose()`: `forge.adventure.util.ReloadJab.onAndroidTeardown()` (stamps a duel left in the background, so a
  crash during the teardown is judged as the quit, not forgiven). Merge note: keep it before the dispose if upstream
  reworks `onDestroy`.
- TFR files: `util/ReloadJab` (`isCrash`, `onAndroidTeardown`, `stampTeardown`, the verdict's `crash`/`forgiven`),
  `ReloadJabMemoryKillTest`.

### Round 1124 - a mid-duel quit is forgiven after Android's memory kill (logs-1202b P3-55)
- `forge-gui-android/src/forge/app/Main.java` (STOCK, already TFR-edited, round 898's nested `ExitReasons`): `log` ends
  by passing every recorded exit's reason name and time to `forge.adventure.util.ReloadJab.onAndroidExits(String[],
  long[])`. Merge note: TFR-only code inside TFR's own nested class; keep it with `ExitReasons` if upstream moves
  `loadGame`'s posts.
- TFR files: `util/ReloadJab` (`onAndroidExits`, `stampExit`, the verdict's `memoryKill`), `ReloadJabMemoryKillTest`.

### Round 1122 - a New Game no longer logs a stall; an Iron-man run's first save is never skipped
- `forge-gui-mobile/src/forge/Forge.java` (STOCK, already TFR-edited): one line in `render()`'s adventure branch, right
  after round 993's `TfrTips.frame()` and before `Adventure.getInstance().render(delta)`:
  `forge.adventure.util.StallWatch.adventureFrame()` (the first adventure frame drawn after a New Game ends
  `[TFR-Stall]`'s New Game phase). Merge note: keep it inside the branch that runs only with no transition, splash or
  classic screen in front.
- `forge-gui-mobile/src/forge/adventure/world/World.java` (STOCK, already TFR-edited): the first line of
  `generateNew(long)`, before its `try`: `forge.adventure.util.StallWatch.beginNewGame()` (New Game and New Game+ both
  come through here). Merge note: if upstream moves world generation, keep the call at the start of the New Game
  sequence, on the render thread.
- TFR files: `util/StallWatch` (the phase, `Phase`), `util/Ironman` (the first-save claim stays open until a write of
  the run's slot lands), `StallWatchTest`, `tips.json`.

### Round 1121 - the engine to the 12.01 daily (upstream `b6f011636d5`, Forge 2.0.17-SNAPSHOT)
- Merge log and impact: `C:\CLAUDE\PROJECTS\TFR1\notes\r1121\conflicts.md`. The next merge starts after `b6f011636d5`
  (upstream's next commit, Duel Commander #12090 `692908ca845`, is not in the daily).
- `forge-ai/src/main/java/forge/ai/ComputerUtil.java` (STOCK): **round 720's regenerate guard retired** - upstream
  #13121's follow-up guards the same `canRegenerate` loop with `protectRecursion`; TFR's `canPayRegenerateCost`,
  `REGEN_COST_IN_CHECK`, `REGEN_RECURSION_LOGGED`, `regenerateRecursionTripped` and `[TFR-AIRecursion]` are gone.
  Round 800's two `predictPumpAmount` lines stay.
- `forge-gui-desktop/src/test/java/forge/ai/RegenerateRecursionTest.java` (TFR): the assert on TFR's flag is gone; the
  four boards still have to finish.
- `forge-gui-mobile/src/forge/adventure/scene/SettingsScene.java` (STOCK): import conflict only (TFR's `WorldSave`
  beside upstream's `WindowMode`). Upstream's Display Mode list (#12981, Windowed / Fullscreen / Borderless
  Fullscreen) replaces the Fullscreen checkbox on every plane, TFR's included.
- `forge-gui/res/adventure/The Forsaken Realms/config.json`: `engineBuildVersion` `2.0.17-SNAPSHOT-12.01`.

### Round 1118 - a desktop freeze logs where the render thread was stuck (logs-1201b P2-8, P3-54)
- `forge-gui-mobile/src/forge/Forge.java` (STOCK, already TFR-edited): one line at the top of `render()`, after the
  `isDisposed` return: `forge.adventure.util.StallWatch.frame()` (the `[TFR-Stall]` watchdog's frame stamp; the
  test-only `tfr.stall.selftest` sleep runs inside it). Merge note: keep it the first call of `render()` after the
  disposed check, before the agent bridge line.
- New TFR file `forge-gui-mobile/src/forge/adventure/util/StallWatch.java` (no upstream path). It reads stock
  `forge.error.ExceptionHandler`'s private `logFileStream` by reflection to write past a blocked console: if upstream
  renames that field, the watchdog falls back to `System.out` (no error, but a console block would hide its block
  again), so re-point the field name in `StallWatch.emit`.

### Round 1117 - a quest stage that counts no world-map kill gets no world-map spawn (logs-1201 P3-53)
- `forge-gui-mobile/src/forge/adventure/util/AdventureQuestController.java` (STOCK, already TFR-edited): the per-quest
  `getExtraQuestSpawns(q, ...)` (TFR's round-358 split) skips an ACTIVE Defeat stage with `worldMapOK` false on the
  TFR plane (`worldMapSpawnCanCount`, `isTfrPlane`, a once-per-quest-and-stage `[TFR-QuestSpawn] skip` line). Both
  callers (`pickExtraQuestSpawn` for `WorldStage.spawnQuestExtraOnly`, and stock `BiomeData.getExtraSpawnEnemy`, which
  nothing calls) get it. Stock planes unchanged. Merge note: if upstream reworks the extra-spawn loop, keep the skip at
  the top of the Defeat branch.

### Round 1115 - Iron-man mode, round C: mid-duel quit, run end, marks
- `forge-gui-mobile/src/forge/adventure/stage/WorldStage.java` (STOCK, already TFR-edited): `triggerGameLost` and
  `triggerGameWon` start with `Ironman.onRunLost()` / `Ironman.onRunWon()` (every caller: the Capitol, the last free town,
  the Star, the Ring, the console); `enter()`'s round-1113 line now calls `Ironman.onWorldEntered()` (the first save, and
  an ended run's defeat dialog).
- `forge-gui-mobile/src/forge/adventure/stage/Console.java` (STOCK, first TFR edit): `command()` calls
  `Ironman.onConsole(text, responseText)` after the interpreter - a typed command marks a run. Not in
  `ConsoleCommandInterpreter.command`, which a dialog's `runCommand` also reaches.
- TFR files (not stock): `util/Ironman.java`; `util/ReloadJab.java` (a run's load: `onLoadedIronman`; round 735's verdict
  shared as `quitVerdict`; a run's duel watched and its loss marked whatever the Settings option; no enemy life bonus in
  a run); `util/SessionLog.java` (`onSaved` -> `Ironman.onSaved`); `agent/AgentActions.java` (the bridge's console marks
  too).

### Round 1114 - Iron-man mode, round B: the save points
- `forge-gui-mobile/src/forge/adventure/scene/DuelScene.java` (STOCK, already TFR-edited): in `afterGameEnd`'s
  `endRunnable`, right after the `setDrawn` / `setWinner` hand-off, `Ironman.onDuelResult(result, enemyName, last)` -
  the one place every duel result passes (world map, town or dungeon, Arena, Inn). **On a merge:** keep it after the
  `IAfterMatch` calls.
- `forge-gui-mobile/src/forge/adventure/stage/WorldStage.java` (STOCK, already TFR-edited): `onActing`, past its
  pause/dialog/frozen guard, calls `Ironman.tickWorldMap(currentMob == null)` (the due post-duel save on the world map).
- `forge-gui-mobile/src/forge/adventure/world/WorldSave.java` (STOCK, already TFR-edited): `load()` starts with
  `Ironman.awaitWrite("a load")`; `writeSave()` calls `Ironman.beforeWrite(currentSlot)` after the save-blocked check, and
  hands the built save to `Ironman.writeInBackground(...)` (header detached with the stock `snapshotForAsyncSave`, then
  the stock `writeSaveSnapshot` on Ironman's own thread) before the ordinary `writeSaveSnapshot` call - only for an
  Iron-man run's post-duel save; every other save is unchanged. **On a merge:** keep the three calls; upstream's own
  `autoSaveAsync` is not used (its `World.snapshotForAsyncSave` holds only the stock world keys).
- `forge-gui-mobile/src/forge/Forge.java` (STOCK, already TFR-edited): `pause()` calls `Ironman.onAppPause()` first.
- TFR files (not stock): `util/Ironman.java`, `util/SessionLog.java` (`onScene` -> `Ironman.onScene`, the menu save),
  `util/ReloadJab.java` (`onLoaded` -> `Ironman.onLoaded`, the `.old` rescue line).

### Round 1113 - Iron-man mode, round A: the mode and the slot (notes/design-ironman.md, the user: "Yes, all three")
All rules are in the new TFR class `forge/adventure/util/Ironman.java`; each stock file calls it in one place. Off on any
plane without `ConfigData.ironmanEnabled` (on only in The Forsaken Realms' `config.json`).
- `forge-gui-mobile/src/forge/adventure/world/WorldSave.java` (STOCK, already TFR-edited): `autoSave()` saves into
  `Ironman.autoSaveSlot(AUTO_SAVE_SLOT)` under `Ironman.autoSaveName("auto save")` - an Iron-man run's own slot and its
  hero's name; a normal game is unchanged. **On a merge:** keep the two calls in `autoSave()`.
- `forge-gui-mobile/src/forge/adventure/world/World.java` (STOCK, already TFR-edited): three lines beside Mirror Gear's
  keys - `load()` calls `Ironman.read(saveFileData)`, `save()` calls `Ironman.store(data)` (the keys only for a run),
  `generateNew()` calls `Ironman.onNewWorld()` (the New Game / New Game+ choice). No new field.
- `forge-gui-mobile/src/forge/adventure/stage/WorldStage.java` (STOCK, already TFR-edited): `enter()` ends with
  `Ironman.claimSlotIfNew()` - a new run's first save, into its slot.
- `forge-gui-mobile/src/forge/adventure/scene/SaveLoadScene.java` (STOCK, already TFR-edited): the slot button's tag gets
  `Ironman.slotTag`, the preview's place line `Ironman.previewNote`; Save refuses through `Ironman.saveRefusal` (in a run,
  or into an Iron-man run's slot from any game); `getSaveFileSuffix()` writes a fourth header-name segment
  (`Ironman.headerSegment()`, plus a " " third segment when the difficulty words are missing, because `TextUtil.split`
  skips empty segments); the New Game+ dialog has an Iron-man box on the items row (`Ironman.newBox`), passed on as
  `Ironman.setPendingNewGame` before `startNewGamePlus`.
- `forge-gui-mobile/src/forge/adventure/scene/StartScene.java` (STOCK, already TFR-edited): `Save()` refuses in a run.
- `forge-gui-mobile/src/forge/adventure/scene/NewGameScene.java` (STOCK, already TFR-edited): `addIronmanBox()` /
  `placeIronmanBox()` (above Back in landscape, above the Back/Start row in portrait); `start()` checks the slot is still
  free and passes the choice beside Mirror Gear's.
- `forge-gui-mobile/src/forge/adventure/stage/GameStage.java` (STOCK, already TFR-edited): the F5 and F8 conditions add
  `&& !Ironman.refusedWithNotice(...)`. **On a merge:** keep them on the `keycode` lines.
- `forge-gui-mobile/src/forge/adventure/data/ConfigData.java` (STOCK, already TFR-edited): `ironmanEnabled` (default false).
- TFR files (not stock): `util/Ironman.java` (new), `util/SessionLog.java` (`ironman=` in the game and footer lines),
  `agent/AgentActions.java` (the bridge's save is refused in a run), `dev-tools/save-editing/DumpSave.java` (an IRONMAN line),
  the plane's `config.json` and `config tables/tips.json` (`newGame.ironman`).

### Round 1116 - a ruined town's town hall is drawn as a ruin (Art thread)
- `forge-gui-mobile/src/forge/adventure/character/QuestActor.java` (STOCK, already TFR-edited): TFR's `draw()` override
  (the `RubbleOverlay` wash, never seen: `MapStage` adds the Job Board invisible) is replaced by an `act()` override that,
  on the first frame with a parent, adds a `HallRuinActor` beside the board; the `Batch` and `RubbleOverlay` imports
  went with it. The stock collision and restore code is unchanged. **On a merge:** keep the `act()` block; if upstream
  overrides `act()` itself, call the TFR block after `super.act`.
- TFR files (not stock): new `forge/adventure/character/HallRuinActor.java`; `util/TownRestoration.java`
  (`getHallRuinSprite`); `util/RubbleOverlay.java` (doc comment only); `maps/tileset/hall_broken.png/.atlas`;
  `dev-tools/art-import/round1116/install_hall_ruins.py`.

### Round 1112 - a token's random printing no longer counts as duel randomness (logs-1130 P3-52)
- `forge-core/src/main/java/forge/token/TokenDb.java` (STOCK, first TFR edit): its four random picks of a token's look
  (`getToken`'s printing within an edition, L186 in `tfr-v1.31`; `getTokenFromEditions`' first-match printing, its random
  legal edition and that edition's printing) call a new private `randomArt(Collection)` on `ThreadLocalRandom` instead
  of `Aggregates.random` on `MyRandom`; the unused `Aggregates` import is gone. The same uniform pick, made the way
  upstream's own `PaperToken.getImageKey` already picks a token's image (#12753: "must not draw from MyRandom"). The
  game's stream no longer moves when a token is made or the AI evaluates making one, so undo's "randomness used"
  barrier no longer fires on a token, and a seeded game no longer depends on token art. **On a merge:** if upstream
  edits these lines, keep every pick off `MyRandom` (a new `Aggregates.random` in `TokenDb` is the same bug back).
  Upstreamable as is.
- TFR files (not stock): `forge/adventure/agent/UndoProbe.java` + `AgentActions.java` (`cmd undoprobe token=1`), the new
  test `forge-gui-desktop/src/test/java/forge/ai/TfrTokenArtUndoTest.java`.

### Round 1110 - the pickup fog line prints only real fog flips (logs-1130 P3-50)
- `forge-gui-mobile/src/forge/adventure/stage/WorldStage.java` (STOCK, already TFR-edited): inside TFR's own nested
  class `ResourceSpawnActor` (round 376), a `fogChecked` flag; `draw()` records the first fog check silently and prints
  `[TFR-PickupFog]` only on later changes. Log only; no stock method touched. **On a merge:** keep with the class.

### Round 1108 - the gold Undo's prompt-bar log line only when what is shown changes (logs-1129b P3-48)
- `forge-gui-mobile/src/forge/screens/match/views/VPrompt.java` (STOCK, already TFR-edited in rounds 1097-1098):
  `setDuelUndo` asks `DuelUndo.promptLineIfChanged(s)` for the `[TFR-Undo] the prompt bar's Undo:` text instead of
  printing at every null/non-null change; the relayout lines are unchanged. **On a merge:** keep with round 1098's block.
- TFR files (not stock): `forge/adventure/util/DuelUndo.java` (`promptLineIfChanged`, `resetPromptLine` from
  `beforeMatch`), test `DuelUndoPromptLineTest.java`.

### Round 1105 - duel auto-yields and Always Yes/No choices kept with the save (a player's Discord request)
- `forge-gui/src/main/java/forge/gamemodes/match/YieldController.java` (STOCK): three guarded lines, each
  `if (forge.player.SaveScopedYields.isActive())` first in `isAbilityScope()` (true), `activeModeIsInstall()` (false) and
  `activeTier()` (SESSION). Inert unless an adventure duel on a plane with `duelYieldsPerSave` set the flag. **On a
  merge:** keep the three lines at the top of those methods; if upstream renames the tiers or the install store, map
  "per ability, in the gui player's store, not the install file" onto the new names. **TFR 2:** port as is.
- `forge-gui-mobile/src/forge/screens/match/views/VAutoYieldsAndTriggers.java` (STOCK): `super(..., isActive() ? 3 : 2)`
  and a third button, Remove All with a confirm, calling `DuelYields.removeAll()`; only while `SaveScopedYields` is active.
  **On a merge:** keep the block after the Remove button; upstream's button indexes 0 (OK) and 1 (Remove) are assumed.
- `forge-gui-mobile/src/forge/adventure/player/AdventurePlayer.java` (STOCK, already TFR-edited): `DuelYields.onNewRun`
  in `create()` and `resetForNewGamePlus()`, `DuelYields.load(data)` in `load()`, `DuelYields.save(data)` in `save()` (the
  `"duelYields"` String key, absent when empty; not a field, no serialVersionUID change).
- `forge-gui-mobile/src/forge/adventure/scene/DuelScene.java` (STOCK, already TFR-edited): `DuelYields.beforeMatch()` next
  to round 1097's `DuelUndo.beforeMatch()`, `DuelYields.afterMatch()` in `exitDuelScene()`.
- `forge-gui-mobile/src/forge/adventure/data/ConfigData.java` (STOCK): `duelYieldsPerSave` (default false).
- TFR files (not stock): `forge/player/SaveScopedYields.java` (forge-gui), `forge/adventure/util/DuelYields.java`, test
  `SaveScopedYieldsTest.java`; the bridge's `yields` verb in `forge/adventure/agent/AgentActions.java`.

### Round 1104 - the engine to the 11.28 daily (upstream `6c75e33a404`, Forge 2.0.17-SNAPSHOT)
- Merge log and impact: `C:\CLAUDE\PROJECTS\TFR1\notes\r1104\conflicts.md`. The next merge starts after `6c75e33a404`.
- **Excluded Sets** (upstream #12388, #13079; the user's choice, "Yes, take it"): the player's excluded sets and tags
  apply on TFR's plane, and TFR's own reward paths use upstream's check (`CardUtil.allowedPrint`):
  - `forge-gui-mobile/src/forge/adventure/data/RewardData.java` (STOCK): upstream's two pools, notice flag, deck,
    union-deck and booster steps; TFR's `namedCardOrSubstitute` (rounds 373, 699) applies `allowedPrint` to the gated
    print, else falls to its substitute; `finishUnionCard` ends in `allowedPrint` and both union loops skip a null;
    the union sourceDeck is `filterRestrictedCards(withAllowedPrints(...))`; the pack lift tag goes through
    `Reward.tagDeck`. Upstream's `resolveNamedCard`/`resolveNamedPrint`/`holdsCard` are not taken (TFR's named-card
    branches replaced the stock one); `noteRewardChanged`/`takeRewardChangedByExclusions` are. **On a merge:** keep
    TFR's named-card and union branches; take upstream's pool and flag changes.
  - `forge-gui-mobile/src/forge/adventure/util/Reward.java` (STOCK): new `tagDeck(String)` - tags a built deck, or wraps
    a round 773 deferred pack's supplier so the tag lands when it is built (upstream tagged through `getDeck()`).
  - `forge-gui-mobile/src/forge/adventure/util/CardUtil.java` (STOCK): `finishCandidate` ends in `allowedPrint`; its
    four callers in `generateCards` skip a null. Upstream's `randomVariant` added beside TFR's `generateCards`.
    `getPredicateResult` leaves out a card whose `getPrinting` is null (every print in the reward's editions excluded)
    instead of adding null: TFR's callers count names from it, and round 693's `EconomyBuildings.shopStock` threw an
    NPE that stopped a town from loading (found in the agent check with Universes Beyond excluded). **On a merge:** keep
    the null skip unless upstream's `getPredicateResult` drops nulls itself.
  - `forge-gui-mobile/src/forge/adventure/util/Config.java` (STOCK): `loadResources` runs round 410's digital-only
    note and the content-filter tables before upstream's Alchemy migration and `applyUserExclusions`, so the plane's
    own lists (`planeRestrictedEditions`) include them. `applyUserExclusions` also writes the lists to
    `baseConfigData` when a custom difficulty's copy runs (round 825), so a later save's copy keeps the change.
  - `forge-gui-mobile/src/forge/adventure/stage/MapStage.java` (STOCK): upstream's "sells only excluded cards" re-pick
    after TFR's slot roll, on `slotRandom`, skipped for a pinned slot.
  - `forge-gui-mobile/src/forge/adventure/character/ShopActor.java` (STOCK): the economy switch's shop branch shows
    upstream's `warnOfExcludedCards`; round 769's constructor calls `setRewardData`.
  - `forge-gui-mobile/src/forge/adventure/scene/SettingsScene.java` (STOCK): upstream's Excluded Sets row where the
    Alchemy checkbox was; TFR's "Enable Non-Legal Cards" checkbox removed (`UI_LOAD_NONLEGAL_CARDS` no longer exists).
  - `forge-gui-mobile/src/forge/adventure/scene/DuelScene.java` (STOCK): round 775's ban swap, then upstream's ante
    exclusion step; `anteChangedByExclusions` in `hasAnteResults` beside rounds 777/735.
  - `forge-core/src/main/java/forge/StaticData.java` (STOCK): upstream's `printSheetsWithHidden` built under round
    985's `printSheetsLock`; the hidden-cards reset of `printSheets` under it too.
  - `StartScene`, `TileMapScene`, `GameScene`, `RewardScene`, `AdventurePlayer` (STOCK): upstream's lift and notice
    lines beside TFR's (round 931, 1013, 698, 106, the main-quest hooks, 146, 168).
- `forge-gui-mobile/src/forge/adventure/util/MapDialog.java` (STOCK): **round 1096's `skipTyping` retired** - upstream
  #13089 fixed the same click-to-skip with `findTypingLabel`.
- `forge-gui-mobile/src/forge/adventure/scene/UIScene.java` (STOCK): TFR's 2026-09-01 dialog-label wrap kept over
  upstream's 60%-width wrap.
- `forge-gui/res/adventure/The Forsaken Realms/maps/map/main_story_explore/library_of_varsil_3.tmx`: `{"issueQuest":34}`
  removed (the main thread's call, the user away): upstream #12679 made map-object dialogs issue quests, and quest 34 is
  a stock placeholder with no reward. The three other TFR map dialogs with `issueQuest` hold `""`.
- `forge-gui/res/adventure/The Forsaken Realms/config.json`: `engineBuildVersion` `2.0.17-SNAPSHOT-11.28`.
- TFR's own `RegexAndroidSafeTest`: upstream #13099 escaped `TextHelper`'s `}`; the allow-list now holds its two
  card/preview markers with a bare `]` (a literal to ICU), and the stale `}}` entry is gone.

### Round 1102 - a place's whole icon is its entrance; a solid tile under the icon no longer stops the walk in
- `forge-gui-mobile/src/forge/adventure/stage/WorldStage.java` (STOCK, already TFR-edited): a new `prepareCollision()`
  override gathers the entry boxes near the player (`EntranceFooting.gather`, with WorldStage's own `entryBarredColor`,
  `TreasureHunt.lockedCastleRegion` and `collidingPoint`), and `isColliding()` asks `EntranceFooting.collidingTile()`
  in place of `World.collidingTile()` (Fly still returns false first). **On a merge:** keep both; if upstream changes
  `GameStage.prepareCollision`/`adjustMovement` or the player's movement, re-check that `prepareCollision` still runs
  before each player move.
- `forge-gui-mobile/src/forge/adventure/stage/PointOfInterestMapSprite.java` (STOCK, already TFR-edited): the
  constructor's entry box - round 254's centered 32 x 32 cap stays for towns and capitals only; every other place gets
  its whole art region, trimmed to the atlas `footprint` (round 594) where set. **On a merge:** keep TFR's box.
- TFR files (not stock): `forge/adventure/stage/EntranceFooting.java` (new), the test
  `forge-gui-mobile/test/forge/adventure/stage/EntranceFootingTest.java` (new).

### Round 1101 (follow-up 2) - a fighter whose defeat removes it holds the clear everywhere (Svyelunite Temple)
- `forge-gui-mobile/src/forge/adventure/stage/MapStage.java` (STOCK, already TFR-edited): TFR's `holdsTheClear()` now
  asks the new TFR `util/ClearRule.holdsTheClear(hasDefeatDialog, removesSelf, optionalForClear, inactive)`; round 806's
  `countsSelfRemovingEnemies()` (Gauntlet / ClearNeedsAll switch) is removed - its exception is the rule everywhere.
  The enemy loader reads a new map property `optionalForClear` beside `inactive`; TFR's `applyDungeonExitRules()` logs
  `[TFR-Clear] ... is optional and was never woken` for such an enemy. **On a merge:** keep the property read and the
  `ClearRule` call.
- `forge-gui-mobile/src/forge/adventure/character/EnemySprite.java` (STOCK): one public field, `optionalForClear`.
  **On a merge:** keep it.
- `forge-gui-mobile/src/forge/adventure/util/MapDialog.java` (STOCK, already TFR-edited): round 804's `removesSelf()`
  delegates to `ClearRule.removesSelf(data)`; its private walker moved there. **On a merge:** keep the delegation.
- TFR files (not stock): `forge/adventure/util/ClearRule.java` (new), the test
  `forge-gui-mobile/test/forge/adventure/util/ClearHoldTest.java`; data: `optionalForClear` on Maze1's Minotaur
  Warcaller in the plane's `maze/maze_2.tmx` (common's copy untouched).

### Round 1103 - the week-1 Concede confirm (logs-1128 P3-44)
- `forge-gui/src/main/java/forge/gamemodes/match/AbstractGuiGame.java` (STOCK, already TFR-edited): `concede()`'s
  "Concede Game?" `showConfirmDialog` moved into a new `protected boolean confirmConcede()`, same words; `concede()` calls
  it. **On a merge:** keep the hook; take upstream's words inside it.
- `forge-gui-mobile/src/forge/screens/match/MatchController.java` (STOCK, already TFR-edited): overrides
  `confirmConcede()`; in adventure mode it asks `ConcedeConfirm` for the week-1 words and logs the answer, else stock.
- `forge-gui-mobile/src/forge/screens/match/MatchScreen.java` (STOCK): `confirmUserConcedes()` (Ctrl+Q) in adventure mode
  runs `MatchController.instance::concede` on the game thread, the menu's path, instead of its own confirm.
- `forge-gui-mobile/src/forge/adventure/data/ConfigData.java` (STOCK): `weekOneConcedeConfirm` (default false).
- TFR files (not stock): `forge/adventure/util/ConcedeConfirm.java`, test `ConcedeConfirmTest.java`.

### Round 1101 - a quest's dungeon stays until the quest is done (Svyelunite Temple)
- `forge-gui-mobile/src/forge/adventure/stage/MapStage.java` (STOCK, already TFR-edited): one log text in TFR's own
  `applyDungeonExitRules()` - the `[TFR-DungeonClear] ... left with no enemies and no loot remaining` line ends
  "onDungeonClear decides" instead of "despawning via onDungeonClear", since an unfinished quest may now keep the place.
  **On a merge:** text only; keep TFR's wording.
- TFR files (not stock): `forge/adventure/util/DungeonRotation.java` (`questHolding`, `clearKeepsReason`,
  `returnDungeonForQuest`; `onDungeonClear` spares a place any unfinished quest points at; the load repair), the new test
  `forge-gui-mobile/test/forge/adventure/pointofintrest/QuestTargetHoldTest.java`.

### Round 1099 - undo freed on a full heap (logs-1124 P2-7)
- `forge-game/src/main/java/forge/game/undo/UndoManager.java` (STOCK, already TFR-edited in round 1097): a low-memory
  valve. New public `requestLowMemoryDrop()` (any thread: sets a volatile flag, nothing else), `lowMemory()` and
  `retainedBaselineBytes()` (`recorder.liveBytes()`, for `[TFR-Memory]`'s `undoBaseKB=`); private `lowMemoryDrop`,
  `lowMemoryRecovered`, `lowMemoryLog`; fields `lowMemoryRequested`, `lowMemoryHold`, `gameThread` and the
  package-private `lowMemoryResume` (0.70; the unit test moves it). The game thread acts on the flag at its next safe
  point: `checkpoint0`'s top (it also records `gameThread`), `barrier` (now synchronized inside, then the drop outside the
  lock, only when called on `gameThread`), and `markForRollback` (returns null while low). The drop is `dropHistory("Low
  memory")` (`recorder.reset()`, the baseline freed). While held, `checkpoint0` returns before `heapAllows`, never at the
  prompt that dropped, and records again once used heap + 1.5x the last full-capture estimate < 70% of the max.
  `canUndo()` is false and `whyNot()` says "Low memory" from the request on. Off TFR's plane (no `tfr2`) behavior is the
  same and the drop line goes to the `-Dforge.undo.debug` stderr line. **On a merge:** keep the three safe-point hooks,
  the `lowMemory()` term in `canUndo`/`whyNot`, and `barrier`'s split lock. **TFR 2:** round 1097 kept this file
  byte-identical to TFR 2's; this round makes it differ (TFR 2 may want the same valve).
- TFR files (not stock): `forge/adventure/util/MemoryWatch.java` (`full` in a live duel calls `requestLowMemoryDrop`, a
  `[TFR-Undo] low memory` line; `undoBaseKB=` and `undoOff=lowMemory` on the `[TFR-Memory]` line; the test-only
  `tfr.memoryWatch.fullAt` property), `forge/adventure/util/DuelUndo.java` (`shortReason` "low memory"),
  `forge/adventure/agent/UndoProbe.java` + `AgentActions` (`cmd undoprobe lowmem=1`), the new test
  `forge-gui-desktop/src/test/java/forge/game/undo/TfrUndoLowMemoryTest.java` (in the engine's package for
  `lowMemoryResume`).

### Round 1098 - the gold Undo shows only when it can undo, its slot kept
- `forge-gui-mobile/src/forge/screens/match/views/VPrompt.java` (STOCK, already TFR-edited): round 1097's
  `GoldUndoButton` draws nothing and is not visible (no taps) when `DuelUndo.State.enabled()` is false; `doLayout` still
  reserves its slot while the state is non-null (your priority prompt in a TFR duel), so the message and End Turn stay
  put. `setDuelUndo` logs `Undo (N)` / `hidden, <reason>` / `off`; new `isDuelUndoShown()`; `fitted` and the grey colors
  removed. **On a merge:** same lines as round 1097.
- `forge-gui-mobile/src/forge/screens/match/MatchScreen.java` (STOCK): new `isDuelUndoShown()` beside `pressDuelUndo()`
  (the agent probe).
- TFR files (not stock): `forge/adventure/util/DuelUndo.java` (`press` ignores a disabled state, no greyed-press log),
  `forge/adventure/agent/UndoProbe.java` (first-prompt check, hidden-button check).

### Round 1097 - duel Undo: the game thread's own random stream, two steps and two a turn (TFR 2's duel-undo ported)
- **Ported byte for byte from TFR 2 commit `068bf9c6551`** (`git -C C:\CLAUDE\PROJECTS\TFR2\repo show 068bf9c6551`),
  including its names (`UndoManager.Tfr2`, `UndoManager.tfr2`, `tfr2Log`, the unused `lockOff`), so TFR 2's merges of
  TFR 1 take these three files with no conflict. TFR 2's comments say "TFR 2"; in TFR 1 the rules are set by
  `forge/adventure/util/DuelUndo.java` with the plane's `duelUndoTwoSteps`. With the rules null (any other plane, a
  classic match, the default) every file behaves as before.
- `forge-core/src/main/java/forge/util/MyRandom.java` (STOCK): new `setWatch`, `drainWatch` and `CountingRandom.watch`.
  While the watch is on (TFR's plane, `DuelUndo.beforeMatch`), each stream tallies the threads that draw on it, with a
  short call site for a thread not named `Game-`; `drainWatch` returns and clears the current thread's stream's tally,
  so the "randomness used" barrier names who drew. Off, `next` reads one volatile flag more. **On a merge:** keep the
  `watch_` check in `next`.
- `forge-game/src/main/java/forge/game/undo/UndoManager.java` (STOCK): a static `tfr2` (record `Tfr2`: steps, perTurn,
  ownStream, log), null by default. With it, Settings' Single step keeps `steps` (2) steps back instead of one
  (`checkpoint`'s cap; `undo` no longer clears the history in that mode) and allows `perTurn` (2) undos a turn (the
  budget keyed by the turn, not the phase; `limited()` in `canUndo`, `undosLeft`, `undo`; `whyNot` says "No undos left
  this turn" first); Free is Forge's. `lockOff(why)` (a TFR 2 Trial; unused in TFR 1). `checkpoint` is now
  `checkpoint0` plus a log line when what the prompt offers changed (TFR 1's `[TFR-Undo]`), and the random barrier
  names the threads that drew (`MyRandom.drainWatch`); `undo` logs too. **On a merge:** keep the `rules()` checks in
  `checkpoint0`, `canUndo`, `whyNot` and `undo`.
- `forge-gui/src/main/java/forge/gamemodes/match/HostedMatch.java` (STOCK): `startGame`'s game-thread lambda, three lines
  at its top: with `UndoManager.tfr2.ownStream()` the game thread first takes a random stream of its own
  (`MyRandom.setRandom(new SecureRandom())`). **The bug:** `MyRandom`'s stream is an `InheritableThreadLocal`, so
  Forge's pooled game thread shared the stream (and its draw counter) of the thread that created it, the render thread;
  any draw there (the music's next track, a headless game) while you held priority counted as the game's randomness
  and cleared Undo. **On a merge:** keep the three lines at the lambda's top.
- `forge-gui-mobile/src/forge/screens/match/views/VPrompt.java` (STOCK, already TFR-edited): the gold "Undo (N)" button
  (`GoldUndoButton`, `setDuelUndo`, `pressDuelUndo`, `fitted`), left of End Turn (right of it with the prompt
  reversed), greyed with a short reason when it can't undo, two lines in portrait; while `UndoManager.tfr2` is set,
  `isSeparateUndo()` is true (Cancel stays End Turn) and the round undo icon is not shown; `doLayout` narrows the
  message by the button. TFR 1's own layout (TFR 2's file differs here anyway: its Stop viewing and Cancel the fight).
- `forge-gui-mobile/src/forge/screens/match/MatchScreen.java` (STOCK): `drawOverlay` sets the bottom prompt's
  `setDuelUndo(DuelUndo.state())` each frame; new `pressDuelUndo()` (the agent probe).
- `forge-gui-mobile/src/forge/adventure/scene/DuelScene.java` (STOCK): `DuelUndo.beforeMatch()` right before
  `hostedMatch.startMatch(...)`; `DuelUndo.afterMatch()` first in `exitDuelScene()` (Forge's undo again outside
  adventure duels; TFR 2 has no such clear).
- `forge-gui-mobile/src/forge/adventure/data/ConfigData.java` (STOCK): `duelUndoTwoSteps`, true in TFR's `config.json`.
- New TFR files (not stock): `forge-gui-mobile/src/forge/adventure/util/DuelUndo.java`,
  `forge-gui-mobile/src/forge/adventure/agent/UndoProbe.java` (bridge only; `AgentBridge.afterRender` and
  `AgentActions` `undoprobe`), `forge-gui-desktop/src/test/java/forge/ai/TfrDuelUndoProofTest.java` (TFR 2's
  `DuelUndoProofTest` under its own name so TFR 2's merge adds no add/add conflict).

### Round 1096 - the engine to the 11.23 daily (upstream `6a8f0ad6601`, Forge 2.0.17-SNAPSHOT)
- Merge log and impact: `C:\CLAUDE\PROJECTS\TFR1\notes\r1096\conflicts.md`. The next merge starts at `5a041810364` (#13031).
- `forge-gui-mobile/src/forge/assets/ImageCache.java` (STOCK, #13006 reworked card-texture tracking): upstream's
  pending-load tracking, frame working set and Android caps taken; round 985's `CardTextureUnload.unloadAll` kept in
  `disposeTextures` and `unloadCardTextures(true)`, each followed by the new private `cancelPendingCardTextures()`
  (upstream's pending-load cancel and frame-set reset, shared by both paths). **Round 965's queue-time registration is
  retired** (its entry below said to take upstream's own fix when it came). **On a merge:** take upstream's
  `loadAsset` and tracking; keep only the two `unloadAll` calls and the helper.
- `forge-gui-mobile/src/forge/adventure/util/MapDialog.java` (STOCK, #12992): `loadDialog` calls upstream's
  `stage.addScrollingText(A, width)` before round 313's `fitScrolledList(D)`, after round 279's `[TFR-Dialog]` line.
  New `skipTyping(Group)`: the skip-click listeners (both constructors) search the content table recursively, because
  #12992 put the label in a ScrollPane inside a Table and upstream's direct-children walk no longer finds it (an upstream
  bug; drop ours if upstream fixes it).
- `forge-gui-mobile/src/forge/adventure/scene/EventScene.java` (STOCK, #12992 merged clean): upstream's scroll bar and
  more-arrow block reads round 366's `blessingContainer` (its `getPrefHeight()`) instead of stock's `blessingScroll`,
  which TFR no longer puts in the pane.
- `forge-gui-mobile/src/forge/adventure/stage/GameStage.java` (STOCK, #12992): `showImageDialog` keeps round 912's
  `DefeatBadge` cell width on upstream's `row()`, and round 658's History button before upstream's `addScrollingText`.
- `forge-gui-mobile/src/forge/adventure/scene/HudScene.java` (STOCK, #12992): round 719's `TfrPlates.stickKey` and round
  516's Back-closes-the-dialog and `releaseBack` kept around upstream's `dialogOwner()` routing.
- `forge-gui-mobile/src/forge/adventure/stage/MapStage.java` (STOCK, #12992 and #12963): round 227's Stone/Wood case
  kept with upstream's zero-count skip; the unused `Button` and `Actions` imports dropped (the dialog input moved to
  `GameStage`).
- `forge-gui-mobile/src/forge/adventure/player/AdventurePlayer.java` (STOCK, #12963 RoL modifiers): `addGold` and
  `takeGold` wrap round 836's `purse` in upstream's `Math.min(..., getMaxGold())` (the 2026-08-30 overspend floor
  unchanged); `updateDifficulty` keeps round 822/939's resets and adds `getModifiersMaxLifeBonus()`; round 751's sell
  price takes upstream's `getGoldRoom()` cap.
- `forge-gui-mobile/src/forge/adventure/character/EnemySprite.java` (STOCK, #12963): TFR's loot path kept; upstream's
  `isBlockedByModifiers` test added to its two reward loops; the method sits after `WARDEN_NAME`.
- `forge-gui-mobile/src/forge/adventure/scene/DuelScene.java` (STOCK, #12963): upstream's `loseModifierMaxLife()` skips
  a draw and a spectated duel, like round 1031's card loss.
- `forge-gui-mobile/src/forge/screens/match/MatchController.java` (STOCK, #13006): round 304's between-games branch runs
  inside upstream's `FThreads.invokeInEdtNowOrLater` block after `CardZoom.resetForMatchEnd()`; `betweenGames` is read
  before it.
- `forge-ai/.../FlatMonteCarloPicker.java`, `forge-gui-mobile/src/forge/Forge.java`,
  `forge-gui/.../achievements/Achievement.java` (STOCK): upstream's lines beside round 1045's `EquipGuard.idle` skip,
  round 783's `DuelHeartbeat.onResume` and round 727's `getTimestamp`.
- `forge-ai/src/main/java/forge/ai/ability/TokenAi.java` (STOCK): `OPTIONAL_PARAMS` also declares `Attacking`, which
  round 1025's `isOwnTurnTemporaryToken` reads; upstream #12030's `CardScriptParamDeclarationTest` fails on an
  undeclared param read. Declarations are read only by that test. Keep the word if upstream rewrites the array.
- TFR's own `forge-gui-mobile/src/forge/adventure/agent/ManualSeatController.java`: `chooseCardsToDiscardFrom` takes
  #12096's `DelayedReveal` in place of `visibleToChooser`.
- `forge-gui/res/adventure/The Forsaken Realms/config.json`: `engineBuildVersion` `2.0.17-SNAPSHOT-11.23`.
- TFR's own `forge-gui-mobile/test/forge/adventure/util/RegexAndroidSafeTest.java`: four upstream regex lines
  allow-listed by text (`CardTextRows`' bare `]`, desktop renderer only; `gamemodes/rogue/TextHelper`'s three marker
  patterns, whose bare `}` would throw on Android but sit in Rogue Commander code no TFR build runs). If TFR ever opens
  Rogue Commander, escape the `}` in `TextHelper` instead.

### Round 1095 - an automatic save inside a town or dungeon after a won duel or a reward-screen pickup (logs-1123 P3-43)
- **Stock behavior changed:** stock Forge never saves inside a map ("Saving needs to be disabled inside maps until we
  can capture and load exact map state", `SaveLoadScene.loadSave`, upstream `54cdf3c6abe`). TFR now writes the normal
  auto save (`WorldSave.autoSave()`, slot auto) inside a map after a won duel and after a pickup that opened the reward
  screen. The player-facing blocks stay exactly as stock: the Save screen (`SaveLoadScene.java`), F5 quicksave
  (`GameStage`), the main menu's Save button (`StartScene`) and Restart (`SettingsScene`) still refuse inside a map.
  A load of an in-map save lands on the world map at the entrance (`WorldStage.load()` -> `clearIsInMap()`, stock), with
  the place's `PointOfInterestChanges` (dead enemies, taken pickups) as saved - nothing resets them.
- `forge-gui-mobile/src/forge/adventure/stage/MapStage.java` (STOCK, already TFR-edited), all marked `round 1095`:
  - `onActing`: one call `writeInMapAutoSave();` right after `noteHold()`, ahead of the input guard.
  - `getReward`: one line at the end, `InMapAutoSave.request("the win over " + mob.getName());`.
  - `showRewardScene` (the pickup's reward screen): one line first, `InMapAutoSave.request("a pickup");`.
  - `cancelPendingActions` and `clearIsInMap`: one `InMapAutoSave.cancel(...)` line each.
  - new private method `writeInMapAutoSave()` (no `storePos()`: the saved world spot stays the entrance).
- New TFR files (not stock): `forge-gui-mobile/src/forge/adventure/util/InMapAutoSave.java` (the pending request and
  the wait/save/drop rule), `forge-gui-mobile/test/forge/adventure/util/InMapAutoSaveTest.java`.
- **On a merge:** if upstream adds its own in-map save or a map-state save (the "exact map state" the stock comment
  waits for), compare with this before keeping both: two saves after one win are harmless but slow (~0.5-0.8 s each on
  desktop). If upstream reworks `getReward` or `showRewardScene`, keep the `request` line after the reward screen is
  opened and the enemy or pickup is deleted from `changes`. Upstream `master` at `4bff784b7a9` (2026-11-21) has no
  in-map save.

### Round 1070 - two rule hooks: TargetOnly "target opponent" references (Tithe), DestroyAll follow-ups named by the target (Maelstrom Pulse); one upstream PR draft
- `forge-ai/src/main/java/forge/ai/ability/TargetOnlyAi.java` (STOCK, new upstream in the 11.18 merge, #12858): one
  line in `generic`, in the `TargetingFailed` branch after `sa.resetTargets()`:
  `if (!mandatory && forge.ai.tfr.TfrAiRules.targetOnlyReference(ai, sa)) return new AiAbilityDecision(100,
  AiPlayDecision.WillPlay);` (rule `target-only-reference`). The fifth rule hook. Marked `TFR round 1070`.
- `forge-ai/src/main/java/forge/ai/ability/DestroyAllAi.java` (STOCK): `chkDrawback`'s one line becomes
  `final AiAbilityDecision d = doMassRemovalLogic(aiPlayer, sa); return d.willingToPlay() ||
  !forge.ai.tfr.TfrAiRules.allowTargetedDestroyAll(aiPlayer, sa) ? d : new AiAbilityDecision(100,
  AiPlayDecision.WillPlay);` (rule `targeted-destroy-all`). The sixth rule hook. Marked `TFR round 1070`.
- TFR's own files: `forge-ai/src/main/java/forge/ai/tfr/TargetOnlyReference.java`, `TargetedDestroyAll.java`, two
  wrappers and two `KNOWN` ids in `TfrAiRules.java`, two entries in `forge-gui/res/ai/tfr-rules.json`, puzzles
  `forge-gui/res/ai/tfr-puzzles/P29*`, `P30*`, `P31*`.
- **On a merge:** upstream `master` at `4bff784b7a9` (2026-11-21) still has both bugs (neither file changed since
  `d9ae6615afc`). Re-apply the two lines on top of upstream. If upstream rewrites `generic`'s failure branch or
  `chkDrawback`, put each line where the stock refusal is returned. Upstream draft 0001
  (`C:\CLAUDE\PROJECTS\TFR1\notes\r1070\upstream-pr\`) is the same logic without the rule switch. If upstream takes it,
  the puzzle test says `RETIRE?` for P29, P30, P30b and P30c: delete the two rules (classes, wrappers, `KNOWN` ids,
  `tfr-rules.json` entries) and their stock lines in that round.

### Round 1065 - the trick fixes log once a turn, from the real decision only (logs-1119c)
- `forge-ai/src/main/java/forge/ai/AiBlockController.java` (STOCK, already TFR-edited by rounds 1024, 1034, 1035, 1036):
  new private field `realDecision` and public `forRealDecision()` (returns `this`); `diesToTrick` and `trickDamage`
  call `TfrAiRules.stockFixPerTurn` (a lambda for the line) only when `realDecision` is set, in place of the eager
  `stockFix` call. The decision itself is unchanged. Marked `TFR round 1065`.
- `forge-ai/src/main/java/forge/ai/AiAttackController.java` (STOCK, TFR-edited by round 1035): the same field and
  setter; `SpellAbilityFactors.diesToBlockerTrick` logs through `stockFixPerTurn` only when set. Marked
  `TFR round 1065`.
- `forge-ai/src/main/java/forge/ai/AiController.java` (STOCK): `declareBlockersFor` and `declareAttackers` build their
  controller with `.forRealDecision()` (one call appended on each constructor line, marked `TFR round 1065`).
  Every other `new AiBlockController` / `new AiAttackController` (`ComputerUtil.predictNextCombat`,
  `getPredictedCombat`, `ComputerUtilCard.shouldPumpCard`, ...) is a prediction and stays unflagged.
- TFR's own files: `TfrAiRules.stockFixPerTurn` / `duelFixSummary` / `resetDuelFixes`, two lines in `SessionLog.java`,
  new test `forge-gui-desktop/src/test/java/forge/ai/tfr/TfrAiFixLogTest.java`.
- **On a merge:** if upstream rewrites one of the two `AiController` methods, put `.forRealDecision()` back on the
  controller it declares with; without it the trick fixes still decide, they only stop logging (the puzzle suite
  does not notice: no puzzle expects a `fix:trick-*` count, `TfrAiFixLogTest.aCombatPredictionNeitherLogsNorCounts`
  does). If upstream drops `diesToTrick` / `diesToBlockerTrick` (upstream PR drafts of rounds 1035/1036), drop the
  calls with them.

### Round 1066 - a won best-of-3 no longer costs the lost game's ante card (logs-1119c P3-41)
- `forge-gui-mobile/src/forge/adventure/scene/DuelScene.java` (STOCK, already TFR-edited): in `GameEnd`, inside
  `if (anteResult != null && !drawn)` and before the `eventData` branch, one call
  `AnteMatchRule.keepLostCardsOnMatchWin(winner, drawn, anteResult.lostCards)` (it empties `lostCards` on a won match)
  and one `[TFR-AnteResult] match won:` line. A merge that reworks the ante block keeps the call ahead of the first
  read of `lostCards`. Stock `Match.getAnteResult` / `GameOutcome.AnteResult` are untouched.
- New TFR files (not stock): `util/AnteMatchRule.java`, `test/.../AnteMatchRuleTest.java`.

### Round 1063 - the [TFR-AiDuel] line (no stock edit)
- New TFR file `forge-ai/src/main/java/forge/ai/tfr/AiDuelWatch.java`, called only from TFR files
  (`TfrPlayerControllerAi`, `TfrAiRules`, `forge-gui-mobile/.../SessionLog.java`). It reads stock APIs that a merge
  could change: `GameEventTurnPhase` / `GameEventGameOutcome` (Guava `@Subscribe` on the game's event bus),
  `Player.getSpellsCastThisTurn`, `ComputerUtilMana.canPayManaCost(sa, p, extraMana, false)` (extraMana is multiplied by
  the cost's X count), `FlatMonteCarloStats.getFailureCount()`. If one is renamed the build fails; if `Spell.canPlay`
  stops checking timing, the main-phase-2 note still works.

### Round 1059 - three stock AI fixes from round 1058's hunt: payoff comma list, creature with no enter target, Kogla and Yidaro's NPE (two upstream PR drafts)
- `forge-ai/src/main/java/forge/ai/ComputerUtilAbility.java` (STOCK): `paysOffFor` splits the trigger's `ValidCard` on
  commas: upstream #12949's line (`5a778af0140`, 2026-11-19), taken verbatim with no marker, so the next merge sees the
  same change on both sides.
- `forge-ai/src/main/java/forge/ai/simulation/LegalityGuard.java` (STOCK): `etbWithoutTarget` no longer holds a creature
  whose trigger has no legal target (unless the trigger is hostile and the creature could only hit itself), logged
  `[TFR-AiFix] etb-no-target-body` through `TfrAiRules.stockFix`; `isHostile` returns false for a trigger whose every
  `ValidTgts` entry is `YouCtrl`/`YouOwn` (new private `aimsOnlyAtItsController`; Oath of Teferi). The method Javadoc
  says so. Marked `TFR round 1059`. Covers both callers (`AiController.canPlaySa`, `LegalityGuard.problem`); neither
  call site changed.
- `forge-ai/src/main/java/forge/ai/ComputerUtilCost.java` (STOCK): `checkDiscardCost` asks new private
  `hasBloodrush(source)` (an ability whose `PrecostDesc` starts with "Bloodrush") instead of
  `source.getAbilityText().contains("Bloodrush")`. Marked `TFR round 1059`.
- `forge-game/src/main/java/forge/game/ability/effects/CharmEffect.java` (STOCK): `makePossibleOptions` skips the 603.3c
  candidate count for a mode with no activating player (`ch.getActivatingPlayer() != null &&`). Marked
  `TFR round 1059`.
- `forge-gui-desktop/src/test/java/forge/ai/simulation/LegalityGuardTest.java` (STOCK test):
  `banisherPriestNeedsAnOpposingCreature` replaced by `banisherPriestWithNothingToExileIsStillABody`, six new cases
  (Magnetic Snuffler, Viridian Shaman x2, Nekrataal, Flametongue Kavu, Oath of Teferi).
- New test `forge-gui-desktop/src/test/java/forge/ai/simulation/CharmTextWithoutActivatorTest.java`.
- TFR's own files: puzzles P24, P24b, P26, P26b, P28 (`RulesOff:off=fail,lite=fail,max=pass`), P28b in
  `forge-gui/res/ai/tfr-puzzles/`.
- **On a merge:** site 1 resolves itself (identical line). Upstream `master` `9b6054482cd` (2026-11-19) still has the
  other two bugs; drafts 0001 (LegalityGuard) and 0002 (CharmEffect + ComputerUtilCost + the test) in
  `C:\CLAUDE\PROJECTS\TFR1\notes\r1059\upstream-pr\` are the same changes without the log call. If upstream takes them,
  take theirs and drop ours (the blocks, `aimsOnlyAtItsController`, `hasBloodrush`, the tests). If upstream rewrites
  `etbWithoutTarget`, keep P28 and P28b green; if it makes `checkETBEffects` cast a creature whose trigger has no
  target, P28 turns "RETIRE?" for `etb-drawback-allow` at off and lite (check, don't delete blindly: that rule also
  covers Crocodile and Ichor Rats).

### Round 1057 - an Inn tournament keeps the player's match across a walk out of the Inn (logs-1119b P2-6)
- `forge-gui-mobile/src/forge/adventure/scene/EventScene.java` (STOCK):
  - `startRound()` reads `getMatches(currentRound)` into a local first. A null list (a Bracket round that cannot be paired)
    no longer crashes the loop: when `InnRoundState.stuckBehindRound` finds an open match in the round before, the event
    goes back to that round (`[TFR-Event] ... goes back to round N`); otherwise one `[TFR-Event] ... not started` line,
    the button re-enabled, and a return.
  - New private `recoverHumanMatch(when)`: with `humanMatch` null, reads the player's open match back from
    `currentEvent.matches` (`InnRoundState.openHumanMatch`) and logs `[TFR-Event] ... recovered from the event`.
    `proceedAfterAiResolution()` and `setWinner()` call it first; `setWinner()` returns with a `[TFR-Event] ... ignored`
    line when there is still no match (it used to throw).
  - On a merge: keep the null check on the round's match list and the two `recoverHumanMatch` calls if upstream reworks
    `startRound` or the round flow; if upstream makes the scene a singleton again (`instance()`'s commented-out
    `if (object == null)`), the recovery is harmless.
- New TFR files (not stock): `util/InnRoundState.java`, `test/.../InnRoundStateTest.java`.

### Round 1056 - a New quest's timer while its name types in; the raid page's Show Map
- `forge-gui-mobile/src/forge/adventure/scene/QuestLogScene.java` (STOCK, upstream's journal since round 1049): two
  TFR lines. `typedName` types `QuestExpiry.questLogSuffix` after the green name (upstream types the name alone), and
  `fillRaid` labels the landscape side button "Show Map" (TFR's raid page). **On a merge:** if upstream changes
  `typedName`, keep the suffix in its typed text; the raid page is TFR's own.
- TFR's own files: `util/DuelPrimer.java` (`{gameMenu}` from the duel menu bar's icon-mode test), `config
  tables/tips.json` (`duel.gameIcon`, `duel.gameWord`), `test/.../DuelPrimerTest.java`. `DuelPrimer` reads stock
  `VPlayerPanel.isCompactLayout()` and `Forge.isLandscapeMode()` (no edit there); if upstream renames them, follow
  `FMenuBar.isIconMode`.

### Round 1055 - fetch-life-guard costs a hand spell with no activating player (no stock edit)
- TFR files only: `forge-ai/src/main/java/forge/ai/tfr/FetchLifeGuard.java` (`neededNow` sets the AI as the activator
  of a hand spell that has none before `ComputerUtilMana.canPayManaCost`, which NPEd in `CostAdjustment.adjust`), and a
  new test `forge-gui-desktop/src/test/java/forge/ai/tfr/FetchLifeGuardTest.java` (TFR's package, 2 tests).
- **On a merge:** nothing stock changed. If upstream makes `CostAdjustment.adjust` tolerate a null activator, or the
  main loop stamps every hand spell, the two lines can go; `FetchLifeGuardTest` still passes either way.

### Round 1052 - Flat MC casts an "up to N" spell that chose every candidate again (Life from the Loam; one upstream PR draft)
- `forge-ai/src/main/java/forge/ai/simulation/ActivationGuard.java` (STOCK; round 1045 made `attachPayoff`
  package-private): in `judge`'s targeted branch, after `targetedRefinement` and before upstream's `idle` test, an "up to"
  node (`min <= 0`) whose `hasCandidates` is false but that has a chosen target it can still take (`node.canTarget(o)`,
  new private `hasLegalChosenTarget`) is `USEFUL`, logged `[TFR-AiFix] chosen-target` through `TfrAiRules.stockFix`.
  Upstream's `idle` expression is unchanged. Import `forge.game.GameObject`; the class Javadoc's "targeted" bullet names
  the chosen target. Marked `TFR round 1052`.
- `forge-gui-desktop/src/test/java/forge/ai/simulation/LegalityGuardTest.java` (STOCK test): one test,
  `anUpToSpellThatChoseEveryCandidateIsStillCast`.
- TFR's own files: puzzles `forge-gui/res/ai/tfr-puzzles/P23_loam_all_lands_chosen.pzl` and
  `P23b_loam_two_lands_in_danger.pzl`.
- **On a merge:** upstream `master` at `2c27a4c797f` (2026-11-19) still has the bug (its `hasCandidates` line is at
  L745; `ComboGuard.problem` still calls `spellProblem` on the chosen play). Upstream draft 0001
  (`C:\CLAUDE\PROJECTS\TFR1\notes\r1052\upstream-pr\`) is the same change without the log call. If upstream takes it,
  take theirs and drop ours (the block, `hasLegalChosenTarget`, the import, the test). If upstream rewrites `judge`,
  keep P23 and P23b green: they fail on any build where Flat MC vetoes the Loam once it has chosen every land.

### Round 1051 - New Game+ sets Mirror Gear from its difficulty (logs-1119)
- `forge-gui-mobile/src/forge/adventure/scene/SaveLoadScene.java` (STOCK, already TFR-edited): `startNewGamePlus` calls
  `MirrorGear.setPendingNewGamePlus(...)` (the save's flag, the player's difficulty name, the target's) after
  `setGenerationDifficulty` and before `generateNew(0)`. `askNewGamePlusCarry`'s `describe` adds " - Mirror Gear on/off"
  to the difficulty note when the pick differs from the save's preset. On a merge, keep both after round 837's picker code.
- `forge-gui-mobile/src/forge/adventure/world/World.java` (STOCK, already TFR-edited): the comment above round 1030's
  `takePendingNewGame` line only.
- TFR's own files: `util/MirrorGear.java` (`newGamePlus`, `Choice`, `setPendingNewGamePlus`, `pendingReason`,
  `availableOn(Table, String)`), `test/.../MirrorGearTest.java` (`newGamePlus`).

### Round 1050 - the AI's failed-cast loop (logs-1119 P3-40): Flat MC's Paradoxical Outcome sure-cast, failed casts off the play list, a 3-failure bar in the priority loop (one upstream PR draft)
- `forge-ai/src/main/java/forge/ai/simulation/ParadoxOutcome.java` (STOCK, first TFR edit; upstream-identical at
  `d9ae6615afc` and at `master` `9748ef2c96d` before this round): in `sureCast`, after upstream's shape test, a spell
  whose `Origin` doesn't include the battlefield is skipped (logged `[TFR-AiFix] paradox-origin` through
  `TfrAiRules.stockFix`), targets are added only when `sa.canTarget(c)` and below `sa.getMaxTargets()`, and the spell is
  returned only with `MIN_TARGETS` targets and `sa.isTargetNumberValid()`. Marked `TFR round 1050`.
- `forge-ai/src/main/java/forge/ai/AiController.java` (STOCK): in `getSpellAbilityToPlay`'s `saList.removeIf`, a
  `hasFailedToCast(spellAbility)` test right after round 708's `LoopBreaker.isBarred` line. One line, marked
  `TFR round 1050`.
- `forge-game/src/main/java/forge/game/phase/PhaseHandler.java` (STOCK): three lines in `mainLoopStep`'s priority loop,
  all marked `TFR round 1050`: a `LoopBreaker.FailedPlays` made before `int loopCount = 0;`, a
  `failedPlays.passInstead(...)` break right after the `chosenSa == null` pass, and `failedPlays.after(...)` right after
  the `for (SpellAbility sa : chosenSa)` loop, before `if (acted)`. Upstream's 999 cap and its warning are unchanged.
  Upstream's 11.18 edit to this file is near L970, away from the loop.
- TFR's own files: `forge-game/.../LoopBreaker.java` (`FAILED_PLAY_BAR_AT`, `FailedPlays`, `failedPlays(Game)`, the
  `failBarred` set in `isBarred`; logs `[TFR-LoopBreak] failed cast x3`), puzzles
  `forge-gui/res/ai/tfr-puzzles/P22_loam_failed_cast_lands.pzl`, `P22b_loam_failed_cast_no_lands.pzl`,
  `P22c_raise_dead_failed_cast.pzl`, the puzzle check `failedplays<=N` in `TfrAiPuzzleTest`, two tests in
  `LoopBreakerTest`, and the new `forge-gui-desktop/src/test/java/forge/ai/simulation/ParadoxOutcomeTargetsTest.java`.
- **On a merge:** upstream draft 0001 (`C:\CLAUDE\PROJECTS\TFR1\notes\r1050\upstream-pr\`) is the same two AI fixes
  without the log call. If upstream takes it, take theirs and drop ours (keep `ParadoxOutcomeTargetsTest` if upstream
  doesn't add it). If upstream rewrites `sureCast` or the `saList` filter, keep P22, P22b and P22c green: they fail on
  any build where a graveyard-to-hand spell becomes a failed cast. The PhaseHandler guard stays as long as TFR has
  `LoopBreaker`.

### Round 1049 - the engine to the 11.18 daily (upstream `d9ae6615afc`, Forge 2.0.17-SNAPSHOT)
- Merge log and impact: `C:\CLAUDE\PROJECTS\TFR1\notes\r1049\conflicts.md`. The next merge starts at `2d8fef80a0a` (#12942).
- `forge-gui-mobile/src/forge/adventure/scene/QuestLogScene.java` (STOCK, rewritten upstream by #12881): upstream's
  journal with TFR's additions ported onto it, each marked `TFR` in the code: `addWorldGroup` ("On the Map": pillaged
  towns from `TownPillage.questLogRows`, legends from `WorldStage.getLegendSightings`), `selectRaid`/`fillRaid` (round
  865's raid page and `RaidMiniMap`, map above the facts), `trackPressed` (Track, or Show on Map on a raid page),
  `selectedRaid`/`disposeRaidMap`; the QuestExpiry suffix in `questRow`, `typedName` and the page title; stage progress,
  `logUnfilledTokens` and the prologue hint in `fillDetails`; `TfrLabels.abandonConfirm` in `confirmAbandon`;
  `TfrScreenTips` on the buttons, row names, title and legend rows. **On a merge:** upstream's journal is the base; diff
  upstream's change against `d9ae6615afc`'s version and re-apply it.
- `forge-gui-mobile/src/forge/adventure/player/AdventurePlayer.java` (STOCK): `addUnseenFinishedQuest` /
  `trimUnseenFinishedQuests`, `UNSEEN_FINISHED_CAP` 10 (also trimmed on load). `AdventureQuestController` (STOCK): its
  `getUnseenFinishedQuests().add(...)` calls `addUnseenFinishedQuest` instead.
- `forge-gui-mobile/src/forge/adventure/scene/SettingsScene.java` (STOCK, #12896): TFR's rows now live in upstream's
  `fillSettings()`, the 2026-08-29 plane combo box first; upstream's rebuild-on-enter sits in TFR's `enter()`; the
  `general` button is hidden when `Forge.isClassicLocked()` (round 945), with portrait's Back widened over its slot.
- `forge-gui-mobile/src/forge/adventure/scene/RewardScene.java` (STOCK, #12879/#12922): upstream's `cardScroller` /
  `cardGroup`; round 253's shrink only under `!scrolls`; round 285's `modReserve` raises `gridBottom` (the scroller's
  bottom) instead of `yOff`; round 253's `liftModButtonsAboveCards` after the grid; the priced RewardChoice pick takes
  its gold before `claimReward`.
- `forge-gui-mobile/src/forge/adventure/util/RewardActor.java` (STOCK): upstream's text inset inside TFR's round 907 try
  block; the pack title counts `getAllCardsInASinglePool(true, true)`; round 530's MapPiece branches beside upstream's
  `[` escape.
- `forge-gui-mobile/src/forge/adventure/util/CardUtil.java` (STOCK, #12935): `CardPredicate.test` keeps round 151's
  one-printing rule with round 773's memo (`anyPrintingAllowed`); upstream's `getPrinting` serves `getPredicateResult`.
- `forge-gui-mobile/src/forge/adventure/stage/GameHUD.java` (STOCK, #12879): the ability buttons' `RewardActor` preview
  only when `!TfrTips.enabled()` (TFR's own tip, round 993, opens on the same button).
- `forge-gui-mobile/src/forge/adventure/data/RewardData.java`, `AdventureQuestStage.java` (STOCK): upstream's `deck` reward
  and `unseen` field beside ours; pinned UIDs unchanged.
- `forge-ai/src/main/java/forge/ai/simulation/FlatMonteCarloPicker.java` (STOCK): upstream's `shieldAlreadyUp` and
  `wastedOnHarmless` skips after round 1045's `EquipGuard.idle` skip.
- `forge-gui/res/adventure/The Forsaken Realms/config.json`: `engineBuildVersion` `2.0.17-SNAPSHOT-11.18`.
- Merged clean beside our edits (every TFR line checked present): `AiController` (the round 1018/1019 temporary lines,
  rounds 924/1020/1044/1045), `AiAttackController`, `ComputerUtil`, `ComputerUtilCard`, `PlayerControllerAi`,
  `SpellApiToAi`, `AttachAi`, `ChangeZoneAi`, `DamageDealAi`, `FightAi`, `PumpAi`, `ActivationGuard`, `GameCopier`,
  `PhaseHandler`, `Player`, `Forge.java`, `DuelScene`, `InventoryScene`, `Reward`, `VPlayerPanel`, `en-US.properties`.

### Round 1048 - "How a Duel Works" in the duel's Game menu; the pages' pointer words per device
- `forge-gui-mobile/src/forge/screens/match/views/VGameMenu.java` (STOCK, first TFR edit): `buildMenu` adds one item,
  "How a Duel Works", before the `if (!Forge.isMobileAdventureMode)` Settings block, guarded by
  `DuelPrimer.inGameMenu()` (adventure mode on a plane with the `duel.*` texts, so stock planes and classic Forge never
  show it). A merge that rewrites the menu keeps that guarded `addItem` line.
- TFR's own files: `util/DuelPrimer.java` (the popup pages, `pointerWords`, `forPopup`), `config tables/tips.json`,
  `agent/AgentActions.java` (bridge `click text=` taps Forge menu tabs and items), `dev-tools/agent/tfr_agent.py`
  (usage line), `test/.../DuelPrimerTest.java`.

### Round 1047 - "How a Duel Works" before a new save's first duel; reason= on [TFR-Duel] (the new-player study)
- `forge-gui-mobile/src/forge/adventure/stage/WorldStage.java` (STOCK, already TFR-edited): the world-map collision's
  `startPause(attackDuration, () -> { ... })` body is now the third argument of `DuelPrimer.beforeDuel(this, foe name,
  () -> { ... })`; the body itself is unchanged. A merge that rewrites the fight start keeps that one wrapping call.
- `forge-gui-mobile/src/forge/adventure/stage/MapStage.java` (STOCK, already TFR-edited): `beginDuel`'s pause callback,
  after the `started` guard, wraps the rest of its body the same way (re-indented, otherwise unchanged).
- `forge-gui-mobile/src/forge/adventure/scene/SettingsScene.java` (STOCK, already TFR-edited): a "Duel help" row with a
  How a Duel Works button before the Support row, only when `DuelPrimer.available()`.
- `forge-gui-mobile/src/forge/adventure/stage/ConsoleCommandInterpreter.java` (STOCK, already TFR-edited): the `primer`
  command beside `war`.
- TFR's own files: new `util/DuelPrimer.java`, `util/SessionLog.java` (`reason=`, `lossReason`), `config tables/tips.json`
  (`duel.*`), `dev-tools/agent/tfr_agent.py` (`page_pick`), new `test/.../DuelPrimerTest.java`.

### Round 1046 - no ante in week 1 on Easy and Normal (the new-player study)
- `forge-gui-mobile/src/forge/adventure/scene/DuelScene.java` (STOCK, already TFR-edited): the `rules.setPlayForAnte(...)`
  line in the match setup became a local `playForAnte` (the same stock condition), turned off when
  `AnteGrace.skipsAnte(enemy name)` says the world is still in its ante grace, then passed to `setPlayForAnte`. A merge
  that rewrites that line keeps the stock condition and re-applies the one `if`.
- `forge-gui-mobile/src/forge/adventure/scene/NewGameScene.java` (STOCK, already TFR-edited): the Duels tab
  (`matchImpacts.text`) gets one more line, "Ante: from day 8 ..." / "from the first duel", only while Play for Ante is on.
- TFR's own files: new `util/AnteGrace.java`, `data/TuningData.java` (`anteGraceWeeks{D}`, `anteGraceWeeksFor`), new
  `test/.../AnteGraceTest.java`; plane data `config tables/settings.json`, `config tables/custom_difficulty.json`,
  `config.json` (welcome text), `GUIDE.md`/`GUIDE.html`.

### Round 1045 - Flat Monte Carlo no longer re-equips an Equipment onto its wearer, or moves it twice a turn (TFR 2's equip-zero fix, extended)
- `forge-ai/src/main/java/forge/ai/simulation/FlatMonteCarloPicker.java` (STOCK, first TFR edit; upstream-identical at
  `a8695ac23e2` before this round), three checks marked `TFR round 1045`, each skipping when
  `EquipGuard.idle(player, sa, x) != null`:
  - `buildCandidates`' discovered plays (the extras loop), just before `cands.add(new Candidate(sa, target, true))`;
  - `loyaltyTarget`'s candidate loop, after the Untap line;
  - `alternativeTargets`' `usable` filter, a fourth condition.
- `forge-ai/src/main/java/forge/ai/simulation/ActivationGuard.java` (STOCK, first TFR edit): `attachPayoff` is
  package-private instead of private, so `EquipGuard` keeps upstream's combo exception.
- TFR's own files, new in a stock package: `forge-ai/.../simulation/EquipGuard.java` (logs `[TFR-AiFix] equip-wearer`
  and `equip-move` through `TfrAiRules.stockFix`; `-Dtfr.equipZeroOld=true` turns it off) and
  `forge-gui-desktop/src/test/java/forge/ai/FlatMonteCarloEquipTest.java`. No `ComputerUtil` line (TFR 2 has one for
  its `[TFR2-AiEquip]` counter; TFR 1 reads the engine's own `getActivationsThisTurn()` instead).
- **On a merge:** upstream `master` at `2d8fef80a0a` (2026-11-18) still has the hole, and added `shieldAlreadyUp` and
  `wastedOnHarmless` right beside the first site, so expect a textual conflict there: keep both. Upstream draft 0001
  (`C:\CLAUDE\PROJECTS\TFR1\notes\r1045\upstream-pr\`) is the same rule as a `FlatMonteCarloPicker.idleEquip` predicate.
  If upstream takes it, drop ours (the three lines, the `attachPayoff` visibility edit, `EquipGuard`) and point the test
  at `idleEquip`.

### Round 1044 (follow-up) - DamageDealAi rolls its chain chance before the danger check (one upstream PR draft)
- `forge-ai/src/main/java/forge/ai/ability/DamageDealAi.java` (STOCK): in `getDamagingSAToChain`, the
  `chance > 0 && (lifeInDanger || aiLifeInDanger)` test that set `chance = 100` now runs after the
  `percentTrue(chance)` roll, only when it fails, in one `if` (marked `TFR round 1044`). The odds are the same, with
  one draw either way; it skips a next-combat prediction 9 times in 10. Upstream draft
  `C:\CLAUDE\PROJECTS\TFR1\notes\r1044\upstream-pr\`. If upstream takes it or rewrites the block, take theirs.
- New test `forge-gui-desktop/src/test/java/forge/ai/ability/DamageChainInDangerTest.java`.

### Round 1044 - the lite cap escalates after timeouts in a row (logs-1118 P3-39)
- `forge-ai/src/main/java/forge/ai/AiController.java` (STOCK), all marked `TFR round 1044`:
  - two fields, `liteTimeoutStreak` and `priorityTimedOut`;
  - in `chooseSpellAbilityToPlay`, a `notePriorityStart()` call after round 924's `prioritySessionNanos()`, a flag in
    its `Expired` catch, and a `notePriorityEnd()` call in its `finally`;
  - in round 924's `noteLiteTimeout()`, the flag and a streak reset;
  - in `prioritySessionNanos()`, the streak passed to `LiteTurnCap.shortened`;
  - the new TFR methods `notePriorityStart` and `notePriorityEnd`.

  The only new site in stock code is `chooseSpellAbilityToPlay`, which round 924 already touched. Check it with
  round 924's four sites at a merge.
- TFR's own files: `forge-ai/.../LiteTurnCap.java` (`STREAK_TO_ESCALATE`, `LIMIT_AFTER_STREAK_MS`, `PROBE_EVERY`,
  `shortened(full, streak)`, `noteStreak`, the summary's extra clause) and
  `forge-gui-desktop/src/test/java/forge/ai/LiteTurnCapTest.java`.

### Round 1043 - a null API no longer throws in SpellApiToAi; two TFR log lines (logs-1118 P3-38, logs-1116)
- `forge-ai/src/main/java/forge/ai/SpellApiToAi.java` (STOCK, already TFR-edited for map lines): in `get(ApiType)`,
  `apiToInstance.put(api, result)` runs only when `api != null`, so a spell with no API (a face-down cast) gets a
  fresh `CannotPlayAi` instead of an NPE from the `EnumMap`. One line in a 2017 method; it covers
  `CopySpellAbilityAi:82` and `:133`, so `CopySpellAbilityAi` stays upstream-identical. Upstream draft
  `C:\CLAUDE\PROJECTS\TFR1\notes\r1043\upstream-pr\`; if upstream takes it (or guards the call site instead), take
  theirs and drop ours.
- `forge-gui-mobile/src/forge/adventure/world/WorldSave.java` (STOCK): in upstream #12822's `backupOnVersionChange`, the
  no-saves branch logs `[TFR-Backup] nothing to back up: no saves yet (...)` before its `return`; TFR's closing
  `[TFR-Backup]` line (round 1031) says `failed` instead of `failed or nothing to back up`.
- TFR's own files: `util/WarIntro.java` (the re-armed label), `test/.../WarIntroTest.java`, new
  `forge-gui-desktop/src/test/java/forge/ai/ability/CopySpellNoApiTest.java`.

### Round 1041 - TfrTips' regex on Android; The War Begins re-armed (logs-1116 P2-5)
- `forge-gui-mobile/src/forge/adventure/world/World.java` (STOCK, already TFR-edited): `save` stores round 1005's flag
  through `WarIntro.store(data, warIntroShown)` (which adds `warIntroRetried`) instead of `data.store(WarIntro.KEY, ...)`.
  `load` is unchanged (`WarIntro.readState` does the re-arm).
- TFR's own files: `util/TfrTips.java`, `util/TfrHudTips.java`, `util/WarIntro.java`, `test/.../WarIntroTest.java`,
  new `test/.../RegexAndroidSafeTest.java` (scans the stock modules' sources too; stock `CardDetailUtil`'s two bare-`]`
  lines are allow-listed by text, so an upstream edit there shows up as a failure to look at, not a silent pass).

### Round 1040 - Continue after Data > Restore no longer throws (logs-1115 P2-4; one upstream PR draft)
- `forge-gui-mobile/src/forge/adventure/world/WorldSave.java` (STOCK): `isSafeFile(String)` returns false for null
  before calling `filenameToSlot` (which does `name.equals(...)`).
- `forge-gui-mobile/src/forge/adventure/scene/StartScene.java` (STOCK): `extract()`'s `finally` calls
  `updateResumeContinue()` after clearing `lastActiveSave`, so Continue hides; `[TFR-Restore]` lines for a restore and
  a failed one. `showVersionBackupResult` shows the plane's `versionBackup.done` text from tips.json when it has one
  (TFR does; other planes keep upstream's `lblVersionBackupDone`).
- TFR's own files: `test/forge/adventure/world/WorldSaveSafeFileTest.java`, the plane's tips.json key.
- **On a merge:** draft `C:\CLAUDE\PROJECTS\TFR1\notes\r1040\upstream-pr\` holds the two stock lines; if upstream takes
  them, keep theirs and put back only the `[TFR-Restore]` lines and the tips.json lookup.
- **Follow-up (Resume after a restore):** `StartScene.java` (STOCK) `extract()` calls `WorldSave.blockSavesAfterRestore()`
  after an unzip, and after a failed one when `WorldSave.filesWrittenSince` finds files written; its `finally` hides Save
  while saves are blocked. `WorldSave.java` (STOCK) gains `saveBlockReason`, `getSaveBlockReason()`,
  `blockSavesAfterRestore()` and `filesWrittenSince()` (all TFR, next to round 183's `saveBlocked`; `writeSave`'s
  refusal line names the reason). `SettingsScene.java` (STOCK): `restartSaveBlocker` says the reason. New test
  `WorldSaveRestoreBlockTest`. Draft 0002 in the same folder does the same for upstream with its own
  `staleAfterRestore` flag (upstream has no save block); if upstream takes it, keep TFR's `saveBlocked` path and drop
  theirs, or map their flag onto `blockSavesAfterRestore()`.

### Round 1039 - the version backup waits in a second copy (logs-1114d P3-35)
- `forge-gui-mobile/src/forge/adventure/world/WorldSave.java` (STOCK): in `backupOnVersionChange()`, after the marker
  check, a return when `SecondCopy.holdsVersionBackup()` is true (`[TFR-Backup] skipped` line, no zip, no marker). The
  `new version` log line gains a play-anyway suffix. Upstream's code around it is unchanged.
- `forge-gui-mobile/src/forge/adventure/scene/StartScene.java` (STOCK): round 1013's Play-anyway branch in
  `warnSecondCopy()` (TFR's own method) calls `WorldSave.backupOnVersionChange()` before `askOrShareLogs()`.
- TFR's own files: `util/SecondCopy.java` (`holdsVersionBackup`, `playingAnyway`), `test/.../SecondCopyTest.java`.

### Round 1036 - the block half's danger term counts a shown team pump; the block half back on (one upstream PR draft)
- `forge-ai/src/main/java/forge/ai/CombatTrickAllowance.java` (NEW in round 1035, stock package): `shownTeamPump(Player)`
  and the private `teamPumpSize(SpellAbility)`: the +N power of the biggest instant/flash team pump (untargeted,
  non-curse `PumpAll` on `Creature...YouCtrl` or `Creature.attacking`, fixed `NumAtt$ +N`) in the player's graveyard,
  while they have cards in hand and mana for its mana value.
- `forge-ai/src/main/java/forge/ai/AiBlockController.java` (STOCK, already TFR-edited by rounds 1024, 1034, 1035):
  `trickDamage` counts the unblocked attackers and returns `max(trick, teamTrickAllowance x unblocked)`
  (`[TFR-AiFix] trick-team` log); new `teamTrickAllowances` map and `teamTrickAllowance(Player)`, cleared in
  `assignBlockers` next to `trickAllowances`. Still 0 with `TRICK_ALLOWANCE_ON_BLOCK=false`.
- `forge-gui/res/ai/Default.ai` (STOCK profile): `TRICK_ALLOWANCE_ON_BLOCK=true` again, comment rewritten.
- TFR files (not stock): `AiProfileKeysTest` (both keys `=true`), puzzles P17 (back) and P17c (new).
- **On a merge:** upstream draft 0002 (`C:\CLAUDE\PROJECTS\TFR1\notes\r1036\upstream-pr\`) sits on top of round 1035's
  0001 (upstream ships both keys off); if upstream merges them, take theirs, then put back TFR's two `=true` lines in
  Default.ai and the `[TFR-AiFix]` log calls. P17c
  failing means a merge lost `shownTeamPump` or the `trickDamage` change; P17 failing means the block half or its
  profile line.

### Round 1038 - the Android asset download's keep-on-screen line and failure message (logs-1114c P3-34)
- `forge-gui-mobile/src/forge/assets/AssetsDownloader.java` (STOCK, already TFR-edited): the resource prompt appends
  `ASSETS_KEEP_ON_SCREEN`; `downloadAndUnzipLogged` returns a boolean (false on a failed download) and both its calls
  set a local `downloadFailed`; the `version.txt` stamp block's condition becomes `connectedToInternet &&
  !downloadFailed`; before the final restart, a failed download prints one `[TFR-Assets]` line and shows a one-button
  `SOptionPane` ("Download Stopped"). Three new package-private strings. On a merge: if upstream reworks the asset
  download block, keep the failure flag, the skipped stamp and the dialog before its restart.
- Test: `forge-gui-mobile/test/forge/assets/AssetsDownloaderInstallerReturnTest.java` gains one test.

### Round 1037 - EffectAi's Pump logic on an untargeted Effect (one upstream PR draft)
- `forge-ai/src/main/java/forge/ai/ability/EffectAi.java` (STOCK, identical to upstream `a8695ac23e2` before this
  round): the `AILogic$ Pump` branch of `checkApiLogic` sends an ability that doesn't target (`!sa.usesTargeting()`) to
  the new private `pumpDefinedCards` before it calls `CardUtil.getValidCardsToTarget`, which threw a
  NullPointerException with no target restrictions (Giant Koi). No log line.
- TFR test (stock package): `forge-gui-desktop/src/test/java/forge/ai/ability/EffectAiPumpUntargetedTest.java` (new).
- **On a merge:** upstream draft 0001 (`C:\CLAUDE\PROJECTS\TFR1\notes\r1037\upstream-pr\`) is this edit plus the
  test; if upstream merges it or fixes the branch its own way, take theirs. `EffectAiPumpUntargetedTest` failing with
  the NullPointerException means a merge lost the guard.

### Round 1035 (follow-up) - the block half off
- `forge-gui/res/ai/Default.ai` (STOCK profile): `TRICK_ALLOWANCE_ON_BLOCK=false` (with a two-line comment why);
  `TRICK_ALLOWANCE_ON_ATTACK=true` unchanged. The block-half code stays in `AiBlockController` and does nothing while
  the key is false. P17 moved out of `forge-gui/res/ai/tfr-puzzles/` to `C:\CLAUDE\PROJECTS\TFR1\notes\r1035\puzzles\`
  (it needs the block half); bring it back with the key.

### Round 1035 - the combat trick allowance on blocks and attacks (one upstream PR draft)
- `forge-ai/src/main/java/forge/ai/AiProps.java` (STOCK, identical to upstream `a8695ac23e2` before this round): two
  keys after `CHANCE_TO_HOLD_COMBAT_TRICKS_UNTIL_BLOCK`: `TRICK_ALLOWANCE_ON_BLOCK ("false")`,
  `TRICK_ALLOWANCE_ON_ATTACK ("false")`.
- `forge-ai/src/main/java/forge/ai/CombatTrickAllowance.java` (NEW, stock package): `of(Player)`, the assumed +N/+N,
  with a per-thread cache of numbers only (no game or card kept).
- `forge-ai/src/main/java/forge/ai/ComputerUtilCombat.java` (STOCK, already TFR-edited): `canDestroyAttacker` and
  `canDestroyBlocker` each gain an overload with `attackerTrick, blockerTrick` (added to that side's damage and
  damage-to-kill); the existing 6-argument versions call it with 0, 0, so no caller changes.
- `forge-ai/src/main/java/forge/ai/AiBlockController.java` (STOCK, already TFR-edited by rounds 1024 and 1034):
  `getSafeBlockers` also drops a blocker for which the new `diesToTrick` holds (`[TFR-AiFix] trick-block` log);
  `trickAllowance(Player)` (once per assignment, a map cleared at the start of `assignBlockers`); every
  `ComputerUtilCombat.lifeInDanger(ai, combat)` / `lifeInSeriousDanger(ai, combat)` call in the class (15) is now the
  private `inDanger(combat)` / `inSeriousDanger(combat)`, which pass `trickDamage(combat)` as the existing `payment`
  argument (0 with the flag off).
- `forge-ai/src/main/java/forge/ai/AiAttackController.java` (STOCK, already TFR-edited by round 1025): fields
  `trickAllowanceOf` / `trickAllowance` and `attackTrickAllowance()`; `SpellAbilityFactors.diesToBlockerTrick` and a
  check at the end of `calculate`'s per-blocker loop (`[TFR-AiFix] trick-attack` log).
- `forge-gui/res/ai/Default.ai` (STOCK profile, the first TFR edit to it): both keys `=true`, with comments, after
  `CHANCE_TO_HOLD_COMBAT_TRICKS_UNTIL_BLOCK`. **A key the jar doesn't know throws in `AiProfileUtil.loadProfile`**:
  keep the keys and `AiProps` in the same commit; `AiProfileKeysTest` (new, TFR) fails on a mismatch.
- TFR files (not stock): `forge-gui-desktop/src/test/java/forge/ai/AiProfileKeysTest.java` (new),
  `tfr/TfrAiPuzzleTest.java` (`has A|B`), puzzles P17, P17b, P18 (new), P15 (Expect widened).
- **On a merge:** upstream draft 0001 (`C:\CLAUDE\PROJECTS\TFR1\notes\r1035\upstream-pr\`) ships the flags off in
  Default.ai; if upstream merges it, take theirs, keep TFR's two `=true` lines, and drop the log calls. P17 or P18
  failing in `TfrAiPuzzleTest` means a merge lost the code or the profile lines.

### Round 1034 (follow-up) - Torment of Hailfire's AIMinX
- `forge-gui/res/cardsfolder/t/torment_of_hailfire.txt` (STOCK card script): one line, `SVar:AIMinX:3`, after
  `SVar:AIPreference`. Read only by round 1034's `RepeatAi.minRepeatX` (the AI waits for X >= 3). In upstream draft
  0001. **On a merge:** if upstream changes the card, keep the line; P19c failing in `TfrAiPuzzleTest` means it was lost.

### Round 1034 - MaxX repeat minimum X, the trade that saves a planeswalker, the trade-chance step (three upstream PR drafts); the fetch-life-guard rule
- `forge-ai/src/main/java/forge/ai/ability/RepeatAi.java` (STOCK, identical to upstream `a8695ac23e2` before this
  round): `canPlay`'s `MaxX` branch holds the spell while the most X it can pay is under `minRepeatX(sa)` (new package
  method: the host's `AIMinX` SVar, else 2), logging `[TFR-AiFix] repeat-min-x`. `MaxXAtOppEOT` (Helm of Obedience) is
  unchanged. Upstream draft 0001 without the log.
- `forge-ai/src/main/java/forge/ai/AiBlockController.java` (STOCK, already TFR-edited by round 1024):
  - `wouldLikeToRandomlyTrade`'s return: the power gate and the creature-count gate are one `boardGates` boolean, and
    `wantToSavePlaneswalker` passes it (`(boardGates || wantToSavePlaneswalker)`); a `[TFR-AiFix] pw-trade` log when the
    planeswalker roll is what let the trade through (draft 0002 without the log).
  - The trade chance is the new `public static randomTradeChance(min, max, startingLife, life)`, with a float step
    (draft 0003). `forge-gui-desktop/src/test/java/forge/ai/AiBlockControllerTradeChanceTest.java` (new, TFR) tests it.
- `forge-ai/src/main/java/forge/ai/ability/ChangeZoneAi.java` (STOCK): **a TFR rule hook, temporary**: in
  `willPayCosts`' hidden branch, after `checkLifeCost`, `if (!forge.ai.tfr.TfrAiRules.allowLifeFetch(payer, cost,
  source, sa)) return false;` (rule `fetch-life-guard`). It is the fourth rule hook (round 1018's three, round 1019's
  one): re-apply it on a merge; delete it with the rule when P20 says RETIRE?.
- TFR files (not stock): `forge-ai/src/main/java/forge/ai/tfr/FetchLifeGuard.java` (new), `TfrAiRules.java`
  (`allowLifeFetch`, `firedOnce`, the rule id), `forge-gui/res/ai/tfr-rules.json` (the rule entry), puzzles P19, P19b,
  P19c (follow-up), P20, P21.
- **On a merge:** if upstream merges a draft, take theirs and drop ours. P19 (0001) and P21 (0002) failing in
  `TfrAiPuzzleTest`, or `AiBlockControllerTradeChanceTest` failing (0003), is the signal that a merge lost one.

### Round 1031 - the engine to the 11.13 daily (upstream `a8695ac23e2`, Forge 2.0.17-SNAPSHOT)
- The version is now **2.0.17-SNAPSHOT** (upstream tagged `forge-2.0.16` in the range): the jar is
  `forge-gui-mobile-dev-2.0.17-SNAPSHOT-jar-with-dependencies.jar`; a target folder still holding the 2.0.16 jar fails
  the packager's one-jar check until `clean`.
- `forge-ai/src/main/java/forge/ai/AiController.java` (STOCK): upstream's #12857 `LegalityGuard.etbWithoutTarget` veto
  sits just before round 1018's temporary `etb-drawback-allow` line; both kept, ours unchanged.
- `forge-ai/src/main/java/forge/ai/ability/PermanentCreatureAi.java`, `TokenAi.java` (STOCK): upstream's #12857 hunks (a
  temporary attacker against a protected opponent; The Underworld Cookbook's `DiscardFattyForReanimation`) beside round
  1025's; both kept.
- `forge-gui-mobile/src/forge/adventure/data/AdventureEventData.java` (STOCK): upstream #12782 builds each sealed
  opponent's deck the first time it is faced (`generateOpponentDeck`). Round 387's `CommanderCards.cleanPack` moved into
  it, and round 972's seeded opening with it: `openingRandom("sealed opponent N")` (the seat's index), set and restored
  around the build.
- `forge-gui-mobile/src/forge/adventure/util/AdventureEventController.java` (STOCK): upstream #12807 split
  `createEvent(long seed)` out for its paid reroll; TFR's body is the private `createEvent(seed, playerTown, pointID)`
  (round 954's Inn town), the public `createEvent(long)` passes `false, null`.
- `forge-gui-mobile/src/forge/adventure/scene/DuelScene.java` (STOCK), #12823 (global/biome effect layers) and #12836
  (run modifiers):
  - `setDungeonEffect` is gone: `setEffectLayers(biome, dungeon, ignoreGlobal)`, reset in `initDuels`. Callers:
    `MapStage`, `WorldStage` (overworld), `ArenaScene`, `EventScene`; TFR's other `initDuels` callers get no layers.
  - The enemy's own `effect` keeps round 156's gate: `!aiControlsPlayerSide && (eventData == null || allowsBlessings)`.
    Round 375's legend effect sits before upstream's global/modifier layers.
  - `modifierLosses` also skips a draw and a spectated duel (`drawn || aiControlsPlayerSide`).
  - The sealed branches test `eventData != null` (TFR has no `arenaBattleChallenge`, round 125).
- `forge-gui-mobile/src/forge/adventure/scene/NewGameScene.java` (STOCK): upstream's `modifiersButton` code runs only when
  `ui.findActor("modifiers")` is not null - the plane's own `ui/new_game*.json` has no Modifiers button.
- `forge-gui-mobile/src/forge/adventure/scene/PlayerStatisticScene.java` (STOCK): upstream's "Active effects" text
  (`appendEffect`) replaces the blessing text, with round 903's `size` prefix; round 879's
  `Doppelganger.headBlessing(label, player, size, body)` now takes that text; round 496's Ascendance box unchanged.
- `forge-gui-mobile/src/forge/adventure/world/WorldSave.java` (STOCK): upstream #12822's `backupOnVersionChange` keys a
  plane with `modVersion` on `"TFR <modVersion> engine <engineBuildVersion>"` instead of the jar's `build.txt` (the build
  time); `[TFR-Backup]` lines.
- `forge-gui-mobile/src/forge/adventure/data/ConfigData.java`, `EnemyData.java` (STOCK): upstream's new fields beside ours;
  `EnemyData`'s and `EffectData`'s pinned UIDs unchanged. `MapStage`, `ConsoleCommandInterpreter`: both sides kept.
  `WorldStage`: upstream's `biomePosition` taken, the `cachedSave*` lists still left out (round 290).
- `forge-gui/res/adventure/The Forsaken Realms/config.json`: `engineBuildVersion` `2.0.17-SNAPSHOT-11.13`.
- Merged clean beside our edits: `PhaseHandler` (round 1028's `LoopBreaker.onTurnBegan`, apart from #12785's priority
  change), `GamePlayerUtil` (untouched), `MyRandom` (#11285: per thread, inheritable), `AdventurePlayer` (modifiers
  saved under new keys), `EventScene`, `RewardScene`, `GameHUD`, `GameStage`, `ArenaScene`, `Forge.java`.

### Round 1030 - Mirror Gear (util/MirrorGear); an event enemy item's opponent part reaches the player
- `forge-gui-mobile/src/forge/adventure/scene/DuelScene.java` (STOCK): in the seat loop's enemy-equipment block (Inn and
  Arena events), an item's `effect.opponent` now goes to a new `onPlayerEffects` list instead of `playerEffects` (which
  `addEffects(humanPlayer, playerEffects)` had already applied, so it was lost; a `null` effect is skipped). After
  `addEffects(aiPlayer, equipmentEffects)`, the Mirror Gear block adds a Master or Archmage seat's copied items
  (`MirrorGear.forSeat`) and then applies `onPlayerEffects` to `humanPlayer`. `StreakBounty.scoreSeat` takes the seat's
  `mirrorCopies` as a sixth argument. On a merge: if upstream fixes the opponent part its own way, take theirs and keep
  the Mirror Gear block after it.
- `forge-gui-mobile/src/forge/adventure/world/World.java` (STOCK, already TFR-edited): fields `mirrorGear`,
  `mirrorGearNoticeShown` with getters/setters after `setWarIntroOldSave`; `load` reads both after round 1005's
  `warIntroOldSave` (absent = false); `save` stores both after `WarIntro.KEY`; `generateNew` sets `mirrorGear` from
  `MirrorGear.takePendingNewGame(mirrorGear)` and clears the notice flag, after `warIntroOldSave = false`.
- `forge-gui-mobile/src/forge/adventure/scene/NewGameScene.java` (STOCK): the constructor ends with
  `addMirrorGearBox()` after round 993's `addTooltipsButton()`; new `addMirrorGearBox`, `MirrorGearTip`,
  `shownDifficultyName`, `refreshMirrorGearBox`, `mirrorGearChosen`; `openAdvanced`'s callback refreshes the box when the
  level changed; `start()` and `enter()`'s `createNewAdventureMap` branch call `MirrorGear.setPendingNewGame` before
  `WorldSave.generateNewWorld`.
- TFR-only: `util/MirrorGear.java` (new), `util/StreakBounty.java`, `util/TfrPlates.java`,
  `config tables/mirror_gear.json` (new), `config tables/tips.json`, `test/forge/adventure/util/MirrorGearTest.java` (new).

### Round 1027 - the deck editor's refreshes fold into one per frame (logs-1113 P3-28)
- `forge-gui-mobile/src/forge/adventure/player/AdventurePlayer.java` (STOCK): `refreshEditor()` calls the new
  `requestEditorRefresh()` (one `Gdx.app.postRunnable` per frame, `[TFR-EditorRefresh]`) instead of
  `DeckEditScene.getInstance(null).getScreen()).refresh()`; the static hooks `editorRefreshPoster` /
  `editorRefreshTarget` for the test.
- `forge-gui-mobile/src/forge/adventure/scene/DeckEditScene.java` (STOCK): new `public static existingEditor()` (the built
  editor or null, no side effect).
- `forge-gui-mobile/src/forge/adventure/scene/AdventureDeckEditor.java` (STOCK): `refresh()`'s background body runs in
  `synchronized (refreshLock)`, one refresh at a time.
- **On a merge:** if upstream reworks `refresh()` or `refreshEditor()`, keep one refresh per frame from `addReward`'s
  per-card calls and the TFR sale; `EditorRefreshCoalesceTest` covers the folding.

### Round 1025 - this-turn-only attackers, Flat MC discovery, landfall land drop, fight targets (three upstream PR drafts); the finisher-pump-hold rule
- `forge-ai/src/main/java/forge/ai/ComputerUtilCard.java` (STOCK): new public `leavesPlayAtEndStep`,
  `leavesPlayThisTurn`, `isThisTurnOnlyAttackerPlay`, `thisTurnOnlyAttackerAttacks` (with the per-thread cache
  `THIS_TURN_ATTACKS`). Upstream draft 0001 carries all but the cache.
- `forge-ai/src/main/java/forge/ai/ability/PermanentCreatureAi.java` (STOCK): `checkPhaseRestrictions` uses
  `leavesPlayThisTurn` in the Ball Lightning check, and adds the "only if it attacks" check (draft 0001).
- `forge-ai/src/main/java/forge/ai/ability/TokenAi.java` (STOCK): `checkPhaseRestrictions` and `checkApiLogic` call the
  new private `isOwnTurnTemporaryToken` (draft 0001).
- `forge-ai/src/main/java/forge/ai/AiAttackController.java` (STOCK, identical to upstream `7d0acc8aa92` before this
  round): one condition in the `EndOfTurnLeavePlay` forced attack (draft 0001).
- `forge-ai/src/main/java/forge/ai/AiController.java` (STOCK): `isSafeToHoldLandDropForMain2` reads landfall spells in
  hand (draft 0003); `isLegalDiscovery` refuses a turned-down this-turn-only attacker (TFR only: upstream's
  discovery is the same code, so draft 0001 could carry it too).
- `forge-ai/src/main/java/forge/ai/ability/FightAi.java` (STOCK): best-first targets in two loops and the private
  `noteTargetSwitch` log (draft 0002 without the log).
- Every TFR fix logs through `forge.ai.tfr.TfrAiRules.stockFix` (`[TFR-AiFix]`); upstream drafts drop those calls.
- TFR files (not stock): `forge-ai/src/main/java/forge/ai/tfr/FinisherPumpHold.java` (new), `TfrAiRules.java`
  (`stockFix`, `holdFinisherPump`, the rule id), `TfrPlayerControllerAi.java` (the hook), `forge-gui/res/ai/tfr-rules.json`
  (the rule entry), `forge-gui-desktop/src/test/java/forge/ai/tfr/TfrAiPuzzleTest.java` (`aiplayed`), 10 puzzles.
- **On a merge:** if upstream merges a draft, take theirs and drop ours; P13/P13c/P14 (0001), P16 (0002) and P15b (0003)
  failing in `TfrAiPuzzleTest` is the signal that a merge lost one. `finisher-pump-hold` is a TFR rule: RETIRE? on P15
  means upstream's pump AI keeps the finisher.

### Round 1028 - the no-progress draw's per-turn snapshot
- `forge-game/src/main/java/forge/game/phase/PhaseHandler.java` (STOCK): one line in `advanceToNextPhase`'s turn change, right
  after `game.fireEvent(new GameEventTurnBegan(...))`: `forge.game.LoopBreaker.onTurnBegan(game)`, marked `TFR round
  1028`. On a merge: keep it next to wherever upstream fires `GameEventTurnBegan`, once per turn.
- `forge-game/src/main/java/forge/game/LoopBreaker.java` (TFR file): `onTurnBegan`, `snapshot`, `progress`,
  `powerSlack`, `noProgressDraw`, `NO_PROGRESS_TURNS`, and `State.history`/`noProgressDraw`. `loopSeen` keeps its loop
  test first, then runs the no-progress test.
- `forge-gui-mobile/src/forge/adventure/scene/DuelScene.java`: the field `drawNoProgress`, set in `GameEnd`; the draw
  notice reads tips.json `draw.noProgress` for it, and a loop draw's text is unchanged.
- `forge-gui-desktop/src/test/java/forge/game/LoopBreakerTest.java`: 15 tests added.

### Round 1024 - team pumps in combat prediction; can't-block-alone blockers (both upstream PR drafts)
- `forge-ai/src/main/java/forge/ai/ComputerUtilCombat.java` (STOCK): new public `predictTeamPumpOfAttacker(attacker,
  combat, power)`, called at the end of the 5-arg `predictPowerBonusOfAttacker` and `predictToughnessBonusOfAttacker`
  (inside their `withoutAbilities == false` branch); its `canPayCost` goes through the private `canPayTeamPump` (a
  per-thread `ThreadLocal<long[]>` cache, `PAY_CACHE`); `import forge.game.cost.Cost`. It reads the bonus through TFR's
  `predictPumpAmount` (round 800); the upstream draft uses `AbilityUtils.calculateAmount` instead. On a merge: keep the
  two calls at the end of whatever upstream's methods become. If upstream merges PR 0001, take theirs and drop ours.
- `forge-ai/src/main/java/forge/ai/AiBlockController.java` (STOCK, identical to upstream `7d0acc8aa92` before this
  round): `getPossibleBlockers` lets a can't-block-alone creature be a solo candidate once `hasOtherBlocker`; the end
  of `assignBlockers` runs the stranding guard (`hasCantBlockAloneBlocker`, `removeLoneBlockers`); the end of
  `removeIllegalBlocks` drops stranded lone blockers. If upstream merges PR 0002, take theirs.
- Puzzles `forge-gui/res/ai/tfr-puzzles/P10_boast_free_block.pzl`, `P10b_team_pump_lethal.pzl`,
  `P11_reinforce_tapped_out.pzl`, `P12_flunkies_chump_block.pzl`, `P12b_flunkies_partner_taxed.pzl` (plain regression
  puzzles: they pass with the rules on and off).
- New test (follow-up) `forge-gui-desktop/src/test/java/forge/ai/TeamPumpPredictionTest.java`: the cache's guard
  (tapped lands, floating mana, a `GameCopier` copy). It calls `predictTeamPumpOfAttacker`, `GameCopier.makeCopy`,
  `Card.setTapped`, `ManaPool.addMana`/`resetPool`. If upstream merges PR 0001 without the cache, keep the test: it
  still holds.
- **Retire:** none of these is a TFR rule. If an upstream merge removes either change, P10/P10b or P12/P12b fail in
  `TfrAiPuzzleTest`, which is the signal.

### Round 1022 - karoo lands played on nonbasic lands; ChangeText sub-abilities no longer veto their spell (New Blood)
- 11 card scripts in `forge-gui/res/cardsfolder` (STOCK data), one line each, `SVar:NeedsToPlay`:
  `Land.Basic+YouCtrl` -> `Land.YouCtrl+!namedAzorius Chancery+!namedBoros Garrison+!namedDimir Aqueduct+!namedGolgari
  Rot Farm+!namedGruul Turf+!namedGuildless Commons+!namedIzzet Boilerworks+!namedOrzhov Basilica+!namedRakdos
  Carnarium+!namedSelesnya Sanctuary+!namedSimic Growth Chamber` (one line in the file). Files:
  `a/azorius_chancery.txt`, `b/boros_garrison.txt`, `d/dimir_aqueduct.txt`, `g/golgari_rot_farm.txt`,
  `g/gruul_turf.txt`, `g/guildless_commons.txt`, `i/izzet_boilerworks.txt`, `o/orzhov_basilica.txt`,
  `r/rakdos_carnarium.txt`, `s/selesnya_sanctuary.txt`, `s/simic_growth_chamber.txt`. Before, the AI played a karoo
  only while it controlled a basic land. Extraplanar Lens carries the same old line and is untouched (not a karoo).
  Puzzles P7, P7b, P7c.
- `forge-ai/src/main/java/forge/ai/SpellApiToAi.java` (STOCK): one map line, `.put(ApiType.ChangeText,
  DrawbackOnlyAi.class)` (after `ChangeTargets`). Before it ChangeText fell back to `CannotPlayAi`, whose `chkDrawback`
  vetoed any spell carrying it as a sub-ability (New Blood).
- New `forge-ai/src/main/java/forge/ai/ability/DrawbackOnlyAi.java` (stock-style, no TFR log line): a `CannotPlayAi`
  whose `chkDrawback` says yes. Puzzle P8.
- Upstream drafts: `C:\CLAUDE\PROJECTS\TFR1\notes\r1022\upstream-pr\` (README, two patches). The user posts them.
- **At a merge:** if upstream changes a karoo's `NeedsToPlay` line, take theirs when it still allows a nonbasic land
  and still refuses a karoo-only board (P7 and P7c pass); else keep ours. If upstream maps ChangeText itself, take
  theirs and delete `DrawbackOnlyAi` when P8 passes. All three puzzles are plain regression puzzles (no rule behind
  them), so a failure with the rules off is a regression too.

### Round 1021 - rule pressure-attack (no stock line)
No stock file changes. New files, listed so a merge round knows they exist:
- `forge-ai/src/main/java/forge/ai/tfr/PressureAttack.java` (rule `pressure-attack`). `TfrAiRules.reviewAttack` calls it
  after `AlphaStrikeCount`, from the seat's `declareAttackers` override.
  - It reads `CombatUtil.canAttack`/`canBlock`, `ComputerUtilCombat.damageIfUnblocked`, keywords
    (`LIFELINK`, `VIGILANCE`, `INFECT`, `TOXIC`, `POISONOUS`, `DEFENDER`) and `AlphaStrikeCount.combatTrigger`.
  - It sets attackers with `Combat.addAttacker` and checks them with `CombatUtil.validateAttackers`.
  - A signature change there breaks this package's compile, which is the signal.
- Puzzles `forge-gui/res/ai/tfr-puzzles/P6_eldrazi_pressure.pzl` and `P6b_lifelink_stall_hold.pzl`.
- **Retire:** when P6 attacks at off, lite and max with the rules off, `TfrAiPuzzleTest` reports "RETIRE?". Then
  delete the class, its `KNOWN` id, its `reviewAttack` call and its entry in `tfr-rules.json`.

### Round 1023 - the agent bridge's manual seat (Claude plays the player's side, dev tooling)
- `forge-gui-mobile/src/forge/adventure/scene/DuelScene.java` (STOCK): the auto-battle arm of the player seat's
  `LobbyPlayer` line wraps `GamePlayerUtil.createAiPlayer(...)` in `forge.adventure.agent.AgentBridge.pilotSeat(...,
  aiControlsPlayerSide)` (marked `round 1023`). It returns the AI seat unchanged unless the agent bridge runs with
  `duelmode mode=manual`, so release builds, Android and normal play are untouched. On a merge: keep the wrap on
  whatever line upstream builds the player's `LobbyPlayer`.
- New TFR files in `forge-gui-mobile/src/forge/adventure/agent/`: `ManualSeat.java` (the bridge/game-thread handoff,
  the stops, `[TFR-ManualSeat]` lines), `ManualSeatController.java` (extends `forge.ai.PlayerControllerAi`: it
  overrides `chooseSpellAbilityToPlay`, `playChosenSpellAbility`, `declareAttackers`, `declareBlockers`,
  `orderBlockers`/`orderAttackers`, `mulliganKeepHand`, `tuckCardsViaMulligan`, the discard, sacrifice, scry,
  choice, confirm and number methods, `chooseCardsForEffectMultiple` (follow-up), `chooseModeForAbility` and
  `chooseOptionalCosts`), and `DuelView.java` (the
  state read; it uses `ComputerUtilAbility`, `ComputerUtilCost`, `CardUtil.getValidCardsToTarget`,
  `CharmEffect.makePossibleOptions`). **On a merge:** a signature change in any of those `PlayerController` methods
  fails this package's compile, which is the signal; fix the override, nothing else depends on it.

### Round 1020 - every AI timeout counted for the [TFR-Duel] line
- `forge-ai/src/main/java/forge/ai/AiController.java` (STOCK): one line at the top of round 924's `noteLiteTimeout()`,
  `LiteTurnCap.noteTimeout(game.isSimulationCopy())` (marked `TFR round 1020`). It counts every real-game priority
  timeout on any platform. The lite cap below it is unchanged. It is inside a TFR-only method, so it adds no new merge
  site beyond round 924's four.
- `forge-ai/src/main/java/forge/ai/LiteTurnCap.java` (TFR file, round 924): a `TIMEOUTS` counter, `noteTimeout` and
  `takeDuelTimeouts()`, read once per duel by `SessionLog.onDuelEnd` for `aiTimeouts=`.
- `forge-gui-mobile/.../adventure/util/SessionLog.java` (TFR file): the `[TFR-Duel]` line's new end fields. It reads
  `TfrAiRules.version()` (read only).

### Round 1019 - rule mc-attack-cut-guard: one more AiController line (Flat Monte Carlo's attack choice)
One stock line, temporary like round 1018's; everything else is in `forge.ai.tfr` and the res files.
- `forge-ai/src/main/java/forge/ai/AiController.java` (STOCK, **TEMPORARY**): in `refineAttackWithFlatMonteCarlo`, the
  line `if (!changed) {` becomes `if (!changed || forge.ai.tfr.TfrAiRules.keepHeuristicAttack(player, before, result)) {`
  (marked `TFR round 1019`). At that point `before` holds the heuristic's attack, still in the combat, and `result` is
  Flat Monte Carlo's choice; returning there keeps the heuristic's attack. `FlatMonteCarloStats` still counts the
  decision as changed (it measures Flat Monte Carlo, not TFR). Why a stock line: `FlatMonteCarloPicker.Result` does not
  keep the heuristic's attack, and the seat only sees the combat after Flat Monte Carlo replaced it. Rule
  `mc-attack-cut-guard`: keep the heuristic's attack when Flat Monte Carlo cuts it to no attack, unless the defender
  has a combat trigger or the swing back could be lethal. Our upstream PR draft
  (`C:\CLAUDE\PROJECTS\TFR1\notes\r1019\upstream-pr\`) is narrower (one-sample cuts with a small gap); **when P3b
  attacks at lite and max with the rules off, `TfrAiPuzzleTest` reports "RETIRE?": delete the rule, this line and this
  entry.** On a merge before then: keep the clause on whatever line returns early when Flat Monte Carlo did not change
  the attack; the heuristic's attack must still be in `combat` and in a `Map<Card, GameEntity>` there. If upstream
  renames `refineAttackWithFlatMonteCarlo` or stops passing the heuristic attack through `combat`, re-find the point
  where the rollouts' attack replaces it.

New files: `forge-ai/src/main/java/forge/ai/tfr/McAttackCutGuard.java`; puzzle
`forge-gui/res/ai/tfr-puzzles/P5_crack_back_hold.pzl`. `TfrAiPuzzleTest` gains `Expect:aiattackers>=N|<=N`.

### Round 1018 - the TFR AI rules (forge.ai.tfr): a seat that reviews Forge's AI decisions, two rules, the merge protocol
Three stock lines, one temporary. Everything else is new files.
- `forge-gui/src/main/java/forge/player/GamePlayerUtil.java` (STOCK): `createAiPlayer(name, avatar, sleeve, options,
  profile)` makes its `LobbyPlayerAi` with `forge.ai.tfr.TfrAiRules.newLobbyPlayer(name, options,
  ForgeConstants.AI_PROFILE_DIR)` instead of `new LobbyPlayerAi(name, options)`. That re-reads `res/ai/tfr-rules.json`
  when it changed and returns a `TfrLobbyPlayerAi` (a `LobbyPlayerAi` whose controller is a `TfrPlayerControllerAi
  extends PlayerControllerAi`). Every AI seat goes through here: adventure duels, roaming-guard duels
  (`DeckTesterSimulator`), the deck tester, desktop modes, the benches and TFR 2's harness. On a merge: keep the one call
  whatever upstream does around it; if upstream adds fields to the lobby player, `TfrLobbyPlayerAi` inherits them.
- `forge-ai/src/main/java/forge/ai/AiController.java` (STOCK, **TEMPORARY**): in `saSideEffects`, the
  `checkETBEffects` veto line gains `&& !forge.ai.tfr.TfrAiRules.allowEtbDrawback(player, card, sa)` (marked `TFR round
  1018`). Rule `etb-drawback-allow`: a spell vetoed with `BadEtbEffects` is played out in a `GameSimulator` copy and
  allowed when the position scores better. Our upstream PR draft (`C:\CLAUDE\PROJECTS\TFR1\notes\r1018\upstream-pr\`)
  makes the same fix in upstream; **when upstream has it, P1 and P2 report "RETIRE?" in `TfrAiPuzzleTest`: delete the
  rule, this line and this entry.** On a merge before then: keep the clause on whatever line upstream vetoes
  `BadEtbEffects` from `checkETBEffects`. `AiController` is upstream's fastest-moving AI file (round 924's four sites
  are here too).
- `forge-gui-mobile/src/forge/adventure/scene/DuelScene.java` (STOCK): one static-init line after the class's existing
  static block, `TfrAiRules.setDifficultySource(() -> Current.player().getDifficulty().name)`, so the rules read the
  loaded save's difficulty live (guard duels included). On a merge: keep it as its own line.

New files (no merge conflicts possible; listed so a merge round knows they exist):
- `forge-ai/src/main/java/forge/ai/tfr/`: `TfrAiRules` (the file, difficulty, switches, log, fire counts),
  `TfrLobbyPlayerAi`, `TfrPlayerControllerAi`, `EtbDrawbackAllow`, `AlphaStrikeCount`, `TfrJson`. They override
  `LobbyPlayerAi.createIngamePlayer` / `createMindSlaveController` and `PlayerControllerAi.chooseSpellAbilityToPlay` /
  `declareAttackers`: **a merge that changes those signatures breaks the build here, not silently.**
- `forge-gui/res/ai/tfr-rules.json` (the rules, switchable without a build; `params.shadow` makes a rule log what it
  would change and change nothing) and `forge-gui/res/ai/tfr-puzzles/*.pzl` (the proof, Forge's `[state]` puzzle format,
  plus `Turns:`, `Expect:` and `RulesOff:` lines).
- `forge-gui-desktop/src/test/java/forge/ai/tfr/TfrAiPuzzleTest.java`.

#### The AI rules merge protocol (every engine merge, TFR 1 and TFR 2)
1. Merge as usual. The stock lines are the only conflict points (round 1018's three, round 1019's one in
   `AiController.refineAttackWithFlatMonteCarlo`, round 1034's one in `ChangeZoneAi.willPayCosts`, round 1070's one in
   `TargetOnlyAi.generic` and one in `DestroyAllAi.chkDrawback`); re-apply them on top of upstream.
2. Run `TfrAiPuzzleTest` (`mvn -pl forge-gui-desktop -am test -Dtest=TfrAiPuzzleTest
   -Dsurefire.failIfNoSpecifiedTests=false`, under a minute: every puzzle with the rules on and off, 3 runs, at `off`, `lite` and `max`). The table goes to
   `forge-gui-desktop/target/tfr-ai-puzzles.txt`.
3. Read the verdicts. "RULES ON FAILS": upstream changed something a rule relies on; fix the rule before packaging.
   "RETIRE?": a puzzle that needed the rule now passes with the rules off; upstream fixed it, so delete the rule (its
   class, its entry in `tfr-rules.json`, its `KNOWN` id, its stock line if any) in the merge round, or say in the merge
   report why it stays. "RULES OFF FAILS (expected pass)": a control puzzle broke upstream; tell the user (the
   engine-merge conflict rule).
4. Say in the merge round's changelog entry which rules are still live, which are in shadow, and why.
- **TFR 2** takes the layer at its next merge of TFR 1 and follows the same protocol. Its benches already seat AIs
  through `GamePlayerUtil.createAiPlayer`, so they get the rules seat with no change; they run as difficulty `Other`
  unless the bench forces `-Dtfr.airules=on|off`.

### Round 1017 - enemy decks lose the cards the AI can't play; [TFR-DeckGen] flagged: log line
- `forge-gui-mobile/src/forge/adventure/data/EnemyData.java` (STOCK, already TFR-edited): `generateDeck`'s two `.dck` returns (randomizeDeck and the numbered deck) are wrapped in a new private `logFlagged(Deck)`, which prints `[TFR-DeckGen] flagged: <enemy> (<copies>): ...` for flagged non-land cards (`CardAiHints.isRemovedFromAiDecks`) and returns the deck unchanged. On a merge: keep the wrap around whatever upstream returns there.
- Round 1017 (follow-up), same file: `logFlagged` prints once per enemy name per run (static `LOGGED_FLAGGED` set) and tags the key cards round 1017 kept (`KEPT_KEY_CARDS`) with "(kept)". TFR-only lines; nothing upstream to keep.

### Round 1016 - the VS screen's names and records in the clean font (TfrFonts.vsFont)
- `forge-gui-mobile/src/forge/screens/TransitionScreen.java` (STOCK, already TFR-edited): in `drawBackground`'s VS
  branch, after `BitmapFont font = Controls.getBitmapFont("default", ...)`, `font` becomes `TfrFonts.vsFont(font)` when
  that is not null (the clean font at the scale that puts its line on LanaPixel's); before the stock
  `Controls.getBitmapFont("default")` reset, `TfrFonts.vsUnscaled()` when it was used. Pixel mode draws as stock. On a
  merge: keep the swap right after the font is made, before any measuring.

### Round 1014 - Kiora's Boss Effect picture
- `forge-gui/res/adventure/common/custom_card_pics/Kiora's Boss Effect.fullborder.jpg` (STOCK, upstream typo): "your and
  step" repainted to "your end step" on the card face. At the next engine merge, take upstream's picture only if theirs
  reads "end step"; otherwise keep ours.

### Round 1013 - Kiora's Boss Effect text (logs-1111b P3-24), the second-copy warning (P3-26)
- `forge-gui/res/adventure/common/custom_cards/kioras_boss_effect.txt` (STOCK, upstream #10158): UPSTREAM TYPO, fixed in
  our copy. Line 10 (`TriggerDescription$`) and line 17 (`Oracle:`) said "your and step"; both now "your end step", and
  the Oracle's "create  a 1/1" has one space. The trigger's other fields are unchanged. Still wrong on upstream master
  on 2026-11-11: **at the next engine merge, take upstream's version once they have fixed it** (if theirs reads "end
  step", drop ours). The picture `custom_card_pics/Kiora's Boss Effect.fullborder.jpg` is the Art thread's round 1014.
- `forge-gui-mobile/src/forge/adventure/scene/StartScene.java` (STOCK, already TFR-edited): `enter()`'s
  `askOrShareLogs()` call becomes `if (SecondCopy.takeWarning()) warnSecondCopy(); else askOrShareLogs();`, plus the new
  private `warnSecondCopy()` (a `createGenericDialog` with Quit / Play anyway, `DialogFit.fitToStage` after show). On a
  conflict in `enter()`, keep upstream's body and re-add that if/else where the log question is asked.
- New mod files, no upstream counterpart: `forge-gui-mobile/src/forge/adventure/util/SecondCopy.java`,
  `forge-gui-mobile/test/forge/adventure/util/SecondCopyTest.java` (`util/LastExit.java` is TFR's own, round 948).

### Round 1012 - the avatar's Full Control menu on the GL thread (logs-1111 P3-22), release-check timeouts (P3-23)
- `forge-gui-mobile/src/forge/screens/match/MatchController.java` (STOCK, already TFR-edited by round 1004):
  `showFullControl` keeps its AI check and its flag read; the `FPopupMenu` construction and `menu.show(...)` are wrapped
  whole in `FThreads.invokeInEdtLater(() -> { ... })`, starting with a null check on `getView()` /
  `getPlayerPanel(selected)`, plus a comment. On a merge: re-apply upstream's new menu body inside the wrapper. Upstream
  has the same bug (worth offering).
- `forge-gui-android/src/forge/app/GitLogs.java` (STOCK): new package-private `openFeed(url, timeoutMs)`
  (`HttpURLConnection`, connect and read timeouts) and `describe(e, ms)`; `getLatest` and `getLatestReleaseTag` open
  their feed through `openFeed(..., 5000)` instead of `URL.openStream()`; `getLatestReleaseTag` prints a `[TFR-Update]
  release check:` line (ok/timed out/failed, with ms). Parsing unchanged.
- `forge-gui-mobile/src/forge/assets/AssetsDownloader.java` (STOCK, already TFR-edited): one `[TFR-Update] release
  check: asking GitHub` line before `getReleaseTag`. Nothing else changed.

### Round 1011 - long names fit the VS screen (util/VsNameFit)
- `forge-gui-mobile/src/forge/screens/TransitionScreen.java` (STOCK, already TFR-edited): in `drawBackground`'s VS
  branch, the landscape and portrait name draws (`layout.setText` + `g.drawText` of `playerAvatarName` and
  `enemyDisplayName`) are replaced by `VsNameFit.fit(...)` + `.draw(...)`, and both landscape record lines subtract
  `recordDrop` (the extra height of a two-line name). One import. A name that fits draws exactly as stock. On a merge:
  if upstream reworks the VS layout, keep its positions and re-apply the fit around its name draws.
- New file: `forge-gui-mobile/src/forge/adventure/util/VsNameFit.java`.

### Round 1008 - the Android update waits on return from the installer instead of exiting (logs-1110b P3-21)
- `forge-gui-mobile/src/forge/assets/AssetsDownloader.java` (STOCK, already TFR-edited): in `checkForUpdates`, the
  stock `openFile(installer)` + `Forge.isMobileAdventureMode = Forge.advStartup` + `Forge.exitAnimation(false)` +
  `return` after a downloaded APK is replaced by a call to the new private `waitOutInstaller(apk, installed, offered)`,
  and the "Update Failed" `switch` became a plain call (same dialog, one more sentence) in an `else`. On Keep Playing the
  method returns and the code falls through to the Android asset check, the same path as Update Later. The update
  prompt gains one sentence on Android (`KEEP_ON_SCREEN`). New package-private helpers and constants for the unit test
  (`installerReturnOptions`, `installerReturnAction`, `installerReturnMessage`, `InstallerReturn`, the four strings),
  the `installerHandOffAt` field and the public `onAppResumed()` hook. On a merge: if upstream changes the APK hand-off
  block, keep `waitOutInstaller` in place of its exit.
- `forge-gui-mobile/src/forge/Forge.java` (STOCK): `resume()` calls `forge.assets.AssetsDownloader.onAppResumed()` as its
  last line (one `[TFR-Update]` line when the game comes back while the installer has the APK; nothing otherwise).
- New test: `forge-gui-mobile/test/forge/assets/AssetsDownloaderInstallerReturnTest.java`.

### Round 1007 - pixel icons on the dialog buttons (util/TfrButtonIcons)
- `forge-gui-mobile/src/forge/toolbox/FButton.java` (STOCK, already TFR-edited):
  - **Fields:** new `icon`, `iconSize` and `iconGap` after `cornerFitFont`.
  - **New methods:** `setIcon(TextureRegion, size, gap)` and the private `iconRoom()`, both after `setFont`.
  - **`getCornerFitWidth`:** returns minWidth early only for an empty label. A one-word label returns minWidth when it
    has no icon, else its width plus the icon. The fit width adds `iconRoom()`.
  - **`getAutoSizeBounds`:** the width adds `iconRoom()`.
  - **`draw()`:** right after the corner label split, when an icon is set, it draws the icon left of the text and moves
    the text box beside it. A `{...}` symbol is measured as one line-height square.

  All of it is inert when no icon is set. On a merge, re-apply the block in `draw()` just before the final `drawText`
  calls; the frosted path is untouched (Frost is off in adventure mode).
- `forge-gui-mobile/src/forge/toolbox/FDialog.java` (STOCK, already TFR-edited): new public
  `setButtonIcon(index, TextureRegion, size, gap)` after `setButtonEnabled`, delegating to `getButton(index).setIcon`.
- `forge-gui-mobile/src/forge/adventure/scene/DuelScene.java` (STOCK): `showAnteCardPopup` calls
  `TfrButtonIcons.anteRow(popup, title, buttons)` just before `FThreads.invokeInEdtNowOrLater(popup::show)`.
- `forge-gui-mobile/src/forge/adventure/util/MapDialog.java` (STOCK): the option loop calls
  `TfrButtonIcons.decorate("a map dialog", B, name, WIDTH - 18)` after `setWrap(true)`; the pinned last option does the
  same after its `setWrap(true)`.
- `forge-gui-mobile/src/forge/adventure/stage/WorldStage.java` (STOCK): one-line swaps, each
  `Controls.newTextButton(...)` wrapped in `TfrButtonIcons.decorate(where, button, label)` or followed by a
  `decorate` call:
  - the bonfire kit's Rebuild;
  - `showEntryBarredDialog` (Attack, Leave);
  - `showCastleLockedDialog` (Leave);
  - `showCapitalTollDialog` (Pay, Attack (two Archmages), the cooldown button, Leave);
  - `showLegendaryWarningDialog` (Enter, Turn Back).
- New TFR-only: `util/TfrButtonIcons.java`, `sprites/button_icons.atlas/png`, `dev-tools/item_icons/pack_button_icons.py`
  and its cells. TFR-only edits: `TownRestoration` (the Job Board's buttons), `EconomyBuildings` (a Capitol building's
  upgrade button).

### Round 1005 - "The War Begins" pop-up (util/WarIntro)
- `forge-gui-mobile/src/forge/adventure/world/World.java` (STOCK, already TFR-edited): fields `warIntroShown`,
  `warIntroOldSave` with getters/setters after `setOpeningWaveSent`; `load` reads them through `WarIntro.readState`
  after `ngPlusWaveMages`; `save` stores `warIntroShown` after `ngPlusWaveMages`; `generateNew` resets both after
  `ngPlusWaveMages = 0`.
- `forge-gui-mobile/src/forge/adventure/stage/WorldStage.java` (STOCK): `onActing` calls `WarIntro.check(openingWorld)`
  right after the opening-wave check; new `showWarIntro` / `showWarIntroPage` before `showStarTownWarningDialog`.
- `forge-gui-mobile/src/forge/adventure/scene/SaveLoadScene.java` (STOCK): New Game+ reads `isWarIntroShown()` before
  `clearChanges()` and sets it back right after `generateNew(0)`, with a `[TFR-NewGamePlus]` line.
- `forge-gui-mobile/src/forge/adventure/stage/ConsoleCommandInterpreter.java` (STOCK): one `registerCommand` line, `war`.
- New TFR-only: `util/WarIntro.java`, `test/.../util/WarIntroTest.java`. TFR-only edits: `WorldStandingsScene`
  (`expansionInfo` opens `WarIntro.reopen`; `showExpansionInfo` removed), `TownRestoration` (`CAPITOL_TOWNS_REQUIRED`
  package-visible), `tips.json` (`war.*`), `ui/world_standings*.json` (the button reads "The War").

### Round 1004 - the mana-pool tab switches on the GL thread (logs-1110 P2-3), `[TFR-Update]` lines (P3-19)
- `forge-gui-mobile/src/forge/screens/match/MatchController.java` (STOCK): `showManaPool` and `hideManaPool` keep their
  stock bodies, each wrapped whole in `FThreads.invokeInEdtLater(() -> { ... })`, plus a comment above them; each body
  starts with a null check on the player's panel (return early; hide also removes the `zonesToRestore` entry). On a merge:
  if upstream changes either body, re-apply its new body inside the wrapper; keep both on `invokeInEdtLater` (not
  `NowOrLater`), so show and hide share one queue. Worth offering upstream: the stock code re-lays out the match screen
  on the game thread.
- `forge-gui-mobile/src/forge/assets/AssetsDownloader.java` (STOCK, already TFR-edited): `checkForUpdates` prints
  `[TFR-Update]` lines (the check, the prompt, the answer, the APK download start/finish/failure, the installer hand-off,
  the catch and the no-internet branch). The confirm dialog moved into a new private `askToUpdate(installed, offered,
  message)`, same dialog and arguments. Nothing else changed.

### Round 1001 - hover tips on the world map's tokens and the custom difficulty rows (the tooltip audit's round D)
- `forge-gui-mobile/src/forge/adventure/stage/PointOfInterestMapSprite.java` (STOCK): `aiGuardDots(changes)` is public
  (was private), for the guard's hover tip (`TfrMapTips`). Nothing else changed.
- New TFR-only: `util/TfrMapTips.java`. TFR-only edits: `TfrTips` (the world-map probe `pollMap`, `plain`/`wrap`,
  `insideScrollers`, the console's `tips at`), `ResourceSpawns` (`OTHER_PICKUP_BONUS`, `MYSTERY_AMBUSH_CHANCE`,
  `MYSTERY_BLUEPRINT_CHANCE` package-visible), `TreasureHunt` (`OBELISK_DAYS` package-visible), `CustomDifficultyScene`
  (the knob, level, changed-only and reset tips; `helpNote`); `tips.json`; `TfrTipsTest`.

### Round 1000 - hover tips on Ascendance, the quest log, the journal, the character sheet, standings, inventory, research (the tooltip audit's round C)
- `forge-gui-mobile/src/forge/adventure/scene/QuestLogScene.java` (STOCK): the constructor calls
  `TfrScreenTips.questButtons(this, abandonQuestButton, trackButton)`; `buildList` calls `TfrScreenTips.questName` on
  each quest's name label and `TfrScreenTips.legend` on each legend row; `loadDetailsPane` calls `questName` on the
  detail title.
- `forge-gui-mobile/src/forge/adventure/scene/PlayerStatisticScene.java` (STOCK): the constructor calls
  `TfrScreenTips.character(this, loss, toggleAward)` (the Notoriety line and the achievements toggle).
- `forge-gui-mobile/src/forge/adventure/scene/InventoryScene.java` (STOCK): the constructor calls
  `TfrScreenTips.inventory(this, treasureMapsButton, setsButton)` before the inventory table is built.
- New TFR-only: `util/TfrScreenTips.java`. TFR-only edits: `AscendanceUI` (`addRow` returns its label; the status rows'
  and the level-up Re-roll's tips), `JournalScene`, `WorldStandingsScene`, `ResearchScene`; `TfrTips.number` reads
  `{asc.FIELD}` (AscendanceData) and `{streakWins}`; `tips.json`; `TfrTipsTest`.

### Round 999 - hover tips in towns, shops, the Spellsmith, the Shard Trader and the Inn (the tooltip audit's round B)
- `forge-gui-mobile/src/forge/adventure/scene/RewardScene.java` (STOCK): the constructor ends with one
  `TfrPlaceTips.shop(...)` call (Restock, Armory Re-roll, Buy Blueprint, Re-assign Shop Type, Upgrade Armory, Manage
  Guards, Storage, Destroy; `restockPriceNow` and the Armory re-roll cost as suppliers); `BuyButton`'s constructor calls
  `TfrPlaceTips.price(RewardScene.this, this)` after `updateOwned()`.
- `forge-gui-mobile/src/forge/adventure/scene/SpellSmithScene.java` (STOCK): the price multipliers are named constants
  (`EDITION_MULT` 4, `COLOR_MULT` 2.5, `COLOR_MAX` 6, `RARITY_MULT` {1.5, 2.5, 4, 5.5}, `COST_MULT` 2.5, `SHARD_SHARE`
  0.2) and the price math uses them (same values as upstream's literals - on a merge, keep the constants and take any
  upstream value change into them); the constructor ends with `TfrPlaceTips.spellsmith(...)`.
- `forge-gui-mobile/src/forge/adventure/scene/ShardTraderScene.java` (STOCK): the constructor ends with
  `TfrPlaceTips.shardTrader(...)`.
- `forge-gui-mobile/src/forge/adventure/scene/InnScene.java` (STOCK): the constructor ends with `TfrPlaceTips.inn(...)`.
- `forge-gui-mobile/src/forge/adventure/scene/MenuScene.java` (STOCK): `loadDialog` calls
  `TfrPlaceTips.menuOption(this, B, option.name)` after each option button's `setWrap` (an Inn event's "Spend N" entry
  options get the fee tip; every other menu nothing).
- `forge-gui-mobile/src/forge/adventure/util/MapDialog.java` (STOCK): the option loop calls
  `TfrPlaceTips.mapOption(B, option.name)` after `setWrap` (the "Restore town" option gets its tip).
- New TFR-only: `util/TfrPlaceTips.java`. TFR-only edits: `TownRestoration` (`RESTORE_REPUTATION`, the Capitol
  button's three states), `TownSpecialties` and `RealmMilestones` (their Job Board rows); `tips.json`; `TfrTipsTest`.

### Round 998 - Recruit AI, the cost-SVar fallback line, the undo memory figure
- `forge-ai/src/main/java/forge/ai/SpellApiToAi.java` (STOCK): one map line, `.put(ApiType.Recruit, RecruitAi.class)`
  (after `RearrangeTopOfLibrary`). Before it Recruit fell back to `CannotPlayAi`.
- New `forge-ai/src/main/java/forge/ai/ability/RecruitAi.java` (stock-style, no TFR code or log lines, so it can go
  upstream as it is) and the test `forge-gui-desktop/src/test/java/forge/ai/ability/RecruitAiTest.java` (its
  `setFlatMonteCarloOverride(false)` line is TFR's, as in round 984's test).
- `forge-game/src/main/java/forge/game/ability/AbilityUtils.java` (STOCK), `calculateAmount`: the "SVar '%s' not found in
  ability, fallback to Card" print moved after `card.getSVar(amount)` and runs only when the card supplied a value.
  Test: `forge-gui-desktop/src/test/java/forge/game/ability/CostSVarFallbackTest.java`.
- `forge-game/src/main/java/forge/game/undo/UndoManager.java`: round 898's `snapshotObjects()` replaced by two read-only
  methods, `retainedUndoBytes()` (wraps the private `retainedBytes()`) and `undoDeltaEntries()` (sum of
  `GameMemento.deltaSize()`), for `[TFR-Memory]` (`util/MemoryWatch`). No behavior change.
- **At a merge:** if upstream maps Recruit itself, take theirs and delete `RecruitAi` (keep the test if it passes). If
  upstream reworks the fallback print, keep only the rule "no fallback line for a value the card does not have either".
  If upstream renames `retainedBytes()`/`deltaSize()`, point the two TFR methods at the new names.

### Round 997 - seven small fixes from the log reviews
- `forge-gui/src/main/java/forge/gui/download/GuiDownloadZipService.java` (STOCK): `download()` sets a 15 s connect and a
  30 s read timeout before `connect()`, and logs `[TFR-Assets] <desc>: N%, X MB of Y MB in Z s` every 25% (every 50 MB
  with no length) inside the read loop. **Merge watch** - a forge-gui file; upstream's own timeouts, if it ever adds
  them, replace ours.
- `forge-gui-mobile/src/forge/Forge.java` (STOCK): `dispose()` returns at once when `isDisposed` is already set, with one
  `[TFR-Exit] dispose called again on <thread> - skipped` line (Android disposed twice at an exit: Main's
  `triggerDispose` and libGDX's own `listener.dispose()`). Five lines at the top of the method.
- `forge-game/src/main/java/forge/trackable/Tracker.java` (STOCK): `unfreeze()` copies `delayedPropChanges`, clears it,
  then applies the copy (was: iterate, then clear) - a change queued during the replay threw
  `ConcurrentModificationException`. New test `forge-game/src/test/java/forge/trackable/TrackerTest.java`. **Merge
  watch** - a forge-game file; worth offering upstream.
- `forge-gui-mobile/src/forge/adventure/stage/ConsoleCommandInterpreter.java`: `teleport to poi` asks
  `MapStage.refusedForPendingResult` before `exitDungeon` and refunds a rune's shards (round 971's window, as round 982
  did for `leave`).

### Round 996 - an Inn event's broken prize state repaired before it is read (logs-1109b P2-2)
- `forge-gui-mobile/src/forge/adventure/data/AdventureEventData.java` (STOCK):
  - New private `readObject` (calls `defaultReadObject()` first, so the save format and `serialVersionUID = 1L` are
    unchanged) logs `[TFR-InnEvent] loaded with a broken reward state` when the loaded prize state is broken.
  - New `repairRewardState(where)`, `usesRewardPacks()`, `shapeText()`, `regenerateRewardPacks()` and `packFallback(i)`
    below `openingRandom`. `getDescription` and `giveRewards` call `repairRewardState` first.
  - `getDescription`'s three Draft pack names and Sealed's three go through `InnEventRepair.packLabel(...)` instead of
    `rewardPacks[i].getComment()`. The Draft line now lists packs 1 and 2 for 1+ wins and pack 0 for 0 wins, the order
    they pay and the order Sealed already used.
  - `giveRewards`: a null `rewardDeck` for Draft or Sealed becomes a copy of `registeredDeck`. The rewards loop runs
    over `InnEventRepair.payingTiers(rewards, wins)` and skips a null pack, item list or reward list.
  - The copy constructor (no callers) clones `rewards` null-safely and now copies `rewardPacks`.
  - On a merge: if upstream reworks `giveRewards`, `getDescription` or the reward setup, keep the two
    `repairRewardState` calls at the top and the null-safe loop. If upstream adds its own `readObject`, merge ours into it.
- New TFR files (not stock): `util/InnEventRepair.java`, `test/.../InnEventRepairTest.java`.

### Round 995 - libGDX's glyph run pool healed each turn, off-GL-thread layouts named (logs-1109b P2-1)
- `forge-gui-mobile/src/forge/screens/match/MatchController.java` (STOCK): `updateTurn`'s empty body calls
  `forge.util.GlyphPoolGuard.heal("turn start")`.
- `forge-gui-mobile/src/forge/Graphics.java` (STOCK): `fitText`'s and `drawFittedText`'s catches (round 908) call
  `GlyphPoolGuard.heal(...)` after `reportTextFailure`.
- `forge-gui-mobile/src/forge/assets/FSkinFont.java` (STOCK): `getBounds(str, start, end, out)`, `getMultiLineBounds(str,
  out)`, `getWrappedBounds(str, w, out)` and `draw` call `GlyphPoolGuard.checkThread(...)` before laying out; the three
  measure catches (stock `catch (Exception ignored)`) become `catch (Exception e)` with
  `GlyphPoolGuard.onLayoutFailure(...)` before the stock fallback; `import forge.util.GlyphPoolGuard`.
- `forge-gui-mobile/src/forge/adventure/stage/ConsoleCommandInterpreter.java` (STOCK): one `registerCommand` line,
  `glyphpool`.
- Follow-up: `FSkinFont`'s three measure catches pass the thread-local layout (`onLayoutFailure(where, str, e,
  glyphLayoutThreadLocal.get())`, its broken runs dropped); `FSkinFont.draw` wraps `font.draw` in `try { } catch
  (RuntimeException e) { GlyphPoolGuard.onDrawFailure(font); throw e; }` (the font cache cleared, then a heal).
- Follow-up 2: `forge-gui-mobile/src/forge/card/CardRenderer.java` (STOCK): `drawText`'s catch (round 816) ends with
  `forge.util.GlyphPoolGuard.recover(glyphLayout, font, ...)`, `measure`'s catch (round 846) with
  `GlyphPoolGuard.recover(glyphLayout, null, ...)`, after their own log lines.
- New TFR-only: `forge-gui-mobile/src/forge/util/GlyphPoolGuard.java`, `forge-gui-mobile/test/forge/util/GlyphPoolGuardTest.java`.
  It reads libGDX's private `GlyphLayout.glyphRunPool` and `Pool.freeObjects` by reflection: on a libGDX update, check
  both still exist (the guard logs `[TFR-GlyphPool] guard off` and does nothing if not; `GlyphPoolGuardTest` fails).

### Round 994 - the engine to the 11.09 daily (upstream `7d0acc8aa92`)
- `forge-gui-mobile/src/forge/adventure/data/EffectData.java` (STOCK): upstream pinned its own `serialVersionUID`
  (`-1350202758899129612L`); **ours stays `-5573686949131910962L`** (round 90) - upstream's value would empty every TFR
  save's inventory. Keep ours on every merge. Took upstream's `startBattleScript`, `allowIllegalCommander` and the
  `cardsFromNames`/`cardFromName` helpers; our `startBattleWithCardTapped` copy line (town-assault defender land) and
  `startBattleWithCardsTapped()` (now through `cardsFromNames`) kept.
- `forge-gui-mobile/src/forge/adventure/scene/DuelScene.java` (STOCK):
  - #12730's background deck build taken: `needsEnemyDeckGeneration()` adds `fixedDeck == null` and drops upstream's
    `arenaBattleChallenge` term; `generateEnemyDeck()` has no Arena branch (round 125: an Arena fighter plays its own
    deck); the pregeneration loop skips a fixed deck; a `[TFR-DeckGen]` line with the count and time. All marked
    `TFR round 994`.
  - #12751's order taken: effects collected first, then `applyAdventureDeckRules(format, allowsIllegalCommander(...))`,
    then the player's `RegisteredPlayer`. TFR's whole seat block (AgentBridge AI pilot, guard starting life, round
    173's purse rule, chaos extras) moved down with it; Opening Gambit's coin toss and the two free mulligans (rounds
    525/566) are kept in the locals `tfrTossWeight`/`tfrFreeMulligan` and applied right after the seat is built.
  - Upstream's commander strip (`withoutIllegalCommanders`) runs before round 897's `deckBuilt` and round 793's
    notoriety card. Round 417's "Item not found" line kept.
- `forge-gui-mobile/src/forge/adventure/world/WorldSave.java` (STOCK): upstream #12745 fixed round 981's bug its own way
  (`previewAction`, `requestPreview(boolean force)`); took it, kept the `[TFR-Preview]` lines ("captured now",
  "posted - off the GL thread") and `sceneName()`. Round 981's own branch is gone.
- `forge-gui-mobile/src/forge/adventure/data/RewardData.java` (STOCK): `invalidateCardPool()` also clears upstream's
  `allEnemyCards`; our two cache invalidations follow.
- `forge-ai/src/main/java/forge/ai/SpellApiToAi.java` (STOCK): upstream #12748 mapped `Incubate` to `AlwaysPlayAi`;
  **ours stays `IncubateAi`** (round 984). The map is an ImmutableMap: never let both lines in.
- `forge-game/src/main/java/forge/game/phase/PhaseHandler.java` (STOCK): Two-Headed Giant (#12587) rewrote
  `declareAttackersTurnBasedAction` into a team loop; round 929's retry limit re-applied on top, `whoDeclares` restored
  as a local (the turn player's declarer) for `AttackRetryLimit.giveUp`.
- `forge-game/src/main/java/forge/game/LoopBreaker.java` (TFR's own, round 708; upstream has no copy): the AI's count
  for an ability starts over whenever one of its opponents has lost life since its last use (new `aiOppLifeMarks`,
  `opponentsLifeLost`), so upstream's FlatMC `LoopRunner` finishes a kill loop; a new backstop bars an ability of one
  card name after `AI_BACKSTOP_AT` = 300 AI uses in a turn, life lost or not (`aiRawRepeats`, `barredRaw`, `rawKey`;
  `isBarred` checks both). 300 is upstream's `LoopRunner.MAX_ACTIVATIONS`: if upstream changes it, follow.
  `LoopBreakerTest` +2.
- `forge-gui/res/adventure/The Forsaken Realms/config.json`: `engineBuildVersion` `2.0.16-SNAPSHOT-11.09`.
- Merged clean beside our edits: `AiController` (round 708's LoopBreaker check kept as its own early return in the
  `removeIf`), `ComputerUtil`, `ComputerUtilCard`, `ComputerUtilCombat`, `PlayerControllerAi`, `MatchController`,
  `Forge.java` (`switchScene` skips the transition clear while decks build), `GameStage` (F5 `requestPreview(true)`),
  `UndoManager` (#12753's compact deltas; round 898's `snapshotObjects()` kept), `SaveFileData` (#12767's UID-adopt
  fallback beside round 90's pins).

### Round 993 - hover tips (TFR 2's Tfr2Tips ported) and "Show tooltips: Auto / On / Off"
- `forge-gui-mobile/src/forge/Forge.java` (STOCK): `render()` calls `TfrTips.frame()` in the adventure branch, right after
  round 974's `crashTestAt("frame")` and before `Adventure.getInstance().render(delta)`.
- `forge-gui-mobile/src/forge/adventure/data/ConfigData.java` (STOCK): `tfrTooltips` (false).
- `forge-gui-mobile/src/forge/adventure/data/SettingData.java` (STOCK): `public String tfrTooltips = "Auto";` (the global
  setting; not save-bound - SettingData is the profile's settings.json).
- `forge-gui-mobile/src/forge/adventure/stage/GameHUD.java` (STOCK): one `TfrHudTips.register(...)` call at the end of the
  constructor (the HUD actors it names), and `TfrHudTips.ability(button, data)` after `abilityButtonMap.add(button)` in
  `setAbilityButton`.
- `forge-gui-mobile/src/forge/adventure/scene/SettingsScene.java` (STOCK): a "Show tooltips" SelectBox (Auto/On/Off) before
  the Fog of War row, kept in a new `tfrTipsBox` field and re-selected in `enter()`; the Fog of War box is now kept in a
  local `fogBox`; `TfrTips.row/region` calls for the Fog, Leveling, Notoriety, reload and difficulty rows.
- `forge-gui-mobile/src/forge/adventure/scene/NewGameScene.java` (STOCK): the constructor ends with `addTooltipsButton()` (a
  "Tooltips: Auto (on)" TextraButton under Advanced..., cycling Auto/On/Off, refreshed by a second difficulty
  ChangeListener and in `enter()`), `TfrTips.followNewGame`, and the screen's region tips.
- `forge-gui-mobile/src/forge/adventure/stage/ConsoleCommandInterpreter.java` (STOCK): `tips` command (`TfrTips::console`).
- New TFR-only: `util/TfrTips.java`, `util/TfrHudTips.java`, `test/.../util/TfrTipsTest.java`; the plane's
  `config tables/tips.json`.

### Round 992 - visible help text (the tooltip audit's label list)
- `forge-gui-mobile/src/forge/adventure/data/ConfigData.java` (STOCK): `tfrHelpLabels` (false).
- `forge-gui-mobile/src/forge/adventure/scene/QuestLogScene.java` (STOCK): the Abandon confirm's text goes through
  `TfrLabels.abandonConfirm(quest, stock)` (the stock `lblAbandonQuestConfirm` line, then the reputation cost).
- `forge-gui-mobile/src/forge/adventure/scene/DeckSelectScene.java` (STOCK): `addDeckButton` and `updateDeckButton` set the
  slot text through a new private `slotText(slot)` ("Name  N/40").
- `forge-gui-mobile/src/forge/adventure/scene/InventoryScene.java` (STOCK): the constructor keeps the Repair button's stock
  text, center and width; selecting a cracked item sets "[+ToolBox] Repair [+Gold] N" and widens the button around its center.
- `forge-gui-mobile/src/forge/adventure/scene/RewardScene.java` (STOCK): `refreshRerollButton` takes its text from
  `TfrLabels.armoryReroll(cost, daysLeft)`; the Armory re-roll confirm puts `[+Shards]` before the number.
- `forge-gui-mobile/src/forge/adventure/pointofintrest/PointOfInterestChanges.java` (STOCK): new `manualRerollDaysLeft`.
- `forge-gui-mobile/src/forge/adventure/stage/GameHUD.java` (STOCK): a `speedTag` label ("50x") built after the Speed-Up
  box, added to `mapGroup` after it, shown and placed in the per-frame sync next to `syncCheckBox(speedCheckBox, ...)`.
- New TFR-only: `util/TfrLabels.java`, `test/.../util/TfrLabelsTest.java`.

### Round 991 - the old sets' pack prices; the pack floor values slots at list price (logs-1108c P3-13)
- **`forge-gui/res/adventure/common/world/cardprices.txt`** (STOCK) - `LEA` 50000 to 3000, `LEB` 50000 to 3000, `LEG`
  50000 to 2000 (upstream #10158 priced these booster rows at collector value). `FEM = 200` kept. On an upstream merge
  keep these three values, as round 895's card rows; every other row follows upstream.
- **`forge-gui-mobile/src/forge/adventure/player/AdventurePlayer.java`** (STOCK) - `expectedPackSellPrice` (round 932's
  method) values each slot at the set's average sell price (each card's list price through `cardSellPrice`'s steps)
  through the new `util/PackFloor`, leaving out the restricted cards; new static `packFloorLogged` for the
  `[TFR-PackFloor]` line. Its one caller is `RewardScene.BuyButton`. `cardBaseSellPrice`'s arithmetic moved into a new
  private `baseSellPriceOfListPrice(int, boolean)` (same result); on an upstream change to `cardBaseSellPrice`, keep the
  two in one place.
- New TFR files: `forge-gui-mobile/src/forge/adventure/util/PackFloor.java`,
  `forge-gui-mobile/test/forge/adventure/util/PackFloorTest.java`.

### Round 990 - stage viewports kept in step with the window (logs-1108b P2-1; an upstream bug too)
Stock `GameHUD`, `MapStage` and `WorldStage` size their viewports once, in the `Stage` constructor, and `Forge.resize`
reaches only the current scene; a launch at 0x0 left map dialogs empty and unclickable. Upstream has the same code.
- `forge-gui-mobile/src/forge/Forge.java` (STOCK): `resize` calls `StageViewports.sync(width, height, "on resize")`
  after `currentScene.resize`; `resume` ends with `StageViewports.syncToWindow("on resume")`; `switchScene` and
  `switchToLast` call `forge.adventure.scene.SceneViewports.beforeEnter(currentScene)` right before
  `currentScene.enter()`. One line each. On a merge, keep the sync after the stock resize and the scene call before
  `enter()`.
- `forge-gui-mobile/src/forge/adventure/scene/HudScene.java` (STOCK): `enter()` starts with
  `StageViewports.syncToWindow("on enter")`.
- `forge-gui-mobile/src/forge/adventure/stage/GameStage.java` (STOCK): the constructor calls
  `StageViewports.track(this)` after `camera = ...` (`WorldStage.instance` is private, so the stages register).
- `forge-gui-mobile/src/forge/adventure/util/MapDialog.java` (STOCK): the round-279 watchdog calls a new private
  `checkViewport()` when the options are all visible; it logs and syncs if the dialog's stage viewport is stale.
- New TFR files (not stock): `util/StageViewports.java`, `scene/SceneViewports.java` (in `scene` for package access
  to `UIScene.stage`), `test/.../StageViewportsTest.java`. `UIScene.java` is not edited.

### Round 989 - the HUD starts hidden in caves and dungeons (TfrHud, ported from TFR 2)
- `forge-gui-mobile/src/forge/adventure/stage/MapStage.java` (STOCK): `loadMap` calls
  `forge.adventure.util.TfrHud.mapLoaded(targetMap)` right after `spawn(spawnTargetId)`; `clearIsInMap` calls
  `TfrHud.mapLeft()` after `GameHUD.getInstance().showHideMap(true)` (it must stay after it: showHideMap(true) fades every
  group back in, and mapLeft then puts the world map's hidden view back). One line each.
- `forge-gui-mobile/src/forge/adventure/stage/GameHUD.java` (STOCK): a new `isHudHidden()` accessor for the existing
  `hidden` field, above `showHideHUD`. If upstream renames `hidden` or reworks `showHideHUD`, keep the accessor reading
  whatever the double tap toggles.
- `forge-gui-mobile/src/forge/adventure/stage/ConsoleCommandInterpreter.java`: one `registerCommand` line, `hud`.
- New TFR files (not stock): `util/TfrHud.java`, `test/.../TfrHudTest.java`.

### Round 987 - the town perks: Tournament Regular (Inn fees, a champion's card) and Guild Favorite (side quests)
- `forge-gui-mobile/src/forge/adventure/data/AdventureEventData.java` (STOCK): `getDescription` drops its local
  `townPriceModifier`; its six fee reads (Draft, Jumpstart and Sealed, gold and shards each) call
  `forge.adventure.util.Ascendance.innFee(eventRules.goldToEnter / shardsToEnter, changes)` - town price x Tournament
  Regular's factor, rounded once, so without the perk the number is stock's `Math.round(fee x town)`. `giveRewards`
  adds, after the `rewards` loop and behind round 369's `firstAward`, `Ascendance.tournamentRegularCard(this)` as one
  more `Reward` (null without the perk or for a non-3-0 finish). On a merge: if upstream changes the fee strings or
  `giveRewards`' reward list, keep both calls; every fee read must go through `innFee`.
- `forge-gui-mobile/src/forge/adventure/scene/EventScene.java` (STOCK): the constructor drops its local
  `townPriceModifier`; the shards and gold option names, the `hasGold`/`hasShards` conditions and the `spendGold`/
  `spendShards` actions (six reads) call `Ascendance.innFee(..., changes)`, plus a `[TFR-TournamentRegular]` line when
  the perk cuts the fee. `voidUndealableEvent`'s fallback refund (no recorded payment) does too (the seventh read).
- `forge-gui-mobile/src/forge/adventure/data/AdventureQuestData.java` (STOCK): `getEpilogue()`'s once-only branch calls
  `Ascendance.guildFavoriteRewards(this, epilogue, "epilogue")` before returning it - side quests only; it swaps in
  scaled copies of the shared `RewardData` entries and raises the copy's own `addGold`/`addShards` and reward text.
- `forge-gui-mobile/src/forge/adventure/util/AdventureQuestController.java` (STOCK): the stage-epilogue branch of the
  dialog sweep calls `Ascendance.guildFavoriteRewards(quest, questStage.epilogue, ...)` right after
  `epilogueDisplayed = true`, before queueing it.
- New TFR files (not stock): `util/TownPerks.java`, `test/.../TownPerksTest.java`.

### Round 985 - print sheets built once under a lock (and ImageKeys' caches locked); card textures unloaded one at a time
- `forge-core/src/main/java/forge/StaticData.java` (STOCK): `printSheets` is `volatile`, with a new
  `printSheetsLock`. `getPrintSheets()` is double-checked locking around the stock
  `PrintSheet.initializePrintSheets(...)` call, and prints `[TFR-Perf] print sheets loaded on <thread> in N ms` after
  the one build. New `arePrintSheetsLoaded()`. Why: Adventure now warms the sheets on a background thread
  (`forge-gui-mobile/src/forge/adventure/util/PrintSheetWarm.java`, a TFR file), so the GL thread and that thread
  may both ask at once. Stock built them unlocked on whichever thread asked first.
- `forge-core/src/main/java/forge/ImageKeys.java` (STOCK): `clearMissingCards()`, `getCachedCardsFile()`,
  `getImageFile()` and `hasImage(PaperCard, boolean)` are `static synchronized` (one comment above them; bodies
  unchanged). The print-sheet build calls `PaperCard.hasImage` for printings, which fills the plain `HashMap` caches
  (`editionImageLookup`, `editionAlias`, `cachedContent`, `cachedCards`) that the GL thread's `getImageFile` reads
  and writes. None of the four calls out to another lock, so the order stays printSheetsLock -> lazyLoadLock ->
  ImageKeys.class. The public `missingCards` field is still read unlocked elsewhere (stock).
- `forge-gui-mobile/src/forge/assets/ImageCache.java` (STOCK): `disposeTextures()` and `unloadCardTextures(true)`
  call the new `CardTextureUnload.unloadAll(getCardsLoaded(), this::unloadCardTexture)` (new TFR file
  `forge-gui-mobile/src/forge/assets/CardTextureUnload.java`; new private `unloadCardTexture(String)` holds the stock
  `get(..., false) != null -> unload` lines). That replaces the stock single `try` around the whole loop.
  `disposeTextures()` no longer calls `getCardsLoaded().clear()`: a path leaves the set when it unloads, and one whose
  unload threw stays listed. `unloadCardTextures(true)` clears the syncQ and the card art cache even after a failure.
  The partial unload (`unloadCardTextures(false)`) is untouched.
- **At a merge:** if upstream rewrites either method, keep upstream's shape and put the loop back through
  `CardTextureUnload.unloadAll`. If upstream makes `getPrintSheets()` thread-safe itself, take theirs and keep only
  the `[TFR-Perf]` line and `arePrintSheetsLoaded()` (`PrintSheetWarm` uses it). If upstream reworks ImageKeys'
  caches (concurrent maps, say), take theirs and drop our `synchronized` words only once the caches are thread-safe.

### Round 984 - AI for Incubate and Empower (an upstream gap, meant to go upstream)
- `forge-ai/src/main/java/forge/ai/SpellApiToAi.java` (STOCK): two map lines,
  `.put(ApiType.Empower, EmpowerAi.class)` (after `Effect`) and `.put(ApiType.Incubate, IncubateAi.class)` (after
  `ImmediateTrigger`). Before them both APIs fell back to `CannotPlayAi`.
- New files (stock-style, no TFR code or log lines, so they can be sent upstream as they are):
  `forge-ai/src/main/java/forge/ai/ability/IncubateAi.java`, `forge-ai/src/main/java/forge/ai/ability/EmpowerAi.java`,
  and the test `forge-gui-desktop/src/test/java/forge/ai/ability/IncubateEmpowerAiTest.java` (it switches off TFR's
  Monte Carlo layer with `AiController.setFlatMonteCarloOverride(false)`, a TFR method, so that one line would need
  dropping upstream).
- **At a merge:** if upstream adds its own `IncubateAi`/`EmpowerAi` or map entries (the user reported the gap on
  2026-11-07), take upstream's, delete ours and keep the test only if it still passes. A textual conflict in the
  `SpellApiToAi` map is just two lines.

### Round 983 - an incomplete deck sits out its duels; a not-owned ante card changes nothing
- `forge-gui-mobile/src/forge/adventure/player/AdventurePlayer.java` (STOCK; `LostCardRemoval` and `restoreLostCard`
  are TFR's, round 580): `removeLostCardFromPools` returns `new LostCardRemoval(card, false, true)` (new field
  `notOwned`) when the collection holds 0 copies, and takes its per-deck counts from the new static
  `anteDeckRemovals` (never negative). Upstream's loop is otherwise the same. New: `duelMinDeckSize()`,
  `duelDeckSize(Deck)`, `isDuelLegal(Deck)`, `noteLegalDuelDeck(Deck)`, `duelFallbackDeck()` and a transient
  `lastLegalDuelDeck`, which is not saved and does not change the serialized form.
- `forge-gui-mobile/src/forge/adventure/scene/DuelScene.java` (STOCK):
  - `initDuels`: for the player's own duel (not `aiControlsPlayerSide`, no `fixedDeck`), a selected deck under
    `duelMinDeckSize()` is swapped for `duelFallbackDeck()`. It shows a HUD notice and logs `[TFR-DeckFallback]`.
  - New field `playerDeckName`, also set in `useGuardLoadout`.
  - `applyAdventureDeckRules`: the stock `PLACEHOLDER_MAIN` padding logs `[TFR-DeckPad]`.
  - `GameEnd`'s ante loop drops a `notOwned` card from `anteResult.lostCards` instead of queuing it in `anteRemovals`.
  - **At a merge:** keep the fallback ahead of `applyAdventureDeckRules`, even if upstream reworks the padding.
- `forge-gui-mobile/src/forge/adventure/scene/DeckSelectScene.java` (STOCK): new `back()` override that shows an
  "Incomplete Deck" Leave/Stay dialog when the selected deck is under the duel minimum (`[TFR-DeckFallback]`).
- New test file: `forge-gui-mobile/test/forge/adventure/player/AnteDeckRemovalsTest.java`.

### Round 982 - a chase holds through a freeze; a robbed guard counts at once; the console's leave waits for a result
- `forge-gui-mobile/src/forge/adventure/stage/MapStage.java` (STOCK; round 724's chase code and round 280's
  `onRewardTaken` are TFR's):
  - `getChasingEnemy()` drops a chaser that is no longer chasing (new private `stillChasing`: aggro, not inactive, not
    `isFrozen()`, still on the map). While new private `enemiesHeld()` holds (`freezeAllEnemyBehaviors`, `isPaused()`,
    `isDialogOnlyInput()`, `Forge.advFreezePlayerControls`, or another scene current), it re-stamps `chaserSeenAt`
    instead of letting the 500 ms grace expire. It adopts any enemy that chased within the grace before the hold began
    (new `chaseSeen` map, `heldSince`, `noteHold()`, `chaserAtHold()`), and logs `[TFR-Escape] chase held through the
    freeze` once per freeze (`chaseHeldLogged`).
  - `onActing()` calls `noteHold()` first and stamps `chaseSeen` beside `chaserSeenAt`.
  - `onRewardTaken()` makes each enraged guard the chaser at once.
  - `loadMap()` and `clearIsInMap()` clear `chaseSeen`.
- `forge-gui-mobile/src/forge/adventure/stage/ConsoleCommandInterpreter.java` (STOCK): `leave` returns "Not until the
  duel result is booked." while `refusedForPendingResult` (round 971) holds. It is a cheat, so there is no chase check.
- TFR file: `agent/AgentActions.java` (`leave` also refuses while a result is pending or an enemy chases).

### Round 981 - the save preview is captured before the next scene is drawn
- `forge-gui-mobile/src/forge/adventure/world/WorldSave.java` (STOCK): `requestPreview()` (upstream `647b5eac951`, "fix
  preview spam") captures at once when `GuiBase.getInterface().isGuiThread()`. It posts the capture only from another
  thread. The cooldown and `firstCapture` are kept, and each capture logs `[TFR-Preview]` (new private `sceneName()`).
  Upstream's posted capture ran after the frame that drew the next scene had swapped, and read an undefined back buffer
  (the menu on a copy-on-swap driver). **Upstream:** a stock bug worth reporting. At a merge, keep the immediate capture
  unless upstream moved the capture before the scene switch itself.
- `forge-gui-mobile/src/forge/adventure/stage/WorldStage.java` (STOCK): `autoSaveHere()` (TFR's, round 383) calls
  `WorldSave.requestPreview()` before `autoSave()`.

### Round 978 - the engine to the 11.05 daily (upstream `1e8c35fca3e`)
- `forge-gui-mobile/src/forge/adventure/scene/InventoryScene.java` (STOCK): a text conflict with #12687 (`1f8a571cabc`,
  upstream's own fix for descriptions overflowing the box). Took upstream's padded `itemDescriptionPane`,
  `refreshItemDescriptionLayout()` and scroll bounce; round 292's `setDescription()` now sets the text and calls
  `refreshItemDescriptionLayout()`, and round 292's `descriptionPane` field is gone. Every TFR caller still goes through
  `setDescription()` (empty slots, item limits, decks). Kept ours: `repairCost(data)`, the Treasure Maps and Sets lines
  in `enter()`. On the next merge: upstream's `itemDescription.setText(...); refreshItemDescriptionLayout();` pairs are
  our `setDescription(...)` calls.
- `forge-gui-mobile/src/forge/adventure/stage/GameHUD.java` (STOCK): a one-line conflict with #12678 (`5d892f0559e`) in
  the banner's `preconfigureNotification`: took upstream's portrait width (`gamehud.getX() - 20`), kept our `shown`
  text and white tint. Upstream's reorder (banner added after the map group) merged clean; round 329's
  `keepBannerOnTop()` still fronts it.
- `forge-gui/res/adventure/The Forsaken Realms/config.json`: `engineBuildVersion` 11.05 (plane file, for the packager's
  base check).
- Merged clean beside our edits, for the next conflict pass: `MagicStack` (upstream's `curResolvingSA` /
  `getResolvingAbility()`; round 958's `onNextTurn` clear untouched), `PhaseHandler` (no longer `Serializable`, `is()`
  no longer `synchronized`; round 929 apart), `Player` (`LandsPlayedMyLastTurn`, `isSkippingCombat` removed; nothing of
  ours calls either), `ComputerUtil`. Round 977's `ImageUtil`/`ImageFetcher` and round 965's `ImageCache`: upstream has
  no A- or cache fix of its own in this range, so ours stay.

### Round 977 - Alchemy (A-) cards fetch their base print from Scryfall
- `forge-core/src/main/java/forge/util/ImageUtil.java` (STOCK): new `scryfallCollectorNumber(String)` (`^A-(\d+)[a-z]*$`
  -> the digits, anything else unchanged); `getScryfallDownloadUrl` starts from it instead of `cp.getCollectorNumber()`.
- `forge-gui/src/main/java/forge/util/ImageFetcher.java` (STOCK): `addScryfallUrl` keys `CdnUuidCache.resolvePreferredLangCode`
  and `getCdnUrlIfCached` by the same base number, and logs `[TFR-Images] ... fetched as its base print ...` once per card
  per launch (`rebalancedLogged`).
- New test `forge-gui/src/test/java/forge/util/ScryfallCollectorNumberTest.java`.
- **Upstream:** a stock bug (Scryfall no longer lists rebalanced printings, so all 221 `[rebalanced]` entries 404 on every
  platform) - worth an issue or PR to Card-Forge/forge; none filed. At the next engine merge, check upstream's
  `ImageUtil.getScryfallDownloadUrl` for its own A- handling and drop ours if it has one.

### Round 970 - quest-gated places keep their gate after a load
- `forge-gui-mobile/src/forge/adventure/pointofintrest/PointOfInterest.java` (STOCK): `load()` rebuilds
  `questFlagsToActivate` from the template (new `static gatesOf(PointOfInterestData)`), which stock never read back;
  `getActive()` checks the gates through new `static closedBy(...)`, keeps a gated place open while an active quest stage
  targets it (new private `questTargeting()`), and logs state changes (`[TFR-QuestGate]`, new transient `gateState`,
  `static describe(...)`). `save()` still stores the list, unread. If upstream fixes its load hole, keep the template
  rebuild (not the saved list) or old saves keep the seven relic-trail gates round 970 dropped from the plane.
- New test `forge-gui-mobile/test/forge/adventure/pointofintrest/PointOfInterestGateTest.java`.

### Round 974 - Android's GL and UI threads end the app on an uncaught error, with a message
- `forge-gui/src/main/java/forge/error/ExceptionHandler.java` (STOCK): the static block keeps the default handler it
  replaces (`replacedHandler`); new `setFatalThreads(Predicate<Thread>, BiConsumer<Thread, Throwable>)`;
  `uncaughtException` hands a fatal thread's error (after the last-words callback) to `replacedHandler` instead of
  `BugReporter`. Only the Android launcher sets fatal threads. If upstream reworks Android crash handling, compare.
- `forge-gui-android/src/forge/app/Main.java` (STOCK): `installFatalThreads` (posted after `create()`) and
  `onFatalThreadError` (the native closing message); imports `CountDownLatch`, `TimeUnit`.
- `forge-gui-mobile/src/forge/error/BugReportDialog.java` (STOCK): `show` runs on the GL thread (`showHere`), logs
  "shown" only when the dialog is the current screen; new `onFatalThreadError`.
- `forge-gui-mobile/src/forge/Adventure.java` (STOCK): `render`'s catch takes `RuntimeException`; the console test hook
  (`armCrashTest`, `crashTestAt`).
- `forge-gui-mobile/src/forge/Forge.java` (STOCK): one `Adventure.crashTestAt("frame")` line in `render`.
- `forge-gui-mobile/src/forge/adventure/stage/ConsoleCommandInterpreter.java`: one `registerCommand` line, `crash`.
- TFR file: `util/SessionLog.java` (`onCrashReport(String, String notShownWhy)`).

### Round 972 - quest rewards, cave champions, Inn openings, the Temple and boons roll from seeds
- `forge-gui-mobile/src/forge/adventure/util/MapDialog.java` (STOCK): `setEffects`' `grantRewards` and
  `grantRewardsChoice` call `SeededRolls.generateRewards(rewards, site, rewardPlace(), parentID)` instead of the loop of
  `generate(false, true)`; new private `rewardPlace()`; the `RewardData` import is gone. If upstream changes these
  branches, keep the seeded call.
- `forge-gui-mobile/src/forge/adventure/scene/MenuScene.java` (STOCK): the same for its `grantRewards` branch; the
  `RewardData` import is gone.
- `forge-gui-mobile/src/forge/adventure/data/AdventureEventData.java` (STOCK): `setEventSeed` also stores `eventSeed`
  (stock never did, so saves held 0); new `stableSeed()` and `openingRandom(what)`; `getDraft` deals from
  `openingRandom("draft")`, and `generateSealedPool` reads the block through `getCardBlock()` and opens from
  `openingRandom("sealed pool")` as MyRandom, restored in a `finally`. No field added, no `serialVersionUID` change.
- `forge-gui-mobile/src/forge/adventure/data/BiomeData.java` (STOCK): `getEnemy(float, boolean, Boolean)` delegates to a
  new `getEnemy(float, boolean, Boolean, Random)` with its own `rand`; the roll, `uniformSpawner` and the no-match
  fallback draw from the passed Random (the two `Aggregates.random` calls became `list.get(random.nextInt(size))`).
- TFR files: NEW `util/SeededRolls.java`; `util/CaveChampions.java`, `util/TerritoryControl.java`,
  `util/TempleOfferings.java`, `util/RealmMilestones.java`; test `test/forge/adventure/util/SeededRollsTest.java`.

### Round 973 - a Job Board offer binds its places but resets nothing until it is taken
- `forge-gui-mobile/src/forge/adventure/data/AdventureQuestData.java` (STOCK): `initializeStage()`'s dungeon reset
  (upstream's `resetDeletedObjectsRecursive` plus round 844's `resetMapFlagsForQuest`) moved into new private
  `applyTargetEffects(stage, deferred)`, reached through new `oweOrApplyTargetEffects(stage)` (at once, or kept for a
  pending offer); new `initializeAsOffer()`, `applyDeferredWorldEffects()` (first line of `activateNextStages()`),
  package-private `beginOffer()`, `WorldEffects`/`worldEffects` (a test seam), transient `offerPending`/
  `deferredEffects`. On a conflict in `initializeStage()`, keep upstream's binding and route any new world side effect
  through `applyTargetEffects`. No save change.
- `forge-gui-mobile/src/forge/adventure/data/AdventureQuestStage.java` (STOCK): `setTargetPOI(poiTokens, questName)` sets
  new transient `bindOwed` where it called `DungeonRotation.onQuestTargetBound` (a TFR call).
- `forge-gui-mobile/src/forge/adventure/util/AdventureQuestController.java` (STOCK): `getQuestNPCResponse()` ends with
  `ret.initializeAsOffer()` instead of `ret.initialize()`.
- TFR test: NEW `forge-gui-mobile/test/forge/adventure/data/QuestOfferEffectsTest.java`.

### Round 971 - a duel result is booked on its own map and enemy; shop slots roll from their own seed
- `forge-gui-mobile/src/forge/adventure/stage/GameStage.java` (STOCK): `act()`'s input gate also zeroes input while
  `hasPendingResultTask()` (TFR's, round 302).
- `forge-gui-mobile/src/forge/adventure/stage/MapStage.java` (STOCK): `setWinner` captures `mob`/`where` (the task and
  lambdas use them, `currentMob = null` only if it is still that enemy) and sets `resultMob`; `getReward(mob, where)`
  takes them as parameters; `isResultPending()`/`refusedForPendingResult(what)` (new); `onActing` skips actor collisions
  and `beginDuel` refuses while a result is pending; `cancelPendingActions` clears `resultMob`. `loadObjects`' shop case
  rolls the rarity and the shop type from `ShopSlotRoll.slotRandom(worldSeed, place id, object id)`, not the world
  Random, and logs one `[TFR-ShopSlot]` line per map. If upstream changes `setWinner`/`getReward` or the shop rolls,
  keep the captured enemy/changes and the per-slot Random.
- `forge-gui-mobile/src/forge/adventure/stage/GameHUD.java` (STOCK): `exitToWorldMap` returns while
  `MapStage.refusedForPendingResult(...)`.
- TFR files: NEW `util/ShopSlotRoll.java`; NEW test `test/forge/adventure/util/ShopSlotRollTest.java`.

### Round 969 - enemy sprite atlases are unloaded on the world map when nothing draws from them
- `forge-gui-mobile/src/forge/adventure/util/Config.java` (STOCK): `getAtlas` calls `SpriteSweep.used(path, fileName)`
  before it returns; `getAtlasSprite` (on a cache miss), `getPOISprites` (on a miss) and `getAnimatedSprites` (at the
  top) call `SpriteSweep.pin`/`handedOut`; a new package-private `forgetSprites(path)` drops a path's
  `animatedSprites`/`atlasSprites` entries. Upstream never unloads an atlas, so if it adds its own unloading, compare it
  with `util/SpriteSweep` and keep one of the two.
- `forge-gui-mobile/src/forge/adventure/stage/ConsoleCommandInterpreter.java`: one `registerCommand` line, `spritesweep`.
- TFR files: NEW `util/SpriteSweep.java`; `character/CharacterSprite.java` (`load` registers the sprite, and
  `getAvatar()`/`getAvatar(int)` hand out a registered copy); `util/SessionLog.java` (`onScene` sweeps on `GameScene`).

### Round 965 (follow-up) - duel card art is registered when it is queued, so it can be freed
- `forge-gui-mobile/src/forge/assets/ImageCache.java` (STOCK): `loadAsset()`, the branch that queues a card texture
  (`manager().load(...)`, `counter += 1`) - for `!others` it also adds the file to `syncQ` and `cardsLoaded` and calls
  `unloadCardTextures(false)`. Upstream #12054 (`459d8436e5d`, 2026-09-27, async card loading) moved that registration
  into the `check != null` branch, which a loaded card never reaches (`getImage`'s `getAsset()` fast path returns it
  first), so the `cacheSize` cap and `unloadCardTextures(true)` never freed duel art. If upstream reworks `loadAsset` or
  fixes this its own way, take theirs and drop ours; the check is that a loot screen frees the duel's card textures
  (`notes/r965-asset-climb.md`). Worth reporting upstream.
- **Retired in round 1096:** upstream #13006 tracks pending card loads and registers each when it completes
  (`updatePendingCardTextures`), so the queue-time registration was dropped in the 11.23 merge.

### Round 963 - the 40 h support ask always comes, and a 75 h splash
- `forge-gui-mobile/pom.xml` (STOCK): `<testSourceDirectory>test</testSourceDirectory>` (the module's `src` holds the
  main sources, so tests cannot sit in the default `src/test/java`) and a test-scope TestNG 7.10.2 (as `forge-gui`'s,
  jcommander not excluded - surefire's TestNG provider needs it). Only the new `test/` folder uses it; the jar and the
  Android build are unchanged. If upstream adds tests to this module, take their layout and move ours.
- `forge-gui-mobile/src/forge/adventure/data/SettingData.java` (STOCK, TFR fields): comments only - `supportNeverAsk`
  is now the "Not until 40 hours" button and stops only the 5 and 15 h asks; `supportLastAnswer` gains its new values.
- TFR files: `util/SupportPrompt.java` (the gating, the 75 h splash, the console), NEW
  `test/forge/adventure/util/SupportPromptTest.java`, NEW plane art `ui/support_75h.png` (a placeholder).

### Round 961 - the engine to the 11.04 daily (upstream `a4281f7e58b`)
- `forge-gui-mobile/src/forge/adventure/data/RewardData.java` (STOCK): the one text conflict. Upstream's #12568
  (`8accaa1d31e`) added `resolveNamedCard` for the Union pool and the named-card branch; ours kept whole
  (`finishUnionCard`, `namedCardOrSubstitute`, rounds 373/699 and 2026-08-15), so upstream's helper is not in our file.
  On the next merge: any upstream edit near those two branches conflicts again; keep the edition gate.
- `forge-gui-mobile/src/forge/adventure/util/CardUtil.java` (STOCK): took upstream's `getCardByNameAndEdition` (all
  printings searched, not only the default one when "all card variants" is off). Merged clean.
- `forge-gui-desktop/src/main/java/forge/menus/HelpMenu.java` (STOCK): the unused static import of
  `ForgeConstants.GITHUB_FORGE_URL` removed (checkstyle). If upstream starts using it again, take theirs.
- `forge-gui/res/adventure/The Forsaken Realms/config.json`: `engineBuildVersion` 11.04 (plane file, for the packager's
  base check).
- Merged clean beside our edits, for the next conflict pass: `MagicStack` (round 958's `onNextTurn` clear untouched;
  upstream's edit is in `resolveStack`), `PhaseHandler` (round 929 beside upstream's priority and `isPlayerNextTurn`),
  `UndoManager` (round 898's `snapshotObjects()` on the delta memento), `AiController`, `ComputerUtil`,
  `ComputerUtilCard`, `PlayerControllerAi`, `AttachAi`, `PumpAi`, `AdventurePlayer`, `ConsoleCommandInterpreter`,
  `CardRenderer`, `AbstractPreferences`, `ForgePreferences`, `en-US.properties`.

### Round 958 - a cast spell's board snapshot is let go when its turn is over (OOM on big boards)
- **`forge-game/src/main/java/forge/game/zone/MagicStack.java`** (STOCK) - `onNextTurn()`: before
  `this.thisTurnCast.clear()`, every SA in `thisTurnCast` gets `setLastStateBattlefield(CardCollection.EMPTY)` and
  `setLastStateGraveyard(CardCollection.EMPTY)`, and one `[TFR-LKI] turn over: N spell(s) cast, M last-state card(s)
  let go` line (only when M > 0, never in a simulation copy). Plus the `CardCollection` import. Marked `TFR round 958`.
  - **Why:** `addAndUnfreeze` gives each cast spell's `castSA` copy an LKI copy of the whole battlefield and graveyard
    (17.6 KB a card) and stock never drops it. It lives as long as the cast permanent, or as long as any token the
    spell made (`Card.tokenSpawningAbility > hostCard > castSA`). That's casts x board, ~80% of a 160-permanent duel's
    own heap: the 118-permanent OOM on a 512 MB phone (`C:\CLAUDE\PROJECTS\TFR1\notes\oom-measure.md`).
  - **Readers checked:** code graph `affected` on `SpellAbility.getLastStateBattlefield` (13 callers) /
    `getLastStateGraveyard` (11), `setLastStateBattlefield`/`setLastStateGraveyard` (4 each: `addAndUnfreeze`,
    `AiController.playDecision`, `ReplacementHandler.executeReplacement`, `CardCopyService.getLKICopy`); Grep agrees.
    The only reads of a `castSA`'s lists are `AbilityUtils.xCount`'s `...WithFallback` (11 instants/sorceries, at
    their own resolution) and `Count$Presence_` (4 instants, Scaleguard Sentinels, Orator of Ojutai's enter trigger),
    all in the cast turn. EMPTY, not null: it's what `CardCopyService.getLKICopy` already gives every LKI copy's
    `castSA`, and three readers would NPE on null.
  - **Test:** `forge-gui-desktop/src/test/java/forge/ai/CastLastStateClearTest.java` (new).
  - **Upstream:** `upstream/master` 668115ef33d (2026-11-02) has the same code. Worth reporting upstream later (not
    posted). If upstream reworks `thisTurnCast` or where `castSA` gets its lists, move the loop with it.

### Round 960 - the golden Capitol's own Teleporter
- **`forge-gui-mobile/src/forge/adventure/character/ShopActor.java`** (STOCK) - `draw()`: the TELEPORTER branch (TFR's,
  2026-08-10) calls `EconomyBuildings.getTownTeleporterSprite(teleporterAnimTime)` instead of picking portal4's
  Active/Closed itself. Mod file: `util/EconomyBuildings.java`.

### Round 957 - more adventure music (a plane's music adds to common's)
- `forge-gui/src/main/java/forge/sound/SoundSystem.java` (STOCK): new static `planeMusicAddsToCommon` with
  `setPlaneMusicAddsToCommon(boolean)` (invalidates the playlists on a change), and `findMusicFiles(MusicPlaylist)`:
  `findMusicDirectory`'s folder, plus `adventure/common/music/<playlist>/` when the flag is on and that folder is the
  plane's own (player overrides in `custom/` and `cache/` keep stock behavior); a `[TFR-Music] <playlist> N tracks`
  line. `findMusicDirectory` itself is unchanged.
- `forge-gui/src/main/java/forge/sound/MusicPlaylist.java` (STOCK): `getRandomFilename` loads through
  `SoundSystem.findMusicFiles`; stock's shared `isInvalidated` boolean is a static `generation` counter with a
  per-playlist `loadedGeneration` (stock cleared the one flag on the first playlist's reload, leaving the others stale);
  a `[TFR-Music] <playlist> plays <file>` line per pick. Follow-up: a list is also re-read when
  `GuiBase.getAdventureDirectory()` changed since it was loaded (`loadedAdventureDir`), and a fresh list
  (`mostRecentTrackIdx < 0`) picks any track; `findMusicFiles` skips the merge when the plane folder is common itself.
  **Upstream bugs worth reporting later (not posted):** (1) the shared static `isInvalidated` flag is cleared by
  whichever playlist reloads first, so the other 11 keep stale lists after a music-set change; (2) MENUS is read
  while `Forge.openAdventure` has the adventure directory at common and is never re-read after `StartScene` sets
  the plane, so a plane's own `music/menus` never plays; (3) a fresh list never picks its first file.
  Callers checked (code graph, Grep agrees): `getRandomFilename` 1 (`SoundSystem.changeBackgroundTrack`),
  `invalidateMusicPlaylist` 7 (signature unchanged; it now resets every playlist), `findMusicDirectory` unchanged.
- `forge-gui-mobile/src/forge/adventure/util/Config.java` (STOCK): after `applyDigitalOnlyEditions()`, one line passes
  `configData.planeMusicAddsToCommon` to `SoundSystem.setPlaneMusicAddsToCommon` (the base config, before any save's
  custom-difficulty copy).
- `forge-gui-mobile/src/forge/adventure/data/ConfigData.java` (STOCK): `planeMusicAddsToCommon` (false).
- `forge-gui-android/pom.xml` (STOCK): one `<exclude name="res/adventure/The Forsaken Realms/music/**/pc_*" />` on the
  `assets.zip` copy's adventure fileset (the PC-only tracks).

### Round 955 - the clean font in the skin's widget styles
- `forge-gui-mobile/src/forge/adventure/util/Controls.java` (STOCK): `getSkin()` calls `TfrFonts.restyle(skin)` before
  returning (one line; restyle runs once per skin object).
- `forge-gui-mobile/src/forge/adventure/util/UIActor.java` (STOCK): `readTableProperties` `"font"` - after the stock
  line sets the shared default LabelStyle's font, it is set to `TfrFonts.bitmapFont()` when the clean font is on.
- (`TfrFonts.java` is TFR's own file.)

### Round 954 - Inn events: the town's color shard, an even pick, different sets at neighboring Inns
- `forge-gui-mobile/src/forge/adventure/data/AdventureEventData.java` (STOCK): a new constructor
  `(seed, format, playerTown, innPointID)` and overloads `pickCardBlockByFormat(format, playerTown, innPointID)` /
  `pickWeightedCardBlock(format, playerTown, innPointID)` (the old signatures pass null). In `pickWeightedCardBlock`:
  the `selectSetPool()` tier filter runs only when `innUniformBlockPick` is off; `eventPool` takes the town color
  (`EditionProgression.innEventEditionCodes`); before the random pick, blocks sharing a set with `setsShowingNearby()`
  are dropped (fallback: every legal block); a `[TFR-InnEvent]` line. New helpers `innTownById`, `setsShowingNearby`.
- `forge-gui-mobile/src/forge/adventure/util/AdventureEventController.java` (STOCK): `createEvent(pointID, playerTown)`
  passes `pointID` to the new constructor for Draft and Sealed.
- `forge-gui-mobile/src/forge/adventure/scene/InnScene.java` (STOCK): `promptRerollEvent` passes
  `localPointOfInterestId` to `pickCardBlockByFormat`.
- `forge-gui-mobile/src/forge/adventure/data/ConfigData.java` (STOCK): `innColorShardEvents`, `innUniformBlockPick`
  (false) and `innSpreadNearbyTowns` (0).
- Round 954 (follow-up): `AdventureEventData.pickWeightedCardBlock` also gives a neutral town's Inn the color of the
  nearest AI color town or capital when `innNeutralNearestColor` is on (new helper `nearestAiColor`; the
  `[TFR-InnEvent]` label reads "neutral, nearest <color>"); `ConfigData.innNeutralNearestColor` (false).

### Round 947 - the desktop world-generation text
- **`forge-gui-mobile/src/forge/screens/TransitionScreen.java`** (STOCK) - in the progress-bar block, an
  `else if (isWorldGen)` after round 883's Android branch: the desktop bar text `message + lblWorldGenDesktopWait`.
- **`forge-gui/res/languages/en-US.properties`** (STOCK, shared) - new key `lblWorldGenDesktopWait`, after
  `lblKeepAppOpen`.

### Round 946 - Classic-only files left out of the packages
- `forge-gui-android/pom.xml` (STOCK): seven `<exclude>` lines on the `assets.zip` copy's `res/**` fileset
  (`res/puzzle/**`, `res/tutorial/**`, `res/music/menus/**`, `res/music/match/**`, `res/quest/world/*/*/**`,
  `res/conquest/**/*.dck`, `res/lists/net-decks-archive-*.txt`), the same list as
  `standalone-packaging/build_standalone.py`'s `classic_only()` (not an engine file). No stock res file is deleted.
  Upstream adding a res folder that only Classic reads would need a new line in both.

### Round 945 - TFR is Adventure only (no Classic)
- `forge-gui-mobile/src/forge/Forge.java` (STOCK): a new `isClassicLocked()` (the plane's base `ConfigData.adventureOnly`);
  `openHomeDefault()` opens the adventure instead when it is set; `switchToClassic()` returns before its transition; the
  post-load `postRunnable` in `afterDbLoaded` turns a non-Adventure `selector` into "Adventure" before
  `if (selector.equals("Adventure"))`. Each logs `[TFR-Classic]` and is marked `round 945`.
- `forge-gui-mobile/src/forge/adventure/data/ConfigData.java` (STOCK): `adventureOnly` flag, false by default.
- Plane copies of `adventure/common/ui/start_menu.json` and `start_menu_portrait.json` in `The Forsaken Realms/ui/`
  (no "Switch" button; landscape Exit 160 wide). When upstream changes the common files, re-copy them and drop the
  Switch button again.

### Round 943 - the Bounty
- `forge-gui-mobile/src/forge/adventure/scene/DuelScene.java` (STOCK): `enter()` calls `StreakBounty.beginDuel()` and sets
  a local `bountyDuel` before the seat loop; each seat calls `StreakBounty.scoreSeat(...)` right before the
  "add extra cards for challenger mode" block; `afterGameEnd` calls `StreakBounty.onDuelEnded(...)` right after
  `WrathHunt.onDuelEnded`, with the same condition. Each marked `round 943`.
- `forge-gui-mobile/src/forge/adventure/stage/MapStage.java` (STOCK): `getReward` calls `StreakBounty.applyBounty(loot,
  currentMob)` right after `WrathHunt.applyBounty`.
- `forge-gui-mobile/src/forge/adventure/stage/WorldStage.java` (STOCK): the same call after `WrathHunt.applyBounty` in
  `setWinner`'s loot; `clearCache` calls `StreakBounty.resetSessionState()` after `WrathHunt.resetSessionState()`.
- `StreakBounty`, `TuningData`, `TfrPlates` and `JournalScene` are TFR's own.

### Round 941 - a timer race no longer crashes a duel at its first priority

- `forge-gui/src/main/java/forge/gamemodes/match/AbstractGuiGame.java` (STOCK): `awaitNextInput` keeps its new `TimerTask`
  in a local `task`, stores it in `awaitNextInputTask`, and schedules `task` (was: the field) inside a catch of
  `IllegalStateException` that logs `[TFR-InputTimer]`. Marked `TFR round 941`. Upstream `master` has the old code (an
  upstream PR candidate); if upstream fixes the race its own way, take theirs and drop this.
- `forge-gui/src/test/java/forge/gamemodes/match/AbstractGuiGameShould.java`: new test, three threads race
  `awaitNextInput` and `cancelAwaitNextInput`. It reads the private field `awaitNextInputTimer` by name (reflection): if
  upstream renames it, the test fails at setup.

### Round 939 - a running game can change its level

- `forge-gui-mobile/src/forge/adventure/player/AdventurePlayer.java` (STOCK): a `levelHistory` field ("Hard@0,Normal@34"),
  reset in `clear()` and `updateDifficulty` (New Game+), read in `load()` (absent = ""), stored only when not empty;
  `getLevelHistory` / `setLevelHistory`; the load's round-934 `startingSets` line is followed by
  `CustomDifficulty.startingSetsOf` for a game that changed level.
- `forge-gui-mobile/src/forge/adventure/scene/SaveLoadScene.java` (STOCK): `getSaveFileSuffix` writes
  `CustomDifficulty.slotName` (was `displayName`); `presetOf` is public and reads "Normal (from Hard)" and "Custom
  (Normal, from Hard)".
- `forge-gui-mobile/src/forge/adventure/scene/PlayerStatisticScene.java` (STOCK): the Difficulty line uses
  `CustomDifficulty.levelName` and a small `levelNote` ("(from Hard)").
- `forge-gui-mobile/src/forge/adventure/scene/SettingsScene.java` (STOCK): the Difficulty row's sub-line starts with
  `levelDetail` ("Changed on day 34.") and its default text says "or the level".

### Round 934 - small fixes, Android memory and privacy from the Fable review

- `forge-gui-desktop/src/test/java/forge/game/SpellbookNamesTest.java`: new test, every `Spellbook$` name in the card scripts is a card (round 931's typo). If upstream renames a card a spellbook names, this fails until the script follows.
- `forge-gui-mobile/src/forge/adventure/scene/SettingsScene.java` (STOCK): Export Logs calls `LogShare.exportScrubbed` in place of stock `LogExporter.exportLogs` (which it still uses underneath). (P3-57)
- `forge-gui-mobile/src/forge/adventure/scene/ShopScene.java`, `AdventureDeckEditor.java` (STOCK): `lblSellAllConfirm`'s gold amount is passed as a String. `RewardScene.java`, `stage/WorldStage.java` (STOCK): "you have N" gets its icon in three dialogs. (P3-56)
- `forge-gui-mobile/src/forge/adventure/world/World.java` (STOCK): `getOrBuildNativePattern` nulls `structure.image` after `initialize()`. (P3-23)
- `forge-gui-mobile/src/forge/adventure/stage/WorldBackground.java` (STOCK): the three chunk arrays are sized by `getWidthInChunks() + 1` / `getHeightInChunks() + 1`, not in tiles; `loadChunk` checks its bounds. (P3-26)
- `forge-gui-mobile/src/forge/adventure/world/WorldSave.java` (STOCK): `load()` clears `lastLoadError` first. (P3-1)
- `forge-gui-mobile/src/forge/adventure/player/AdventurePlayer.java` (STOCK): `applyNewGamePlusCarry` clears `itemUses` with the items. (P3-3)
- `forge-gui-mobile/src/forge/adventure/scene/InventoryScene.java` (STOCK): Repair calls `reselect(data)`. (P3-16)
- `forge-gui-mobile/src/forge/adventure/world/World.java` (STOCK): TFR's `rebuildFogOfWarPixmap` disposes and nulls the pixmap when fog is off. (P3-24)
- `forge-gui-mobile/src/forge/adventure/world/World.java` (STOCK): `generateNew`'s `preventSystemSleep(false)` is in a `finally`. (P3-27)
- `forge-gui-mobile/src/forge/adventure/stage/WorldStage.java` (STOCK): `clearCache` nulls the three `pending*Message` fields. (P3-29)
- `forge-gui-mobile/src/forge/adventure/stage/WorldStage.java` (STOCK): `loadPOI`'s catch calls `MapStage.clearIsInMap()`. (P3-33)
- `forge-gui-mobile/src/forge/adventure/player/AdventurePlayer.java` (STOCK): the load sets `difficultyData.startingSets` from the configured preset before the custom knob. (P3-36)
- `forge-gui-mobile/src/forge/adventure/scene/MapViewScene.java` (STOCK): `done()` frees `miniMapTexture` a frame later when the scene is no longer current. (P3-55)
- `forge-gui-mobile/src/forge/error/BugReportDialog.java` (STOCK): `show` runs TFR's crash hooks before the no-screen return (at most 5 unshown a launch). (P3-59)
- `forge-gui/src/main/java/forge/error/ExceptionHandler.java` (STOCK): the archive `SimpleDateFormat` takes `Locale.ROOT`. (P3-61)
- `forge-gui-mobile/src/forge/adventure/util/Config.java` (STOCK): `saveSettings` writes a temp file and moves it over `settings.json`. (P3-2)
- `forge-gui-mobile/src/forge/adventure/scene/DuelScene.java` (STOCK): `initDuels` calls `ReloadJab.onDuelStarted` only when `!aiControlsPlayerSide` and the enemy has no `fixedDeck`. (P3-17)
- `forge-gui-mobile/src/forge/error/BugReportDialog.java` (STOCK): Report is hidden unless `io.sentry.Sentry.isEnabled()`; Save takes its width. (P3-58)
- `forge-gui-mobile/src/forge/adventure/util/RewardActor.java` (STOCK): round 723's comment reworded, no code. (P3-64)

### Round 932 - rules and state from the Fable review

- `forge-gui-mobile/src/forge/adventure/player/AdventurePlayer.java` (STOCK): `trimAutoSellPile(card, why)` (new); `removeCardsForResearch` calls it in place of its own past-the-owned-count trim; `sellAutoSellPile` trims every card on the pile before the sale.
- `forge-gui-mobile/src/forge/screens/match/MatchController.java` (STOCK): `finishGame`'s `disableWinLose` branch ends the duel on `isMatchOver() || DuelScene.instance().isLastGameDrawn()`.
- `forge-gui-mobile/src/forge/adventure/character/EnemySprite.java` (STOCK): `ownData()` (new, a per-sprite copy made once); `overrideDeck` writes to it.
- `forge-gui-mobile/src/forge/adventure/stage/MapStage.java` (STOCK): the placement's `speed` and `flying` go to `mob.ownData()`, not the shared `getData()`.
- `forge-gui-mobile/src/forge/adventure/stage/MapStage.java` (STOCK): `loadMap` sets `effect = null` before reading the level's `dungeonEffect`.
- `forge-gui-mobile/src/forge/adventure/stage/MapStage.java` (STOCK): `dungeonFailedDialog`'s click listener is one-shot (`exited`) and calls `hideDialog()` before `exitDungeon`.
- `forge-gui-mobile/src/forge/adventure/world/World.java` (STOCK): `generateNew`'s TFR reset block also clears `bonfires` and `yinYangAnchor` and bumps their stamps.
- `forge-gui-mobile/src/forge/adventure/world/World.java` (STOCK): TFR's `applyDayNightTerrainLife` masks the road bits (`& ~roadMask()`).
- `forge-gui-mobile/src/forge/adventure/player/AdventurePlayer.java` (STOCK): `create()` copies `rewardMaxFactor` with the other difficulty fields (upstream leaves it out). Drop this line if upstream adds it.
- `forge-gui-mobile/src/forge/adventure/player/AdventurePlayer.java` (STOCK): `expectedPackSellPrice(set)` (new), a pack's average resale from its set's booster template.
- `forge-gui-mobile/src/forge/adventure/scene/RewardScene.java` (STOCK): the shop button floors a `CardPack` at `expectedPackSellPrice + 1`, next to round 843's card floor; the floor log line says "card(s) or pack(s)".
- `forge-gui-mobile/src/forge/adventure/scene/SpellSmithScene.java` (STOCK): with `spellsmithPaysFirst`, `pullCard` pays (`payPull()`, new) and hides Decline; `acceptSmithing` pays only when the pull did not (`paidAtPull`). Flag off = stock.
- `forge-gui-mobile/src/forge/adventure/data/ConfigData.java` (STOCK): `spellsmithPaysFirst` (false).

### Round 931 - the must-fix list before 1.26

- `forge-gui/res/cardsfolder/t/thoughtsteal_sprites.txt` (STOCK card script): the spellbook's "Vendillion Clique" is "Vendilion Clique", where `DraftEffect` threw on the unknown name. Drop this line when upstream fixes its typo.
- `forge-gui-mobile/src/forge/adventure/world/WorldSave.java` (STOCK): `filenameToSlot` accepts a numbered slot only when the whole name matches `\d{1,9}_save_slot\.sav`, where any `_...sav` name reached `parseInt` and an Explorer copy threw.
- `forge-gui-mobile/src/forge/adventure/stage/GameStage.java` (STOCK): `act()`'s `checkPendingCapitolDefense` call (TFR's) is gated on `capitolDuelCanStart`: this stage is `WorldStage`, `GameScene` is current, not paused, no `onEndAction`, no pending result task.
- `forge-gui-mobile/src/forge/adventure/stage/WorldStage.java` (STOCK): `currentMobIsCapitolDefense = false` at the collision duel, `startTownAssault`, `startGuardDuel` and `startChestDuel`, each marked `round 931`.
- `forge-gui-mobile/src/forge/adventure/scene/StartScene.java` (STOCK): Continue's failure branch calls `showContinueFailed()` (new), the load error in a dialog; `updateResumeContinue` and `enter` hide Resume and Save while `WorldSave.isSaveBlocked()`.
- `forge-gui-mobile/src/forge/adventure/world/WorldSave.java` (STOCK): `isSaveBlocked()`, a getter for round 183's `saveBlocked`.

### Round 930 - a big batch of life-gain triggers no longer draws its own duel

- `forge-game/src/main/java/forge/game/zone/MagicStack.java` (STOCK): a `triggerLows` field and one line in `isRepeatingTrigger` before the count, `LoopBreaker.newLowStartsOver(triggerLows, triggerRepeats, id, size())`, so a chain starts over on a stack lower than it has seen. Both marked `TFR round 930`. If upstream changes `triggerRepeats`' key or where it clears, keep the call next to the `merge`.
- `forge-game/src/main/java/forge/game/LoopBreaker.java` (TFR file): `newLowStartsOver`, `State.triggerLows`, the call in `onStackAdd`, a log line, and `(in a rollout)` on a copy's draw line.
- `forge-gui-desktop/src/test/java/forge/game/LoopBreakerTest.java`: five tests added.

### Round 929 - an AI attack that can't pass no longer freezes the duel

- `forge-game/src/main/java/forge/game/phase/PhaseHandler.java` (STOCK): `declareAttackersTurnBasedAction`: two locals, an `AttackRetryLimit.giveUp` check before each retry that can break the loop, and the failed step noted at the `validate` and cost failures. `removeAbsentCombatants`'s result is now kept in `absent`. All marked `TFR round 929`.
- `forge-game/src/main/java/forge/game/combat/AttackRetryLimit.java`: new file.
- `forge-ai/src/main/java/forge/ai/simulation/GameCopier.java` (STOCK): after `checkStateEffects`, in the declare-attackers step, `initConstraints()` on the copied combat, marked `TFR round 929`. If upstream moves the `Combat` copy below the state check, drop this.

### Round 928 - Settings fits in portrait

- `forge-gui-mobile/src/forge/adventure/scene/SettingsScene.java` (STOCK): in portrait only, `backgroundUrlCell.width(130)`, where upstream's hidden URL field's preferred 150 pushed every control past the pane.

### Round 927 - the end-of-duel dialog runs once

- `forge-gui-mobile/src/forge/adventure/scene/DuelScene.java` (STOCK): `GameEnd`'s `exitChain` is guarded by a local `AtomicBoolean`.
- `forge-gui-mobile/src/forge/adventure/stage/MapStage.java` (STOCK): `setWinner` sets aside a result with a null `currentMob`.

### Round 926 - the printing index is built at a load, not in a win

- `forge-gui-mobile/src/forge/adventure/world/WorldSave.java`: one line in `load()`, `PrintingIndex.preload`.
- `forge-gui-mobile/src/forge/adventure/player/AdventurePlayer.java` (STOCK): `maybeNotifyResearchThreshold` also catches `OutOfMemoryError`, logging once (`researchNoticeFailed`); one `preload` line after research completes.

### Round 925 - a dungeon chest rolls the same on a reload

- `forge-gui-mobile/src/forge/adventure/character/RewardSprite.java` (STOCK): `getRewards()`'s one-time fill runs inside `ResourceSpawns.rollSeeded` and calls `generate(false, false)`, with one `[TFR-PickupSeed]` line. Upstream's cache and round 289's restriction stay as they were.

### Round 924 - the AI's wait on Android is capped

- `forge-ai/src/main/java/forge/ai/AiController.java` (STOCK): a field `liteTimeoutTurn`; `noteLiteTimeout()` and `prioritySessionNanos()`; `chooseSpellAbilityToPlay` asks the second for its session's time, and `chooseSpellAbilitiesToPlayFromList`'s `TimeoutException` branch calls the first. All marked `TFR round 924`. In upstream's fastest-moving file, so check all four sites at a merge.
- `forge-ai/src/main/java/forge/ai/LiteTurnCap.java`: new file.

### Round 923 - three more card lists, and the Spellsmith frees its card
- `forge-game/src/main/java/forge/game/card/CardView.java`: `getMustBlockCards`, `getMergedCardsCollection` and `getChosenCards`
  use round 919's `copyOf`.
- `forge-gui-mobile/src/forge/adventure/scene/SpellSmithScene.java`: new private `removeRewardActor`, in place of the three
  `rewardActor.remove()` calls; it disposes the actor through `removeTooltip()`.

### Round 921 - a save that failed to load can't overwrite the good backup
- `forge-gui-mobile/src/forge/adventure/world/WorldSave.java`: `load()` adds a file that failed to load to `brokenSaves`
  (`readFailed || loadTouchedLiveState`; a refused format stays out) and logs it; `writeSaveSnapshot`'s rotation gets an
  `else if (broken)` that calls `keptBackup`. On a merge: keep both, and keep the mark ahead of `rollBack`.

### Round 920 - item cards free their frame buffers
- `forge-gui-mobile/src/forge/adventure/util/RewardActor.java`: new `ownedBuffers`, `disposed`, `newOwnedBuffer` and
  `freeOwnedBuffers`; the three `getItemFrameBuffer` calls (`renderPlaceholderUnguarded`, `processSprite`, `setItemTooltips`) go
  through `newOwnedBuffer`; `dispose()` frees the buffers and its comment is corrected; `getTooltipFaceImage` returns null once
  disposed. On a merge: any new `getItemFrameBuffer` call in this file goes through `newOwnedBuffer`. `Assets.java` is unchanged.

### Round 919 - the render thread reads copies of a card's lists
- `forge-game/src/main/java/forge/game/GameEntityView.java`: `getAllAttachedCards` returns a copy through `toArray()`, nulls left
  out, `List.of()` when null or empty; `getAttachedCards` filters that copy with `removeIf`, not a stream. Imports: `ArrayList` in,
  `Objects` and `Collectors` out. On a merge: keep the copy if upstream rewrites either.
- `forge-game/src/main/java/forge/game/card/CardView.java`: new private `copyOf(TrackableProperty)`, used by `getEncodedCards`,
  `getUntilLeavesBattlefield`, `getGainControlTargets`, `getImprintedCards`, `getExiledCards`, `getHauntedBy`, where each had
  `Objects.requireNonNullElse`. Same return type.
- New tests, ours: `forge-game/src/test/java/forge/game/GameEntityViewTest.java`, `forge-game/src/test/java/forge/game/card/CardViewListsTest.java`.

### Round 917 - the engine to the 11.01 daily (upstream `5a09fa8cc5d`)
- `forge-gui-mobile/src/forge/screens/match/CardFlightOverlay.java`: upstream's new splatter gate also skips SUPERFAST, as
  `FCardPanel` does (one line). Any new speed gate upstream adds needs the same check.
- `forge-gui-mobile/src/forge/adventure/util/RewardActor.java`: `setItemTooltips` keeps round 907's version over upstream's
  same fix (#12550), with `drawing` for upstream's `batchStarted` and upstream's comment on the `finally`.
- `forge-gui/res/adventure/The Forsaken Realms/config.json`: `engineBuildVersion` 11.01 (plane file, for the packager's
  base check).
- Merged clean beside our edits, for the next conflict pass: `AiController`, `ComputerUtil`, `PlayerControllerAi`, `Game`,
  `GameAction`, `Player`, `UndoManager`, `MagicStack`, `MatchController`, `VPlayerPanel`, `FCardPanel`, `en-US.properties`,
  `IGuiGame`, `ForgeConstants`.

### Round 916 - `[TFR-Launch]`
- `forge-gui-android/src/forge/app/Main.java`: new `describeLaunch`, `logLaunch`, `launchText` and `RELAUNCHED_FROM`; one line in
  `onCreate` after `super.onCreate`, one post in `loadGame`, one call at the top of `onPause`; `startFreshProcess` and
  `logRelaunch` carry the text across the relaunch. Logging only. Android only. `MemoryWatch` and `SessionLog` are TFR's own.

### Round 915 - the Journal's streak marker and Alt-click
- `forge-gui-mobile/src/forge/adventure/stage/GameStage.java` (STOCK): `touchDown` calls `JournalScene.altClick` after its pause guard, and returns if it took the click (round 915).
- `forge-gui-mobile/src/forge/adventure/stage/GameHUD.java` (STOCK): new `showBanner(text)` (a banner the notice log does not keep) and `holdsInput()` (round 915).
- `forge-gui-mobile/src/forge/adventure/player/AdventurePlayer.java` (STOCK): new `winStreakCards` and `winStreakCardNames`, moved out of DuelScene (round 915).
- `forge-gui-mobile/src/forge/adventure/scene/DuelScene.java` (STOCK): the streak's card loop and `streakNote`'s names call those two (round 915).

### Round 912 - the ROUTED badge's buffer
- `forge-gui-mobile/src/forge/adventure/stage/GameStage.java` (STOCK): `getDefeatBadge()` returns the new private
  `DefeatBadge`, a 352x400 `FBufferedImage` (stock: 176x200), drawn at the buffer's size. The private `showImageDialog` keeps the
  image `Cell` and sets its width to 176 for a `DefeatBadge`, so the dialog stays as wide as it was; every other image dialog
  takes stock's height-only cell. The art is the plane's own `ui/defeat.png`; stock's `common/ui/defeat.png` is unchanged.

### Round 910 - sheet keys and page-sized page keys
- `forge-gui-mobile/src/forge/adventure/scene/UIScene.java` (STOCK): in `keyPressed`, `ScrollUp` and `ScrollDown` move
  `Math.max(20f, pane height * 0.8f)`, not 20. Every plane gets it, a behavior change with no flag.
- `forge-gui-mobile/src/forge/adventure/scene/PlayerStatisticScene.java` (STOCK): a `keyPressed` override (J, L) and `keyHint`,
  behind `RealmJournal.enabled` and `Ascendance.isActive`.

### Round 908 - fitted-text catches log what failed
- `forge-gui-mobile/src/forge/Graphics.java`: `fitText` and `drawFittedText`'s catches call the new `reportTextFailure`, once a
  launch per catch. The forced English is unchanged.

### Round 907 - a failed reward card closes its batch
- `forge-gui-mobile/src/forge/adventure/util/RewardActor.java`: `setItemTooltips`, `processSprite` and
  `renderPlaceholderUnguarded` end the batch and frame buffer in a `finally`; the first two catch and log; one `title`
  variable and one `layout.setText` in `setItemTooltips`. Re-check the indented `processSprite` body at a merge.
- `forge-gui-mobile/src/forge/Adventure.java`: the render catch calls the new `closeOpenFrame()`.

### Round 906 (follow-up) - a place with no template is left out of a load
- `forge-gui-mobile/src/forge/adventure/pointofintrest/PointOfInterest.java`: new `static boolean loadable(SaveFileData)`.
- `forge-gui-mobile/src/forge/adventure/pointofintrest/PointOfInterestMap.java`: `load` skips what `loadable` refuses.

### Round 906 (follow-up) - seed caches reset per world
- `forge-gui-mobile/src/forge/adventure/world/World.java`: new `resetSeedCaches()` and `seedCacheGeneration`; `generateNew`'s two
  cache clears now call it, `load` calls it when the seed changed; `buildColorlessRedirectStructuresBlocking` checks the
  generation before caching; `getColorlessRedirectStructuresIfReady` builds again if the generation moved.

### Round 906 (follow-up) - console catch, the Wrath's fade, a mage's tier mid guard fight
- `forge-gui-mobile/src/forge/adventure/stage/ConsoleCommandInterpreter.java`: `command()` gets a `catch (RuntimeException)`
  between the round 717 `try` and `finally`; it rethrows for an item's command.
- `forge-gui-mobile/src/forge/adventure/stage/WorldStage.java`: `clearCache()` zeroes `debugSkipDays`; `removeWrathHunter`
  (TFR's) drops the pair itself in the fade branch; the `save()` block for `RoamingGuardRuntime.duellingMage()` uses
  `EnemyTiers.saveName`.

### Round 902 - the win-ratio record is kept past a reload
- `forge-gui-mobile/src/forge/adventure/player/AdventurePlayer.java`: `recordRecentDuel` and `cheatSetRecentDuels` call
  `ReloadJab.keepRecentDuels`; new `restoreRecentDuels(String)`.

### Round 903 - the Level sheet button in portrait
- `forge-gui-mobile/src/forge/adventure/scene/PlayerStatisticScene.java` (STOCK): in the Ascendance label, portrait only, the
  heading is `[%90]`, the title takes its own line, Power is its icon and the amount, the blessing text and `Doppelganger.headBlessing` take the sheet's `size`, and the gap under the button is 1. Inside TFR's existing Ascendance block.

### Round 906 (follow-up) - a Bank balance stops at the top
- `forge-gui-mobile/src/forge/adventure/pointofintrest/PointOfInterestChanges.java`: `addBankBalance` (TFR's own method in a
  stock file) sums in long and clamps to `Integer.MAX_VALUE`. No stock line changed.

### Round 901 - a relaunch into a disposed process starts a new one
- `forge-gui-android/src/forge/app/Main.java`: `onCreate` gets a `Forge.isDisposed` check right after `super.onCreate`; new
  `startFreshProcess()`, `logRelaunch()`, `RELAUNCHED_AT`; one post in `loadGame`. On an upstream merge: if `Forge.dispose()`
  stops setting `isDisposed`, or upstream makes a relaunch re-init properly, this check has to change with it. Android only.

### Round 899 (follow-up) - trophy lines wrap
- `forge-gui-mobile/src/forge/adventure/scene/PlayerStatisticScene.java` (STOCK): `addAchievementRow` wraps its label at
  `scrollWindow`'s width less 76. No flag: stock planes get the wrap too.

### Round 899 - the Journal is this run only; the sheet shows only Achievements
- `forge-gui-mobile/src/forge/adventure/scene/PlayerStatisticScene.java` (STOCK): behind `RealmJournal.enabled()`, a block in
  the constructor after `window.add(root)` runs `toggleScroller()`, hides `toggleAward` and resizes Quests (and Back in
  landscape); `enter()` returns before the record loop. Off, the stock path runs unchanged. The stock ui jsons are untouched.

### Round 898 - a save out of memory, the lower save peak, the exit reason
- `forge-gui-mobile/src/forge/adventure/world/WorldSave.java`: `save` is a new wrapper that catches `OutOfMemoryError`
  and retries once; the old body is `writeSave`. New `retryAfterOutOfMemory`, `outOfMemory`, `saveFailure()`,
  `clearSaveFailure()`, `storeAndRelease`, `ExactBytes`; the four `mainData.store` calls became `storeAndRelease`;
  `writeSaveSnapshot` adds one `mainData.clear()` after the write, before `validateSaveFile`. On an upstream change to
  `SaveFileData.store(String, SaveFileData)`, keep `storeAndRelease` writing the same stream: the save format depends on it.
- `forge-gui-mobile/src/forge/adventure/scene/SaveLoadScene.java`: `save()` gets an `else if` and `showSaveFailure()`.
- `forge-game/src/main/java/forge/game/undo/UndoManager.java`: one read-only method, `snapshotObjects()`, for the
  `[TFR-Memory]` line. No behavior change.
- `forge-gui-android/src/forge/app/Main.java`: nested `ExitReasons` and its post in `loadGame`, `[TFR-ExitReason]`.

### Round 897 - the Realm Journal
- **`forge-gui-mobile/src/forge/adventure/scene/PlayerStatisticScene.java`** (STOCK) - `enter()` takes a face from
  `EnemyAvatars.region` before falling back on `new EnemySprite(data).getAvatar()`; a Journal button (the blessing box in
  landscape, half of the Quests slot in portrait); a `leave()` that frees the avatar pages.
- **`forge-gui-mobile/src/forge/adventure/scene/DuelScene.java`** (STOCK) - `enter()`: a local `deckBuilt`, and after
  `recordRankBattled` a call to `RealmJournal.recordFought`.
- **`forge-gui-mobile/src/forge/adventure/player/PlayerStatistic.java`** (STOCK) - `foughtDecks`, an optional save key beside
  `arenaWins`, with `recordFoughtDeck` and `foughtDeck`, loaded, saved and cleared with the ranks.
- **`forge-gui-mobile/src/forge/adventure/data/ConfigData.java`** (STOCK) - `realmJournalEnabled`, default false.

Grouped by subsystem. Each entry: what changed, why (one line — full reasoning is in
`MOD_CHANGELOG.md`, search for the linked feature).

### Round 895 - three card prices come down
- **`forge-gui/res/adventure/common/world/cardprices.txt`** (STOCK) - `Channel` 200000 to 5000, `Demonic Consultation`
  20000 to 5000, `The Tabernacle at Pendrell Vale` 35000 to 8000. On an upstream merge keep these three values; every
  other row follows upstream.

### Round 893 - the quest card keeps the where-to-look hint
- **`forge-gui-mobile/src/forge/adventure/scene/QuestLogScene.java`** (STOCK) - `loadDetailsPane()`: after an active
  stage's description, a gray label with its prologue text when `stageHintOnCard` says so.
- **`forge-gui-mobile/src/forge/adventure/data/AdventureQuestStage.java`** (STOCK) - new `hintOnCard` field, copied in the
  copy constructor.
- **`forge-gui-mobile/src/forge/adventure/util/AdventureQuestController.java`** (STOCK) - new read-only
  `stageHintOnCard(questId, stageId)`, reading the template so saved quests have the hint; false when either is gone.

### Round 888 - a map owns only the textures it loaded
- **`forge-gui-mobile/src/forge/adventure/util/TemplateTmxMapLoader.java`** (STOCK) - `load()` collects the textures it
  creates in `ownTextures` and passes those to `setOwnedResources` (stock: all of `Assets.tmxMap()`, so disposing a map
  loaded to read its objects freed the tilesets of the map on screen). If upstream changes how `tmxMap` is filled, keep
  one owner per texture.

### Round 889 - each quest offer owns its dialog actions and tokens
- **`forge-gui-mobile/src/forge/adventure/data/DialogData.java`** (STOCK) - the copy constructor copies each `ActionData`
  (stock: `other.action.clone()`, which shared them with the quest template). `ActionData`'s copy constructor keeps a
  null flag null (`copyFlag`) and carries `grantRingGift`, `advanceCharacterFlag`, `setCharacterFlag`; its one other
  caller is `adventure-editor`'s `ActionEditor.copy()`. If upstream adds an `ActionData` field, add it there too: a
  quest dialog now loses any field that constructor misses.
- **`forge-gui-mobile/src/forge/adventure/data/AdventureQuestData.java`** (STOCK) - the copy constructor gives the quest
  its own `enemyTokens` and `otherTokens` (`copyTokens`); `replaceTokens(DialogData)` logs `[TFR-QuestRep]` per
  reputation action (`logReputationTown`).

### Round 890 - the raid reward reads icon first
- **`forge-gui-mobile/src/forge/adventure/scene/QuestLogScene.java`** (STOCK) - the raid page's reward line puts each
  icon before its number.

### Round 886 - the laurel and the open padlock
- **`forge-gui-mobile/src/forge/adventure/scene/NewGameScene.java`** (STOCK) - `setLockIcon` draws `ui/padlock_open.png`
  for an open box; the Doppelganger's race help says "the open padlocks".
- **`forge-gui-mobile/src/forge/adventure/scene/QuestLogScene.java`** (STOCK) - the raid page's reward and failure lines
  use `[+Reputation]`.
- **`forge-gui-mobile/src/forge/adventure/data/AdventureEventData.java`** (STOCK) - the Inn tournament's notice uses
  `ResourceGlyphs.reputation()`.
- **`forge-gui-mobile/src/forge/adventure/stage/GameHUD.java`** (STOCK) - `logReputation`'s line uses it too; forge.log
  keeps the word.

### Round 884 - New Game+ pays the kit's resources only on "Cards only"
- **`forge-gui-mobile/src/forge/adventure/player/AdventurePlayer.java`** (STOCK) - new character flag `ngPlusKeptPurse`,
  set in `applyNewGamePlusCarry`; `grantRingGift` holds back the four resources on it, in the reward list, the skip-intro
  grant, its log and its notice, and adds a notice for an empty city gift.
- **`forge-gui-mobile/src/forge/adventure/scene/SaveLoadScene.java`** (STOCK) - one line in the New Game+ dialog's note.

### Round 885 - log sharing sends every unsent log

- **`forge-gui-mobile/src/forge/adventure/data/SettingData.java`** (STOCK): `logShareOptInAt` and `logShareSent` after
  round 698's `logShareLastSent`. Fields only.

### Round 883 - leaving Android during world generation: proof and a warning
- **`forge-gui-android/src/forge/app/Main.java`** (STOCK) - `onPause` logs `[TFR-WorldGenPause]` around `super.onPause()`
  while `TransitionScreen.generatingWorld`; `loadGame` sets an `AndroidApplicationLogger` subclass after
  `initializeForView`, copying libGDX's "assuming deadlock" message to the log. If an upstream libGDX update rewords that
  message, the `contains` check stops matching, silently.
- **`forge-gui-mobile/src/forge/screens/TransitionScreen.java`** (STOCK) - `generatingWorld` flag, `isWorldGen()` (the old
  inline check), `generateWorld` wrapper in `onEnd`, the Android bar text from the fade's first frame.
- **`forge-gui/res/languages/en-US.properties`** (STOCK, shared) - new key `lblKeepAppOpen`, after `lblGeneratingWorld`.

### Round 882 - a Doppelganger's four boxes and their locks
- **`forge-gui-mobile/src/forge/adventure/player/AdventurePlayer.java`** (STOCK) - `RACE_SET_COUNT` public; new
  `raceSetStartsOpen`, `openRaceSets`; `rollRaceSets` keeps box order; `create()` passes a Doppelganger's open sets to
  `seedStartingEditions`.
- **`forge-gui-mobile/src/forge/adventure/scene/NewGameScene.java`** (STOCK) - `refreshStartingSets` builds four boxes
  plus lock images for an anySet race (`showSetLocks`, `setLockIcon`, `boxStartingSets`); `drawItem` never cuts a code in a
  narrow box; the race "?" text; agent hook `open<N>`.
- **`forge-gui-mobile/src/forge/adventure/scene/WorldStandingsScene.java`** (STOCK) - one word in the Doppelganger's Mod
  Details line.

### Round 881 (follow-up) - InfoTextScene's text color
- **`forge-gui-mobile/src/forge/adventure/scene/InfoTextScene.java`** (TFR's own file) - black through `[BLACK]` markup, not
  `label.setColor`, with `[WHITE]` around each `[+Name]`.

### Round 881 - resource icons in popups and buttons
- **`forge-gui-mobile/src/forge/toolbox/FButton.java`** (STOCK) - `symbolText()`, and both draw sites send a label
  holding `{` through TextRenderer, so `{Gold}` draws as a symbol. Any other label draws as before.
- **`forge-gui-mobile/src/forge/adventure/scene/DuelScene.java`** (STOCK) - `enter()` calls `ResourceGlyphs.register()`; the
  ante popup's text and buttons use `ResourceGlyphs.amount`.
- **`forge-gui-mobile/src/forge/screens/match/MatchController.java`** (STOCK) - the ante Re-roll prompts, the same.
- **`forge-gui-mobile/src/forge/adventure/scene/ShopScene.java`, `AdventureDeckEditor.java`** (STOCK) -
  `ResourceGlyphs.goldInText` around `lblSellAllConfirm`.
- **`forge-gui-mobile/src/forge/adventure/scene/NewGameScene.java`, `data/AdventureEventData.java`** (STOCK) - the glyph
  in the arguments of `advDifficultyEconomyImpacts`, and a `.replace` on `advDraftPrizesDesc`. `en-US.properties` is
  untouched.
- **`forge-gui-mobile/src/forge/adventure/util/RewardActor.java`** (STOCK) - `rewardAmount()` for the card title and tooltip.
- **`forge-gui-mobile/src/forge/adventure/stage/MapStage.java`, `player/AdventurePlayer.java`** (STOCK) - the single-reward
  pickup calls the new `addResourceMessage`.
- TFR files: `util/ResourceGlyphs.java` (new), `util/TownPillage.java`, `util/EconomyBuildings.java`, `util/ResourceSpawns.java`.

### Round 879 (follow-up) - the Doppelganger borrows a look after a win
- **`forge-gui-mobile/src/forge/adventure/player/AdventurePlayer.java`** (STOCK) - a saved `doppelLook` int (save key
  `doppelLook`, written only when >= 0; `clear()`, `load()` and `resetForNewGamePlus()` reset it); `spriteName()`,
  `spriteScale()` and `sprite()` read new private `lookRace()`; new `getDoppelLook`/`setDoppelLook` (the latter emits
  `onPlayerChangeList`, never emitted before).
- **`forge-gui-mobile/src/forge/adventure/scene/DuelScene.java`** (STOCK) - two one-line calls marked `// TFR round 879`
  in `afterGameEnd()`: `final boolean doppelDuel = Doppelganger.counts(...)` before `endRunnable`, and
  `Doppelganger.onDuelEnded(doppelDuel, winner)` right after the `recordStatistics` block.
- **`forge-gui-mobile/src/forge/adventure/scene/PlayerStatisticScene.java`** (STOCK) - one line marked `// TFR round 879`
  after the blessing text is set: `Doppelganger.headBlessing(blessingScroll, player)`.
- TFR file: `util/Doppelganger.java` (new).

### Round 879 - the Doppelganger player race
- **`forge-gui-mobile/src/forge/adventure/player/AdventurePlayer.java`** (STOCK) - a saved `raceSets` list (new save key
  `raceSets`, written only for a Doppelganger; `clear()` and `load()` reset it), set in `create()` and re-rolled in
  `resetForNewGamePlus()`; new statics `setChosenStartingSets(codes, race)`, `rollRaceSets`, `raceSetsFor`, getter
  `getRaceSets()`; TFR's `startingSetPool` and `seedStartingEditions` read them. No serialVersionUID change.
- **`forge-gui-mobile/src/forge/adventure/scene/NewGameScene.java`** (STOCK) - the set drop-downs get
  `setMaxListCount(10)`; `takeStartingSets()` passes the race; the Standard set list and the race "?" read the pool;
  agent hook `selectStartingSetsForAgent` takes a last `open`. One unused import dropped.
- TFR files: `data/RaceEditionData.java` (`anySet`), `util/EditionProgression.java` (`raceEntry`, `isAnySetRace`,
  `anySetPool`; `reservePlayerEditions` and both `raceEditionCodes` go through them), `scene/WorldStandingsScene.java`.

### Round 872 - a "Starting sets" custom difficulty knob
- **`forge-gui-mobile/src/forge/adventure/data/DifficultyData.java`** (STOCK) - new field `startingSets` (int, 0 = unset).
  Additive.
- **`forge-gui-mobile/src/forge/adventure/player/AdventurePlayer.java`** (STOCK) - `create()` and `updateDifficulty()`
  copy `startingSets`; TFR's `seedStartingEditions(race, chosen)` reads it through new static `startingSetCount`, takes
  the new-game picks (new `setChosenStartingSets`) and `startingSetPool(race)`.

### Round 873 - choose your starting sets on the new-game screen
- **`forge-gui-mobile/src/forge/adventure/scene/NewGameScene.java`** (STOCK) - a `startingSets` Table filled with
  drop-downs (`refreshStartingSets`, `fillSetBoxes`, `newSetBox`, `SetChoice`), refreshed on race/difficulty change and in
  `refreshDifficultyLabels`; `start()` and the createNewAdventureMap path call `takeStartingSets()`; the race "?" count
  from `AdventurePlayer.startingSetCount`; agent hook `selectStartingSetsForAgent`.
- TFR files: `scene/AgentSceneAccess.java`, `agent/AgentActions.java` (`startingsets` command), the plane's
  `ui/new_game.json` and `ui/new_game_portrait.json`.

### Round 868 - deadlines say the days left, never the absolute day
- **`forge-gui-mobile/src/forge/adventure/scene/QuestLogScene.java`** (STOCK) - the raid page's Time line drops
  "(until day N)". Text only, in TFR's own `loadRaidDetails`.
- **`forge-gui-mobile/src/forge/adventure/scene/InnScene.java`** (STOCK) - the won-tournament line reads "Won - back
  next week" instead of "Won - next on day N". Text only.
- **`forge-gui-mobile/src/forge/adventure/stage/GameHUD.java`** (STOCK) - `openNoticeLog()`'s day label goes through new
  `logDayLabel(String)` ("W1 D3", the HUD clock's week and day).
- TFR files: `scene/CustomDifficultyScene.java`, `scene/WorldStandingsScene.java`, `util/BalanceSheet.java`.

### Round 865 - a raid's Details page in the quest log
- **`forge-gui-mobile/src/forge/adventure/scene/QuestLogScene.java`** (STOCK) - each pillage row gets a Details button;
  new `loadRaidDetails(String)` fills the quest details pane (the Track button reads "Show on Map" there) with a
  `RaidMiniMap`, freed by new `disposeRaidMap()` in `backToList()` and `back()`. Stock's quest rows and `loadDetailsPane`
  are unchanged. Follow-up: new `collapseAbandonRow(boolean)` folds the hidden Abandon row in portrait on the
  raid page; `loadDetailsPane` restores the cell (default heights, stock's `padTop(5f)`).
- **`forge-gui-mobile/src/forge/adventure/scene/MapViewScene.java`** (STOCK) - new `focusOn(Vector2)` and field `focus`;
  `enter()` scrolls to it once, after its scroll to the player. Additive.
- TFR files: `util/RaidMiniMap.java` (new), `util/TownPillage.java` (`questLogRows` returns ids, `Raid`, `raid(id)`).

### Round 864 - a dialog gate can no longer be walked through by bumping it
- **`forge-gui-mobile/src/forge/adventure/stage/MapStage.java`** (STOCK) - `resetPosition()` clears `positions` after
  stepping the player back and seeds it with that spot (stock left the queue holding the bump's inside spot, so a
  second bump stepped the player into the gate). Upstream has the same bug; if upstream fixes it, take theirs.
- **`forge-gui-mobile/src/forge/adventure/character/DialogActor.java`** (STOCK) - `onPlayerCollide()` logs a
  `[TFR-Gate]` line after `resetPosition()` when the player still touches the object. Log only.

### Round 863 - saving over a damaged slot keeps the good backup
- **`forge-gui-mobile/src/forge/adventure/world/WorldSave.java`** (STOCK) - in `writeSaveSnapshot`'s rotation, the slot's
  current `.sav` is read whole (`readsWhole`, upstream's own `validateSaveFile`) before it is copied to `.old`; a `.sav`
  that does not read whole is not copied, so the existing `.old` stays (`keptBackup` logs `[TFR-Save] slot N: the old
  save was damaged ... - kept the backup from <date>`). Merge note: one extra full read of the old `.sav` per save, inside
  upstream's rotation block.

### Round 862 - a rescued cut-off save is never counted as a reload
- **`forge-gui-mobile/src/forge/adventure/world/WorldSave.java`** (STOCK) - `load()` keeps whether round 858's `loadOld`
  supplied the game (`rescued`) and passes it to `ReloadJab.onLoaded(saveDate, rescued)`, which then judges nothing.

### Round 861 - the Save/Load list shows a cut-off slot from its .old
- **`forge-gui-mobile/src/forge/adventure/world/WorldSave.java`** (STOCK) - two helpers next to round 858's `loadOld`:
  `readHeader(File)` (a save file's header, or null) and `readCutOffHeader(slot)` (the `.old`'s header when the `.sav`'s
  will not read; adds the `.sav` to `brokenSaves` and logs `[TFR-Load] ... the Save/Load list shows the one before it`).
- **`forge-gui-mobile/src/forge/adventure/scene/SaveLoadScene.java`** (STOCK) - `updateFiles` reads headers through
  `readHeader` (its inline stream and the five imports it needed are gone) and lists a cut-off slot from
  `readCutOffHeader` (`recovered` IntSet); `addSaveSlot` adds an orange "(recovered)", `updateSlot` an orange "Last save
  was cut off" under the date. Merge note: upstream's own `updateFiles` loop is replaced, so a change upstream makes to
  that loop has to be carried into the helper.

### Round 858 - saves are written whole; a cut-off save loads its .old
- **`forge-gui-mobile/src/forge/adventure/world/WorldSave.java`** (STOCK) - `save()` builds the save in memory, then
  writes it through upstream's `writeSaveSnapshot` (temp file, read-back, `.sav` copied to `.old`, atomic move) instead
  of renaming the `.sav` and opening an empty one; the `.old` is kept. `writeSaveSnapshot` gains a `sync()` before the
  move and skips the `.old` copy for an empty or known-broken `.sav` (`brokenSaves`). `load()` falls back to the slot's
  `.old` (`loadOld`) when the `.sav` throws before live state is touched; `sweepStaleTemps()` deletes temp saves over a
  minute old at the first load or save of a launch. Merge note: upstream's `autoSaveAsync` path (unused) also goes
  through `writeSaveSnapshot`, so it gets the sync and the `.old` guard too.

### Round 856 - the engine to the 10.28 daily (upstream `875333b7b78`)
- 9 conflicts, resolved as below; the user saw them before packaging (MOD_CHANGELOG round 856).
- **`forge-gui-mobile/src/forge/adventure/scene/DuelScene.java`** (STOCK) - upstream's `selectAI(ai, boss)` (#12467:
  a boss with no `ai` gets Hardest) is taken; the Hardest default is skipped when `ConfigData.bossAiFollowsSetting`.
  Our seat code (tiered names, the per-seat avatar copy, round 793's deck card) calls it with
  `bossBattle && eventData == null`.
- **`forge-gui-mobile/src/forge/adventure/data/ConfigData.java`** (STOCK) - `bossAiFollowsSetting`, default false
  (upstream's behavior); true in TFR's `config.json`.
- **`forge-gui-mobile/src/forge/adventure/data/AdventureEventData.java`** (STOCK) - upstream's `openSealedBooster`
  (restricted-aware, #12459) with round 387's `CommanderCards.cleanPack` after it; our `pickWeightedCardBlock(format,
  playerTown)` overloads kept; the unused `POWER_NINE` set removed as upstream did.
- **`forge-gui-mobile/src/forge/adventure/util/AdventureEventController.java`** (STOCK) - `generateBooster` rolls
  through `CardUtil.generateRestrictedAwareBoosterPack` then `cleanPack`; our edition-locked
  `generateBoosterByColor(color, restrictEditions)` rolls its template the same way; Jumpstart packs through
  upstream's `createRestrictedAwareBooster` then `cleanPack`.
- **`forge-gui-mobile/src/forge/adventure/util/CardUtil.java`** (STOCK) - our `generateCards` / `finishCandidate`
  kept; upstream's "keep the candidate when the variant lookup returns another card" check moved into
  `finishCandidate`.
- **`forge-gui-mobile/src/forge/adventure/data/ItemData.java`** (STOCK) - upstream's `unique` beside our
  `excludeFromGeneralSale` and `rarity` (fields and copy constructor).
- **`forge-gui-mobile/src/forge/adventure/player/AdventurePlayer.java`** (STOCK) - upstream's `canObtainItem` beside
  round 842's `wearNewGamePlusRune` and `removeAllQuestItems`.
- **`forge-gui-mobile/src/forge/adventure/scene/RewardScene.java`** (STOCK) - `ChooseRewardButton`: upstream's
  `isSold` / owned-unique checks plus our gold price (`price`, `takeGold`).
- **`forge-gui-mobile/src/forge/adventure/data/PointOfInterestData.java`** (STOCK) - our serialVersionUID
  (-986253670258331930, round 90) kept over upstream's new -4412972164663781996; upstream's `SaveFileData` field check
  taken as is.
- **`forge-ai/src/main/java/forge/ai/AiController.java`** (STOCK) - round 708's `LoopBreaker.isBarred` as its own
  check in upstream's rewritten AI-removed filter (ComboPlan key cards).

### Round 849 - the Research Lab's Sort box, kept in Settings
- **`forge-gui-mobile/src/forge/adventure/data/SettingData.java`** (STOCK): the `researchSort` field after
  `supportLastAnswer`.
- **`forge-gui-mobile/src/forge/adventure/stage/ConsoleCommandInterpreter.java`** (STOCK): the `research sort` command,
  after `custom` (1 registration).
- TFR file: `scene/ResearchScene.java` (the box, its layout and the v2 comparator).

### Round 852 - the Inn's False Life charges the price it shows
- **`forge-gui-mobile/src/forge/adventure/player/AdventurePlayer.java`** (STOCK): new `falseLifePrice(changes)`
  (`falseLifeCost()` x the town price modifier); `potionOfFalseLife()` became `potionOfFalseLife(changes)`, which
  checks and charges that price and logs `[TFR-Inn]`.
- **`forge-gui-mobile/src/forge/adventure/scene/InnScene.java`** (STOCK): `refreshStatus` shows
  `falseLifePrice(changes)`; `potionOfFalseLife` passes `changes`.

### Round 853 - corner buttons widen for a two-line label (the Bronze Coin button)
- **`forge-gui-mobile/src/forge/toolbox/FButton.java`** (STOCK): new `getCornerFitWidth(minWidth)` and field
  `cornerFitFont`; `draw()`'s last `drawText` uses `cornerFitFont` when set. A one-word label returns minWidth.
- **`forge-gui-mobile/src/forge/toolbox/FDialog.java`** (STOCK): `doLayout` calls the new private `fitButtons(width)`
  (replaces the middle button's `setLeft` there): corner widths from `getCornerFitWidth`, the middle's from its label,
  shared out in proportion when the row is too narrow, the middle centered on the screen or between the corners.
- **`forge-gui-mobile/src/forge/screens/match/views/VPrompt.java`** (STOCK): `doLayout` places the corners, the label,
  Undo and the menu button by each corner's own width instead of BTN_WIDTH (equal for the match prompt).

### Round 843 - a shop card never costs less than it sells for + 1
- **`forge-gui-mobile/src/forge/adventure/scene/RewardScene.java`** (STOCK): `BuyButton`'s constructor, after the
  Haggler factor - a card reward's price is at least `cardSellPrice(card) + 1` (when it sells for anything); the
  fields `floorRaised` / `floorExample` and one `[TFR-Shop] floor:` line per shop layout in `loadRewards`' shop branch.

### Round 846 - render and save guards
- **`forge-gui-mobile/src/forge/card/CardRenderer.java`** (STOCK): the three `glyphLayout.setText` + `.width` reads in
  `drawCounterTabs` (the OLD_WHEN_SMALL check and the counter box width) and `drawMarkersTabs` (the marker box width)
  go through a new private `measure(font, text)` - round 816's try/catch, 0 for the frame on a layout exception,
  `[TFR-Render] ... not measured` once a launch (new static `measureErrorLogged`).
- **`forge-gui-mobile/src/forge/adventure/player/PlayerStatistic.java`** (STOCK): `load` - a null `winLossRecord` from
  `readObject` (a blob it cannot read) becomes an empty map, `[TFR-Save]` line.

### Round 844 - a quest that brings a dungeon's enemies back closes its gates too
- **`forge-gui-mobile/src/forge/adventure/data/AdventureQuestData.java`** (STOCK): after the dungeon target's
  `PointOfInterestChanges.resetDeletedObjectsRecursive`, one call to `DungeonRotation.resetMapFlagsForQuest(target,
  name)` (TFR file: clears the tree's map flags except `GauntletGroups.GROUP`, `[DungeonRotation] quest ...` line).

### Round 847 - the Wrath's hunter is never eased
- **`forge-gui-mobile/src/forge/adventure/scene/DuelScene.java`** (STOCK): `earlyWeekLife` gains one exemption,
  `enemy.wrathHunter` ("the Wrath's hunter"), after the territory mages; its comment names it.

### Round 841 - the rules follow Settings after the Advanced panel; Reset all keeps the Rules
- **`forge-gui-mobile/src/forge/adventure/scene/SettingsScene.java`** (STOCK, after round 825): `setSaveRule` calls
  `CustomDifficulty.onProfileRule(field, value)` after both of its branches.
- TFR files: `util/CustomDifficulty.java` (`onProfileRule`), `scene/CustomDifficultyScene.java` (`resetAll` skips
  `isRule` knobs in both branches).

### Round 842 - New Game+ leftovers (the job boards' rest days, a worn quest rune, False Life)
- **`forge-gui-mobile/src/forge/adventure/player/AdventurePlayer.java`** (STOCK): `resetForNewGamePlus` clears
  `questOfferDays` beside `coinChallengeWeeks` and its done line gains `questOfferDays=0(was N)`; `potionOfFalseLife`
  pays with `takeGold(falseLifeCost())` (was `gold -= ...` plus its own `onGoldChangeList.emit()`); the load's
  equipped-slot loop logs a dead id (`[TFR-Equip] load: ...`); `addItem(name, updateEvent)` calls the new private
  `wearNewGamePlusRune` for the Homeward rune; `removeAllQuestItems` (was a bare `removeIf`) goes through
  `removeItem(ItemData)` and the new private `pruneDeadEquipped`, then emits `onEquipmentChange`.

### Round 840 - the loop breaker: life lost restarts a trigger chain; Offer Draw only in a real loop
- **`forge-game/src/main/java/forge/game/LoopBreaker.java`** (TFR file) - `onStackAdd`: a trigger chain's count starts
  over when any registered player's life lost this turn has moved (`lifeLostMark`, upstream's #12127 rule, mirrored here;
  MagicStack's own count is untouched); `rawRepeats` + `TRIGGER_BACKSTOP_AT` (1000) draw whatever happened;
  `loopSeen` accepts only after an AI bar this turn (`barredWhat`) or while a live chain is at 10+. No new hook.
- **`forge-ai/src/main/java/forge/ai/PlayerControllerAi.java`** - the `acceptsDrawOffer()` comment only.
- **`forge-gui-desktop/src/test/java/forge/game/LoopBreakerTest.java`** - first test rewritten, three tests added.

### Round 831 - custom difficulty, the spawn-tier and Armory tables per save
- **`forge-gui-mobile/src/forge/adventure/util/Config.java`** (STOCK, after round 825): after
  `getSpawnTierWeightData()`, two base fields (`baseSpawnTierWeightData`, `baseArmoryRarityData`) with `*BaseKept`
  flags, and `getBaseSpawnTierWeightData` / `setEffectiveSpawnTierWeightData` / `getBaseArmoryRarityData` /
  `setEffectiveArmoryRarityData` (the first set keeps the plane's object as the base). The two getters themselves are
  unchanged - they return the running save's copy once one is set.
- TFR files: `util/CustomDifficulty.java` (the `spawn.`/`armory.` sources, `Target.rows`, `buildTable`, `rowsOf`,
  `rebalanceRows`, `deepCopy`, the Knob's `rebalance`), plane data `config tables/custom_difficulty.json`.

### Round 839 - custom difficulty, New Game+ "Advanced..."
- **`forge-gui-mobile/src/forge/adventure/scene/SaveLoadScene.java`** (STOCK, after round 837): `askNewGamePlusCarry`
  gains a holder `edited` beside round 837's picker, a "Custom settings: N changed" row with an `Advanced...` button
  (named `ngPlusAdvanced`) and a grey line after the Difficulty row, only when `CustomDifficulty.knobs()` is not empty;
  the Start lambda passes `edited[0]`; `startNewGamePlus` takes a fourth parameter `editedSettings` and calls
  `CustomDifficulty.replaceForNewGamePlus` right after `was` is read, before `setGenerationDifficulty`. Round 837's
  `describe` note no longer prints "(this save: null)" for a save with no recorded difficulty.
- TFR files: `util/CustomDifficulty.java` (`SavePeek`, `peekSave`, `replaceForNewGamePlus`),
  `scene/CustomDifficultyScene.java` (`openNewGamePlus`, the New Game+ Done).

### Round 838 - the difficulty on the info page and the save slots
- **`forge-gui-mobile/src/forge/adventure/scene/SaveLoadScene.java`** (STOCK): `getSaveFileSuffix` appends a third
  `ASCII_179` (U+2502) segment (`CustomDifficulty.displayName`); `addSaveSlot` adds the colored tag (`dotColor`) to the button and keeps
  the plain name in `slotNames` for the Save dialog.
- **`forge-gui-mobile/src/forge/adventure/scene/PlayerStatisticScene.java`** (STOCK): `enter()` writes "Difficulty: ..."
  into the `winloss` label (blank since round 803).
- **`forge-gui/res/adventure/common/ui/statistic.json`** (STOCK): `winloss` width 80 -> 130.
- **`forge-gui/res/adventure/common/ui/statistic_portrait.json`** (STOCK): `winloss` y 80 -> 92, width 60 -> 72;
  `stats` height 98 -> 110; `scrollWindow` y 106 -> 118, height 327 -> 315; `enemies` y 110 -> 122, height 318 -> 306.

### Round 837 - New Game+ keeps the chosen save's difficulty
- **`forge-gui-mobile/src/forge/adventure/scene/SaveLoadScene.java`** (STOCK): the New Game+ difficulty moves from the
  top-right `difficulty` box (still built, now hidden in every mode; `enter()`'s pre-select block removed) into
  `askNewGamePlusCarry`'s dialog, pre-selected by `slotDifficulty(header)`; `startNewGamePlus(carry, keepItems,
  chosen)` takes the preset (null = the save's own, `configPreset`). New helpers `slotDifficulty`, `presetOf`,
  `configPreset`. On a merge, keep the picker in the dialog: upstream's box reads the loaded game, not the slot.

### Round 836 - the purse clamp
- **`forge-gui-mobile/src/forge/adventure/player/AdventurePlayer.java`** (STOCK): a private static `purse(what, before,
  change)` before `addGold`; `addGold`, `takeGold` (its non-overspend branch), `takeShards`, `setShards`, `takeWood` and
  `takeStone` go through it; the three `take*` pass the real change to `ResourceLedger.moved`.

### Round 835 - dungeon upgrades seeded per appearance
- **`forge-gui-mobile/src/forge/adventure/stage/MapStage.java`** (STOCK): `loadObjects`' `case "enemy"` passes
  `currentMap` as a new last argument to `EnemyTiers.rollPlacement(...)` and `DungeonUpgrades.upgrade(...)`.
- TFR files: `util/DungeonUpgrades.java` (`visitRandom`, `visitSeed`, `appearance`, the seeded roll),
  `util/EnemyTiers.java` (`rollPlacement` takes the level and draws from `visitRandom`).

### Round 826 - custom difficulty, Settings > Difficulty mid-game
- **`forge-gui-mobile/src/forge/adventure/scene/SettingsScene.java`** (STOCK): a Difficulty row (a label and an
  `Edit...` button named `difficultyEdit`) added before the Ascendance row, only when `CustomDifficulty.knobs()` is not
  empty; fields `difficultyLabel` / `difficultyEdit` and `refreshDifficultyRow()` beside round 825's rule fields; the
  `enter()` override calls `refreshDifficultyRow()` before `super.enter()`.
- TFR files: `scene/CustomDifficultyScene.java` (`openMidGame`, locked rows, the mid-game Done and Reset all),
  `util/CustomDifficulty.java` (`ruleField`).

### Round 825 - custom difficulty, the rules per save and the plane flags
- **`forge-gui-mobile/src/forge/adventure/util/Config.java`** (STOCK): a `baseConfigData` field beside `configData`;
  `getBaseConfigData()` and `setEffectiveConfigData(c)` after `getConfigData()` (the first call keeps the plane's object
  as the base). `getConfigData()` itself is unchanged - it returns the running save's copy when one is in place.
- **`forge-gui-mobile/src/forge/adventure/player/AdventurePlayer.java`** (STOCK): a `rulesPerSave` field (after
  `customDifficulty`) with `hasRulesPerSave()` / `setRulesPerSave()`; `load()` reads the optional `rulesPerSave` key
  beside `customDifficulty`, `save()` stores it when true; `notorietyDisabled()` takes `CustomDifficulty.rule(...)`
  first; `resetForNewGamePlus` calls `CustomDifficulty.onNewGamePlus(this)` before its `logActive` line.
- **`forge-gui-mobile/src/forge/adventure/scene/SettingsScene.java`** (STOCK): the Ascendance, Disable Notoriety and
  reload rows keep their check boxes (`ascendanceBox` / `notorietyBox` / `reloadBox`); each listener compares with the
  effective value, writes the running save's rule (`setSaveRule` -> `CustomDifficulty.setRule`) before the profile; a
  new `enter()` override refreshes the three from the running save (guarded by `refreshingRules`) and names them.
- TFR files: `util/CustomDifficulty.java` (`rule.*` / `config.*` sources, rules out of the Custom count, `pending()` /
  `pendingRules()`), `util/Ascendance.java` and `util/ReloadJab.java` (the save's rule first in `switchedOffInSettings()`
  / `optedOut()`), `util/SessionLog.java` (`rules=`), `scene/CustomDifficultyScene.java` (the panel opens on the rules,
  the counts leave them out); plane data `config tables/custom_difficulty.json` (9 knobs).

### Round 823 - custom difficulty, the new-game Advanced panel
- **`forge-gui-mobile/src/forge/adventure/scene/NewGameScene.java`** (STOCK):
  - constructor: `difficultyNames = diffList` after the difficulty box is filled; the `advanced` button's
    `onButtonPress` after `start`'s (null-guarded: the portrait layout has none yet);
  - new members after `previewActor`: `difficultyNames`, `openAdvanced()` (opens `CustomDifficultyScene`) and
    `refreshDifficultyLabels()` ("Custom (name)" over every preset while changes are pending), called first in
    `enter()` after `updateAvatar()`;
  - `showDifficultyHelp()`: `selectedDifficulty` is `CustomDifficulty.withOverrides(pending, preset)`, `shownName` is
    "Custom (Hard)" for the Duels/Economy/Territory text, the summary gets a custom line, `tuning` is
    `CustomDifficulty.previewTuning(pending)` (was `getTuningData()`), and the Territory tab's base cap reads
    `tuning.attackingMagesFor(name)` (was `2 + index`).
  On a merge, keep these beside the stock difficulty selector code.
- TFR files: `scene/CustomDifficultyScene.java` (new), `util/CustomDifficulty.java`; plane data `ui/custom_difficulty.json`
  (new), `ui/new_game.json` (the `advanced` button), `config tables/custom_difficulty.json` (`categories`, `format`).

### Round 822 - custom difficulty, the override layer
- **`forge-gui-mobile/src/forge/adventure/util/Config.java`** (STOCK): a `baseTuningData` field beside `tuningData`, set
  to the loaded settings.json right after the tuning load; `getBaseTuningData()` and `setEffectiveTuningData(t)` (null =
  the base again) after `getTuningData()`. `getTuningData()` itself is unchanged - it returns the running save's copy.
- **`forge-gui-mobile/src/forge/adventure/world/WorldSave.java`** (STOCK) - `generateNewWorld`: after
  `pointOfInterestChanges.clear()`, `diff = CustomDifficulty.beginNewGame(diff)` (before `setGenerationDifficulty` and
  `generateNew`); after `reservePlayerEditions`, `CustomDifficulty.onCreated(currentSave.player)`. On a merge, the first
  must stay ahead of world generation.
- **`forge-gui-mobile/src/forge/adventure/player/AdventurePlayer.java`** (STOCK):
  - a `customDifficulty` map field (after `realmMilestones`) and `getCustomDifficulty()` (after `isResearchV2()`);
  - `load()`: after `ResourceLedger.load`, the map is read from the optional `customDifficulty` key, sanitized and
    applied to the tuning (`CustomDifficulty.applyTuning`); after `// END SPECIAL CASES`,
    `CustomDifficulty.applyDifficulty(...)` and `logActive("load")` - so round 548's sell refresh and the shard-ratio
    refresh no longer overwrite a custom value;
  - `save()`: stores `customDifficulty` when the map is not empty (before `townSpecialties`);
  - `updateDifficulty(diff)`: `diff = CustomDifficulty.withOverrides(customDifficulty, diff)` first;
  - `applyNewGamePlusCarry` and `grantRingGift`: the config preset `cfg` goes through `withOverrides` after its lookup;
  - `resetForNewGamePlus`: `CustomDifficulty.logActive("New Game+", this)` after the reset line.
- **`forge-gui-mobile/src/forge/adventure/stage/ConsoleCommandInterpreter.java`** (STOCK): the `custom` command, after
  `session` (1 registration).
- TFR files: `util/CustomDifficulty.java` (new), `util/SessionLog.java` (`difficulty=Custom(Hard) custom=N` in the
  game lines, `custom=` / `customChanges=` in the footer), plane data `config tables/custom_difficulty.json` (new).

### Round 820 - the era booster shops are gone; the Capitol's booster lot opens up
- **`forge-gui-mobile/src/forge/adventure/stage/MapStage.java`** (STOCK):
  - A `boosterLotId` field after `noShopTileHiding`, reset in `loadMap()` beside `shopTierPools.clear()`.
  - The shop case records the object whose `boosterLot` property is true, just before `possibleShops` is built.
  - `loadMap()` calls `EconomyBuildings.settleCapitolBoosterLot(this, boosterLotId)` right after
    `auditFlatTownTierFallback`, when a lot was recorded.
- **`forge-gui-mobile/src/forge/adventure/character/ShopActor.java`** (STOCK) - `onPlayerCollide()`: the simple-repair
  branch skips a booster shop whose slot has tier pools (`stage.getShopTierPools(objectId) != null`), which then
  takes the full build menu. Mod file: `util/EconomyBuildings.java`.

### Round 818 - talk-only enemies speak once per contact
- **`forge-gui-mobile/src/forge/adventure/util/MapDialog.java`** (STOCK) - new public `canFightOrLeave()` (a
  `battleWithActorID`, or a `deleteMapObject -1`, anywhere in the tree) and `isChatter()` (no action differs from a
  fresh `ActionData`, compared by reflection), with private helpers, before `activate()`. Nothing existing changed.
- **`forge-gui-mobile/src/forge/adventure/stage/MapStage.java`** (STOCK):
  - Two talk sets, a `Rectangle` and `steppedAway()`, after the round 724 chaser fields.
  - `loadMap()` clears both sets after `positions.clear()`.
  - `onActing()` drops talkers the player is a tile clear of (before the collision loop). In the collision loop's
    enemy branch, a talk-only dialog that already spoke is skipped (`continue`: no reset, no duel), and a first talk
    is recorded with a `[TFR-Talk]` line.
  - The stock dialog-or-duel lines are unchanged. If upstream reworks that branch, keep the skip ahead of
    `resetPosition()`.

### Round 814 - the Wrath hunter
- **`forge-gui-mobile/src/forge/adventure/stage/WorldStage.java`** (STOCK):
  - `onActing` calls `WrathHunt.keep(this)` after the pause gate.
  - The enemy loop's expiry test skips `wrathHunter`, and a `wrathHunter` branch (`WrathHunt.move`) comes before the
    territory-mage branch.
  - `spawnCrowded` skips it; `save()` skips it (the World keeps it).
  - `setWinner` calls `WrathHunt.onHunterBeaten(loot, currentMob)` after the bounty, and `WrathHunt.onHunterWon` in the
    loss branch; `setDrawn` calls `WrathHunt.onHunterDrawn`; `loadPOI` calls `WrathHunt.onEnterPlace` first;
    `clearCache` calls `WrathHunt.resetSessionState()`.
  - `territorySpeedModifier` is split into `territorySpeedValue` (no log) plus the old log, with the new public
    `terrainSpeedAt(x, y)`.
  - New `hasEnemy` and `removeWrathHunter`.
  - On a merge, keep the hunter branch first in the enemy loop.
- **`forge-gui-mobile/src/forge/adventure/character/EnemySprite.java`** (STOCK): a `wrathHunter` field; `draw` queues the
  Wrath plate (`WrathHunt.queuePlate`) instead of the info plate for it; a `wrathPlate` field.
- **`forge-gui-mobile/src/forge/adventure/stage/GameHUD.java`** (STOCK): `updateMageMinimapMarkers` gives the hunter a
  larger dot in its color, with no fog gate.
- **`forge-gui-mobile/src/forge/adventure/scene/MapViewScene.java`** (STOCK): the zoomed map's marker loop adds the
  hunter's dot (`WrathHunt.hunter()`).
- **`forge-gui-mobile/src/forge/adventure/scene/DuelScene.java`** (STOCK): the round-793 `NotorietyDeckCard.choose(...)`
  call passes `i == 0 && enemy.wrathHunter` (the Wrath always gets its deck card).
- **`forge-gui-mobile/src/forge/adventure/world/World.java`** (STOCK): `wrathEnemy`, `wrathSpeed`, `wrathX`, `wrathY` with
  accessors, saved and loaded as optional keys beside round 813's, and cleared in the new-world reset.
- TFR files: `util/WrathPath.java` (new); `util/WrathHunt.java`; `util/TfrPlates.java` (`WrathPlate`, `queueWrath`);
  `util/Ascendance.java` (`wrathFactor` in `onDuelWon`, `wrathFactor()`, the Intimidating exemption);
  `data/AscendanceData.java`; `util/TfrAchievements.java` (Wrath Breaker); `util/NotorietyDeckCard.java` (`choose(...,
  wrath)`); `util/TempleOfferings.java` (`pool` and
  `BITS` package-visible); `data/TuningData.java`.

### Round 816 - a quit after an error never counts; the counter-tab text guard
- **`forge-gui-mobile/src/forge/error/BugReportDialog.java`** (STOCK): `show()`'s round 815 block (now in braces) also
  calls `DuelHeartbeat.onError("a crash report: " + text)`.
- **`forge-gui-mobile/src/forge/Classic.java`** (STOCK): `render()`'s catch also calls
  `DuelHeartbeat.onError("a render error: " + e)`.
- **`forge-gui-mobile/src/forge/card/CardRenderer.java`** (STOCK): `drawText` (the counter and marker tab text) wraps
  `glyphLayout.setText` .. `font.draw` in a try/catch(RuntimeException) - skip the text for the frame, log
  `[TFR-Render]` once a launch (new static `textErrorLogged`) - with the blend disable moved into `finally`. Why: a null
  glyph in libGDX's layout (NPE at `BitmapFont$Glyph.fixedWidth`) opened the crash dialog mid-duel; the cause is unproven.

### Round 815 - the log survives an interrupt; crash reports count in the session footer
- **`forge-gui/src/main/java/forge/error/ExceptionHandler.java`** (STOCK, upstream's log slots): the slot loop now
  claims a slot with `Files.createFile` (atomic, as `CREATE_NEW` was), opens it as a `RandomAccessFile`, and locks it
  with `tryLock()` on that file's channel. `logChannel` keeps that channel for the re-entry guard only. The log is
  written through the new nested `LogFileStream` (`RandomAccessFile.write`, not interruptible), which reports a failed
  write once (`[TFR-Log]`). `snapshotActiveLog` copies through `LogFileStream.copyTo` instead of reading the channel.
  The `java.nio.channels.Channels` and `ByteBuffer` imports are gone, and `java.nio.file.Files` is added. Why: a
  `FileChannel` write from an interrupted thread (the AI think-time `cancel(true)`) closed the log for the rest of the
  session. A candidate to offer upstream (the user's call).
- **`forge-gui-mobile/src/forge/error/BugReportDialog.java`** (STOCK): `show()`, after `isOpen = true`, when
  `showExitAppBtn` (a crash report): `SessionLog.onCrashReport(text)`.
- **`forge-gui-mobile/src/forge/Classic.java`** (STOCK): `render()`'s catch, after the stock print/Sentry report:
  `SessionLog.onRenderError(e)`.

### Round 813 - the Temple's hunted color (spawns a bracket ahead, a bounty)
- **`forge-gui-mobile/src/forge/adventure/world/World.java`** (STOCK): three fields `wrathColor` / `wrathWeek` /
  `wrathStatus` with getters and `setWrath`, saved and loaded as optional keys next to `templeKills`, and cleared in the
  new-world reset (New Game+). On a merge, keep them beside round 559's Temple keys.
- **`forge-gui-mobile/src/forge/adventure/data/BiomeData.java`** (STOCK): `getEnemy(float, boolean, Boolean)` - after
  `int week = SpawnTierWeighting.currentWeek(world);`, a roaming roll (`withInjectedSpawns`, or a
  `WrathHunt.dungeonSourceRoll`) outside a place takes `week = WrathHunt.spawnWeek(name, week, ...)` (5 lines). On a merge,
  keep it before the tier targets are read.
- **`forge-gui-mobile/src/forge/adventure/scene/DuelScene.java`** (STOCK): `afterGameEnd` calls
  `WrathHunt.onDuelEnded(...)` right after round 559's `TempleOfferings.recordKill`, with the same duel test (3 lines).
- **`forge-gui-mobile/src/forge/adventure/stage/WorldStage.java`** (STOCK): `setWinner`'s win branch calls
  `WrathHunt.applyBounty(loot, currentMob)` after `PlaceRewards.filterWorldPayout` (1 line).
- **`forge-gui-mobile/src/forge/adventure/stage/MapStage.java`** (STOCK): `getReward()` calls
  `WrathHunt.applyBounty(loot, currentMob)` after `PlaceRewards.filterDuelPayout` (1 line).
- **`forge-gui-mobile/src/forge/adventure/stage/ConsoleCommandInterpreter.java`** (STOCK): the `wrath` command, beside
  `notorietycard` (1 registration).
- **`forge-gui-mobile/src/forge/adventure/data/ConfigData.java`** (STOCK): `wrathHuntEnabled` (default false).
- TFR files: `util/WrathHunt.java` (new), `util/TempleOfferings.java` (`onDaysPassed` calls `WrathHunt.onWeekTurn`),
  `util/EconomyBuildings.java` (`destroyBuilding` -> `WrathHunt.onTempleGone` for the Temple), `util/DungeonSources.java`
  (both rolls a bracket ahead on the hunted land), `data/TuningData.java` (the `wrath*` keys).

### Round 812 - themed enemy groups in the gauntlets
- **`forge-gui-mobile/src/forge/adventure/stage/MapStage.java`** (STOCK): `case "enemy"` - right after
  `WorldData.getEnemy(...)`, an object with a `gauntletSlot` property takes `GauntletGroups.resolve(rootPoint, changes,
  slot)` when that returns an enemy (9 lines). On a merge, keep the call before `keepAuthored` is read.
- **`forge-gui-mobile/src/forge/adventure/util/GauntletGroups.java`** (TFR file, new): reads `world/gauntlet_groups.json`,
  draws and keeps a gauntlet's group (map flag `gauntletGroup`, character flag `gauntletLast.<POI>`), resolves a slot.

### Round 808 - the portrait player page: shards clear of the Ascendance block
- **`forge-gui/res/adventure/common/ui/statistic_portrait.json`** (STOCK): `shards` x 170 -> 98, y 42 -> 56 (it sat inside
  the blessing box); `wins` / `totalWins` y 56 -> 68 and `loss` / `totalLoss` y 68 -> 80; `blessingInfo` x 170 -> 176,
  width 86 -> 80. On a merge, keep these if upstream rearranges the page.

### Round 803 - Notoriety on the info page; win and loss on one line
- **`forge-gui-mobile/src/forge/adventure/scene/PlayerStatisticScene.java`** (STOCK): `enter()` writes
  "Win: 9  Loss: 8  (53%)" into the `wins` label and "Notoriety: 12 (level 2)" (or "(off)"; blank on a plane without
  Notoriety Walls) into the `loss` label, and blanks `totalWins`, `totalLoss`, `winloss` and `lossWinRatio`; the unused
  `TextUtil` import dropped. On a merge, keep the label reuse: upstream's three rows would come back on top of ours.
- **`forge-gui/res/adventure/common/ui/statistic.json`** (STOCK): `wins` and `loss` width 80 -> 130.
- **`forge-gui/res/adventure/common/ui/statistic_portrait.json`** (STOCK): `wins` and `loss` width 60 -> 72.

### Round 801 - a counted reload after a loss costs Notoriety
- **`forge-gui-mobile/src/forge/adventure/player/AdventurePlayer.java`** (STOCK): `payNotorietyQuits(worldQuits, head)`
  (round 795's method) takes the event's name for its log and stage lines.
- **`forge-gui-mobile/src/forge/adventure/scene/DuelScene.java`** (STOCK): `afterGameEnd` passes `notorietyGate() &&
  !isArena` as `ReloadJab.onDuelLost`'s new third argument.
- TFR's `util/ReloadJab.java` carries the rest.

### Round 800 - the AI reads "Double" / "Triple" pumps (upstream bug)
- **`forge-ai/src/main/java/forge/ai/ComputerUtilCombat.java`**: new `isDoubleOrTriple` / `predictPumpAmount` (the pumped
  card's net power or toughness, x2 for Triple; anything else goes to `calculateAmount`), used at the 9 Pump `NumAtt` /
  `NumDef` reads in the attacker/blocker power and toughness bonus predictions.
- **`forge-ai/src/main/java/forge/ai/ComputerUtilCard.java`**: `shouldPumpCard` (7-arg) takes `toughness`/`power` as
  non-final and works a Double/Triple pump out from the candidate card.
- **`forge-ai/src/main/java/forge/ai/ability/PumpAi.java`**: the 6 `NumAtt`/`NumDef` reads (`checkApiLogic`,
  `doTriggerNoCost`, `chkDrawback`) go through `predictPumpAmount`; upstream's `// TODO add Double` removed.
- **`forge-ai/src/main/java/forge/ai/ComputerUtil.java`**: the savior pump's `NumDef` and the stack Pump threat's
  `NumDef` (2 lines) go through `predictPumpAmount`.
- **`forge-ai/src/main/java/forge/ai/ability/AttachAi.java`**: the stack pump's `NumAtt`/`NumDef` (2 lines) the same.
- Merge note: upstream bug since `acb5151a828` (2024-01), still open at upstream `73fd0a56496` (2026-10-28); if upstream
  fixes Double in the AI, take theirs and drop ours. Files deliberately not changed are listed in MOD_CHANGELOG round 800.

### Round 799 - the Notoriety deck card is extra, by difficulty, sooner at a 95% win ratio
- **`forge-gui-mobile/src/forge/adventure/scene/DuelScene.java`** (STOCK): `NotorietyDeckCard.choose()` now takes
  `isArena`; the Walls block adds the deck card after the Walls (round 793's swap of `tfr_wall4_flying_3_6` removed).
- **`forge-gui-mobile/src/forge/adventure/player/AdventurePlayer.java`** (STOCK): `logNotorietyStage()` - the 50 step is
  the plain bonus-Wall line again; a `NotorietyDeckCard.noticeLine()` line is added when the deck card's gate is crossed.
- **`forge-gui-mobile/src/forge/adventure/stage/ConsoleCommandInterpreter.java`** (STOCK): the `notorietycard` comment.
- TFR's `util/NotorietyDeckCard.java` (the gate) and `data/TuningData.java` (`notorietyDeckCardWinsByDifficulty`,
  `notorietyDeckCardRatioAtLeast`, `notorietyDeckCardRatioMinDuels`, `notorietyDeckCardRatioLevels`; round 793's
  `notorietyDeckCardWins` and `notorietyDeckCardReplaces` removed).

### Round 797 - no chest or diamond duel in week 1
- **`forge-gui-mobile/src/forge/adventure/stage/ConsoleCommandInterpreter.java`** (STOCK): the `chest <0-6>` and
  `diamond ambush` test commands, after `spawn resource`.
- TFR's `util/ChestEvents.java`, `util/ResourceSpawns.java` and `data/TuningData.java` (`chestDuelFreeWeeks`) carry the
  rest.

### Round 796 - "I won't cheat by loading after a loss"
- **`forge-gui-mobile/src/forge/adventure/data/SettingData.java`** (STOCK): the `reloadJabOptOut` field.
- **`forge-gui-mobile/src/forge/adventure/scene/SettingsScene.java`** (STOCK): the option's checkbox, under Disable
  Notoriety (round 772), shown only where `ReloadJab.isEnabled()`.
- **`forge-gui-mobile/src/forge/adventure/scene/DuelScene.java`** (STOCK): `afterGameEnd` passes `!isArena` to
  `ReloadJab.onDuelLost(name, counts)`; the match start starts no `DuelHeartbeat` in the Arena (TFR code since rounds
  726/735); one comment names the +25 cap.
- TFR's `util/ReloadJab.java` carries the rest.

### Round 795 - a counted mid-duel quit costs Notoriety
- **`forge-gui-mobile/src/forge/adventure/scene/DuelScene.java`** (STOCK): new private `notorietyGate()` (the
  `afterGameEnd` win-streak/Notoriety condition, moved out of the `if`), used there and for the new `notoriety` argument
  of `DuelHeartbeat.start(...)` in the match start.
- **`forge-gui-mobile/src/forge/adventure/player/AdventurePlayer.java`** (STOCK): the `notorietyQuitsPaid` field and save
  key (load, store, `clear()`, `resetForNewGamePlus()`), `payNotorietyQuits()`, and `logNotorietyStage()` split into
  `notorietyStageLines()` (the loss line's head is a parameter).
- TFR's `util/ReloadJab.java` and `util/DuelHeartbeat.java` carry the rest.

### Round 793 - at Notoriety 50 an enemy's own card replaces the last bonus Wall
- **`forge-gui-mobile/src/forge/adventure/scene/DuelScene.java`** (STOCK): in the seat loop, just before
  `RegisteredPlayer.forVariants`, `NotorietyDeckCard.choose()` may swap `deck` for a copy one card short; in the Walls
  block the card takes the replaced Wall's place in `walls` (TFR code since round 411). Stock planes follow the Walls'
  reach.
- **`forge-gui-mobile/src/forge/adventure/player/AdventurePlayer.java`** (STOCK): `logNotorietyStage()` - the bonus step
  a deck card replaces gets its own notice line.
- **`forge-gui-mobile/src/forge/adventure/stage/ConsoleCommandInterpreter.java`** (STOCK): the `notorietycard` command.
- New: `util/NotorietyDeckCard.java`. TFR's `data/TuningData.java` gains the seven `notorietyDeckCard*` fields.

### Round 792 - the Android download prompt's real sizes

- **`forge-gui-mobile/src/forge/assets/AssetsDownloader.java`** - `packageSize` on Android "160MB" -> "430MB" and
  `apkSize` "12MB" -> "16MB" (v1.24: `assets.zip` 433,854,852 bytes, APK 15,642,476 bytes), with a comment. The desktop
  "270MB" is untouched and unreachable (non-Android returns before it). **Merge watch** - if upstream edits these two
  lines, keep TFR's numbers.

### Round 791 - Alt shows how long a place has left
- **`forge-gui-mobile/src/forge/adventure/stage/GameHUD.java`** (STOCK): new `updateFadeLabel()`, called from `draw()`
  before `super.draw()`; two new stage actors (`fadeText`, `fadeBack`) for the top-left line inside a map while the
  info plates show. Stock planes: no rotation, so no line.
- **`forge-gui-mobile/src/forge/adventure/stage/MapStage.java`** (STOCK): new public `nothingLeftInPlace()` (reads
  `placeStatus()` and `contendersLeft()`).
- **`forge-gui-mobile/src/forge/adventure/stage/PointOfInterestMapSprite.java`** (STOCK): `draw()` queues a
  `TfrPlates.PlacePlate` for an entrance in view while the plates show; new field `fadePlate`.

### Round 790 - Far Sight is +1 tile per pick
- **`forge-gui-mobile/src/forge/adventure/world/World.java`** (STOCK): `getVisionRadius()` adds
  `Ascendance.visionTiles()` after the light multiplier and prints `[TFR-Vision]` when its inputs change; new
  static `resetVisionLog()`. Stock planes: no Ascendance, so +0 and the same radius as before.
- **`forge-gui-mobile/src/forge/adventure/player/AdventurePlayer.java`** (STOCK): `visionRadiusMultiplier()` is the
  light item only again (round 494's Far Sight factor removed).
- **`forge-gui-mobile/src/forge/adventure/stage/WorldStage.java`** (STOCK): `clearCache()` calls
  `World.resetVisionLog()`.

### Round 785 - no defeat gold minimum in week 1
- **`forge-gui-mobile/src/forge/adventure/player/AdventurePlayer.java`** (STOCK): `defeatGoldLossNow()` and `defeated()`
  pass `defeatGoldMinWaived()` (new, private: `SpawnTierWeighting.currentWeek` <= TuningData's
  `defeatGoldLossMinWaivedWeeks`) to the new `TuningData.defeatGoldLoss(name, carried, waiveMin)`; the
  `[TFR-DefeatGold]` line says "minimum N waived in week W". Stock planes: the key is 0, nothing changes.
- **`forge-gui-mobile/src/forge/adventure/scene/NewGameScene.java`** (STOCK): the difficulty dialog's Duels tab adds
  "- no minimum in week 1" to the gold-loss text when the plane waives it.

### Round 783 - a mid-duel quit is judged at the moment the app was left
- **`forge-gui-mobile/src/forge/Forge.java`** (STOCK): `pause()` calls `DuelHeartbeat.onPause()` after round 777's
  `SessionLog.end("pause")`; `resume()` calls `DuelHeartbeat.onResume()` right after `lifecycleClosing = false`. Both
  commented "round 783". If upstream reworks these methods, keep one call in each.

### Round 782 - the PC update notice
- **`forge-gui-mobile/src/forge/adventure/scene/StartScene.java`** (STOCK): `enter()` ends with
  `UpdateNotice.attach(ui)`, after round 698's `askOrShareLogs()`. If upstream reworks `enter()`, keep one call after
  `super.enter()`.
- **`forge-gui-mobile/src/forge/adventure/data/ConfigData.java`** (STOCK): `updateCheckUrl` and `releasePageUrl`, after
  `supportLink`; null on stock planes.
- `AssetsDownloader.java` is not touched: `UpdateNotice` mirrors its private `isRemoteNewer`. If upstream changes
  that test, nothing here follows it.

### Round 777 - summary lines for shared logs, less log noise

- **`forge-gui-mobile/src/forge/Forge.java`** (STOCK):
  - `setCurrentScreen`: inside its try, `SessionLog.onScreen(screen0)` (the error trail) and `SessionLog.testThrow()`
    (the console's `session error`). Its catch logs `SessionLog.onError(...)` before the stock Sentry-only report.
  - `resize`'s catch: the same `onError`.
  - `switchScene` / `switchToLast`: `SessionLog.onScene(...)`.
  - `pause()` / `dispose()`: `SessionLog.end("pause"/"exit")` beside round 756's `SupportPrompt.flush`.
  - Both catches used to report only when Sentry was on (`USE_SENTRY` defaults to false), so a player's failure there
    left no log line. If upstream changes these blocks, keep one always-on log call.
- **`forge-gui-mobile/src/forge/adventure/world/WorldSave.java`** (STOCK): `load()` times the load and calls
  `SessionLog.onGameLoaded` after round 726's ReloadJab line; `save()` times the save and calls `SessionLog.onSaved`
  before `finish(null)`; `generateNewWorld()` calls `SessionLog.onNewGame(starter, colorId)` at its end.
- **`forge-gui-mobile/src/forge/adventure/scene/DuelScene.java`** (STOCK): `GameEnd()` - one
  `SessionLog.onDuelEnd(...)` right after `finalWinner`, before round 735's `ReloadJab.onMatchDecided`.
- **`forge-gui-mobile/src/forge/adventure/scene/StartScene.java`** (STOCK): `SessionLog.onStart()` after the
  `[TFR-Build]` block.
- **`forge-gui-mobile/src/forge/adventure/data/SettingData.java`** (STOCK): `supportLastAnswer` after round 778's
  `showLandDrops`.
- **`forge-gui-mobile/src/forge/adventure/stage/ConsoleCommandInterpreter.java`** (STOCK): the `session` command.
- **`forge-gui-mobile/src/forge/adventure/util/Config.java`** (STOCK): `getFile` prints "Looking for resource X...
  not found" only on a miss (no line per found file).
- **`forge-gui-mobile/src/forge/util/LibGDXImageFetcher.java`** (STOCK): the per-image prints ("Attempting to fetch",
  "HTTP Response", the path, "Saved image to") are replaced by `SessionLog.imageFetched(ok)`, which prints one
  `[TFR-Images]` line per 25 images. The failure lines on System.err stay as they were.
- **`forge-gui-mobile/src/forge/adventure/character/CharacterSprite.java`** (STOCK): `setHeroScale` prints each
  `[TFR-Hero]` line once per launch.
- **`forge-gui-mobile/src/forge/adventure/character/PlayerSprite.java`** (STOCK): `applyHeroSize` prints
  `[TFR-HeroSize]` only when the line changes.
- Mod files: NEW `util/SessionLog.java`; `util/SupportPrompt.java` (`logStatus`, `supportLastAnswer` written in
  `answer`); `util/TownRestoration.java` (the two `taken:` calls).

### Round 781 - Witch-Maw Slippers: one pair a player

- **`forge-gui-mobile/src/forge/adventure/character/EnemySprite.java`** (STOCK) - `getRewards()` calls
  `forge.adventure.util.UniqueDrops.apply(...)` once, after the payout scope closes and before the gold variance: an
  item in the plane's settings.json `uniqueDropItems` that the player owns already is taken back out, one
  `[TFR-UniqueDrop]` line per such entry. Nothing else in the method changes. New `util/UniqueDrops.java`;
  `data/TuningData.java` (TFR's) gains `uniqueDropItems`, empty by default, so stock planes are untouched.

### Round 778 - a land drops cell in duels; Always Yes for Valakut and Spark Mage

- **`forge-gui-mobile/src/forge/screens/match/views/VPlayerPanel.java`** (STOCK) - a new inner `InfoTabLand` (the
  skin's `LANDLOGO` and "played/allowed"; dimmed when spent or off-turn, gold on an extra-drop turn), held in its own
  `landTab` field and NOT in `tabs` (so gamepad cycling, `reset` and `setDisplayBounds` never see it), added by hand to
  the portrait row, the landscape left column, `getCompactOrder()` and `getCompactGridOrder()` (its last entry, a fifth
  row); `getCompactDoubleRows()` replaces `COMPACT_DOUBLE_ROWS` in `fitCompactAvatar` and `layoutDoubleColumns`;
  `bringTabsToFront` also lifts it; `InfoTab.getValueColor()` (default `getInfoForeColor()`) replaces the four
  `g.drawText(value, ..., getInfoForeColor(), ...)` calls; the static `showLandDrops()` reads the adventure setting.
  Off (the default) the panel lays out exactly as stock.
- **`forge-gui-mobile/src/forge/adventure/data/SettingData.java`** (STOCK) - `showLandDrops` after `notorietyDisabled`.
- **`forge-gui-mobile/src/forge/adventure/scene/SettingsScene.java`** (STOCK) - the "Show land drops in duels" checkbox
  after the Disable Notoriety row (label in code, `getMessageorUseDefault("lblShowLandDrops", ...)`).
- **`forge-gui/res/cardsfolder/v/valakut_the_molten_pinnacle.txt`** (STOCK card script) - `OptionalDecider$ You` moved
  from `SVar:TrigDamage` to the `T:` line, plus `IsPresent2$ Mountain.YouCtrl | PresentCompare2$ GE5 | ResolvingCheck$
  IsPresent2`. A good upstream PR; on a merge, take upstream's line if it made the same move.
- **`forge-gui/res/cardsfolder/s/spark_mage.txt`** (STOCK card script) - `OptionalDecider$ You` moved from the SVar to
  the `T:` line.

### Round 773 (follow-up) - booster packs built when first shown

- **`forge-gui-mobile/src/forge/adventure/util/Reward.java`** (STOCK) - `getDeck()` is `synchronized` and builds the
  deck from a new private `deckSource` Supplier the first time it is asked; new static `deferredPack(Supplier<Deck>)`.
  Reward is not Serializable and has no copy/equals, so nothing else reads the field.
- **`forge-gui-mobile/src/forge/adventure/data/RewardData.java`** (STOCK) - `generate()`'s `cardPackShop` case: both
  loops add `Reward.deferredPack(...)` instead of `new Reward(generateBooster...)`; the drawn-set branch still draws
  its set from `rewardRandom` first. Pack contents use MyRandom only. If upstream changes this case, keep the world-RNG
  draws where they are and defer only the generateBooster/generateBoosterByColor call.

### Round 774 - realm milestones (new games and New Game+ only)

- **`forge-gui-mobile/src/forge/adventure/player/AdventurePlayer.java`** (STOCK) - the saved `realmMilestones` string
  (`RealmMilestones.State`): made in `create()`, made fresh in `resetForNewGamePlus()`, read in `load()`, stored by
  `save()` only when present, cleared in `clear()`; `getRealmMilestones()`. TFR-owned blocks beside round 760's.
- **`forge-gui-mobile/src/forge/adventure/data/ConfigData.java`** (STOCK) - `realmMilestonesEnabled`, default false.
- **`forge-gui-mobile/src/forge/adventure/world/World.java`** (STOCK) - `getTownVisionRadiusTiles`: an Outpost's
  multiplier + `RealmMilestones.watchtowerLight()`, and + `lamplighterTiles()` for every held town.
- **`forge-gui-mobile/src/forge/adventure/stage/ConsoleCommandInterpreter.java`** (STOCK) - the `milestone` command.
- Mod files: NEW `util/RealmMilestones.java`; `util/TownSpecialties.java`, `util/TownRestoration.java`,
  `util/TerritoryControl.java`, `util/EconomyBuildings.java`, `util/BalanceSheet.java`, `util/ResearchMeter.java`,
  `scene/ResearchScene.java`, `scene/WorldStandingsScene.java`, `data/TuningData.java`; settings.json, config.json, GUIDE.

### Round 773 - the build menu opens at once, faster shop stock

- **`forge-gui-mobile/src/forge/adventure/util/CardUtil.java`** (STOCK) - `CardPredicate.test()`'s edition branch: the
  printing walk (round 151's "one printing satisfies both edition and rarity") moved into a new private
  `anyPrintingAllowed()` that remembers its answer per `CardRules` and per edition+rarity list pair (static
  `printingMemo`, at most 12 list pairs, dropped when `getCommonCards().getAllCards().size()` changes). Same answers,
  same pools and order, same RNG draws. If upstream rewrites `test()`, keep the memo around whatever walk it has.
- **`forge-gui-mobile/src/forge/adventure/data/DialogData.java`** (STOCK) - a `public transient Runnable onFirstShow`
  after `callback`. Transient: no save effect (serialVersionUID pinned anyway).
- **`forge-gui-mobile/src/forge/adventure/util/MapDialog.java`** (STOCK) - `loadDialog()` runs and clears
  `onFirstShow` first (5 lines at the top).
- **`forge-gui-mobile/src/forge/adventure/stage/MapStage.java`** (STOCK) - timing only: two fields before `loadMap()`,
  a start time and reset at its top, a sum around `loadObjects()`'s shop stock generation, one `[TFR-Perf] town entry`
  line at the end of `loadMap()`. No logic change.

### Round 775 - no banned card from an enemy's deck or ante

- **`forge-gui-mobile/src/forge/adventure/character/EnemySprite.java`** (STOCK) - new static `withoutBannedCards()`;
  `getRewards()` runs `deckNoBasicLands` and the map-placed rewards' deck through it (the `restrictedCards` names out,
  one `[TFR-RestrictedCards]` line). Upstream's own two lines there are wrapped, not changed.
- **`forge-gui-mobile/src/forge/adventure/scene/DuelScene.java`** (STOCK) - new static `withoutBannedAnteWins()`; the
  non-event ante branch swaps a banned won card (in place in `anteResult.wonCards`, a final list) before `addCard`.

### Round 776 - duplicate quest tags (upstream data)

- **`forge-gui/res/adventure/common/world/enemies.json`** and **`forge-gui/res/adventure/Shandalar Old
  Border/world/enemies.json`** - UPSTREAM DATA, cleaned in our copies: 11 `questTags` lines removed in each, the second
  copy of a tag the enemy already lists - Amonkhet Minotaur Warrior (BiomeRed), Corrupted Blue/Green/Red Wizard,
  Runelord, Snow Wizard (Wizard), Gargoyle, Gargoyle 2 (Stone), Grave Titan, Greater Zombie (Zombie), Mageripper
  (Insect). Pure deletions next to round 736's three typo lines; if upstream de-duplicates them, take theirs.

### Round 772 - Settings can turn off Notoriety

- **`forge-gui-mobile/src/forge/adventure/data/SettingData.java`** (STOCK) - `notorietyDisabled` after the round-756
  support fields.
- **`forge-gui-mobile/src/forge/adventure/scene/SettingsScene.java`** (STOCK) - the "Disable Notoriety" checkbox after
  the Ascendance switch (only on a plane whose TuningData has Notoriety Walls), one `[TFR-Notoriety]` line on a change.
- **`forge-gui-mobile/src/forge/adventure/player/AdventurePlayer.java`** (STOCK) - static `notorietyDisabled()`; it
  gates `notorietyWallsFor` and `notorietyBonusLifePercent`, and `logNotorietyStage` writes "(off)" lines.
- **`forge-gui-mobile/src/forge/adventure/scene/DuelScene.java`** (STOCK) - one `[TFR-Notoriety] walls skipped` line
  before the Wall block.
- **`forge-gui-mobile/src/forge/adventure/stage/ConsoleCommandInterpreter.java`** (STOCK) - the `notoriety` reply says
  "(off in Settings)".
- Mod files: `util/SpawnTierWeighting.java` (`notorietyTiltLevel`, `effectiveRank`), `util/DungeonUpgrades.java`; GUIDE.

### Round 770 - the load rollback snapshot after a new game

- **`forge-gui-mobile/src/forge/adventure/world/WorldSave.java`** - `snapshotForRollback()` (TFR's round 183 method):
  a null `header.name` (a new game not saved yet) is written as "" for the snapshot only and restored in a `finally`;
  the stock `WorldSaveHeader.writeObject`'s `writeUTF(null)` threw. `WorldSaveHeader` and the save format untouched.

### Round 769 - the engine to the 10.26 daily (upstream `0dc8c66996e`)

- 17 conflicts (detail in MOD_CHANGELOG round 769). Most from upstream `9748136a531` (lazy town loading + async save)
  and `1b6123f6cf5` (faster WorldSave for AsyncSave). The user approved "keep ours" for R1-R4 and upstream's reset
  for R5:
  - **`WorldStage.java`** - both autosaves (entering a place, a world-map duel's start) stay `autoSaveHere()` ->
    the synchronous `WorldSave.save()`; `handlePointsOfInterestCollision()` is ours whole (barred town, capital toll,
    locked castle, Legendary warning, `visitPoi`); the `OverlayText` import kept. Upstream's load-time
    `collidingPoint` reset (null, then the first POI stood on, `break`) taken. Watch: `autoSaveAsync()` saves only
    the stock world fields (`World.snapshotForAsyncSave`) and skips `saveBlocked`/`saveFormatVersion` - never call it
    from TFR code until it is ported onto the full `World.save()`.
  - **`WorldSave.java`** - `finish()` keeps the `OverlayText` clear upstream removed (our AUTOSAVE overlay needs it).
    Upstream's `autoSaveAsync()`/`writeSaveSnapshot()`/`validateSaveFile()` are in the file, unused.
  - **`ShopActor.java`** - our constructor `(stage, id, rewardData, data)` (stock built at load, `loadChanges` null)
    beside upstream's lazy `(stage, id, data, loadChanges)`; `getRewardData()` generates only when `loadChanges` is
    set; our economy-building switch opens the shop with `getRewardData()`.
  - **`MapStage.java`** - the shop build at map load is ours (weekly reseed, edition restriction, Torch, neutral Armory
    mythics, `fixedShop`, weekly flag). `exitDungeon` calls upstream's static
    `PointOfInterestChanges.resetDeletedObjectsRecursive(id, TileMapScene.resolveMapPath(poi))` (round 106's resolved
    path); our private `resetMapRecursive`/`loadMapFile` removed as upstream did. Upstream's `battleBackground`
    fields and property reads sit beside `hasDungeonEffect`, `applyReturnStartCards` and `winQuestFlag`.
  - **`InnScene.java`** - ours whole (synchronous `initLocalEvent()` with its stale-event rules); upstream's
    "Loading events..." deferral not taken.
  - **`PointOfInterestChanges.java`** - upstream's `resetDeletedObjectsRecursive` disposes the tmx it loads
    (try/finally, round 123 S4-2); our `getDeletedObjectCount` kept.
  - **`AdventureQuestData.java`** - round 749's `bindHereFallback` before upstream's `isDungeon()` reset of every
    floor.
- Trivial: `Player.java` (our tapped-start block declares the `bf` local upstream dropped), `EnemySprite`,
  `ConfigData`, `SettingData` (both sides' fields), `PointOfInterestData`/`WorldSaveHeader` (upstream pinned the same
  serialVersionUIDs as round 90), `MapViewScene` (upstream's dead `test()` removed), `AdventureEventController` (our
  `createEvent(id, playerTown)` on upstream's `isEventOnCooldown`), `MapSprite` (ours, already a superset), `GameHUD`
  (whitespace), `SettingsScene` (both settings blocks; `addLabel` returns its Cell).

### Round 760 - town specialties (new games and New Game+ only)

- **`forge-gui-mobile/src/forge/adventure/player/AdventurePlayer.java`** (STOCK) - the saved `townSpecialties` flag:
  set in `create()` and `resetForNewGamePlus()` (beside research v2's), read in `load()`, stored by `save()` only when
  true, cleared in `clear()`; `hasTownSpecialties()`. TFR-owned blocks.
- **`forge-gui-mobile/src/forge/adventure/pointofintrest/PointOfInterestChanges.java`** (STOCK) - four saved fields
  (`specialty`, `specialtyChangedDay`, `marketFreeRestockWeek`, `specialtyAsked`), containsKey-guarded in `load()`,
  stored only once set; getters and setters.
- **`forge-gui-mobile/src/forge/adventure/data/ConfigData.java`** (STOCK) - `townSpecialtiesEnabled`, default false.
- **`forge-gui-mobile/src/forge/adventure/character/QuestActor.java`** (STOCK) - the restore listener runs
  `TownSpecialties.offerAfterRestore` before `showRebuiltLayout`; the Job Board menu also opens when
  `TownSpecialties.offeredAtJobBoard()`.
- **`forge-gui-mobile/src/forge/adventure/stage/MapStage.java`** (STOCK) - one call at the end of `loadMap`:
  `TownSpecialties.onMapLoaded(this)`.
- **`forge-gui-mobile/src/forge/adventure/world/World.java`** (STOCK) - `getTownVisionRadiusTiles`: an Outpost town
  (not the Capitol) x2, x3 with an Outlook.
- **`forge-gui-mobile/src/forge/adventure/character/ShopActor.java`** (STOCK) - `getPriceModifier` times
  `TownSpecialties.marketPriceFactor`.
- **`forge-gui-mobile/src/forge/adventure/scene/RewardScene.java`** (STOCK) - `restockPriceNow` is 0 for a Market
  town's free restock; `restockShop` records it (`useMarketRestock`) instead of the week's surcharge step.
- **`forge-gui-mobile/src/forge/adventure/scene/MapViewScene.java`** (STOCK) - `enter()`: a badge per specialized
  town, in the zoom-following marker list; round 765 `badgeAnchors()` picks its corner, round 768 builds it hidden
  and only `names()` shows it (`showBadges`, called by every overlay view).
- **`forge-gui-mobile/src/forge/adventure/stage/ConsoleCommandInterpreter.java`** (STOCK) - the `specialty` command.
- Mod files: NEW `util/TownSpecialties.java`; `util/TownRestoration.java` (the Job Board row), `util/EconomyBuildings.java`
  (`mineWeeklyAmount(changes, type)`), `util/TerritoryControl.java` (the capture roll's `specialtyDefense`),
  `util/TownPillage.java` (Garrison), `util/ArmoryRarity.java` (Smithy), `util/ResearchMeter.java` (Research),
  `data/TuningData.java` (`specialty*`); TFR's config.json, settings.json and GUIDE.

### Round 759 - the agent game starts every duel at 50x

- **`forge-gui/src/main/java/forge/gui/control/FControlGamePlayback.java`** (STOCK) - a static `startSpeed` (null) and
  its label, with a `setStartSpeed(speed, label)` setter, set only by `forge.adventure.agent.AgentBridge` when the agent
  bridge starts. `setGame()` applies it (playback speed, the GUI's `setGameSpeed`, one `[TFR-Agent]` line) before
  building `InputPlaybackControl`. Null keeps stock behavior. An upstream edit to `setGame` conflicts; keep the block.


- **`forge-gui-mobile/src/forge/adventure/util/Current.java`** (STOCK) - `generateDefeatMessage`'s crack moved into a
  new private `crackRandomEquippedItem(screen)` (same checks, `[TFR-Defeat]` lines); a new `generateDeathMessage(home,
  healed, goldLost)` for the death dialog. An upstream edit to `generateDefeatMessage` conflicts; keep the helper call.
- **`forge-gui-mobile/src/forge/adventure/stage/GameStage.java`** (STOCK) - `resetPlayerLocation()` shows
  `generateDeathMessage` (home name, `homeHeals(poi)`, the gold the death took) and logs `[TFR-Defeat]`; new private
  `homeHeals`; one log line at the top of `defeatedFromBoss()`.
- **`forge-gui-mobile/src/forge/adventure/player/AdventurePlayer.java`** (STOCK) - transient `lastDeathGoldLost`, set at
  the end of `defeated()` (a `goldBefore` local at its top), read by `takeLastDeathGoldLost()`. Not saved.
- **`forge-gui-mobile/src/forge/adventure/stage/GameHUD.java`** (STOCK) - the life label shows `Math.max(0, life)`.

### Round 756 - the play-time support asks

- **`forge-gui-mobile/src/forge/Forge.java`** (STOCK) - three TFR lines: `render()` calls
  `forge.adventure.util.SupportPrompt.tick(delta)` after the `hueFragTime` lines; `pause()` and `dispose()` call
  `SupportPrompt.flush(...)` after `lifecycleClosing = true`. Each is commented "round 756"; an upstream rework of those
  methods keeps them.
- **`forge-gui-mobile/src/forge/adventure/data/SettingData.java`** (STOCK) - `supportPlaySeconds`, `supportAsksShown`,
  `supportNeverAsk` appended after the round-698 fields.
- **`forge-gui-mobile/src/forge/adventure/data/ConfigData.java`** (STOCK) - `supportLink` after `welcomeGuideLink`.
- **`forge-gui-mobile/src/forge/adventure/scene/SettingsScene.java`** (STOCK) - the "Support the developer" row after
  the log-sharing switch (only with a `supportLink`).
- **`forge-gui-mobile/src/forge/adventure/stage/ConsoleCommandInterpreter.java`** (STOCK) - the `support` command,
  before `asc pick`.
- New TFR file: `forge-gui-mobile/src/forge/adventure/util/SupportPrompt.java`.

### Round 755 - the restart dialog and the window title say The Forsaken Realms

- **`forge-gui/res/languages/en-US.properties`** (STOCK, shared) - three values rewritten, keys unchanged:
  `lblAreYouSureYouWishRestartForge`, `lblRestartForge`, `lblRestartInFewSeconds`. An upstream edit to any of those
  lines conflicts; keep ours.
- **`forge-gui-mobile/src/forge/adventure/scene/SettingsScene.java`** (STOCK) - the two restart dialogs' buttons read
  `lblRestart` / `lblCancel` instead of `lblOK` / `lblAbort` (two places, commented).
- **`forge-gui-mobile-dev/src/forge/app/GameLauncher.java`** (STOCK, TFR line) - the window title "The Forsaken Realms
  (v.<version>)", was "(Forge <version>)".

### Round 754 - the exit dialog says The Forsaken Realms

- **`forge-gui/res/languages/en-US.properties`** (STOCK, shared) - two values rewritten, keys unchanged:
  `lblExitForge` = "Quit The Forsaken Realms", `lblAreYouSureYouWishExitForge` = "Are you sure you want to quit The
  Forsaken Realms?". An upstream edit to either line conflicts; keep ours.
- **`forge-gui-mobile/src/forge/adventure/scene/StartScene.java`** (STOCK) - `Exit()`: the buttons read `lblQuit` /
  `lblCancel` instead of `lblOK` / `lblAbort` (one line, commented).

### Round 753 - a lost duel takes 5 off Notoriety instead of resetting it

- **`forge-gui-mobile/src/forge/adventure/player/AdventurePlayer.java`** (STOCK) - `recordNotoriety`: a loss takes the
  new private `notorietyLossPenalty()` (TuningData) off, floor 0, instead of setting 0; its `[TFR-Notoriety]` line reads
  "notoriety B -> A". `logNotorietyStage`: the level and bonus lines say "Notoriety N", the loss line says what was lost
  (and the bonus Walls it took). The cheat's log line. Mod code only (round 411's notoriety); the saved
  `notorietyStreak` is unchanged.
- **`forge-gui-mobile/src/forge/adventure/data/TuningData.java`** - new `notorietyLossPenalty` (5). Mod code only.
- **`forge-gui-mobile/src/forge/adventure/scene/DuelScene.java`** (STOCK) - log text only, in TFR's notoriety blocks:
  the Arena "not counted" line in `afterGameEnd` and the Wall line in the seat setup say "notoriety N".
- **`forge-gui-mobile/src/forge/adventure/stage/ConsoleCommandInterpreter.java`** (STOCK) - TFR's `notoriety` and
  `spawnroll` commands: "notoriety N" text only.
- **`forge-gui-mobile/src/forge/adventure/util/DungeonUpgrades.java`** and **`TfrAchievements.java`** (TFR files) - log
  text; Notorious' description "at Notoriety 50 or more".

### Round 752 - a weekly shop's +Life sells once per game

- **`forge-gui-mobile/src/forge/adventure/scene/RewardScene.java`** - two lines: `loadRewards()`'s Shop case also skips a
  slot when `PlaceRewards.isShopLifeSold(shopActor, reward, i)` (called before `wasCardBought`, so an old save's heart
  bought this week is recorded); `BuyButton`'s click calls `PlaceRewards.noteShopLifeBought()` after `buyCard`.
- Mod-added, touched: `util/PlaceRewards.java` (`isShopLifeSold`, `noteShopLifeBought`, `shopLifeKey`; the saved
  `World.getOncePaidRewards()` map, `[TFR-ShopLife]`).

### Round 751 - research v2 (set meters, one sell price), new games and New Game+ only

- **`forge-gui-mobile/src/forge/adventure/player/AdventurePlayer.java`** (STOCK) - research v2's saved state: the
  `researchV2` flag (set in `create()` and `resetForNewGamePlus()`, read in `load()`; a save without the key is classic),
  `researchPoints` / `researchFedNames` (saved as `researchPointsList` / `researchFedList`, only by a v2 save), cleared
  in `clear()` and `clearResearch()`; getters, `removeCardsForResearch`, `sellAutoSellPile`. `getResearchDaysLeft` reads
  `ResearchMeter.daysLeft` in a v2 game and `checkResearchCompletion` goes through it (classic unchanged), then calls
  `ResearchMeter.onCompleted`. `cardBaseSellPrice`: no town-reputation factor in a v2 game. `performSale` calls
  `ResearchMeter.onSold`; `doBulkSell` wraps its loop in `beginBatch`/`endBatch`. `maybeNotifyResearchThreshold` returns
  at once in a v2 game. All in TFR-owned blocks except `cardBaseSellPrice`, `performSale` and `doBulkSell` (stock
  selling, one line each).
- **`forge-gui-mobile/src/forge/adventure/scene/RewardScene.java`** (STOCK) - one line at the end of
  `clearGenerated()`: `AdventurePlayer.current().sellAutoSellPile("reward screen")` (does nothing in a classic save).
- **`forge-gui-mobile/src/forge/adventure/scene/AdventureDeckEditor.java`** (STOCK) - `CollectionAutoSellPage`: new
  `canSellHere()` (`isShop()` or a v2 game) gates the Sell menu item, whose label adds `ResearchMeter.sellNote`; a tap
  (`onCardActivated`) still sells only in a shop.
- Mod files: NEW `util/ResearchMeter.java`; `scene/ResearchScene.java` (the v2 list and set window beside the classic
  list); `data/TuningData.java` (`researchDaysV2`, `researchMeter*`, `researchPointsByRarity`, `researchCopyShare`,
  `researchSacrificeFactor`, `researchShardCutAtFull`); `data/AscendanceData.java` (`Choice.daysPercent`);
  `util/Ascendance.java` (`researchDaysFactor`, the Researcher text).

### Round 749 - a 'here' quest stage given away from any town; unfilled quest text logged

- **`forge-gui-mobile/src/forge/adventure/data/AdventureQuestData.java`** - `initializeStage()`: a `here` stage (not
  anyPOI / worldMapOK) that bound nothing calls the new `bindHereFallback()` (the giving town, else the nearest town or
  capital); a stage that bound is untouched. New `logUnfilledTokens()` (`[TFR-QuestText]`, a transient per-quest dedupe
  set), called at the end of `replaceTokens()` and in `activateNextStages()`'s "Quest Updated" notice.
- **`forge-gui-mobile/src/forge/adventure/scene/QuestLogScene.java`** - one line: the active stage's description goes
  through `quest.logUnfilledTokens()` before its label is built.

### Round 746 - working neutral towns on the History replay

- Mod-added only: `world/WorldHistory.java` (`KIND_WORKING`, save format 3 with `TOWN_SHIFT` 6, `backfillWorking` for
  format 1-2 saves, `townCode` reads `TownRestoration.isNeutralSeededTown`) and `scene/HistoryScene.java` (the teal
  circle, the Neutral and Ruins legend rows). No stock file touched; `World.java`'s save hook is unchanged.

### Round 745 - the Notices log's day labels on their message's baseline

- **`forge-gui-mobile/src/forge/adventure/stage/GameHUD.java`** - `openNoticeLog()`: `dayDrop` and the day label's
  `padTop(dayDrop)`.

### Round 744 - the Gear Sets page sorts by pieces owned, then name

- Mod-added only: `scene/SetsScene.java` - `listedSets()` sorts by `ItemSets.ownedCount`, then name; `buildAll`'s own
  sort and `FAMILIES` removed. No stock file touched.

### Round 747 - the TFR world disc replaces Forge's splash art (art only)

- **`forge-gui/res/skins/default/adv_bg_splash.png`**, **`forge-gui-mobile-dev/fallback_skin/adv_bg_splash.png`**,
  **`forge-gui-android/assets/fallback_skin/adv_bg_splash.png`** and **`forge-gui-android/res/drawable/logo.png`** -
  replaced: the five-mana wheel and the anvil become TFR's world disc. Binary, so a merge takes upstream's silently:
  after every engine merge, check them against round 747 (ANDROID_RELEASE.md's landmines list). The bottom 100 rows of
  each `adv_bg_splash.png` keep the bar color swatches `FSkin.loadLight` reads. No code changed.
- **`forge-gui-mobile-dev/splash/logo.gif`** (follow-up) - replaced: the JVM splash (`pom.xml`'s `SplashScreen-Image`,
  unchanged) is the disc and "The Forsaken Realms" instead of the animated "FORGE initializing" anvil. Binary; same
  revert check.

### Round 743 - the player's arena bracket sits above its buttons

- **`forge-gui-mobile/src/forge/adventure/scene/ArenaScene.java`** - `drawArena` pads the bracket table's bottom by the
  new `buttonRowReserve` (the building's button row plus the tier bars' room; 0 outside the player's arena) and logs
  `[TFR-ArenaLayout]`; `refreshArenaBuildingButtons`' gate moved into `hasArenaBuildingButtons()`; the weekly lock
  label drops a stray `[%]` scale reset. Mod code only.

### Round 742 - arena duels pay half Power and are not a first meeting

- **`forge-gui-mobile/src/forge/adventure/player/PlayerStatistic.java`** (STOCK) - saved map `arenaWins` (name ->
  count; load, save, `clear()`), `recordArenaWin()`, `arenaWins()`, `fieldWins()` (record wins minus arena wins). An
  older save loads it empty.
- **`forge-gui-mobile/src/forge/adventure/scene/ArenaScene.java`** - `setWinner` notes each arena win (bracket round,
  Coin Challenge) through the new `noteArenaWin` (`[TFR-Arena]`); field `coinChallengeRecordName`.
- Mod code: `util/Ascendance.java` (`arenaShare`, `arenaLabel`, `onDuelWon` / `onArenaBracketWon`), `util/CardBudget.java`,
  `util/ResourcePurse.java` (a `pay` overload with `firstWin`), `data/AscendanceData.java` + TFR's `ascendance.json`
  (`arenaPowerFactor`).

### Round 741 - the 80% full-map reveal leaves out the mountain ranges

- **`forge-gui-mobile/src/forge/adventure/world/World.java`** - `checkFogOfWarStage2` counts `countsTowardFullReveal()`
  (new private: `isLandTile()` and not `isBarrierRaw()`) on both sides of the ratio; new transient
  `cachedMountainTileTotal` for its `[TFR-FoW]` line. Mod code only (the fog of war is TFR's); nothing is saved.

### Round 736 - identity tag typos (upstream bug)

- **`forge-gui/res/adventure/common/world/enemies.json`** and **`forge-gui/res/adventure/Shandalar Old
  Border/world/enemies.json`** - UPSTREAM BUG, fixed in our copies: three `questTags` strings, one line each - Mageripper
  `"Identity Temur"` -> `"IdentityTemur"`, Disciple of Teferi `"Identity Jeskai"` -> `"IdentityJeskai"`, Chimera
  `"IdentityTimur"` -> `"IdentityTemur"`. Still wrong in Card-Forge master at `bc67f70ffbc`; if upstream fixes them,
  take theirs.

### Round 735 - mid-duel quits and honest losses (ReloadJab); asset and token-image logs

- **`forge-gui-mobile/src/forge/adventure/util/DuelHeartbeat.java`** - NEW: the duel in progress's pulse (game events,
  the Game-N threads' stacks, LoopBreaker, the match result), written into ReloadJab's store.
- **`forge-gui-mobile/src/forge/adventure/util/ReloadJab.java`** - the duel record and its judgment on load, the honest
  losses and the forgiven count; the store's writes under one lock.
- **`forge-gui-mobile/src/forge/adventure/scene/DuelScene.java`** - `enter()`: `DuelHeartbeat.start()` after
  `hostedMatch.startMatch()` (the player's own duels), else `stop()`. `GameEnd()`: `ReloadJab.onMatchDecided()`.
  `afterGameEnd()`: `ReloadJab.onDuelEnded()` first.
- **`forge-gui-mobile/src/forge/adventure/stage/WorldStage.java`** - the day tick: `ReloadJab.onDayPassed()` after
  `QuestExpiry`.
- **`forge-gui-mobile/src/forge/adventure/stage/ConsoleCommandInterpreter.java`** - `reloadjab forgiven|honest <n>`.
- **`forge-game/src/main/java/forge/game/LoopBreaker.java`** (TFR file) - `State.bars`, `firedIn(Game)`.
- **`forge-gui-mobile/src/forge/assets/AssetsDownloader.java`** - `[TFR-Assets]` lines: the prompt's answer, the
  no-internet branch, and `downloadAndUnzipLogged()` (download, then extract, with start, seconds, size, failure and the
  files unzipped) in place of `assets.downloadAndUnzip()` at both call sites.
- **`forge-gui/src/main/java/forge/gui/download/GuiDownloadZipService.java`** - `download()` logs a non-200 HTTP status
  and an empty reply (`[TFR-Assets]`); new `getFilesExtracted()`. **Merge watch** - a forge-gui file.
- **`forge-core/src/main/java/forge/ImageKeys.java`** - round 411's custom-pic lookup moved into the new public
  `adventureTokenPic(setlessName)`; `getImageFile()` calls it. **Merge watch** - a forge-core file.
- **`forge-gui-mobile/src/forge/assets/ImageCache.java`** - `imageKeyFileExists()`, the token branch: also true when
  `ImageKeys.adventureTokenPic()` finds the shipped picture, so `CachedCardImage.fetch()` no longer sends TFR's tokens to
  the downloader (`Token image key is malformed`, 4% of player log lines).

### Round 730 - resource pickups log without a banner

- **`forge-gui-mobile/src/forge/adventure/util/ResourceSpawns.java`** - the pickup's notice: `logNotification` with the
  resource glyph instead of `addNotification`; `resourceLogNoted` for the once-per-session log line.

### Round 729 - a card on each TFR trophy; trophy art loaded first

- **`forge-gui-mobile/src/forge/adventure/util/TfrAchievement.java`** - `getPaperCard()` from the `TROPHY_CARDS` map.
- **`forge-gui-mobile/src/forge/adventure/util/TfrAchievements.java`** - `primeTrophyArt()`, `cardArtReady()`; the dialog
  waits up to `ART_WAIT_MS` for its card.
- **`forge-gui-mobile/src/forge/adventure/stage/GameHUD.java`** - `act()`: one call, `TfrAchievements.primeTrophyArt()`.

### Round 728 - each arena tournament won last week thins this week's lowest tier

- **`forge-gui-mobile/src/forge/adventure/scene/ArenaScene.java`** - `pickTierWeighted` takes `oddsDraw`, `adeptCut`
  and the seat (named `WEIGHTED_*` shares); `loadArenaData` works out the cut after the day's randoms and applies it in
  the field draw (a plain pick's lowest-tier seat may be drawn again); `arenaWinsLastWeek()`, `lastWeekOddsHint` and
  its text helpers; `drawArena` shows the line under round 715's; `done()` records the win through
  `World.recordArenaWin`.
- **`forge-gui-mobile/src/forge/adventure/world/World.java`** - saved map `arenaWinWeekPrev` (load, save, purge, new
  world), `recordArenaWin()`, `arenaWinsInWeek()`.
- **`forge-gui-mobile/src/forge/adventure/stage/ConsoleCommandInterpreter.java`** - cheat `arena lastweek [N]`
  (stand-in venue keys `cheat-lastweek-K:L1` in `arenaWinWeek`).

### Round 727 - achievement dialog, "Recently earned", the mirrored trophy

- **`forge-gui/src/main/java/forge/localinstance/achievements/Achievement.java`** (STOCK) - new `getTimestamp()`, beside
  `getImage()`. On a conflict, re-add the three lines.
- **`forge-gui-mobile/src/forge/GuiMobile.java`** (STOCK) - `showImageDialog()`'s Adventure branch calls
  `MapStage.showAchievementDialog(...)` instead of `showImageDialog(...)` (the old call mirrored the card). One line.
- **`forge-gui-mobile/src/forge/adventure/stage/GameStage.java`** - `showImageDialog(message, fb, runnable, withHistory)`
  delegates to a private overload with `mirror` (true, unchanged); new `showAchievementDialog()` passes false.
- **`forge-gui-mobile/src/forge/adventure/stage/GameHUD.java`** - `act()`: shows a waiting TFR achievement dialog
  (`TfrAchievements.showPendingPopup`) when no dialog is open on the HUD or the stage and the player has control.
- **`forge-gui-mobile/src/forge/adventure/scene/PlayerStatisticScene.java`** - `enter()`: `recentlyEarned()` first (the
  newest 5 earned of every group); `updateAchievements()`'s row body moved to `addAchievementRow()`.
- **`forge-gui-mobile/src/forge/adventure/util/TfrAchievements.java`** - TFR's own: `reach()`/`backfill()` queue the dialog and
  log the notice without a banner; the popup queue and `showPendingPopup()`.

### Round 726 - the reload jab (util/ReloadJab)

- **Follow-up**: `DuelScene.enemyStartingLife()` adds `ReloadJab.enemyLifeBonus()` last (Hard/Insane only; not an Inn
  match or a guard's fight) and logs it. Round 732: the bonus is capped at +10 (`ReloadJab.MAX_LIFE_BONUS`); the
  DuelScene change is a comment only.
- **`forge-gui-mobile/src/forge/adventure/util/ReloadJab.java`** - NEW: the count of reloads after a lost duel, kept per
  profile in `adventure/tfr_reload_jab.properties`, and its red Notices line.
- **`forge-gui-mobile/src/forge/adventure/scene/DuelScene.java`** - `afterGameEnd()`: `ReloadJab.onDuelLost()` on a loss
  (not a draw, Deck Tester or guard fight). `initDuels()`: `ReloadJab.onDuelStarted()`.
- **`forge-gui-mobile/src/forge/adventure/world/WorldSave.java`** - `load()`'s success branch: `ReloadJab.onLoaded()` with
  the header's `saveDate`.
- **`forge-gui-mobile/src/forge/adventure/data/ConfigData.java`** - `reloadJabEnabled`.
- **`forge-gui-mobile/src/forge/adventure/stage/ConsoleCommandInterpreter.java`** - the `reloadjab [n]` command.

### Round 725 - F4 in TFR's story maps (data; comments only in code)

- **`forge-gui-mobile/src/forge/adventure/stage/GameHUD.java`**, **`MapStage.java`** - comments only: TFR's maps no
  longer set `preventEscape` (taken out of the 17 TFR `.tmx` copies), so in TFR only a chase locks the exit. Round 724's
  `preventEscape` branch stays for other planes.

### Round 724 - exit and bookmark lock where escape is blocked or an enemy gives chase

- **`forge-gui-mobile/src/forge/adventure/stage/GameHUD.java`** - `exitToWorldMap()` and `bookmark()`: the
  `canEscape()` check moved after the `advFreezePlayerControls` check and became `if (escapeBlocked(...)) return;`
  (banner + log; also true during a chase). `updateBookmarkActor()` shows the cross while `escapeLocked()`. `act()`
  repaints the two buttons when `escapeLocked()` changes. New `refreshEscapeButtons()`, `escapeLocked()`,
  `escapeBlocked()`, `ESCAPE_LOCKED_TEXT`, `ESCAPE_NOTICE_GAP`, `escapeNoticeAt`, `escapeLockShown`.
- **`forge-gui-mobile/src/forge/adventure/stage/MapStage.java`** - `loadMap()`: after the `preventEscape` read, stores
  `loadedMapName`, clears `chaser` and calls `GameHUD.refreshEscapeButtons()`. `clearIsInMap()` clears `chaser`.
  `onActing()`: after `mob.steer()`/`update()`, an aggro mob becomes `chaser` (with a timestamp). New
  `getLoadedMapName()`, `getChasingEnemy()`, `chaser`, `chaserSeenAt`, `CHASE_GRACE_MS` beside `canEscape()`.

### Round 723 - the Clean font; the inn sim's Localizer traces; the plates' log

- **`forge-gui-mobile/src/forge/adventure/util/TfrFonts.java`** - NEW: the Clean font (ported from another project of the user's).
- **`forge-gui-mobile/src/forge/assets/Assets.java`** (STOCK) - `getTextraFont(BitmapFont, TextureAtlas, TextureAtlas)`
  asks `TfrFonts.textraFont` first and caches what it returns as "textrafont"; null keeps the stock LanaPixel font. On a
  conflict, keep upstream's body and re-add the five-line hook at the top of the `containsKey` branch.
- **`forge-gui-mobile/src/forge/adventure/util/UIActor.java`** (STOCK) - `fitKeyButtonText` after each actor's
  properties: in Clean a key-bound TextButton's text gets a `[%N]` scale so it fits beside its key cap.
- **`forge-gui-mobile/src/forge/adventure/util/RewardActor.java`** (STOCK) - `faceText`/`faceImage`/`drawFaceText`: in
  Clean the card title is drawn over the face instead of into the face's frame buffer (the same lines as the font's original project).
- **`forge-gui-mobile/src/forge/adventure/data/EnemyData.java`** - `translate` asks the Localizer only when the plane
  has an adventure language bundle, and caches the keys it lacked (`MISSING_KEYS`, `planeHasAdventureBundle`). The
  upstream flaw stays: `Localizer.silent` is shared by every thread and is not reset on the early returns.
- **`forge-gui-mobile/src/forge/adventure/scene/SettingsScene.java`** - "Font (Restart Required)": Clean/Pixel, on a
  plane with `cleanFontEnabled`.
- **`forge-gui-mobile/src/forge/adventure/data/SettingData.java`** - `tfrFont` ("Clean" by default).
- **`forge-gui-mobile/src/forge/adventure/data/ConfigData.java`** - `cleanFontEnabled` (on in TFR's config.json only).
- Mod file otherwise: `util/TfrPlates.java` (`endFrame`'s log order, `loggedShown`).

### Round 722 - standing notices once per event; color boosters keep their color

- **`forge-gui-mobile/src/forge/adventure/util/AdventureEventController.java`** (STOCK) - `generateBoosterByColor(String,
  String[])` passes the pack's color to `CommanderCards.cleanPack(cards, where, color)` (one argument added to the
  round-387 call). On a conflict, keep upstream's body and re-add the clean call with the color.
- **`forge-gui-mobile/src/forge/adventure/stage/ConsoleCommandInterpreter.java`** - cheat `test colorboosters <Color>
  <count> <SETS>`: rolls color boosters through `generateBoosterByColor` and discards them (testing only).
- Mod files only otherwise: `util/ColorReputation.java` (`beginBatch`/`endBatch`), `util/CommanderCards.java`
  (`cleanPack` color overload). `AdventurePlayer.addColorReputationHalfPoints` is unchanged.

### Round 720 - AI regenerate recursion (upstream bug) - RETIRED in round 1121

- **Retired in round 1121:** upstream fixed the same loop (#13121's follow-up `de059344564`, `protectRecursion` around
  the cost check in `canRegenerate`); TFR's helper, its fields and `[TFR-AIRecursion]` are gone, and
  `RegenerateRecursionTest` keeps its four boards (each must finish) without the assert on TFR's flag.
- **`forge-ai/src/main/java/forge/ai/ComputerUtil.java`** - UPSTREAM BUG: `canRegenerate`'s `ComputerUtilCost.canPayCost`
  call goes through the new `canPayRegenerateCost`, a per-thread re-entry guard (`REGEN_COST_IN_CHECK`, try/finally);
  the same Regenerate ability asked about again inside its own cost check returns false and logs `[TFR-AIRecursion]`
  once per game. Without it a regenerate ability paid with sacrifice mana (Yavimaya Hollow + Utopia Mycon, Phyrexian
  Altar + Drudge Skeletons) recursed until StackOverflowError. Merge note: a one-line change in `canRegenerate` plus
  the helper just above it; if upstream fixes the loop, take theirs and drop ours. See MOD_CHANGELOG round 720.
- **`forge-gui-desktop/src/test/java/forge/ai/RegenerateRecursionTest.java`** - new test.

### Round 719 - enemy info plates (Alt)

- **`forge-gui-mobile/src/forge/adventure/util/TfrPlates.java`** - NEW: the plates, their input state and log.
- **`forge-gui-mobile/src/forge/adventure/stage/SpriteGroup.java`** (STOCK) - `drawChildren` calls
  `TfrPlates.beginFrame()` before the sprites draw and `endFrame(batch, alpha)` after, so plates draw over every sprite.
  On a conflict, keep upstream's body and wrap its `super.drawChildren` the same way.
- **`forge-gui-mobile/src/forge/adventure/character/EnemySprite.java`** - `draw()` ends by queueing its plate
  (`infoPlate`, placed by `TfrPlates.artBox`), not on a Mimic or The Warden.
- **`forge-gui-mobile/src/forge/adventure/character/CharacterSprite.java`** (STOCK) - `draw()` records the frame it
  drew and where (public `drawnFrame`, `drawnX/Y/W/H`) just before `batch.draw`.
- **`forge-gui-mobile/src/forge/adventure/scene/DuelScene.java`** - the enemy's starting-life chain (difficulty,
  day/night terrain, early week, Notoriety, Aura of Fear) moved out of `enter()` into public static
  `enemyStartingLife(...)` with a `log` flag; `earlyWeekLife` became static with its scene fields as parameters (one
  caller, `enter`). `enter()` also records each seat's rank (`recordRankBattled`).
- **`forge-gui-mobile/src/forge/adventure/world/World.java`** - `applyDayNightTerrainLife` has an overload with
  `log`; the old signature logs as before.
- **`forge-gui-mobile/src/forge/adventure/player/PlayerStatistic.java`** (STOCK) - `ranksBattled` ("Name|Tier"),
  saved as "ranksBattled", cleared by `clear()`; `recordRankBattled`, `hasBattledRank`, `getRanksBattled`, `rankKey`.
- **`forge-gui-mobile/src/forge/adventure/scene/HudScene.java`** (STOCK) - `keyDown`/`keyUp` pass the key to
  `TfrPlates.stickKey` (R3); `leave()` releases it.
- **`forge-gui-mobile/src/forge/adventure/stage/GameHUD.java`** - the Units toggle (`platesButton`) right of Log, on
  Android or with `-Dtfr.touchPlates=true`.
- **`forge-gui-mobile/src/forge/adventure/stage/ConsoleCommandInterpreter.java`** - `plates [on|off]`.
- **`forge-gui-mobile/src/forge/adventure/data/ConfigData.java`** - `enemyInfoPlatesEnabled` (on in TFR's config.json
  only).

### Round 718 - the other eight TFR achievements

All mod code (no stock file this round); each is a one-line call into `TfrAchievements`.
- **`forge-gui-mobile/src/forge/adventure/scene/ArenaScene.java`** - `done()`, after the week's win is recorded:
  `onArenaWon(weekWins)`.
- **`forge-gui-mobile/src/forge/adventure/scene/DuelScene.java`** - after the gear-set bonuses: `onDuelGear` (not Deck
  Tester); `afterGameEnd`: `onDraw` for a drawn duel.
- **`forge-gui-mobile/src/forge/adventure/util/TreasureHunt.java`** - `onGuardianBeaten`: `onTreasureFound`.
- **`forge-gui-mobile/src/forge/adventure/util/ColorReputation.java`** - `onStandingChanged`, a color reaching Partner:
  `onPartner`.
- **`forge-gui-mobile/src/forge/adventure/player/AdventurePlayer.java`** - `checkResearchCompletion`:
  `onResearchComplete`; the New Game+ reset: `onNewGamePlus`.
- **`forge-gui-mobile/src/forge/adventure/util/DungeonRotation.java`** - `onLairExit`, a clear counted: `onPlaceCleared`.

### Round 717 - TFR's own achievements (framework + the first eight)

- **`forge-gui/src/main/java/forge/localinstance/achievements/Achievement.java`** (STOCK) - `update(Player)` now
  evaluates and calls the new public `record(int value, boolean showDialog)`, which holds update's old body (best,
  timestamp, the "Achievement Earned" dialog). `showDialog` false records without the dialog. Stock behavior is
  unchanged: `update` passes `true`. On an upstream conflict, keep upstream's body and re-split it the same way.
- **`forge-gui-mobile/src/forge/adventure/util/TfrAchievement.java`, `TfrAchievements.java`** - NEW: the TFR
  collection (`achievements/tfr.xml` in the profile) and its entries.
- **`forge-gui-mobile/src/forge/adventure/data/ConfigData.java`** - `tfrAchievementsEnabled` (on in TFR's
  config.json only).
- **`forge-gui-mobile/src/forge/adventure/scene/PlayerStatisticScene.java`** - the TFR group first on the trophy page,
  under "The Forsaken Realms" and "Duels" headings; a hidden entry shows "???".
- **`forge-gui-mobile/src/forge/adventure/scene/DuelScene.java`** - `notoriousRank` noted at seat setup (beside the
  win-ratio tokens); `afterGameEnd` calls `TfrAchievements.onDuelWon`.
- **`forge-gui-mobile/src/forge/adventure/util/TerritoryControl.java`** - `defeatColor` calls
  `TfrAchievements.onColorDefeated`; `checkPlayerVictory`'s condition moved into public `playerVictoryReached(world)`
  (same test, same log line when checking for the win).
- **`forge-gui-mobile/src/forge/adventure/util/TownRestoration.java`** - hooks in `captureTownForPlayer` (the capital's
  own color read before `transformInto`), the restore path and `upgradeToCapitol`.
- **`forge-gui-mobile/src/forge/adventure/util/Ascendance.java`** - `onLevelUp` calls `TfrAchievements.onLevel`.
- **`forge-gui-mobile/src/forge/adventure/world/WorldSave.java`** - `TfrAchievements.backfill` after a save loads.
- **`forge-gui-mobile/src/forge/adventure/stage/ConsoleCommandInterpreter.java`** - a typed or scripted `command()`
  runs inside `TfrAchievements.consoleBegin/End` (an item's own command does not); commands `achievement`,
  `achievement check`, `achievement reset [key]`.

### Round 716 - a fallen color's level places go into the wasteland round its castle

- **`forge-gui-mobile/src/forge/adventure/world/World.java`** - `addPointOfInterestInBiomeNear` (round 668's
  `addPointOfInterestInBiome`, but a ring of tiles round a point instead of the biome's ellipse); the shared tile test
  and the placing step moved out of `addPointOfInterestInBiome` into private `biomeIndexForPlace`, `freeSpotInBiome`
  and `placeNewPoint` (same checks, same spacing, same log line). Mod code only.
- **`forge-gui-mobile/src/forge/adventure/stage/WorldStage.java`** - `clearCache()` calls
  `LevelPlaces.resetSessionState()` (the once-per-load "no free spot" log).

### Round 715 - each arena tournament won this week brings an Archmage into every other bracket

- **`forge-gui-mobile/src/forge/adventure/scene/ArenaScene.java`** - `arenaWinsThisWeek()` (counts `World.arenaWinWeek`
  entries in the current week); `ensureLevel2Archmages` became `ensureArchmages(..., minimum, label)` returning the
  count; `loadArenaData` tops a building's field up to the week's wins (Level 2 keeps its floor of 2); `drawArena`
  shows a line under the title; `done()`'s win notice names the new minimum.
- **`forge-gui-mobile/src/forge/adventure/stage/ConsoleCommandInterpreter.java`** - cheat `arena wins [N]` (stand-in
  venue keys `cheat-arena-K:L1` in `arenaWinWeek`).

### Round 713 - arena, defeat and color-standing notices; Power apart from the 20

- **`forge-gui-mobile/src/forge/adventure/stage/GameHUD.java`** - `logPowerNotification()`, `POWER_LOG_SIZE` /
  `POWER_KIND`, `trimNoticeLog()` (per-kind caps, used by `logNotice` and `restoreNoticeLog`); the log panel reads the
  tint by its first letter and its header says "(the last 20, plus 10 Power)"; the "log opened" line counts Power and notices.
- **`forge-gui-mobile/src/forge/adventure/scene/ArenaScene.java`** - `done()`: a notice for a paid-out tournament win and
  one per champion beaten.
- **`forge-gui-mobile/src/forge/adventure/player/AdventurePlayer.java`** - `defeated()` logs the gold lost (or kept by a
  Bronze Coin); `addColorReputationHalfPoints()` calls `ColorReputation.onStandingChanged`.

### Round 711 - the notice log in the save; reputation lines

- **`forge-gui-mobile/src/forge/adventure/stage/GameHUD.java`** - new `exportNoticeLog()`, `restoreNoticeLog(List)` and
  `logReputation(poiId, delta, now, why)` beside `logNotice()`.
- **`forge-gui-mobile/src/forge/adventure/stage/WorldStage.java`** - `save()` stores `noticeLog`; `load()` restores it
  (own try) right after `clearNotifications()`; `clearCache()` calls `GameHUD.clearNotifications()` (a new game).
- **`forge-gui-mobile/src/forge/adventure/data/AdventureEventData.java`** - the Inn tournament's reputation notice names
  the town.
- **`forge-gui-mobile/src/forge/adventure/util/MapDialog.java`** - `setEffects()`: each `addMapReputation` branch logs a
  line (new private `logReputation`).
- **`forge-gui-mobile/src/forge/adventure/scene/DuelScene.java`** - `recordReputation()`: the town-defense +1 logs a line.

### Round 710 - basic lands stay outside the set gate

- **`forge-gui-mobile/src/forge/adventure/util/CardUtil.java`** - `remapToEditionList()`'s strict branch hands a basic
  land (Basic supertype, snow included) over in its own printing instead of returning null, with a `[TFR-PrintGate]`
  line; the `remapToEditionListStrict()` doc says so.

### Round 708 - the loop breaker; draws are not losses

- **`forge-game/src/main/java/forge/game/LoopBreaker.java`** - new (engine). See MOD_CHANGELOG round 708.
- **`forge-game/src/main/java/forge/game/zone/MagicStack.java`** - `add(...)`: after Forge's own loop check, new
  non-mana items go through `LoopBreaker.onStackAdd`, which may end the game as a draw (then nothing is added).
- **`forge-ai/src/main/java/forge/ai/AiController.java`** - `getSpellAbilityToPlay()`: the `saList.removeIf` filter
  also drops `LoopBreaker.isBarred` abilities.
- **`forge-ai/src/main/java/forge/ai/PlayerControllerAi.java`** - `acceptsDrawOffer()` returns
  `LoopBreaker.loopSeen(getGame())` (upstream: always false, with a TODO naming infinite loops).
- **`forge-gui-mobile/src/forge/screens/match/winlose/AdventureWinLose.java`** - a drawn, unfinished match shows Back to
  Adventure only.
- **`forge-gui-mobile/src/forge/adventure/stage/IAfterMatch.java`** - default `setDrawn(isArena)` (scored as a loss);
  **`GameStage`** / **`HudScene`** pass it on; **`WorldStage.setDrawn`** / **`MapStage.setDrawn`** new.
- **`forge-gui-mobile/src/forge/adventure/scene/DuelScene.java`** - `drawn` / `drawReason`, `isLastGameDrawn()`; GameEnd
  and afterGameEnd skip the ante, record, streaks and boss-loss on a draw and call `setDrawn`.
- **`forge-gui-desktop/src/test/java/forge/game/LoopBreakerTest.java`** - new test.

### Round 707 - bosses labeled "(Adept Boss)"

- **`forge-gui-mobile/src/forge/adventure/data/EnemyData.java`** - new static `withRankLabel(base, tierLabel, boss)`;
  `getTieredDisplayName()` returns through it.
- **`forge-gui-mobile/src/forge/adventure/character/EnemySprite.java`** - `getTieredDisplayName()` returns through it.

### Round 706 - Grolnok's Skin (upstream bug)

- **`forge-gui/res/adventure/common/custom_cards/grolnoks_skin.txt`** - UPSTREAM BUG, fixed in our copy: the Draft
  ability's second `SubAbility$ Eject` (an SVar the file never defines) overrode `SubAbility$ DBExileSelf`, so the
  card never exiled itself and Forge logged "SubAbility 'Eject' not found" on every creation. The duplicate is removed.
  Still wrong in Card-Forge master at `bc67f70ffbc`; if upstream fixes it, take theirs.

### Round 705 - world-map chase pathfinding

- **`forge-gui-mobile/src/forge/adventure/stage/WorldStage.java`** - `onActing()`'s homing block (roamers, chasing
  legends, pillage raiders): the feet box (`getCollisionHeight()`) in the two side-slide tests too; when the straight
  step is blocked or a detour is under way it asks the new mod class `util/ChasePath.step(...)` first, then slides as
  before. New field `chaseStepVector`. On a conflict keep upstream's block and re-apply those two changes.

### Round 704 - the Android build time

- No stock-engine file. `StartScene.programBuildTime()` (mod code) replaces the direct `BuildInfo.getTimestamp()` call
  on Android; `BuildInfo` itself is unchanged.

### Round 703 - Settings rows with no effect hidden

- **`forge-gui-mobile/src/forge/adventure/scene/SettingsScene.java`** - the `lblGenerateLDADecks` row only when
  `!disableGeneticDeckOverrides`; the `lblDisableNotForSaleOverlay` row removed (a comment marks the spot); the
  `lblAutoSellVariantsCommander` row only when new private `planeOffersCommander()`. On a conflict keep upstream's rows
  and re-apply the two conditions.

### Round 702 - arena quests name a playable arena

- **`forge-gui-mobile/src/forge/adventure/data/AdventureQuestStage.java`** - transient `needsPlayableArena`; in
  `setTargetPOI(poiTokens, questName)` a filter by `TownRestoration.hasPlayableArena` after the active filter.
- **`forge-gui-mobile/src/forge/adventure/data/AdventureQuestData.java`** - `initializeStage()` sets
  `needsPlayableArena`; new private `feedsArenaStage(stage)`. No save-format change.

### Round 701 - the engine to the 10.21 daily (upstream `bc67f70ffbc`)

- Six conflicts, all from `2f2ea0b8e72` (Localizer names): `EnemyData`, `EnemySprite`, `DuelScene`, `ArenaScene`,
  `PlayerStatisticScene`, `TransitionScreen`. Upstream's `getDisplayName()` kept beside ours; `getTieredDisplayName()`
  now builds on it; the rest ours (detail in MOD_CHANGELOG round 701). Watch: name *display* should go through
  `getDisplayName()` / `getTieredDisplayName()`, identity (stats, quests, saves, .tmx) through `getName()`. Upstream's
  `getBossIntro()` / `getBossInsult()` now look up `adv.enemy.<Name>.*` in the plane's `languages/` bundle (TFR has
  none). `PointOfInterest` saves the English name and translates on display.

### Round 699 - named-card pickups substitute instead of vanishing

- **`forge-gui-mobile/src/forge/adventure/data/RewardData.java`** - `namedCardOrSubstitute()` replaces the three
  `remapToEditionListStrict` call sites in the named-card branches.
- **`forge-gui-mobile/src/forge/adventure/util/CardUtil.java`** - the `[TFR-PrintGate]` line's wording.
- **`forge-gui-mobile/src/forge/adventure/stage/MapStage.java`** - an empty pickup shows "Nothing left in it."
- **`forge-gui-mobile/src/forge/adventure/scene/SettingsScene.java`** - `showInFolder()` after Export Logs.

### Round 698 - log sharing to Discord

- **`forge-gui-mobile/src/forge/adventure/scene/StartScene.java`** - `enter()` ends with `askOrShareLogs()` (the one-time
  question, else `LogShare.uploadPreviousSession()`).
- **`forge-gui-mobile/src/forge/adventure/scene/SettingsScene.java`** - the Share-logs switch under Export Logs.
- **`forge-gui-mobile/src/forge/adventure/data/SettingData.java`** - `logShareAsked`, `logShareEnabled`,
  `logShareInstallId`, `logShareLastSent`.
- **`forge-gui/res/languages/en-US.properties`** - `lblShareLogs`.
- Mod file `util/LogShare.java`; `standalone-packaging/build_standalone.py` writes the plane's gitignored
  `log_share.txt`; `.gitignore`; `ANDROID_RELEASE.md` steps 2b and 4.

### Round 697 - the Rare cards level reward asks for a color

- **`forge-gui-mobile/src/forge/adventure/stage/ConsoleCommandInterpreter.java`** - `asc pick <id> [color]`.
- Mod files: `util/Ascendance.java` (`choose(id, color)`, `asksForColor`, `pickColors`, `cheatPick(id, color)`),
  `util/AscendanceRewards.java` (`give(..., color)`), `util/AscendanceUI.java` (`openColorChoice`).

### Round 696 - Export Logs in Adventure Settings

- **`forge-gui-mobile/src/forge/adventure/scene/SettingsScene.java`** - a row after World: `exportLogs()` calls the
  engine's `forge.util.LogExporter.exportLogs(Downloads)` (unchanged) and renames the zip.
- **`forge-gui/res/languages/en-US.properties`** - two new keys, `lblLogsForBugReports` and `lblExportLogsDone` (after
  `lblAscendanceLeveling`).

### Round 695 - job-board offer cooldown

- **`forge-gui-mobile/src/forge/adventure/util/AdventureQuestController.java`** - `getQuestNPCResponse()`: drops resting
  quests from the board's candidates (the full list when all rest) and records the offer.
- **`forge-gui-mobile/src/forge/adventure/player/AdventurePlayer.java`** - `questOfferDays` (saved key
  `questOfferDays`, int[] id/day pairs; cleared in `clear()`).
- **`forge-gui-mobile/src/forge/adventure/data/TuningData.java`** - `questOfferCooldownDays` (10).
- **`forge-gui-mobile/src/forge/adventure/stage/ConsoleCommandInterpreter.java`** - `questboard [pool] [n]`.

### Round 694 - Clear quest stages count a place already emptied

- **`forge-gui-mobile/src/forge/adventure/data/AdventureQuestStage.java`** - new `retroCompleteIfTargetAlreadyCleared()`.
- **`forge-gui-mobile/src/forge/adventure/data/AdventureQuestData.java`** - `activateNextStages()`: calls it after the
  other retro-checks, and sets `completed` when every stage is COMPLETE.
- **`forge-gui-mobile/src/forge/adventure/util/AdventureQuestController.java`** - `updateEnteredPOI()`: runs it for
  every stage of every quest after the ENTERPOI event.

### Round 693 - shops a town's sets can't stock are swapped

- **`forge-gui-mobile/src/forge/adventure/stage/MapStage.java`** - shop build (the `"shop"` case): after the slot's
  `ShopData` roll, a non-player town calls `EconomyBuildings.stockableShopFor(...)` (mod file) with its own Random. The
  world RNG draw is unchanged.

### Round 692 - New Game starter-deck text

- **`forge-gui/res/languages/en-US.properties`** - 15 values rewritten: `advDifficultySummary{Easy,Normal,HardGenetic,
  Hard,Insane}` (the starter-deck line dropped), `advModeStandardSummary`, `advDiff{Easy,Normal,Hard,Insane}Standard`,
  `advModeConstructedSummary`, `advDiff{Easy,Normal,Hard,Insane}Constructed`. Keys unchanged. On a merge conflict keep
  ours: TFR's starter decks are one color (round 149).

### Round 691 - withdrawn items (the stock "Cheat" pendant)

- **`forge-gui-mobile/src/forge/adventure/data/ItemListData.java`** - `WITHDRAWN` set + `isWithdrawn(name)`, next to
  round 512's `RENAMED`.
- **`forge-gui-mobile/src/forge/adventure/player/AdventurePlayer.java`** - `removeWithdrawnItems()`, called in `load()`
  right after `refreshItemDefinitionsFromCatalog()`. No save-format change.

### Round 690 - the sea collides again

- **`forge-gui-mobile/src/forge/adventure/world/World.java`** - new private `seaBiomeMask()`, `isWaterRaw(x, rawY)` and
  `sealSea(when)`, which runs at the end of `generateNew()` and of `load()`. Water guards added to `clearObstacles`,
  `clearTerrain`, world-gen's place-to-town path pass, `canJoinRoadRaw`, `stampPlayerRoadPatch` and
  `addPointOfInterestNear`. All of it is mod code (upstream's World.java has none of these passes); nothing is saved.

### Round 687 - the engine to the 10.17 daily (upstream `ea5fe47050d`)

- No conflicts. #12259 replaces the human inputs' separate GUI marks with one `Selection` (`IGuiGame`,
  `AbstractGuiGame`, MatchController, `ProtocolMethod`); our `revealAnteCards` (#73) merged around it untouched.
  Watch: any future TFR code that marks cards for the human (a custom input) should hand the GUI a `Selection` too.

### Round 668 - places that come with the player's level (LevelPlaces)

- **`PointOfInterestData`** - `appearsAtLevel`, `appearsInBiome` (+ the copy constructor). World generation never
  places such a place (no land lists it); `util/LevelPlaces` (ours) does, at that Ascendance level.
- **`World.addPointOfInterestInBiome`** - new, beside `addPointOfInterestNear`: a spot inside one biome's ellipse whose
  highest biome is that land, clear of the barrier, 4 tiles from an active place and 3 from a hidden one.
- **`WorldStage`** - `LevelPlaces.check` on the day tick (after DungeonRotation) and at the end of `enter()` (not on the
  spawn entry, not after a run ended); `compassDirection` is public for its notice.
- **`TuningData.levelPlacesFallbackDay`**, **`ConsoleCommandInterpreter`** `levelplaces info|now`.

### Round 665 - the engine to the 10.16 daily (upstream `64569999b8b`)

- No conflicts. Upstream removed `IGuiGame.getGamestate()` (and MatchController's override); nothing of ours used it.
  Watch: `ReplaySession.begin` (HostedMatch) skips `GameType.Adventure` / `AdventureEvent` - a new TFR duel mode on
  another game type would start recording replays (`UI_RECORD_REPLAYS`, default on). `AITimeoutTracker` now arms one
  deadline per AI think (attack planning included); TFR code that runs long AI work on the game thread should call
  `AITimeoutTracker.check()` in its loops if it ever wants to honor it.

### Round 639 - the first-tournament Coin refund without the tutorial

- **`forge-gui-mobile/src/forge/adventure/scene/EventScene.java`** - `firstTournamentNetOpen()`; the loss branch of
  `setWinner()` refunds when quest 74 is active OR it is the player's first tournament, and sets
  `AdventurePlayer.INN_TOURNAMENT_QUEST_FLAG` on a refund.
- **`.../player/PlayerStatistic.java`** - `setResult(AdventureEventData)` sets the same flag (a finished tournament
  spends the net).

### Round 637 - gear sets shown only once a piece is worn

- **`forge-gui-mobile/src/forge/adventure/scene/InventoryScene.java`** - `refreshSetsButton()` (enter and every
  updateInventory): the Sets key only while the player wears a set piece.
- **`.../scene/ArmoryScene.java`** - the guard's Sets button only while that guard wears a set piece.
- Mod-added: `scene/SetsScene` (worn sets only, one set opens directly), `util/ItemSets` (wearsAnySet; the description
  line only for a set the player or a guard wears).

### Round 635 - the History map's castles and mountains; plain-ink notice popups

- **`forge-gui-mobile/src/forge/adventure/stage/GameHUD.java`** - `showNextNotices()` shows a white-tint banner through
  the new `plainInk()` (color tags -> [BLACK], [WHITE] kept); the notice log is untouched.

- **`forge-gui-mobile/src/forge/adventure/world/World.java`** - `isBarrierRow(x, row)`: the barrier tile by its row from
  the top (biomeMap's layout), for the History page.
- `world/WorldHistory.java`, `scene/HistoryScene.java` (mod-added, round 626): castles as KIND_CASTLE (town records now
  townIndex << 5, FORMAT 2, format 1 re-packed on load), the castle symbol, rock for the barrier, Play disabled with
  one recorded day.

### Round 631 - the Sets page

- **`forge-gui-mobile/src/forge/adventure/data/ItemData.java`** - `getDescription()` appends
  `ItemSets.descriptionLine(this)` for a gear set's piece ("Gear set: ... - you wear n of 7"). Three lines.
- **`.../scene/InventoryScene.java`** - a `setsButton` (ImageButton from ui/inventory*.json, Gold Armor icon) opening
  `SetsScene.show(null)`; visible when the plane has sets.
- **`.../scene/ArmoryScene.java`** - a `sets` text button (ui/armory*.json) opening `SetsScene.show(guard)`, shown on a
  guard's screen only.
- **New (mod-added)**: `scene/SetsScene.java`; `data/ItemSetData` gains color / where / itemWhere / Tier.oracle;
  `util/ItemSets` gains colorWord, familyLine, whereToFind, locate, ownedCount, descriptionLine.

### Round 630 - the walkers' Pledges; the Eldraine sketchbook

- **`forge-gui-mobile/src/forge/adventure/data/ItemListData.java`** - one `RENAMED` entry (our round-512 table):
  "landscape sketchbook - thrones of eldraine" -> "Landscape Sketchbook - Throne of Eldraine" (the misspelled item
  matched no edition and unlocked nothing; saved copies convert on load). The entry is gone from items.json.
- `util/EconomyBuildings.java` (mod-added) - the misspelled sketchbook out of the Archaeologist's item list.
- Everything else is data: the Pledges (items.json), Liliana's / Chandra's Favor (common/custom_cards), the Warden
  dialogs (two temple maps + Orazca's three), from `dev-tools/walker_pledges/make_pledges.py`.

### Round 629 - gear sets (3 / 5 / 7 pieces) and guard slots 2 / 3 / 5 / 7

- **`forge-gui-mobile/src/forge/adventure/scene/DuelScene.java`** - after the player's equipment loop (inside the
  `!aiControlsPlayerSide && allowsItems` block): `playerEffects.addAll(ItemSets.bonusEffects(ItemSets.wornBy(advPlayer),
  enemy colors, "player"))`. One statement.
- **`.../util/ArmoryStorage.java`** - new overload `effectsOf(guard, opponentColors)` = `effectsOf(guard)` plus the
  guard's set bonuses.
- **`.../stage/WorldStage.java`** - the watched and the simulated guard duels call that overload (two call sites).
- **`.../scene/ArenaScene.java`** - a round's rolled prizes go through `ItemSets.preferUnownedSetPieces` before
  `data.addAll` (an owned set piece becomes an unowned piece of the same set from that prize list).
- **`.../data/AscendanceData.java`** - `guardMainSlots` default `{2, 3, 5, 7}` (was 2 / 3 / 4 / 5).
- **`.../util/Ascendance.java`** - `enforceGuardLimits()` (every guard on the roster through `enforceGuardLimit`).
- **`.../world/WorldSave.java`** - the load calls `Ascendance.enforceGuardLimits()` after `ensureHistory()`.
- **New (mod-added)**: `data/ItemSetData.java`, `util/ItemSets.java` (reads `world/item_sets.json`).

### Round 626 - the History replay

- **`forge-gui-mobile/src/forge/adventure/world/World.java`** - a `history` field (`WorldHistory`), saved as
  `replayHistory` in `save()` and read in `load()`, cleared in `generateNew()`; `biomeMapForHistory()`, `getHistory()`,
  `ensureHistory()`, `recordHistory(day)`, `debugNextDay()`.
- **`.../world/WorldSave.java`** - `ensureHistory()` at the end of `generateNewWorld()` and in the load after
  `rebuildFogOfWarPixmap()`.
- **`.../stage/WorldStage.java`** - the day tick calls `world.recordHistory(dayAfter)` after the standings record (the
  `[TFR-DayTick]` line gains `history=` and `minimap=`); `debugSkipDays` (console) also runs the clock branch.
- **`.../scene/MapViewScene.java`** - `onButtonPress("history", HistoryScene::show)` (the button is in this plane's
  `ui/map.json` / `map_portrait.json` only).
- **`.../stage/ConsoleCommandInterpreter.java`** - `days skip`, `history`.
- **New (mod-added)**: `world/WorldHistory.java`, `scene/HistoryScene.java`.

### Round 615 - duel Undo defaults to Single step

- **`forge-gui/src/main/java/forge/localinstance/properties/ForgePreferences.java`** - `UI_UNDO_MODE` defaults to
  `ForgeConstants.UNDO_MODE_SINGLE` (upstream: `UNDO_MODE_FREE`, the 10.14 merge). One line; on a merge keep ours.
  The rest is in our own files: SettingData.undoDefaultApplied, Config.applyUndoDefault (once per profile - every
  preferences save since the merge had written "Free"), and an "Undo in Duels" choice in the Adventure SettingsScene.

### Round 612 - the engine to the 10.14 daily (upstream `34a8662b796`)

- **`forge-gui-mobile/src/forge/adventure/scene/DuelScene.java`** - the merge's one conflict. Upstream's
  `showIntro` / `MatchController.setIntroShowing(...)` before `startMatch`, and `introDone` passed to the intro dialogs,
  taken; our tiered display name and round 404's win-streak text kept in those calls; `showIntro` also true for our
  win-streak notice (`winStreakNote != null`), whose dialog releases the hold the same way. Imports `Input` (theirs) and
  `Sprite` (ours). Watch: any new intro dialog of ours must release `setIntroShowing(false)` or the coin waits 60 s.

### Round 578 - enemies stand in their tile (atlas footprints)

- **`forge-gui-mobile/src/forge/adventure/character/CharacterSprite.java`** - new `footprintX0/Width/Lift`,
  `readFootprint()` (end of `load()`: the optional `footprint: x, y, w, h` field on the atlas's first Idle/IdleRight
  region, via libGDX's `AtlasRegion.findValue`), `hasFootprint()`, `footprintOnGround()`, `sizeToFootprint()`. `draw()`
  computes the frame size into locals: with a footprint the actor's box is the body (padded to min(rank tile, body +
  6 px)) and the frame is drawn offset so the body sits in it (`isFlipX` for mirrored frames, walkers lowered onto
  their spot); otherwise it sets width/height exactly as before. An upstream change to `draw()`'s sizing or its
  `batch.draw` call is a conflict to re-apply by hand.
- **`forge-gui-mobile/src/forge/adventure/character/EnemySprite.java`** - the constructor sizes its first box with
  `sizeToFootprint()` after the scale lines.
- **Stock data: 71 enemy atlases under `forge-gui/res/adventure/common/sprites/enemy/`** carry one added line each (the
  `footprint:` field on their first Idle region). On a merge conflict take upstream's file and re-run
  `python dev-tools/sprite_footprints.py --write`.

### Round 566 - a free first mulligan for one seat (Focused, Guard Focus)

- **`forge-game/.../player/RegisteredPlayer.java`** - `freeMulligan` (default false) with `hasFreeMulligan`/`setFreeMulligan`:
  this seat's first mulligan costs no card.
- **`forge-game/.../mulligan/MulliganService.java`** - `initializeMulligans`: each seat's mulligan is built with
  `firstMullFree || its RegisteredPlayer's freeMulligan`, so the free first mulligan multiplayer and Brawl already give
  everyone can be given to one seat (the existing `AbstractMulligan.firstMulliganFree` does the rest, for every
  mulligan rule). It logs `[TFR-Mulligan]` when a seat gets it this way. An upstream change to how `firstMullFree` is
  decided or passed is a conflict to re-apply by hand.
- **Mod-touched**: `scene/DuelScene.java` (the player's seat with Focused; a watched guard's seat with Guard Focus),
  `stage/WorldStage.java` (a headless guard fight's seat), `util/Ascendance.java`, `data/AscendanceData.java` (`minLevel`).

### Round 525 - Opening Gambit's weighted coin toss

- **`forge-game/.../player/RegisteredPlayer.java`** - `coinTossWeight` (default 1) with its getter/setter: a seat's weight
  in the first game's coin toss.
- **`forge-game/.../GameAction.java`** - `determineFirstTurnPlayer`: game 1's `Aggregates.random(game.getPlayers())` is
  now `weightedCoinToss()`, a weighted pick that falls back to that same `Aggregates.random` when every weight is 1 (the
  stock case); it logs `[TFR-CoinToss]` when it weighs. An upstream change to this method's coin toss is a conflict to
  re-apply by hand.
- **Mod-touched**: `scene/DuelScene.java` (the player's seat weight), `util/Ascendance.java` (`coinToss`), `scene/ArenaScene.java`
  (coin holders in the player's bracket).

### Round 497 - Ascendance from level 0, costs by difficulty

- **`player/AdventurePlayer.java`** - `Ascendance.load(data, ascendance, difficultyData.name)` (the difficulty re-prices an
  older save's Power).

### Round 496 - Ascendance on the character sheet

- **`scene/PlayerStatisticScene.java`** - `enter()`: Ascendance's level, title, Power to the next level and a "Level
  sheet" button head the `blessingInfo` box (a code-built Table around the blessing label; no layout fork).
- **Mod-added, touched**: `Ascendance` (paper-safe banners, the history, `noPowerQuestIds`), `AscendanceUI` (the Level
  sheet), `AscendanceRewards` (icons), `AscendanceState` (`history`), `AscendanceData` (`noPowerQuestIds`).

### Round 494 - Ascendance's rewards

Lasting-reward multipliers, each a one-line read of `Ascendance`:
- **`scene/RewardScene.java`** - Haggler on the buy price and the Thief Merchant price.
- **`player/AdventurePlayer.java`** - Swift Feet in `equipmentSpeed()` plus `refreshEquipmentEffects()`; Far Sight in
  `visionRadiusMultiplier()`; Stubborn in `defeatGoldLossNow()` and the life loss.
- **`stage/WorldStage.java`** - Marshal at both guard-duel life sites.
- **`scene/DuelScene.java`** - Morning Vigor and Shardwell as a player `EffectData`, the player's own duels only.
- **`util/Current.java`** - Mender in `generateDefeatMessage`.
- **`stage/ConsoleCommandInterpreter.java`** - `asc choose`, `asc pick`.
- **New (mod-added)**: `util/AscendanceUI.java`, `util/AscendanceRewards.java`.
- **Mod-added, touched**: `ResourceSpawns` and `EconomyBuildings` (Prospector), `EconomyBuildings` (Architect,
  `buildCost` in the four cost helpers), `CardBudget` (Spoilsman), `ColorReputation` (Envoy), `AscendanceState`,
  `AscendanceData`, `AgentObserver`.

### Round 493 - Ascendance, the player's level

- **`forge-gui-mobile/src/forge/adventure/player/AdventurePlayer.java`**:
  - the `ascendance` state field + getter; `clear()` resets it;
  - `create()` and `resetForNewGamePlus()` call `Ascendance.startRun()`;
  - `applyNewGamePlusCarry()` and the deck-loadout switch call `Ascendance.enforceMainLimit()`;
  - `save`/`load` call `Ascendance.save/load`;
  - **`equip()` now returns boolean** (false = refused by the main-item limit; a free Left2/Right2 twin is still taken);
  - new `takeOffSlot()`; `wearStartItem` skips a refused kit item.
- **`forge-gui-mobile/src/forge/adventure/scene/DuelScene.java`** - `afterGameEnd`: `Ascendance.onDuelWon()` for the
  player's own won duels.
- **`forge-gui-mobile/src/forge/adventure/stage/WorldStage.java`** - `visitPoi()` replaces the three `visit()` calls (a
  first visit pays Power); `isTreasureGuardianFight()`.
- **`forge-gui-mobile/src/forge/adventure/stage/GameHUD.java`** - the `AscendanceDisplayActor` under the wood/stone panel.
- **`forge-gui-mobile/src/forge/adventure/scene/InventoryScene.java`** - equip refusal dialog; a main item's description
  ends with "Main items x / y".
- **`forge-gui-mobile/src/forge/adventure/scene/SettingsScene.java`** + **`data/SettingData.java`** - the "Leveling
  (Ascendance)" switch (`ascendanceDisabled`); `res/languages/en-US.properties` `lblAscendanceLeveling`.
- **`forge-gui-mobile/src/forge/adventure/data/ConfigData.java`** - `ascendanceEnabled` (on in the plane's config.json).
- **Award hooks**:
  - `forge-gui-mobile/src/forge/adventure/util/AdventureQuestController.java` (quest completed)
  - `scene/ArenaScene.java` (bracket won)
  - `util/AdventureEventController.java` (Inn tournament ended)
- **`forge-gui-mobile/src/forge/adventure/stage/ConsoleCommandInterpreter.java`** - `asc give / set / info`.
- **New (mod-added)**: `util/Ascendance.java`, `util/AscendanceDisplayActor.java`, `data/AscendanceData.java`,
  `data/AscendanceState.java`, `config tables/ascendance.json`.
- **Mod-added, touched**:
  - `ArmoryScene` (refusals, counts)
  - `ArmoryStorage.giveToGuard` (the guard limit), `RoamingGuards.retier` (trim)
  - `DungeonSources.onCleared`, `TownRestoration` (restore, capture, Capitol), `TownPillage`, `TreasureHunt` (awards)
  - `InvasionQuests.toughestTroopRank`
  - `AgentActions.equip` (refusal), `AgentObserver` (state)

### Round 491 - Esc closes nested windows; the Armory panes follow the pointer

- **`forge-gui-mobile/src/forge/adventure/util/Controls.java`** - `pressDialogClose(Dialog)`: presses a dialog's own
  Back / Close / Cancel / Abort / Not now / No / Leave button (or a lone OK) with a touchDown + touchUp.
- **`forge-gui-mobile/src/forge/adventure/scene/UIScene.java`** - `keyPressed`: Back on a showing dialog goes to
  `pressDialogClose` first; `keyReleased`: that key's release is swallowed (`backClosedDialog`) so the scene's Esc-bound
  button does not fire behind the closed dialog.
- **`forge-gui-mobile/src/forge/adventure/stage/GameHUD.java`** - `keyDown`: Back on a MapStage/WorldStage dialog presses
  its closing button instead of reaching the HUD's buttons; `dialogInput`: the same for the HUD's own dialog; `keyUp`:
  the swallowed release (`backClosedDialog`).
- Mod-added `scene/ArmoryScene.java`: `wheelFollowsPointer` on the storage, inventory and description panes; a picked
  item's pane takes the scroll focus. Mod-added `agent/AgentActions.java`: `key` name lookup, refuses a running duel.

### Round 490 - roaming guards help with pillaged towns

- **`forge-gui-mobile/src/forge/adventure/stage/WorldStage.java`** - the enemy loop: a pillage raider's goal
  (`TownPillage.raiderGoal`) before the player-homing block (idle when there, else moves to it); `startGuardRaiderDuel()`
  (a guard's raider fight); `releaseGuardFoe()` replaces the four `TerritoryControl.onMageArrived(passthrough)` calls
  after a guard fight (a raider goes back on the map); `startGuardDuel` copies `pillageTown` onto the foe's clone.
- **`forge-gui-mobile/src/forge/adventure/stage/ConsoleCommandInterpreter.java`** - `guard add [tier] [help]`,
  `guard orders` (test cheats).
- **`forge-gui-mobile/src/forge/adventure/player/AdventurePlayer.java`** - the New Game+ guard reset clears `missionPillage`.
- Mod-added: `data/RoamingGuardData` (`helpPillage`, `missionPillage`), `util/RoamingGuards` (saved; `onDefeated` clears
  it), `util/RoamingGuardRuntime` (dispatch, hunt, results), `util/RoamingGuardUI` (the checkbox), `util/TownPillage`
  (`spawnRange`, guard-aware `keepRaiders`, `raiderGoal`), `agent/AgentObserver` (guard fields).

### Round 489 - the Armory storage screen's description box

- **`forge-gui-mobile/src/forge/adventure/stage/ConsoleCommandInterpreter.java`** - `armory open` (test cheat).
- Mod-added `scene/ArmoryScene.java`: optional `item_description` label + `setDescription`, filled in `setSelected`.

### Round 488 - map fragments, the Cartographer's Compass, secret-entrance keys

- **`forge-gui-mobile/src/forge/adventure/stage/ConsoleCommandInterpreter.java`** - `treasure piece <Region>` (a Map
  Fragment's use; removes the item in use only when the piece took).
- **`forge-gui-mobile/src/forge/adventure/scene/MapViewScene.java`** - the Compass's obelisk markers after the treasure X's.
- **`forge-gui-mobile/src/forge/adventure/stage/WorldStage.java`** - the sealed-gate dialog's text (secret entrance).
- **`forge-gui-mobile/src/forge/adventure/util/EconomyBuildings.java`** - the Archaeologist's map-fragment roll and
  `archaeologistFragmentChance()`.
- **`forge-gui-mobile/src/forge/adventure/data/TuningData.java`** - `archaeologistMapFragmentChance`.
- **`forge-gui-mobile/src/forge/adventure/agent/AgentActions.java`** (mod-added bridge) - `use` takes a slotless item.
- Mod-added `util/TreasureHunt.java`, `scene/TreasureMapScene.java`.

### Round 486 - the Chapter-1 castles' key gate

- **`forge-gui-mobile/src/forge/adventure/stage/WorldStage.java`** - POI collision: after the War-barred gate, a castle
  locked by `TreasureHunt.lockedCastleRegion` fires `AdventureQuestController.updateArrivedAtGate`, shows quest dialogs
  and `showCastleLockedDialog` (new) instead of entering.
- **`forge-gui-mobile/src/forge/adventure/util/AdventureQuestController.java`** - `updateArrivedAtGate(PointOfInterest)`.
- **`forge-gui-mobile/src/forge/adventure/data/AdventureQuestData.java`** - `arriveAtGate(PointOfInterest)` (method only).
- **`forge-gui-mobile/src/forge/adventure/data/AdventureQuestStage.java`** - `arriveAtGate(PointOfInterest)`: a Travel
  stage matched to the place without the world-map `worldMapOK` short-cut (method only).
- Mod-added `util/TreasureHunt.java` (castleKeyName, lockedCastleRegion, the key reward) and `scene/TreasureMapScene.java`.

### Round 485 - one Back leaves the treasure maps

- **`forge-gui-mobile/src/forge/adventure/stage/GameHUD.java`**, **`forge-gui-mobile/src/forge/adventure/scene/InventoryScene.java`**
  - the Treasure Maps buttons open the maps from a ClickListener (a ChangeListener that un-checked the button fired
  twice). Mod-added `scene/TreasureMapScene.java`: no self-switch, textures freed at the next rebuild.

### Round 484 - a town being pillaged

- **`forge-gui-mobile/src/forge/adventure/world/World.java`** - saved `pillages` (HashMap<String,int[]>) and
  `pillageWeek`; load (containsKey-guarded), save, reset in `generateNew()`; getters/setter.
- **`forge-gui-mobile/src/forge/adventure/stage/WorldStage.java`** - `TownPillage.tick()` after `TreasureHunt.tick()`;
  raiders (`pillageTown != null`) skip the travel-clock despawn; `TownPillage.onRaiderBeaten` in `setWinner`'s win
  branch; `TownPillage.resetSessionState()` in `clearCache()`; `pillageTowns` in the roaming save/load (both save
  blocks); new `getPillageRaiders`, `removePillageRaiders`, `directionFromPlayer(float, float)`.
- **`forge-gui-mobile/src/forge/adventure/character/EnemySprite.java`** - `public String pillageTown`.
- **`forge-gui-mobile/src/forge/adventure/data/ConfigData.java`** - `pillageEnabled`.
- **`forge-gui-mobile/src/forge/adventure/data/TuningData.java`** - the twelve `pillage*` settings.
- **`forge-gui-mobile/src/forge/adventure/scene/QuestLogScene.java`** - a row per pillaged town after the legends.
- **`forge-gui-mobile/src/forge/adventure/scene/MapViewScene.java`** - a "Pillaged! n/5" Details label per town.
- **`forge-gui-mobile/src/forge/adventure/stage/ConsoleCommandInterpreter.java`** - `pillage start|info`.
- New (mod-added): `util/TownPillage.java`.

### Round 481 - an invasion's leader one rank above its troops; his Gemstone Mine

- **`forge-gui-mobile/src/forge/adventure/data/AdventureQuestData.java`** - `getOtherToken()`; `updateStages()` tells
  `InvasionQuests.noteTroopBeaten` when an ACTIVE stage's count rose; `activateNextStages()` calls
  `InvasionQuests.onStageActivated` for a stage that just turned ACTIVE, before its sprites. No new saved field.
- **`forge-gui-mobile/src/forge/adventure/data/AdventureQuestStage.java`** - `getProgress3()` (method only).
- **`forge-gui-mobile/src/forge/adventure/data/TuningData.java`** - `invasionLeaderStartCards`,
  `invasionLeaderStartMinDifficulty`.
- **`forge-gui-mobile/src/forge/adventure/scene/DuelScene.java`** - after the win-streak block: an open invasion
  leader's start cards (`InvasionQuests.leaderStartCards`).
- Mod-added `util/InvasionQuests.java` (troop rank, leader re-pick, reward line, start cards).

### Round 480 - treasure holes until the treasure is found; the center piece first

- **`forge-gui-mobile/src/forge/adventure/stage/ConsoleCommandInterpreter.java`** - `treasure dig` refuses (refund) a dig
  in claimed lands outside every unclaimed map.
- **`forge-gui-mobile/src/forge/adventure/world/World.java`** - comment only: a hole is {tileX, tileY, day, look, hunt}.
- **`forge-gui-mobile/src/forge/adventure/stage/WorldStage.java`** - round 478's `showTreasureDigDialog()` removed (the X
  digs at once, `TreasureHunt.digAtX`).
- Mod-added `util/TreasureHunt.java` (digOwner, clearHoles, no week expiry, center-first `revealedPieces`) and
  `scene/TreasureMapScene.java` (texts).

### Round 478 - the lost-treasure hunts (test version)

- **`forge-gui-mobile/src/forge/adventure/world/World.java`** - new saved fields `treasureHunts` (List<int[]>),
  `treasureHoles` (List<int[]>), `treasureVersion`, plus a session `treasureStamp`; load (containsKey-guarded, old saves
  read clean), save, and `generateNew()` reset them; getters, `setTreasureVersion`, `bumpTreasureStamp`,
  `getCleanBiomeImage()` (the minimap pixmap the treasure maps crop).
- **`forge-gui-mobile/src/forge/adventure/stage/WorldStage.java`** - `TreasureHunt.tick()` after `ResourceSpawns.tick()`;
  `syncTreasureActors()` in `onActing()` (obelisk, hole and X actors, rebuilt when the stamp changes);
  `startTreasureDuel()` + `currentMobTreasureRegion`, read in `setWinner()` (win -> `onGuardianBeaten`, loss ->
  `onGuardianLost`), reset in `cancelPendingActions()`; `clearCache()` resets the hunt's session state;
  `showTreasureDigDialog()` (5 shards, a hole, the guardian).
- **`forge-gui-mobile/src/forge/adventure/stage/GameHUD.java`** - a Treasure Maps ImageButton (`item_frame_static`,
  DungeonMap icon) left of the portrait panel, in a try/catch, shown once any map has a piece.
- **`forge-gui-mobile/src/forge/adventure/scene/InventoryScene.java`** - the `treasureMaps` button from the layout opens
  `TreasureMapScene`; shown once any map has a piece.
- **`forge-gui-mobile/src/forge/adventure/scene/MapViewScene.java`** - a whole map's X (items atlas "Exit") added to
  the markers before `layoutMarkers()`.
- **`forge-gui-mobile/src/forge/adventure/stage/ConsoleCommandInterpreter.java`** - `treasure dig` (the Spade's
  command; refunds via `refundItemInUse`) and the cheats `treasure info|fragments|obelisk|map|here`.
- **`forge-gui-mobile/src/forge/adventure/data/ConfigData.java`** - `treasureHuntEnabled` (default false).
- New (mod-added): `util/TreasureHunt.java`, `scene/TreasureMapScene.java`.

### Round 475 - the Player Capitol's Level-2 arena fields Masters and Archmages only

- **`forge-gui-mobile/src/forge/adventure/scene/ArenaScene.java`** - bracket build: the player-owned Challenging bracket
  keeps only Master+ pool names (`EnemyData.tierRank >= 2`), after `challengePayoutBracket` is set.

### Round 474 - an empty-pool chest card entry draws from every set

- `util/EditionProgression.java` (mod-added) - `restrictDungeonRewardsForCurrentPoi()` keeps an open card entry
  unrestricted when the restriction leaves it no possible card; new `isOpenCardEntry()`, `describeCardEntry()`.

### Round 472 - the engine to the 10.07 daily (upstream `e7fca289313`)

- **`forge-gui-mobile/src/forge/adventure/scene/SettingsScene.java`** - round 464's checkbox now binds
  `FPref.UI_COIN_DICE_ANIMATION` (upstream #12167 renamed `UI_COIN_FLIP_ANIMATION` and extended it to dice) with the
  `lblCoinDiceAnimation` label. No textual conflicts in the merge; `MatchController.showCoinFlip` (round 464) merged clean
  beside upstream's `DiceOverlay.attach` line.

### Round 468 - NoRotate places leave on a full clear; the arena's Wastes grow

- **`forge-gui-mobile/src/forge/adventure/data/PointOfInterestData.java`** - new field `returnStartCardsMax` (default 1),
  copied in the copy constructor.
- **`forge-gui-mobile/src/forge/adventure/stage/MapStage.java`** - `applyReturnStartCards()` repeats the cards
  `DungeonRotation.returnStartCopies()` times.

### Round 467 - the win streak grows

- **`forge-gui-mobile/src/forge/adventure/data/TuningData.java`** - new `winStreakMaxSteps` (3) after
  `winStreakStartCards`.
- **`forge-gui-mobile/src/forge/adventure/player/AdventurePlayer.java`** - new `winStreakSteps()`; `winStreakReached()`
  and `winStreakJustReached()` read it; the `recordWinStreak()` log names the copies.
- **`forge-gui-mobile/src/forge/adventure/scene/DuelScene.java`** - the streak block repeats the cards per step;
  `streakNote()` words each step.

### Round 466 - Valor's Reach Arena runs in seasons

- **`forge-gui-mobile/src/forge/adventure/data/PointOfInterestData.java`** - new fields `leavesWhenBeaten`,
  `returnStartCards` (copied in the copy constructor). Upstream conflict risk: low - additions beside round 433's.
- **`forge-gui-mobile/src/forge/adventure/stage/MapStage.java`** - `applyDungeonExitRules()` passes `contendersLeft()`
  for a set piece; map load calls `applyReturnStartCards()` after the dungeonEffect parse (on a copy of the cached
  effect). Both new methods sit beside round 443's `liveEnemiesLeft()`.

### Round 465 - the win-streak notice once per streak

- **`forge-gui-mobile/src/forge/adventure/scene/DuelScene.java`** - the TFR streak block shows the notice only when
  `winStreakJustReached()`; the `[TFR-WinStreak]` line says whether it was shown.
- **`forge-gui-mobile/src/forge/adventure/player/AdventurePlayer.java`** - new `setWinStreak()` (test cheat) and
  `winStreakJustReached()` beside the round-404 streak methods.
- **`forge-gui-mobile/src/forge/adventure/stage/ConsoleCommandInterpreter.java`** - new `winstreak` console command.

### Round 464 - the opening coin toss closes on its own; a Settings switch

- **`forge-gui-mobile/src/forge/screens/match/MatchController.java`** - `showCoinFlip()`: `waitForTap` is dropped
  in Adventure mode (`Forge.isMobileAdventureMode`). Upstream conflict risk: low - one local before the overlay.
- **`forge-gui-mobile/src/forge/adventure/scene/SettingsScene.java`** - an `addCheckBox` for
  `FPref.UI_COIN_FLIP_ANIMATION` after upstream's card-play animation row.

### Round 462 - Svyelunite Temple

- **`forge-gui-mobile/src/forge/adventure/util/AdventureQuestController.java`** - `getQuestNPCResponse()`: a quest
  with no questSourceTags matches only a board whose origins include a town or capital pool (`_town_` / `_capital`) or
  no pool; a special quest-giver (the temple's `SvyeluniteTempleEntry`) offers only its own quests.

### Round 461 - invasions sized to the player; Eviction Notice spreads out

- **`forge-gui-mobile/src/forge/adventure/data/AdventureQuestData.java`** - `initialize()` calls
  `util/InvasionQuests.apply()` for a "tfrInvasion" template before `replaceTokens()`; new `putEnemyToken()`,
  `putOtherToken()`.
- **`forge-gui-mobile/src/forge/adventure/data/AdventureQuestStage.java`** - `setTargetPOI()`: uniform pick in the
  count1 +/- count2 window clamped to the list (was a clamp to index 0 and an out-of-range random fallback); skips the
  quest's last target; `[TFR-QuestTarget]`.
- **`forge-gui-mobile/src/forge/adventure/util/AdventureQuestController.java`** (mod-heavy) - "tfrInvasion" read
  out-of-band in `loadData()`; `getQuestNPCResponse()` drops the invasion offered last; last-leader / last-target maps.
- Mod: new `util/InvasionQuests.java`; TuningData `invasionMinionsByDifficulty`, `invasionTrustReputation`,
  `invasionGoldByTier`, `invasionReputationByTier`.

### Round 460 - the 10.06 engine merge (upstream `2f90918a902`)

Two conflicts:
- **`README.md`** - OURS (the game's README); upstream's iOS build note belongs to Forge's.
- **`forge-gui-mobile/src/forge/adventure/scene/InventoryScene.java`** - upstream's build-once Use dialog NOT taken
  (round 152: a cached dialog kept the first item's name); its localized `lblUse` + `ItemData.getDisplayName()` taken
  into ours, and `getDisplayName()` into the description line (`setDescription`, ours).

Merged cleanly and reviewed against the plane:
- `ItemData` (`getDisplayName()`, `getDescription()` via `adv.item.<Name>.description`), `ShopData.getDescription()`,
  `ShopActor`, `RewardActor`, `Current` - names/descriptions through the localizer, falling back to the JSON. No language
  file has `adv.item.*`/`adv.shop.*` keys yet. **Merge watch:** translated stock names will override a TFR item that
  shares a stock name, in that language.
- `SettingsScene` - "Card Play Animation Style" (`UI_CARD_PLAY_ANIMATION_STYLE`). `MatchController`/`MatchScreen`/
  `CardFlightOverlay`/`CoinFlipOverlay`/`FControlGameEventHandler`/`IGuiGame` - card flight, leave and coin flip
  animations; the opening toss blocks for a tap when a human controller is present (`UI_COIN_FLIP_ANIMATION`, default
  true). `Forge.lifecycleClosing`.
- `Player`, `Zone`, `GameAction`, `TriggerHandler`, `MagicStack` and the AI classes - rules/AI fixes; none touch a
  method this mod edits.

### Round 459 - weekly shops turn over with the calendar week

- **`forge-gui-mobile/src/forge/adventure/pointofintrest/PointOfInterestChanges.java`** - `getWeeklyShopSeed()`
  rerolls when `World.weekOf(currentDay) != World.weekOf(lastRefresh)` (was `currentDay - lastRefresh >= 7`).
  (`getWeeklyShopSeed` and `shopLastRefreshDay` are this mod's own additions to the stock file.)

### Round 457 - the Bank's step

- **`forge-gui-mobile/src/forge/adventure/util/EconomyBuildings.java`** (mod file) - `BANK_DENOMINATION` -> `bankStep()`
  reading TuningData `bankStepGold`.

### Round 452 - a Mimic is a chest's size; no Manasight dot on the Warden; the Research Lab's set view

- **`forge-gui-mobile/src/forge/adventure/character/EnemySprite.java`** - the constructor sizes an enemy that
  `disguisedAsLoot()` at `LOOT_DISGUISE_PIXELS` (16, a chest); `disguisedAsLoot()` is package-private now; new
  `WARDEN_NAME` ("The Warden") - `draw()` skips the color hints for it.
- **`forge-gui-mobile/src/forge/adventure/character/CharacterSprite.java`** - `draw()`, after its per-frame
  art x scale x rank size, holds a disguised enemy at `EnemySprite.LOOT_DISGUISE_PIXELS`.
- **`forge-gui-mobile/src/forge/adventure/scene/AdventureDeckEditor.java`** - `resolveClose()` leaves
  `newCards` alone for a `DeckPreviewConfig` (the Inn's pack preview cleared the collection's NEW marks too); new
  `AdventureDeckEditor(Deck, String pageCaption)` -> `DeckPreviewConfig(deck, caption)` ->
  `ContentPreviewPage(deck, caption)` (null = the stock "Inventory"). Upstream conflict risk: low-medium - the
  preview constructors gained a parameter; re-thread it if upstream reworks the preview page.
- **`forge-gui-mobile/src/forge/adventure/scene/DeckPreviewScene.java`** - `getInstance(Deck, String pageCaption)`
  beside the stock one-argument form, passed to the editor.
- Mod: `ResearchScene` - the magnifier on a researchable/researched set's line, `openSetView()` ->
  `DeckPreviewScene`, and the way back keeps the view and the scroll position.

### Round 451 - no crown on a Mimic

- **`forge-gui-mobile/src/forge/adventure/character/EnemySprite.java`** - the crown in `draw()` and
  `applyCrownSizeFloor()` skip an enemy that `disguisedAsLoot()`; its effect is untouched.

### Round 450 - a Mimic keeps its disguise under Manasight

- **`forge-gui-mobile/src/forge/adventure/character/EnemySprite.java`** - new `disguisedAsLoot()` (sprite path contains
  `mimic`, or the `Mimic` quest tag); `draw()` skips `drawColorHints()` and `drawDungeonEffectPip()` returns early for it.
  Upstream conflict risk: low - one extra condition on the stock `hasColorView()` line in `draw()`.

### Round 448 - the console `leave` waits out a duel

- **`forge-gui-mobile/src/forge/adventure/stage/ConsoleCommandInterpreter.java`** - `leave` returns "Not during a duel."
  while a `DuelScene` is current (the guard `teleport to poi` has).
- Mod (agent bridge): `AgentActions.leave()` takes the same guard; `WalkController`'s own map planner.

### Round 447 - a win streak draws stronger enemies

- **`forge-gui-mobile/src/forge/adventure/stage/MapStage.java`** - `loadObjects()`'s enemy case: after the re-theme, a
  placement with no roster pick yet (not kept as authored, no champion, no dialog) asks `DungeonUpgrades.upgrade()`.
  **Merge watch** on the enemy case.
- **`forge-gui-mobile/src/forge/adventure/stage/WorldStage.java`** - the land roll and the dungeon sources' pick roll
  against `SpawnTierWeighting.effectiveRank(rank())`; `[TFR-Spawn]` notes the streak's step.
- **`forge-gui-mobile/src/forge/adventure/stage/ConsoleCommandInterpreter.java`** - `spawnroll` prints the rank mix.
- Mod: `SpawnTierWeightData` (`notorietyPerLevel`, `notorietyWinsPerLevel`, `notorietyMaxLevel`), `SpawnTierWeighting`
  (the tilt in `rowValue`, `notorietyTiltLevel`, `effectiveRank`), `TuningData` (`notorietyRankStepWins`,
  `dungeonUpgrade*`), new `util/DungeonUpgrades`, the two config tables, `dev-tools/validate_plane_data.py`.

### Round 446 - the notoriety bonus Walls add enemy life

- **`forge-gui-mobile/src/forge/adventure/scene/DuelScene.java`** - the enemy's starting life gets
  `AdventurePlayer.notorietyBonusLifePercent()` after the early-week ramp (no event, no roaming guard - the walls'
  duels); `[TFR-EnemyLife]` prints `notoriety +N%=<life>`.
- **`forge-gui-mobile/src/forge/adventure/player/AdventurePlayer.java`** - new `notorietyBonusLifePercent()`.
- Mod: `TuningData.notorietyBonusWallLifePercent` + settings.json.

### Round 445 - notoriety bonus Walls at 45 and 50 wins

- **`forge-gui-mobile/src/forge/adventure/player/AdventurePlayer.java`** - `notorietyWallsFor()` adds the bonus walls
  (`TuningData.notorietyBonusWalls/notorietyBonusWallWins`) for every rank once the streak reaches each count; the
  difficulty's `notorietyMinRank` now gates only the regular walls.
- **`forge-gui-mobile/src/forge/adventure/scene/DuelScene.java`** - comment only.
- Mod: `TuningData` (the two lists), settings.json, token scripts `tfr_wall3_flying_3_6`/`tfr_wall4_flying_3_6`, their
  card faces in `adventure/common/custom_card_pics`, `dev-tools/wall_tokens` (BONUS_WALLS, `--bonus-only`).

### Round 443 - a place is cleared only when every level is; one clear bonus

- **`forge-gui-mobile/src/forge/adventure/stage/MapStage.java`** - field `levelStairs` (walkable `entry` teleports of the
  loaded level, filled in `loadObjects()`'s `entry` case, cleared in `loadMap()`); new `liveEnemiesLeft()`,
  `liveLootLeft()`, `recordLevelLedger()`, `placeStatus()`; `applyDungeonExitRules()` reads the whole place
  (`PlaceLevels`) instead of the loaded level, passes the other levels' leftovers to `onLairExit`, returns early for a
  place already off the map, and leaves the timer alone when a level was never visited; `exitDungeon()` records the
  ledger first (before the `mustClearOnExit` reset). **Merge watch** on `exitDungeon()`/`applyDungeonExitRules()`.
- **`forge-gui-mobile/src/forge/adventure/scene/TileMapScene.java`** - `loadNext()` records the ledger of the level
  being left (one line).
- **`forge-gui-mobile/src/forge/adventure/util/AdventureQuestController.java`** - `updateQuestsWin()`: a clear of the
  loaded level asks `MapStage.placeStatus()`; another level not done keeps `event.clear` false (side-quest Clear needs
  every level) and skips the rotation call; with loot left anywhere it calls `DungeonRotation.onDungeonCleared()`
  instead of `onDungeonClear()`.
- Mod: new `util/PlaceLevels` (the level ledger in each level's `mapFlags`: `tfrLedgerEnemies/Loot/Deleted`,
  `tfrLedgerStair:<map>`), `DungeonSources.onCleared` (pays only for a place on the map), `DungeonRotation.hidePoi` and
  `onLairExit` (every level's fixed roster, via `WorldSave.getPointOfInterestChangesTree`).

### Round 440 - the 10.04 engine merge (upstream `f9aafc5315e`)

Two conflicts, both from upstream `583d7f1496b` "Update WorldBackground (#12098)" ("Hopefully it fixes white world
background caused by exhausted texture memory"):
- **`forge-gui-mobile/src/forge/adventure/stage/WorldBackground.java`** - upstream rewrote the ground renderer to stream
  chunks by the camera's view (prefetch ring, a 4 ms per-frame build budget, gray placeholders, free on leaving a keep
  area). OURS kept whole: the plane's renderer already caps chunk textures (round 300's LRU of 32, 2x texels, one
  upload per chunk) and carries the fog reveal/haze patching, the discovery flash, town lifts, the barrier mountains,
  the tile batch and round 433's draw-state check, none of which the rewrite has. Taken from it: the placeholder
  pixmap is disposed after its texture is made. **Merge watch:** upstream will keep editing this file; ours is the
  plane's own from here.
- **`forge-gui-mobile/src/forge/adventure/world/World.java`** - upstream's `getBiomeSprite()` hands a SHARED `emptyTile`
  for an off-map tile. Every caller here disposes what it gets (round 123 S2-2, round 289), so the shared pixmap would
  be disposed and reused. OURS kept (a fresh caller-owned pixmap); `emptyTile` and `globalTileDrawing` not adopted.

Merged cleanly and reviewed against the plane:
- `forge-gui-mobile/src/forge/assets/Assets.java` - `getWhiteTexture()`/`getGrayTexture()`/`getBackropTexture()`/
  `getBlackTexture()` now cache their 1x1 texture. Before, every call made a new GPU texture that nothing freed - and
  `EnemySprite.drawColorHints()` (Manasight's color dots) calls `getWhiteTexture()` per dot per enemy per frame. That
  leak is the likely cause of the user's black ground after Deep Caverns (round 433): dozens of enemies with dots
  exhausted the texture memory, and a new chunk texture could not be made until a restart.
- `TileMapScene` - the map renderer is disposed on leave and made lazily. It shares the stage's batch (ownsBatch false),
  so its dispose frees nothing and the instance stays usable - harmless.
- `MapSprite` - `spriteStar`/`spriteMagnifier` are static; every draw sets their scale, position and color first and
  resets the color after, so sharing is safe.
- `RewardActor`/`Graphics` - `endClip()` before `end()`, and `endClip()` returns when nothing is open.
- The rest: AI fixes (lethal activation triggers #12125, Itazura bids #12115), card fixes, a font/graphics pass (counter
  fonts lazily loaded through the AssetManager, fewer rectangle draw calls), menu shortcuts not firing in text fields.

### Round 434 - the restore fee rises with the realm; the mage cap counts the Capitol once

- No stock engine file. Mod: `TuningData.restoreFee*`/`restoreFeeFor`, `TownRestoration` (the RESTORE_COST constants
  gave way to `restoreCostAt/currentRestoreCost`), `NewGamePlusRefund`, `TerritoryControl`'s mage-cap town term.

### Round 433 - rotation groups (Deep Caverns); the ground's draw-state check

- **`forge-gui-mobile/src/forge/adventure/data/PointOfInterestData.java`** - new field `rotationGroup`; the copy
  constructor now also carries `retireOnQuestFlag` and `rotationGroup` (it is unused in the code base today).
- **`forge-gui-mobile/src/forge/adventure/stage/WorldBackground.java`** - `draw()` calls `checkGroundDrawState()` before
  the chunk loop: a tinted shared batch is set back to white (`[TFR-WorldDraw]`, 5 a session), and the first overworld
  frame after 30+ frames away logs `[TFR-WorldReturn]`. **Merge watch** on `draw()`'s chunk loop.
- Mod: `DungeonRotation` (`typeKey` by group, `typeTally` a group at one member's placed count, `quotaSum`, the reserve
  never overfills a group, `BALANCE_VERSION` 2 lowers an old save's visible target to the shares' sum).

### Round 432 - Arena duels leave notoriety alone; a quest board with several pools

- **`forge-gui-mobile/src/forge/adventure/scene/DuelScene.java`** - `afterGameEnd`: `recordNotoriety` is skipped for
  `isArena` (a `[TFR-Notoriety] Arena duel ... not counted` line instead). The per-enemy win streak beside it is unchanged.
- **`forge-gui-mobile/src/forge/adventure/util/AdventureQuestController.java`** - `getQuestNPCResponse` splits the
  questtype on commas and matches a quest tagged with any of them; logs `[TFR-QuestBoard]` when there are several.
  **Merge watch** on the tag-match loop.
- Mod data: the Player Capitol's object 104 removed, object 66 = `waste_town_generic,player_capital`; the five AI
  capitals' arena win pools; `plains_town_tribal.tmx`'s questtype typo (stock `plains_town_trobal`, plane copy only).

### Round 429 - a second notoriety Wall

- **`forge-gui-mobile/src/forge/adventure/scene/DuelScene.java`** - the enemy seat loop adds every script
  `notorietyWallsFor` returns (one or two Walls) and logs them on one line.
- **`forge-gui-mobile/src/forge/adventure/player/AdventurePlayer.java`** - `notorietyWallFor` became `notorietyWallsFor`,
  returning a list.
- Mod: `TuningData.notorietyLevelsPerWall`, `notorietyWallIndexes`, the 8-entry `notorietyWalls*` lists; token scripts
  `forge-gui/res/tokenscripts/tfr_wall*` (24, new files).

### Round 427 - road rule 7: a pocket enclosed by road is paved

- **`forge-gui-mobile/src/forge/adventure/world/World.java`** - world-gen calls `RoadNetwork.fillRoadHoles(this, null, null)`
  after rule 6. `layRoad` calls it around the tiles it touched, after `tidyTownEnds`, before the repaint. **Merge
  watch** on `layRoad`'s tail.
- Mod: `RoadNetwork.fillRoadHoles` (rule 7, `VERSION` 7 in `migrateOnLoad`, after the player network's rebuild and
  `connectPlayerTown`).

### Round 425 - a New Game+ day-8 AI wave

- **`forge-gui-mobile/src/forge/adventure/world/World.java`** - `ngPlusWaveMages` (saved; 0 in `generateNew`), with its
  getter and setter.
- **`forge-gui-mobile/src/forge/adventure/scene/SaveLoadScene.java`** - `startNewGamePlus`, with the invested choice:
  counts the held towns before `clearChanges()` (`NewGamePlusRefund.heldTowns`), and sets the new world's wave after
  the refund. **Merge watch** on `startNewGamePlus`.
- Mod: `TerritoryControl.sendNewGamePlusWave` (from `processDaysPassed`), `TuningData.ngPlusWave*`,
  `NewGamePlusRefund.heldTowns`.

### Round 422 - the AI's opening wave of attack mages

- **`forge-gui-mobile/src/forge/adventure/world/World.java`** - `openingWaveSent` (saved; false in `generateNew`, true when
  a save lacks the key), with its getter and setter.
- **`forge-gui-mobile/src/forge/adventure/stage/WorldStage.java`** - `onActing()` calls `TerritoryControl.sendOpeningWave`
  while the flag is false, after the pause and dialog early-return. The roaming list saves and loads a parallel
  `openingMages` list. **Merge watch** on `save()`/`load()` - more parallel lists beside upstream's.
- **`forge-gui-mobile/src/forge/adventure/character/EnemySprite.java`** - new field `openingMage`.
- Mod: `TerritoryControl` (`dispatch(..., opening)`, `sendOpeningWave`, opening mages left out of the cap count),
  `TuningData.openingMages*`.

### Round 417 - no notoriety notice, quieter logs

- **`forge-gui-mobile/src/forge/adventure/scene/DuelScene.java`** - the notoriety Wall no longer adds a notice
  (`notorietyNote()` removed). The equipped-items loop prints "Item N not found." only when the item is really missing.
  Stock printed it, with no newline, for any equipped item without a duel effect. **Merge watch** on that loop.
- **`forge-gui-mobile/src/forge/adventure/data/AdventureEventData.java`** - `logInnEditions` reports the picked block's
  name and sets (`blockLabel()`), not its land set.
- Mod: `EditionProgression.restrictShopRewardsForCurrentTown` (no line for `shop-count`, "same as above" repeats),
  `EconomyBuildings.buyableCardCount` (one recount line).

### Round 414 - road ends tidied under their towns

- **`forge-gui-mobile/src/forge/adventure/world/World.java`** - `layRoad()` calls `RoadNetwork.tidyTownEnds(this,
  waypoints, touched)` before its repaint. World-gen calls `RoadNetwork.tidyAllTownEnds(this, null)` right after
  `layCastleRoads(this)`. **Merge watch** on the world-gen road block.
- Mod: `RoadNetwork` - `VERSION` 6, `tidyTownEnds`/`tidyAllTownEnds`/`tidyTownEnd`/`touchesOutside`, a skirt-aware
  `coverage()` (`inSkirtOf`), and rule 6 in `migrateOnLoad`.

### Round 413 - champion loot through a doubled card budget

- **`forge-gui-mobile/src/forge/adventure/character/EnemySprite.java`** - new `championLoot` field. In `getRewards()`, the
  standard-rewards block routes champions (`championLoot` or a war-champion name) to `CardBudget.applyChampion`, keeps the
  signature card apart, and pays the purse x the factor. **Merge watch** on `getRewards()`.
- **`forge-gui-mobile/src/forge/adventure/stage/MapStage.java`** - sets `mob.championLoot` on the promoted cave placement.
- Mod: `CardBudget` (`applyChampion`, a shared `run()` core), `ResourcePurse` (`generate(..., factor)`,
  `appliesToChampion`), `WarChampions.isWarChampion`, `TuningData.championLootFactor`.

### Round 411 - notoriety Walls

- **`forge-core/src/main/java/forge/ImageKeys.java`** - `getImageFile()`, the token branch: after the setless cache
  lookup it also tries `ADVENTURE_CARD_PICS_DIR` (`<name>.fullborder`, then `<name>`), so a custom token's picture can
  ship with the game. **Merge watch** - a forge-core file.
- **`forge-gui/res/tokenscripts/tfr_wall_*.txt`** - 12 NEW token scripts (no stock file changed).
- **`forge-gui-mobile/src/forge/adventure/scene/DuelScene.java`** - `afterGameEnd` also calls `recordNotoriety`. The enemy
  seat loop adds the notoriety Wall after the round-404 streak block. New `notorietyNote()`.
- **`forge-gui-mobile/src/forge/adventure/player/AdventurePlayer.java`** - `notorietyStreak` field, its save/load key, the
  resets in the new-game and New Game+ paths, and `notorietyStreak()/notorietyLevel()/recordNotoriety()/
  setNotorietyStreak()/notorietyWallFor()`.
- **`forge-gui-mobile/src/forge/adventure/stage/ConsoleCommandInterpreter.java`** - the `notoriety` cheat.
- Mod: `TuningData` `notoriety*` fields and helpers.

### Round 410 - a Settings option for the digital-only cards

- **`forge-gui-mobile/src/forge/adventure/data/ConfigData.java`** - new `digitalOnlyEditions` field after
  `restrictedEditions`.
- **`forge-gui-mobile/src/forge/adventure/data/SettingData.java`** - new `allowDigitalOnlyCards` (default false) at the
  end of the class.
- **`forge-gui-mobile/src/forge/adventure/util/Config.java`** - the constructor calls the new
  `applyDigitalOnlyEditions()` right after `configData` is parsed. The method sits above `applyTokenEditionFilter()`.
- **`forge-gui-mobile/src/forge/adventure/scene/SettingsScene.java`** - one `addSettingField` after the
  `lblExcludeAlchemyVariants` block. **Merge watch** if upstream reorders that list.
- **`forge-gui/res/languages/en-US.properties`** - `lblAllowDigitalOnlyCards`, after `lblExcludeAlchemyVariants`.

### Round 407 - attacking-mage caps by difficulty, castle champions

- **`forge-gui-mobile/src/forge/adventure/stage/MapStage.java`** - the `enemy` case of `loadObjects()`: a placement with
  `castleChampion=<color>` resolves through `CastleChampions.resolve()` right after `asAuthored` is decided, skips the
  content filter / re-theme branch (`&& championColor == null`), is marked roster-special, and gets
  `CastleChampions.applySpeedFloor()` after the map's own `speedModifier`. New field `castleChampionsTaken`, cleared
  beside `prepareCaveChampion(map)` in `loadMap()`. All inside blocks that are ours already. **Merge watch** on
  `loadObjects()`.
- Mod: new `util/CastleChampions`; `TerritoryControl.grandmasterRoster()` split out of `pickGrandmasterMage()`,
  `maxActiveMagesPerColor()` reads `TuningData.attackingMagesFor()`; `TuningData` `attackingMages*` (replaces
  `baseAttackingMagesPerColor`) and `castleChampionSpeedFactor`.

### Round 406 - the card budget drops the list's fallback gold

- **`forge-gui-mobile/src/forge/adventure/util/Reward.java`** - new `cardFallbackGold` field, `cardFallbackGold(int)`
  factory and `isCardFallbackGold()`, placed after `getBlueprintShopName()`; nothing upstream wrote was changed.
- **`forge-gui-mobile/src/forge/adventure/data/RewardData.java`** - the `deckCard` case's round-203 gold fallback is
  built with `Reward.cardFallbackGold(...)` instead of `new Reward(int)`.
- Mod: `CardBudget.apply` drops that gold; comment only in `TerritoryControl.dispatch`.

### Rounds 354-356

- **`forge-gui-mobile/src/forge/adventure/stage/WorldStage.java`** - onActing also returns while the stage's own
  dialog is up (upstream checks only MapStage's flag). **Merge watch.**
- **`forge-gui-mobile/src/forge/adventure/stage/GameStage.java`** - act() logs a held-back Capitol duel.
- Mod: TerritoryControl (defeatColor, Capitol targeting, pending duel), TownRestoration (settleAsPlayerTown,
  openRingGatesToPlayer), TuningData, WorldStandingsScene.

### Round 353: the 09.26 engine merge

- **`forge-gui-mobile/src/forge/adventure/stage/MapStage.java`** - the Armory Level-2 block kept; the reward status
  message's Stone/Wood cases now use upstream's `Reward.Type.getLabelKey()` (upstream removed `rewardLabelsMap`).
- **`forge-gui-mobile/src/forge/adventure/util/Reward.java`** - `Type` = upstream's cached `labelKey` + our
  `Stone`, `Wood`, `Blueprint`.
- **`forge-gui-mobile/src/forge/assets/FBufferedImage.java`** - upstream's `checkFrameBuffer()` taken whole; round
  320's change is gone (upstream fixed the same end()-outside-a-draw-pass problem, more thoroughly).

### Round 352 — one blueprint price per shop type

- **`forge-gui-mobile/src/forge/adventure/util/EconomyBuildings.java`** (mod) — `shopTierOf()` asks
  `playerTemplateTier()` first (the type's tier in the player's build menu).
- **`forge-gui-mobile/src/forge/adventure/util/TownRestoration.java`** (mod) — `readChooserTiers()`.

### Round 351b — world-gen links to the nearest direct town, saves lose roads past a chained town

- **`forge-gui-mobile/src/forge/adventure/world/World.java`** — the nearest-neighbor and rescue passes pick with
  `RoadNetwork.worldGenDirect()` (direct with room, direct when full, then the old rule); the log counts the links that
  changed.
- **`forge-gui-mobile/src/forge/adventure/util/RoadNetwork.java`** (mod) — `worldGenDirect()`, `shortcuts()` in
  `normalizeOldRoads()`, `VERSION` 2.

### Round 351 — one set of road rules, the wasteland and restored-Orazca layouts

- **`forge-gui-mobile/src/forge/adventure/util/RoadNetwork.java`** (mod, new) — the road rules: canonical walks,
  the star's wheel (`Star`), edge detection over the road grid, the player network's growth, the old-road
  normalization and the once-per-save migration, the capture router's hop costs (`HopCosts`).
- **`forge-gui-mobile/src/forge/adventure/world/World.java`** — `roadsNormalized` (saved); `ROAD_NONE/OLD/PLAYER`,
  `roadKindRaw()`, `setRoadKindRaw()`, `repaintRoadTiles()`; `layRoad()` walks a pair from its canonical end;
  world-gen: `RoadNetwork.worldGenLinkAllowed()` in the nearest-neighbor and rescue passes, the campfire's road to
  Orazca, `uniqueCanonicalPairs()`, `roadsNormalized = VERSION`.
- **`forge-gui-mobile/src/forge/adventure/util/PlayerRoads.java`** (mod) — delegates to RoadNetwork;
  `NETWORK_VERSION` 3; the round-346 router removed.
- **`forge-gui-mobile/src/forge/adventure/util/TerritoryControl.java`** (mod) — `connectCapturedTownByRoad()` takes
  `RoadNetwork.HopCosts` (the wheel and the existing-road discount).
- **`forge-gui-mobile/src/forge/adventure/scene/TileMapScene.java`** — `resolveMapPath()`: `WASTELAND_TOWN_MAP` for a
  wasteland town the player does not hold, `ORAZCA_RESTORED_MAP` for Orazca restored.
- **`forge-gui-mobile/src/forge/adventure/character/QuestActor.java`** — after a restore,
  `TownRestoration.showRebuiltLayout()`; **`util/TownRestoration.java`** (mod) — `showRebuiltLayout()`.
- **`forge-gui-mobile/src/forge/adventure/scene/WorldStandingsScene.java`** — "a Capitol 24".

### Round 350 — legends on a day clock, the quest log's legend rows, the Mythic shop tier

- **`forge-gui-mobile/src/forge/adventure/character/EnemySprite.java`** — `legendExpiryDay`.
- **`forge-gui-mobile/src/forge/adventure/stage/WorldStage.java`** — `spawn()` sets a legend's expiry day; the despawn
  check uses one clock per sprite; `announceLegendSighting()` gives the days; `legendExpiryDayFromNow()`,
  `legendDaysLeft()`, `compassDirection()`, `directionFromPlayer()`; save/load `legendExpiryDays`.
- **`forge-gui-mobile/src/forge/adventure/scene/QuestLogScene.java`** — `buildList()` appends a row per live legend.
- **`forge-gui-mobile/src/forge/adventure/data/TuningData.java`** — `legendLifetimeDays`;
  **`data/ConfigData.java`** — `blueprintShardCostMythic`.
- **`forge-gui-mobile/src/forge/adventure/stage/MapStage.java`** — `TIER_MYTHIC`; `mythicShopList` read into the tier
  pools; `dropLowerTierDuplicates()`.
- **`forge-gui-mobile/src/forge/adventure/util/EconomyBuildings.java`** (mod) — the Mythic tier in costs, refunds, the
  tier loops, the Capitol-only rule, the standing gate, the blueprint price, the flat tier table and the categories.

### Round 349 — layer noCollision, map noShopTileHiding, the Yin-Yang's split icon, a livelier Bonfire

- **`forge-gui-mobile/src/forge/adventure/stage/MapStage.java`** — `loadMap()`: map property `noShopTileHiding` (the
  shop overhead-tile search is skipped); the layer loop skips `loadCollision()` for a layer with `noCollision`;
  `isTrueProperty()`.
- **`forge-gui-mobile/src/forge/adventure/data/ItemData.java`** — `displayIconName()` (the player's Yin-Yang rune shows
  `YinYangRuneDark` while its half is out); `sprite()` uses it. The serialVersionUID stays pinned.
- **`forge-gui-mobile/src/forge/adventure/stage/GameHUD.java`** — `setAbilityButton()`'s glyph uses `displayIconName()`.
- **`forge-gui-mobile/src/forge/adventure/stage/WorldStage.java`** — `BonfireActor.draw()`'s flicker and leap;
  `syncYinYangActor()` rebuilds the ability buttons and outlines the half on the ground.
- **`forge-gui-mobile/src/forge/adventure/stage/ConsoleCommandInterpreter.java`** — the rune's set-down message.

### Round 348 — the minimap road's color, the rim roads as a wheel, one legend at a time

- **`forge-gui-mobile/src/forge/adventure/world/World.java`** — `drawMinimapTile()`: the player-road branch fills
  `PLAYER_ROAD_MINIMAP_COLOR` (new, `0x5c3a1e`) instead of blitting the atlas swatch round 346 read, whose top-left
  4x4 is fully transparent — it drew nothing and returned before any ground, so the tile kept a stale pixel.
  World-gen roads: the star's rim joins each Center Town to its two NEIGHBORS by bearing around the hub (a wheel),
  not to every other town (ten edges, a pentagram); the every-pair rule is kept below three towns.
- **`forge-gui-mobile/src/forge/adventure/stage/WorldStage.java`** — `spawn(EnemyData, Vector2)` refuses a legend
  whose catalog entry is already roaming; new `isLegendAlive(String)` matches on `EnemyData.name`, not the display
  name, and ignores dispatched territory mages.

### Round 347 — once-per-game payouts, lair keys, retired places off the quest pool

- **`forge-gui-mobile/src/forge/adventure/stage/MapStage.java`** — `loadObjects()`: a deleted enemy placement passes
  its own `reward` property to `PlaceRewards.noteEarlierDefeat()` as well.
- **`forge-gui-mobile/src/forge/adventure/data/AdventureQuestStage.java`** — `setTargetPOI(tokens, name)`: places
  retired for good (`DungeonRotation.isRetired`) leave the pool after the tag filter, before the inactive fallback.
- **`forge-gui-mobile/src/forge/adventure/util/PlaceRewards.java`** (mod) — quest items never coin-flipped on a return
  visit; `isSignatureItem(EnemySprite, ItemData)` reads the placement's rewards too; `noteEarlierDefeat(enemy, reward)`.
- **`forge-gui-mobile/src/forge/adventure/util/DungeonRotation.java`** (mod) — `onQuestTargetBound()` refuses a retired
  place.

### Round 346 — the player roads

- **`forge-gui-mobile/src/forge/adventure/world/World.java`** — `roadBit()`, `playerRoadBit()`, `roadMask()`,
  `playerRoadIndex()`, `isPlayerRoadTile()`; a second road texture; `roadMask()` at every ownership mask and skip
  rule that read the old bit; `buildRoad()` and `buildPlayerRoad()` share `layRoad()` (the player kind paves the old
  bit over, `lastRoadPavedOver()`); the minimap's player-road pixel; `playerRoadsBuilt` saved and loaded;
  `stampPlayerRoadPatch()` (346c/346d, a square plaza centred on a place's icon) and `repaintAroundRoadTiles()`;
  `layRoad()` leaves player road tiles alone on an old-road walk (346d).
- **`forge-gui-mobile/src/forge/adventure/util/PlayerRoads.java`** — new: the network from the Capitol
  (`rebuildNetwork`, `connectTown`, `migrateOnLoad`, `routeThroughTowns`).
- **`forge-gui-mobile/src/forge/adventure/util/TownRestoration.java`** — the raise lays the network; a restore or
  capture asks PlayerRoads first, connectCapturedTownByRoad only without a Capitol.
- **`forge-gui-mobile/src/forge/adventure/world/WorldSave.java`** — `PlayerRoads.migrateOnLoad` after the ground
  migrations.
- **`forge-gui-mobile/src/forge/adventure/stage/WorldStage.java`** — the player-road speed and its log.
- **`forge-gui-mobile/src/forge/adventure/data/WorldData.java`** — `playerRoadTileset`;
  **`TuningData.java`** — `playerRoadSpeedBonus`; **`AdventureEventData.java`** — the Jumpstart fee.

### Round 345 — kept-as-authored placements and the win flag

- **`forge-gui-mobile/src/forge/adventure/stage/MapStage.java`** — `loadObjects()`: an enemy placement with
  `keepAuthored` = true is `asAuthored` (no content filter, re-theme or recorded roster pick); `winQuestFlag` read
  onto the sprite. `setWinner()`: the win path sets the sprite's `winQuestFlag` before the reward.
- **`forge-gui-mobile/src/forge/adventure/character/EnemySprite.java`** — `winQuestFlag`.

### Round 343 — the Capitol test cheat

- **`forge-gui-mobile/src/forge/adventure/util/TownRestoration.java`** — `debugRaiseCapitol(MapStage)`: the upgrade
  from inside Orazca without the five-town gate, the cost still paid (a testing aid).
- **`forge-gui-mobile/src/forge/adventure/stage/ConsoleCommandInterpreter.java`** — the "capitol raise" command
  (cheats only).

### Round 340 — the third ability slot, the Yin-Yang rune

- **`forge-gui-mobile/src/forge/adventure/player/AdventurePlayer.java`** — `slotCandidates()` adds Ability3 for every
  Ability2 item; `getEquippedAbilities()`; `visionRadiusMultiplier()` takes the max.
- **`forge-gui-mobile/src/forge/adventure/stage/GameHUD.java`** — `updateAbility()` builds a button per worn ability.
- **`forge-gui-mobile/src/forge/adventure/world/World.java`** — `yinYangAnchor` (saved), `yinYangLanding()`.
- **`forge-gui-mobile/src/forge/adventure/stage/WorldStage.java`** — `syncYinYangActor()`, `setYinYangHalf()`,
  `returnToYinYangHalf()`.
- **`forge-gui-mobile/src/forge/adventure/stage/ConsoleCommandInterpreter.java`** — the "yinyang" command; "glyph
  test" (a banner of `[+name]` item glyphs, testing aid).

### Round 339 — the spawn distance in tiles

- **`forge-gui-mobile/src/forge/adventure/stage/WorldStage.java`** — `spawnDistance()` replaces the screen-height sixths
  in `handleMonsterSpawn()`, `spawn(EnemySprite, Vector2)` and `spawnQuestSprite()`.
- **`forge-gui-mobile/src/forge/adventure/data/TuningData.java`** — `spawnMinTiles`, `spawnMaxTiles`.

### Round 338 — the fog zones

- **`forge-gui-mobile/src/forge/adventure/data/BiomeData.java`** — `getEnemy(difficulty, injected, Boolean fogLit)`
  (the 2-arg form delegates with null); the tier targets take `SpawnTierWeighting.fogZoneScale()`.
- **`forge-gui-mobile/src/forge/adventure/data/SpawnTierWeightData.java`** — `fogZoneFactors` ("lit" / "dark").
- **`forge-gui-mobile/src/forge/adventure/data/TuningData.java`** — `fogLitSpawnChance`, `fogDarkSpawnRate`,
  `fogDarkEnemySpeed`.
- **`forge-gui-mobile/src/forge/adventure/world/World.java`** — `fogZone()`, `isLitTile()`.
- **`forge-gui-mobile/src/forge/adventure/stage/WorldStage.java`** — `handleMonsterSpawn()` draws the spawn offset
  first and judges its zone (skip / delay / `fog=` in the log); `pickNonClusteringEnemy(data, difficulty, fogLit)`;
  `spawn(EnemySprite, Vector2 preferred)` and `spawn(EnemyData, Vector2)` try the judged spot first.
- **`forge-gui-mobile/src/forge/adventure/character/EnemySprite.java`** — `speed()` and `moveTo()` take
  `fogSpeedFactor()`.
- **`forge-gui-mobile/src/forge/adventure/util/SpawnTierWeighting.java`** — `fogZoneScale()` (mod helper).

### Round 337 — the Rally rune and the Ring Cities

- **`forge-gui-mobile/src/forge/adventure/util/TerritoryControl.java`** — `rallyTargets()`, `isStarTown()`,
  `isRallyRingCity()` (mod helpers beside round 106's `playerTownsUnderAttack()`).
- **`forge-gui-mobile/src/forge/adventure/stage/ConsoleCommandInterpreter.java`** — "teleport rally" draws on
  `rallyTargets()` and names a Ring City in its banner.

### Round 336 — the Bonfire, the wider obstacle sweep

- **`forge-gui-mobile/src/forge/adventure/data/ItemData.java`** — `uses` and `repairShards` (catalog fields, copied);
  `getDescription()` adds "Uses left: n/N" from the player.
- **`forge-gui-mobile/src/forge/adventure/player/AdventurePlayer.java`** — `itemUses` map (saved as `itemUses`, cleared
  with a new character); `usesLeft()` / `spendUse()` / `repairItem()`.
- **`forge-gui-mobile/src/forge/adventure/world/World.java`** — `bonfires` (saved), `BONFIRE_RADIUS`, `bonfireRadius()`,
  `addBonfire()`, `liveBonfireNear()`, `removeDeadBonfires()`; `isPersistentlyRevealed()` and the fog reset count a
  fire's disc. `clearObstaclesAroundSettlements()` -> `clearObstaclesAroundPlaces(onlyNear, cleared, log)` over every
  place with a map, `obstaclesSwept` an int set number (`OBSTACLE_SWEEP`), and `claimWastelandRing()` sweeps the
  places its ring touched and repaints what it emptied.
- **`forge-gui-mobile/src/forge/adventure/stage/WorldStage.java`** — `BonfireActor`, `refreshBonfireActors()`,
  `placeBonfire()`, `rebakeArea()`, `tickBonfires()` (day tick), `showBonfireRepairDialog()`, `playerTileX/Y()`.
- **`forge-gui-mobile/src/forge/adventure/stage/ConsoleCommandInterpreter.java`** — the "bonfire place" command.
- **`forge-gui-mobile/src/forge/adventure/agent/AgentObserver.java`** — the state lists `bonfires`.

### Round 335 — one Jumpstart pool, doodad bands on grown land

- **`forge-gui-mobile/src/forge/adventure/data/AdventureEventData.java`** — `pickJumpstartCardBlock()` draws from every
  dealable Jumpstart product in every town (the pool narrowing and round 322's fallbacks removed); `allowedJumpstart`
  still applies.
- **`forge-gui-mobile/src/forge/adventure/world/World.java`** — `regenerateDoodadsInRadius()` hands `pickDoodad()` the
  world's noise (`new OpenSimplexNoise(seed)`, `data.noiseZoomBiome`) so a grown ring keeps world generation's doodad
  bands; `DOODAD_SET` 335.
- **`forge-gui-mobile/src/forge/adventure/scene/EventScene.java`** — the entry dialog's options carry the player's shards,
  gold or coin count in brackets.

### Round 334 — fog-dimmed sprites, retired lairs, the Jumpstart rescue

- **`forge-gui-mobile/src/forge/adventure/stage/MapSprite.java`** — `draw()` multiplies the batch color by `FOG_HAZE`
  (0.45) while `isHazedByFog()` (fog on, the sprite's center tile explored but not currently visible), restored after;
  the drawing itself moved to `drawArt()`.
- **`forge-gui-mobile/src/forge/adventure/data/PointOfInterestData.java`** — new data field `retireOnQuestFlag`, read
  by the mod's `DungeonRotation.isRetired()`: a rotatable lair the day tick deactivates for good once the player
  holds the flag (RiddlesLair).
- **`forge-gui-mobile/src/forge/adventure/data/AdventureEventData.java`** — `hasJumpstartPacks(block)` (the dealer's
  own template lookup) filters `pickJumpstartCardBlock()`; `redealJumpstartPacks()`; `entryPaidGold` /
  `entryPaidShards` (the serialVersionUID stays pinned, older saves read 0).
- **`forge-gui-mobile/src/forge/adventure/scene/EventScene.java`** — the entry callbacks record what was paid; the
  Jumpstart `advance()` case re-deals empty packs or calls `voidUndealableEvent()` (refund, Abandoned, a dialog,
  `[TFR-Event]`).

### Round 332 — dialog gold announced

- **`forge-gui-mobile/src/forge/adventure/util/MapDialog.java`** — `setEffects()` posts a HUD banner and a
  `[TFR-DialogGrant]` line when an action hands over gold or shards.

### Round 331 (v1.14.1 hotfix) — the structure border, black banners, growth-ring doodads

- **`forge-gui-mobile/src/forge/adventure/world/World.java`** — `generateBiomeSprite()`'s layer walk is now
  `collectDrawingInfo()` (same entries, order and skip rule; `DrawingInformation` carries `layer` + `tileTerrain`), and
  the tile gets `outlineStructures()` after its layers: the 1-px black border around every colliding structure, read
  from the tile's and its four neighbors' structure masks (`outlinedMask()` / `buildOutlinedMask()`, cached per frame
  between `beginTileBatch()` / `endTileBatch()`). `mappingAt()` beside `structureNameAt()`. `DOODAD_DENSITY_MULTIPLIER`
  5 -> 1, `DOODAD_SET` 331. If a daily rewrites `generateBiomeSprite()`, the border call and the batch must survive.
- **`forge-gui-mobile/src/forge/adventure/stage/WorldBackground.java`** — `draw()` wraps its tile work in the world's
  tile batch (`beginTileBatch()` at the top, `endTileBatch()` after the chunk draws).
- **`forge-gui-mobile/src/forge/adventure/stage/WorldStage.java`** — `refreshBackgroundTile()` redraws the four
  neighbors too (their border pixels depend on this tile); the legend-sighting and "no defenders" banners take the
  black tint.
- **`forge-gui-mobile/src/forge/adventure/stage/GameHUD.java`** — `addNotification(text, true)` opens an untagged text
  with `[BLACK]`.
- **`forge-gui-mobile/src/forge/adventure/util/TownRestoration.java`** — the capture banner takes the black tint.
- **`forge-gui-mobile/src/forge/adventure/scene/TileMapScene.java`** — `currentLevelKey()` (the level's saved-changes
  key), for `PlaceRewards.filterPickup()`'s +Life pickup key.
- **`forge-gui-mobile/src/forge/adventure/util/PlaceRewards.java`** — the pickup key names the level.
- **`forge-gui-mobile/src/forge/adventure/stage/MapStage.java`** — a dead local removed.
- **`forge-gui-mobile/src/forge/adventure/data/BiomeStructureData.java`** — `BiomeStructureDataMapping.outline`
  (Boolean; null = follow `collision`), copied by the copy constructor.
- **`forge-gui-mobile/src/forge/adventure/stage/ConsoleCommandInterpreter.java`** — `useItem(ItemData)` (runs an
  item's commandOnUse remembering the item), `refundItemInUse()` / `missingTargetMessage()`; `teleport to poi` refunds
  the item and banners when the place is not on the map; cheat `defeat color`.
- **`forge-gui-mobile/src/forge/adventure/util/TerritoryControl.java`** — `colorOfCapitalName()`.
- **`GameHUD.setAbilityButton()`, `InventoryScene.triggerUse()`, `ArmoryScene.triggerUse()`, `AgentActions.use()`**
  — call `ConsoleCommandInterpreter.useItem(data)` instead of `command(data.commandOnUse)`.

### The 09.22 engine merge (round 289) — where our code now sits on top of upstream's refactor

Upstream `09ec07abed8` "Refactor Adventure Stages, Scenes, Sprites (#11945)" is an allocation-reduction pass over 44
adventure files (object pools, reused collections, hoisted locals, whole method bodies rewritten). It overlapped this
mod harder than any daily so far: **29 files touched by both sides, 14 conflicted, 30 hunks.** The rule applied
throughout was *take upstream's optimization unless it contradicts a contract this plane depends on*. Anyone merging
a later daily needs these, because in each one our line now sits INSIDE code upstream rewrote once already and may
rewrite again.

**Contract conflicts — do not let a future merge quietly undo these:**

- **`forge-gui-mobile/src/forge/adventure/character/MapActor.java`** — `getCenter()` keeps round 178's math (NO
  `EnemyData.scale` multiply; width/height already include it, see `EnemySprite`'s constructor) on top of upstream's
  pooled `getCenterVec`. The vector is per-actor and reused, so any NEW caller that keeps the result past the next
  call on the same actor must `.cpy()` it — `AgentObserver`'s actor snapshot does. If a daily rewrites this method,
  re-check the multiply: upstream's version has had the bug since 178 and reintroduced it here.
- **`forge-gui-mobile/src/forge/adventure/scene/DuelScene.java`** — `getFBEnemyAvatar()` is upstream's SHARED static
  `enemyAvatar`, not a fresh `FBufferedImage` per dialog. Nothing may call `dispose()` on it; our three
  `fb.dispose()` / `fb::dispose` calls were removed in this merge. The boss intro and boss-loss dialogs keep
  `enemy.getTieredDisplayName()` where upstream passes `enemy.getName()`. **Round 290:** `getFBEnemyAvatar()` also
  calls `enemyAvatar.clear()` - the image renders once and caches, so without it every boss dialog after the first
  showed the FIRST boss's portrait. Keep the clear() if a daily rewrites this.
- **`forge-gui-mobile/src/forge/adventure/world/World.java`** — `getBiomeSprite()` / `generateBiomeSprite()` keep the
  **caller-owned pixmap** contract (round 123 review S2-2). Upstream's shared `globalTileDrawing` was NOT adopted and
  its field is deleted: the fog path does `hazeTile(real)` then `real.dispose()`, and both `WorldBackground` callers
  dispose what they get, so a shared pixmap would be destroyed on first use. Upstream's reusable `drawingInfoCache`
  IS used — it never escapes the method. If a daily reintroduces `globalTileDrawing`, keep the fresh allocation.
- **`forge-gui-mobile/src/forge/adventure/scene/GameScene.java`** — the biome→color-glyph switch is now upstream's
  static `cachedColorIDsMap`/`cachedHeaderNamesMap`, and round 178's `"player"` → `"[+tfr]"` medallion is registered
  by extending their `colors`/`colorTags` arrays. A daily that rewrites that static block must keep the extra entry
  or the player's own land silently falls back to `[+c]`.

**Idiom changes our code had to follow (a later daily may move them again):**

- **`forge-gui-mobile/src/forge/adventure/stage/WorldStage.java`** — the despawn loop is an INDEXED walk
  (`enemies.remove(i); i--;`), not an Iterator. The territory-mage arrival branch inside it was converted to match.
  `save()` deliberately keeps fresh `ArrayList`s rather than upstream's reused `cachedSave*` fields, because it also
  stores the three territory lists and hands the lists to `data.storeObject()`. Round 290 deleted the five unused
  fields; a daily that brings them back needs them deleted again, not wired up.
- **`forge-gui-mobile/src/forge/adventure/stage/MapSprite.java`** — the field is `spriteMagnifier` (upstream's rename
  of `magnifier`). Our fog-of-war draw guard and `getDrawScale()` block live in the rewritten `draw()`.
- **`forge-gui-mobile/src/forge/adventure/character/RewardSprite.java`** — the edition-progression restriction runs
  inside upstream's one-time `isMapPopulated` fill and adds to the cached `rewardCollection`.
- **`forge-gui-mobile/src/forge/adventure/character/EnemySprite.java`** — the TFR payout pipeline builds into its own
  fresh `Array<Reward> rewards`, NOT upstream's `rewardCollectionPool` (which the chaos-battle early returns do use).
  `getReward()` appends to the result and `RewardScene` holds it, while the pool is cleared on every call.
- **`forge-gui-mobile/src/forge/adventure/util/MapDialog.java`** — the scrolling option list is ours; the click-to-
  skip listener is upstream's shared `skipClickListener`.
- **`forge-gui-mobile/src/forge/adventure/stage/PointOfInterestMapSprite.java`** — round 254's two-tile entry box and
  the ruin/player-town texture swap, plus upstream's `pointOfInterest != null` guard. Needs the `Texture` and `Color`
  imports upstream dropped.
- **`forge-gui-mobile/src/forge/adventure/stage/WorldBackground.java`** — the 3x3 POI reveal loop runs before
  upstream's pooled chunk-diff block; needs the `java.util.ArrayList` import upstream dropped.

### Rounds 287-288: the weekly clock and the loot guards (recorded late)

Neither round updated this file at the time, against the standing rule. Both touched shared engine code.

- **`forge-gui-mobile/src/forge/adventure/world/World.java`** — round 288 added `weekOf(int)`,
  `nextWeekBoundary(int)` and `lastWeekBoundary(int)` as the single definition of a week, and `getCurrentWeek()`
  delegates to `weekOf()`. Weeks run 1-7, 8-14, 15-21, so boundaries land on **8/15/22**, not 7/14/21. `floorDiv`,
  not `/`: Java truncates toward zero, so day 0 would otherwise share a week with day 1.
- **`forge-gui-mobile/src/forge/adventure/scene/ArenaScene.java`** (round 287),
  **`pointofintrest/PointOfInterestChanges.java`**, **`util/BalanceSheet.java`**, **`util/EconomyBuildings.java`**
  (three payday sites) and **`util/ResourceLedger.java`** (round 288) — every one of these computed `day / 7` by
  hand and now calls the `World` helpers instead. Upstream conflict note: these are one-line call sites inside
  otherwise stock methods, so a daily that rewrites the method just needs the `World.` call kept rather than
  reverted to `/ 7`.

### Round 290: the post-1.12 review's fixes

- **`forge-gui-mobile/src/forge/adventure/stage/MapSprite.java`** — the fog test in `draw()` is now the protected
  `isHiddenByFog()` (same centre-tile rule), so subclasses can ask it.
- **`forge-gui-mobile/src/forge/adventure/stage/PointOfInterestMapSprite.java`** — `drawGuardIndicator()` and
  `drawTeleporterIndicator()` run only when `!isHiddenByFog()`. They drew after `super.draw()` had skipped a fogged
  town, so AI guard dots showed in solid black.
- **`forge-gui-mobile/src/forge/adventure/character/EnemySprite.java`** — the round-279 guard-post branch of
  `getTargetVector()` returns `target` (this frame's `pos()`) at the post and the `guardPost` object on the way
  home - never `Vector2.Zero` (world 0,0) and never the pooled `targetVec`. **Merge note:** since the 09.22 merge
  MapStage caches a path while `destination.equals(mob.targetVector)`, and the pooled vector is the same object
  every frame; any new branch here that wants its path recomputed must return a vector whose identity changes.
- **`forge-gui-mobile/src/forge/adventure/scene/DuelScene.java`** — `getFBEnemyAvatar()` clears the shared avatar
  before returning it (see the merge section above).
- **`forge-gui-mobile/src/forge/adventure/util/MapDialog.java`** — the round-279/281 watchdog pauses while
  `Forge.getCurrentScene() != TileMapScene.instance()` and has `DIALOG_OFFSCREEN_POLLS` extra repeats, so a dialog
  built behind the loot screen or the new game's welcome screen is not reported as a softlock.
- **`forge-gui-mobile/src/forge/adventure/stage/WorldStage.java`** — upstream's `cachedSave*` fields deleted.
- **`forge-gui-mobile/src/forge/adventure/world/World.java`** — javadoc and one log string only.
- **`forge-gui-mobile/src/forge/adventure/scene/ArenaScene.java`** — comment only.
- Round 291 (the v1.13 release) changed no engine code: `modVersionDate` in the plane's `config.json` only.
- Round 320 (the v1.14 release) changed no engine code: `modVersion`/`modVersionDate` in the plane's `config.json`,
  `tfr.version`/`manifestVersionCode` in `forge-gui-android/pom.xml`.
- Mod-owned (listed for completeness, no upstream counterpart): `util/ResourceLedger.java` (`onDaysPassed()` rolls
  to `World.weekOf()`), `util/DungeonRotation.java` (the loot hold is cleared wherever `poiLootedDay` is),
  `util/EditionProgression.java` (never caches an empty pool).

### Round 329b: the HUD resets the shared batch color

- **`forge-gui-mobile/src/forge/adventure/stage/GameHUD.java`** - `draw()` ends with `getBatch().setColor(Color.WHITE)`
  so the last HUD actor's color (an idle alpha-0 banner since round 329) does not carry into the world's next frame.

### Round 329: swapped art centred on its land, banners over the HUD, the guard-deck rule

- **`forge-gui-mobile/src/forge/adventure/stage/MapSprite.java`** - `artShiftX()`/`artShiftY()` (0 here), added to the
  draw position of the texture, the magnifier and the bookmark star.
- **`forge-gui-mobile/src/forge/adventure/stage/PointOfInterestMapSprite.java`** - the texture choice moved from
  `draw()` into `pickArt()` (also run by the constructor): art of another size than the POI's own sprite is centred on
  the tile under the footprint's centre, with the entry box (`boundingRect`) and the corner icons; `[TFR-MapIcon]`.
- **`forge-gui-mobile/src/forge/adventure/stage/GameHUD.java`** - `keepBannerOnTop()` (in `addNotification()`'s
  preconfigure action and at the end of `enter()`); the notification pane is `Touchable.disabled`.
- **`forge-gui-mobile/src/forge/adventure/util/RoamingGuards.java`** / **`RoamingGuardUI.java`** - `duelDeckLoss()`;
  the Give a Deck picker disables a deck whose hand-over would take the duel deck below the minimum.

### Round 325: the duel payout guard, the build line

- **`forge-gui-mobile/src/forge/adventure/scene/RewardScene.java`** - `announceDuelPayout()` ([TFR-Payout]; false for
  an empty payout, with a HUD notice).
- **`forge-gui-mobile/src/forge/adventure/stage/MapStage.java`** / **`WorldStage.java`** - the duel payout opens the
  loot screen only when `announceDuelPayout()` says there is something on it.
- **`forge-gui-mobile/src/forge/adventure/scene/StartScene.java`** - `[TFR-Build]`: config.json's version beside the
  jar's build.txt time.

### Round 323: quest targets load as authored

- **`forge-gui-mobile/src/forge/adventure/stage/MapStage.java`** - a placement is kept `asAuthored` when it is a
  scripted placement OR `AdventureQuestController.isQuestTargetPlacement()`: skipped by the content filter, the
  re-theme and the fixed-roster record, and by the cave champion candidate list; `beatenPlacements` (the authored
  enemy of every already-beaten placement on the level) feeds `creditBeatenQuestTargets()` after the layer loop.
- **`forge-gui-mobile/src/forge/adventure/data/AdventureQuestStage.java`** - `matchesTargetEnemyData()` (the fixed
  target / tag test, moved out of `checkIfTargetEnemy()` unchanged), `isPlaceBoundEnemyTarget()`,
  `retroCompleteIfTargetAlreadyBeaten()`.
- **`forge-gui-mobile/src/forge/adventure/util/AdventureQuestController.java`** - `isQuestTargetPlacement()` over the
  quest templates' place-bound Defeat stages (`[TFR-QuestTarget]`), `creditBeatenQuestTargets()`.

### Round 322: alphabetical races, the Jumpstart fallback

- **`forge-gui-mobile/src/forge/adventure/scene/NewGameScene.java`** - the race selector's text list is sorted by
  shown name; `raceOrder` + `selectedRaceIndex()` map back to the heroes.json index (5 former
  `race.getCurrentIndex()` reads: raceEditionCodes, the two player inits, the avatar, the race help).
- **`forge-gui-mobile/src/forge/adventure/data/AdventureEventData.java`** - `pickJumpstartCardBlock()`: when no
  Jumpstart block survives the edition-pool narrowing (and the player-town fallback), all of them are legal.
- `WorldStandingsScene.java` (mod-only) - the Mod Details race page sorted by race name.

### Round 321: FBufferedImage and the shared batch

- **`forge-gui-mobile/src/forge/assets/FBufferedImage.java`** - `checkFrameBuffer()` ends/restarts the shared batch only
  if `batch.isDrawing()`, and restores the batch's projection matrix after rendering into the frame buffer. Upstream's
  #12011 version assumed a draw pass; `GameStage.showImageDialog()` (the defeat badge, from a Timer task) is not one.
  Keep the guard if a daily rewrites this method.
- **`forge-gui-mobile/src/forge/adventure/util/RewardActor.java`** - `renderPlaceholder()` closes a drawing shared batch
  around the frame-buffer render (`renderPlaceholderUnguarded()`) and reopens it with its projection: `drawFrontSide()`
  reaches it from `draw()`. Any NEW caller of `Forge.getGraphics().begin()` must know whether it runs inside a draw pass.

### Round 317: thread-safe file lookups; the agent's newgame race

- **`forge-gui-mobile/src/forge/adventure/util/Config.java`** - upstream's #11945 shared static `stringBuilder` is
  gone (each `langFilePath()` call and the deck-path join build their own string), `langPathsMap` and `Cache` are
  `ConcurrentHashMap`s, and `getFile(null)` returns null up front (the concurrent map takes no null key). World
  generation looks files up from parallel futures; the shared buffer produced garbage paths and a failed world. If a
  daily reintroduces a shared buffer here, do not take it.
- **`forge-gui-mobile/src/forge/adventure/scene/NewGameScene.java`** - `selectRaceForAgent()` / `selectGenderForAgent()`
  for the agent bridge (`AgentSceneAccess.startNewGame(race, gender)`, `AgentActions` `newgame race= gender=`).
- `WorldStandingsScene.java` (mod-only) - `raceSetsPage()` builds the Mod Details race list from `raceEditions`.
- Plane: `world/heroes.json` is now a PLANE copy (stock order kept, append only) and `sprites/heroes/avatar_tfr.*`
  replaces the stock avatar atlas for this plane - upstream changes to the stock hero list no longer reach it.

### Round 316: the 09.23 engine merge

- **`forge-gui-mobile/src/forge/Adventure.java`** - upstream's `logOnce()` (#11888) replaced by our
  `reportSilencedRenderException()` again (round 143/183), which now names the scene. Upstream removed the transition
  batch, the UI batch (`getUiBatch()`) and `Disposable`; the fade is commented out upstream.
- **`forge-gui-mobile/src/forge/adventure/scene/DeckEditScene.java`** - kept round 312's cached editor that rebuilds
  when the event or the selected deck changes, NOT upstream's `37fd27933f7` (a new editor per `getScreen()` call).
- **`forge-gui-mobile/src/forge/adventure/stage/GameHUD.java`** - **contract conflict: the minimap is the WHOLE world.**
  Upstream's #12011 radar (a 150x150 `miniMapRegion` scrolled around the player in `act()`, the player dot pinned to
  the minimap's center, `Assets.getNewMiniMapTexture()`) is not adopted: every TFR overlay on the minimap (territory,
  mage/legend dots, attack lines, labels) is placed as a fraction of the whole map. Kept our `refreshMiniMap()`, the
  tooltip pixmap and our `dispose()`; took only the shared batch in the constructor. A future daily that touches the
  minimap will conflict here again.
- **Shared SpriteBatch (#12011)** - every Stage now draws with `Forge.getGraphics().getBatch()`, so a batch color or
  projection set by one stage carries into the next (upstream's `PointOfInterestMapRenderer.updateCamera()` resets
  the color to WHITE for that reason). Draw code of ours that sets a batch color must put it back.
  `Forge.LOW_SPRITES_CAP` and `Assets.getAssetGraphics()` are gone (nothing of ours used them); `FBufferedImage`
  now ends and restarts the shared batch around its frame buffer.

### Round 309: doodad variety

- **`world/World.java`** - `DOODAD_SET` 309 (a one-time re-scatter). Data otherwise.

### Round 314: New Game+ keeps the bank's gold

- **`scene/SaveLoadScene.java`** - the New Game+ branch pays the old world's bank balances into the purse.

### Round 313: research filter and order, dialog fit

- **`scene/ResearchScene.java`** - "Hide partial" checkbox; groups (researching / ready / partial / unfound) sorted.
- **`util/MapDialog.java`** - `fitScrolledList()` shrinks a scrolled option list so the whole dialog fits the HUD.

### Round 310: console teleport, world duel result guard

- **`stage/ConsoleCommandInterpreter.java`** - `teleport to poi` leaves a map first (`exitDungeon`).
- **`stage/WorldStage.java`** - `setWinner()` sets aside a result with no world enemy (`[TFR-SceneStack]`).

### Round 312: the deck editor's deck

- **`scene/DeckEditScene.java`** - `enter()` rebuilds the editor when the selected deck is not the one it was built
  for (upstream's #11945 kept it between visits); `[TFR-DeckEditor]` log line. Merge note: keep this over upstream's
  version until upstream fixes it.

### Round 311: arena champion drops, roaming champions

- **`scene/ArenaScene.java`** - the champion bounty is gone; a beaten champion's deck is recorded and pays one Rare
  (`BeatenChampion`); `bracketChampions` removed.
- **`util/RoamingChampions.java`, `data/RoamingChampionData.java`** (new) - "config tables/roaming_champions.json".
- **`data/BiomeData.java`** - `getEnemy()` appends the roaming champions last and grants their share.
- **`util/Config.java`** - loads the table. **`util/SpawnTierWeighting.java`** - `registerKill()` counts roaming
  champions. **`stage/WorldStage.java`, `stage/GameHUD.java`, `character/EnemySprite.java`** - legend sighting, gold
  dot and lifetime for them too (`RoamingChampions.isLegend()`). **`stage/ConsoleCommandInterpreter.java`** -
  `spawnroll`.

### Round 308: the town chart's live point

- **`scene/WorldStandingsScene.java`** - `refreshChart()` ends each line at the live town counts ("Now"); the y-axis
  label is the highest real value.

### Round 307: the ground follows the data

- **`world/World.java`** - `migrateGround()`: a save's patches laid out again when the biomes' patch bands change
  (`repatchGround()`, generateNew()'s formula over plain ground only), its map image re-baked when they or the ground
  art change; `groundPatchSignature()` / `groundArtSignature()`; the saved `groundPatches` / `groundArt`.
- **`world/WorldSave.java`** - `load()` calls `migrateGround()` just before `migrateMapIconLayout()`.

### Round 306: new grounds

- **`world/World.java`** - `MAP_ICON_LAYOUT` 3 (one more map re-bake for the new ground colours). Data otherwise.

### Round 305: minimap swatches, whirlpools

- **`world/World.java`** - `MAP_ICON_LAYOUT` 2 (a one-time map re-bake), `DOODAD_SET` 305 (a one-time re-scatter),
  `structureNameAtTile()` names a collision biome's own ground after the biome (the ocean), the re-scatter log lists the
  rare doodads' tiles.

### Round 304: AI-piloted best-of-3 duels keep their result

- **`forge-gui-mobile/src/forge/screens/match/MatchController.java`** - `afterGameEnd()`: in adventure mode, between the
  games of a match with no local seat (`!hasLocalPlayers()` and the finished game's view not `isMatchOver()`), it does
  not call `Forge.back(true)`; the old match screen stays and the next game's `openView()` opens on top of it. Every
  other case (a human seat, classic mode, a finished match) keeps the stock `Forge.back(true)`. `[TFR-NextGame]` lines
  for both branches; new private helpers `gamesOverLabel()` / `currentSceneName()`.
- **Merge watch (stock, unchanged): a human's best-of-3 depends on a DOUBLE `openView()`.** `HostedMatch.startGame()`
  opens a match screen for the human's gui and `DuelScene.enter()` opens a second, so "Next Game" -> `continueMatch()`
  -> `endCurrentGame()` -> `afterGameEnd()` -> `Forge.back(true)` closes the top one and lands on the older one. With
  one screen, `back()` reaches `Forge.setCurrentScreen(null)`, which in adventure mode calls `switchToLast()` and pops
  the scene history mid-match. If a daily drops either `openView()` (or changes `setCurrentScreen(null)`), check a
  human best-of-3: `[TFR-NextGame] ..., local seat: back() -> screen none, scene GameScene` is the broken case.

### Round 303: HD doodads, water doodads, the doodad re-scatter

- **`data/BiomeSpriteData.java`** - `scale` and `onStructures` (catalog-only fields, never saved).
- **`stage/MapSprite.java`** - `getMapSprites()` takes a doodad's layer and scale from the catalog; `setRegionScale()`
  and its draw path.
- **`world/World.java`** - `pickDoodad()`, `structureNameAtTile()`, `placeAllDoodads()` (world generation's doodad
  loop, moved), `rescatterDoodads()` + the saved `doodadSet`, run from `GetMapObjects()`; the two repaint loops use
  `pickDoodad()`. Merge watch: upstream changes to generateNew()'s "distribute small rocks and trees" loop now land in
  `placeAllDoodads()`.

### Round 302: +Life once per game

- **`stage/WorldStage.java`** - `setWinner()`: an overworld win's loot goes through
  `PlaceRewards.filterWorldPayout()` before the reward screen.
- **`stage/MapStage.java`** - `getReward()` passes the sprite (not its data) to `PlaceRewards.filterDuelPayout()`.
- **`world/World.java`** - `drawableTerrainIndex()` logs only a real remap or a real miss; `structureNameAt()` (new).
  Log text only.
- **`stage/GameStage.java`** - `hasPendingResultTask()` (new): a match result still waiting behind its Timer task.
- **`agent/AgentObserver.java`** (mod-owned) - `isIdle()` is false while that task is pending.
- Mod-owned: `util/PlaceRewards.java` (`filterWorldPayout()`, `payLifeOnce()`; `noteEarlierDefeat()` sets the
  per-game key).

### Round 301: hidden ambushers

- **`character/EnemySprite.java`** - `applySteering()` moves with the frame's delta (`moveBy(x, y, delta)`); the
  two-argument form passes 0, which is what `CharacterSprite.moveBy()` advances a Wake animation by, so a waking
  ambusher with Wake frames froze on its first frame. New `moveBy(x, y, delta)` override logs `[TFR-Ambush]` when a
  hidden placement springs.
- **`stage/MapStage.java`** - `countsAsEnemyLeft()` (new, static: on the stage, no defeatDialog, not still hidden),
  used by `applyDungeonExitRules()` and `getRemainingEnemyCount()`; round 299's lair-only "never woke" line is now
  `[TFR-Ambush]` for any place; `prepareCaveChampion()` skips hidden placements.
- **`util/AdventureQuestController.java`** - `updateQuestsWin()`: a still-hidden ambusher does not hold
  `allEnemiesCleared` (Clear quests and the win-time dungeon clear).
- **Merge watch (stock, unchanged):** `CharacterSprite.moveBy()` wakes a hidden sprite `if (animations.containsKey(
  AnimationTypes.Wake))`, which is ALWAYS true because `load()` puts every type into the map. Every hidden placement
  without Wake frames depends on that. If upstream ever makes it test for real frames, those ambushers (26 of the
  plane's 95 authored, plus every re-themed one without Wake art) would never wake again - they must appear instead.

### Round 300 part 2: the new terrain on the player's land

- No engine change: `player.json` / `green.json` and the renamed sheet; `dev-tools/validate_plane_data.py` knows the
  new data fields.

### Round 300: a 2x terrain renderer

- **`data/ConfigData.java`** - `terrainScale` (default 1).
- **`world/World.java`** - `getTerrainTileSize()`; the biome, road and barrier `BiomeTexture`s, the tile canvas, the
  off-map tile and the fog tile use it; draw-time overlay patches (`overlayAt()`, `getOverlayNoise()`, drawn in
  `generateBiomeSprite()`).
- **`world/BiomeTexture.java`** - cuts pieces from `atTileSize()` (a region enlarged to the texture's tile size,
  nearest; size-less entries read as 48 x 64); loads `BiomeData.overlays` regions after everything a save can index.
- **`data/BiomeData.java`** - `overlays`.
- **`stage/WorldBackground.java`** - `texelSize`; chunks composed on one pixmap and uploaded once, drawn at world size,
  patched at texel coordinates; at most 32 chunk textures kept (least recently shown released).

### Round 299: boss lairs clear, come back, and pay once

- **`util/DungeonRotation.java`** - `lairStaysReason()` / `isVanishingLair()`, `onLairBossDefeated()`, `onLairExit()`,
  `returnClearedLairs()` (from `processDaysPassed()`), `restock()` (called from `activateFromReserve()`, the
  force-spawn in `onQuestTargetBound()` and the lair return); `onDungeonDefeat()`'s stays reason for a lair.
- **`util/PlaceRewards.java`** (new, mod-owned) - once-per-place +Life and signature items, the return-visit cut,
  `noteEarlierDefeat()`.
- **`stage/MapStage.java`** - `getReward()` filters the payout and records a lair boss down; `applyDungeonExitRules()`
  calls `onLairExit()` (names what is left, skips still-hidden ambushers); the map load calls `noteEarlierDefeat()`
  for a deleted enemy; an emptied pickup shows no reward screen; `takeAllLoot()`.
- **`character/RewardSprite.java`** - `PlaceRewards.filterPickup()` inside the one-time fill.
- **`world/World.java`** - `lairClearCount`, `lairBossDownDay`, `oncePaidRewards` (saved, loaded with containsKey
  guards, cleared for a new world).
- **`world/WorldSave.java`** - `getPointOfInterestChangesTree()`.
- **`pointofintrest/PointOfInterestChanges.java`** - `getDeletedObjectCount()`.
- **`data/TuningData.java`** - `lairReturnRewardFactor`, `lairReturnItemChance` (plane `settings.json` too).
- **`stage/ConsoleCommandInterpreter.java`** - `take loot all`.

### Round 298: dungeon entrances, part 2

- Plane data only: `maps/tileset/dungeon_entrances.atlas` + `.png` rebuilt (the 16 at the new tower scale, plus
  Graveyard_A-D and Factory_A-C split from common `buildings.atlas`); `world/points_of_interest.json` re-points 61
  dungeon entries. No code change.

### Round 297: dungeon entrances

- Plane data only: `maps/tileset/dungeon_entrances.atlas` + `.png` (new); `world/points_of_interest.json` points 14
  dungeon entries at it. No code change.

### Round 296: every capture flips 10 tiles

- **`forge-gui-mobile/src/forge/adventure/util/TerritoryControl.java`** — `captureFlipRadius()` takes no arguments
  and returns RECOLOR_RADIUS; onMageArrived() uses it without reading the old radius.
- **`forge-gui-mobile/src/forge/adventure/util/TownRestoration.java`** — the player capture likewise.
- **`forge-gui-mobile/src/forge/adventure/world/BarrierMountains.java`** (new) — the barrier's mountains from
  `world/structures/barrier_mountains.png` at 48 px per tile: pieces cut from the sheet, packed from the seed,
  drawn per fog tile.
- **`forge-gui-mobile/src/forge/adventure/stage/WorldBackground.java`** — draw() calls BarrierMountains.draw() after
  the terrain chunks. **Merge note:** keep that call after the chunk loop if upstream touches draw().
- **`forge-gui-mobile/src/forge/adventure/world/World.java`** — `getSeed()`; generateBiomeSprite() and
  drawMinimapTile() draw a barrier tile as ground (darkened inside the range) / the art's colour when the sheet is
  present, the round-294 autotile otherwise.

### Round 295: the colors on a regular pentagon

- Plane data only: `world/biomes/{white,blue,black,red,green}.json` startPointX/Y on a circle of 0.30 at the
  pentagon's angles; `world/points_of_interest.json` the five castles' offsetX/offsetY radial (0.1 outward) and
  radiusFactor 0. No code change.

### Round 294: the barrier; AI capitals grow

- **`forge-gui-mobile/src/forge/adventure/world/World.java`** — the barrier: `barrierMap`/`barrierTileCount`/
  `barrierVersion` (saved as a bitset, key `barrierMap`); `computeBarrier()` after the biome claims,
  `stampBarrier()` after Pass B; placement check `barrierNearPlace()` (also in `addPointOfInterestNear()`); road
  filters via `roadLineCrossesBarrier()` in the nearest-neighbor, rescue, star and path-clearing loops and in
  `buildRoad()`; `claimWastelandRing()`/`repaintBiomeAroundTown()` skip barrier tiles; `clearObstacles()`/
  `clearTerrain()` never clear them; `generateBiomeSprite()` and `drawMinimapTile()` draw them from
  `barrier_structures.atlas` (`loadBarrierTextures()` in loadWorldData). **Merge note:** upstream's
  generateBiomeSprite() neighbor test gained `&& !isBarrierTile(...)` - keep it.
- **`forge-gui-mobile/src/forge/adventure/util/BarrierPaths.java`** (new) — walking distances around the barrier for
  target selection.
- **`forge-gui-mobile/src/forge/adventure/stage/WorldStage.java`** — `setDownOffBarrier()` at the top of onActing().
- **`forge-gui-mobile/src/forge/adventure/util/TerritoryControl.java`** — dispatch() ranks by `reach`
  (BarrierPaths when the world has a barrier), `logWalkRanking()`; connectCapturedTownByRoad() drops barrier-crossing
  edges; `captureFlipRadius()`; capitals' `holdsRing` in the town loop.
- **`forge-gui-mobile/src/forge/adventure/util/TownRestoration.java`** — the player capture uses `captureFlipRadius()`.
- **`forge-gui-mobile/src/forge/adventure/data/TuningData.java`** — `worldBarrierMarginTiles = 8`.
- Plane data: `world/structures/barrier_structures.atlas` + `.png` (new), settings.json `worldBarrierMarginTiles`.

### Round 293: town territory anchored on the town's center

- **`forge-gui-mobile/src/forge/adventure/util/TerritoryControl.java`** — the town growth ring, the Capitol's ring and
  the town/Capitol pull sources use `PointOfInterest.getCenter()`; the AI castles keep `getPosition()` (world-gen
  anchors their circles there). New `recenterTownTerritories()`, the one-time save repair, called at the top of
  `processTerritoryExpansion()`. `[TFR-TownGrowth]` with `TOWN_GROWTH_BLOCK_REPORTED`.
- **`forge-gui-mobile/src/forge/adventure/world/World.java`** — `townTerritoryAnchor` (saved key
  `townTerritoryAnchor`, `TOWN_TERRITORY_ANCHOR = 1`, reset in generateNew), `townTerritoriesNeedRecenter()`,
  `markTownTerritoriesRecentered()`, `isTerritoryPatternReady()`; `prewarmTerritoryControlCaches()` includes "player".
- **`forge-gui-mobile/src/forge/adventure/util/TownRestoration.java`** — the player capture and restoration reveals
  use `getCenter()`.

### Round 292: map labels, the inventory description, overworld zoom

- **`forge-gui-mobile/src/forge/adventure/scene/MapViewScene.java`** — zoomIn()/zoomOut() no longer transform the
  labels and dots; everything on the map is re-laid from WORLD anchors (`layoutPins()`, `layoutMarkers()`,
  `layoutDetails()`, `layoutAttacks()`). `resolveLabelOverlaps()` is deleted. Quest/bookmark labels are packed before
  placement and tracked in `pins`/`pinAnchors`/`pinAbove`; the bookmark star is a badge above its place. Overlay
  labels go through ONE placement function, `placeDetail()`, at build time and on every zoom step (with the
  "closer to another place" rule, `places` rebuilt on enter()). **Merge note:** upstream's zoom loop moved every
  TypingLabel by the view-centre formula - if a daily touches zoomIn/zoomOut, keep ours.
- **`forge-gui-mobile/src/forge/adventure/scene/InventoryScene.java`** — `setDescription()` replaces the three
  `itemDescription.setText()` calls and re-wraps at the scroll pane's width (TextraLabel 0.8.2 never re-wraps on
  setText()/setSize()); the pane has horizontal scrolling disabled.
- **`forge-gui-mobile/src/forge/adventure/stage/GameStage.java`** — `maximumScrollDistance` 1.5 -> 2.0, the most the
  3x3 chunk loader covers; see the comment before raising it.

### World generation & the overworld map
- **`forge-gui-mobile/src/forge/adventure/stage/MapStage.java`** — round 280 added one call,
  `onRewardTaken(RS.getId())`, immediately before stock's `RS.remove(); actors.removeValue(RS, true);
  changes.deleteObject(RS.getId());` in the `RewardSprite` branch of the player-collision loop. Upstream conflict
  note: if the daily rewrites that branch, the call has to stay BEFORE the removal, since it matches guards by the
  reward's object id.
- **`forge-gui-mobile/src/forge/adventure/character/EnemySprite.java`** — round 279 added `guardPost` and a
  return-to-post branch inside `getTargetVector()`, between the pursuit/flee blocks and the stock
  `movementBehaviors` deque. Stock's own behaviour is untouched when `guardPost` is null, which is every enemy
  except a booster's guard. Upstream conflict note: the insertion point is the line right before
  `if (movementBehaviors.peek() != null)`; if the daily rewrites that method, re-add the branch in the same
  position, since being ahead of the deque is the entire point (a patrol must not walk a guard off its post).
- **`forge-gui-mobile/src/forge/adventure/stage/MapStage.java`** — round 283 changed NOTHING here, and round
  286f established there was nothing to change: **the capital-W hazard described below is RETRACTED.** The
  round-283 grep matched `name="Waypoints"` anywhere in the .tmx, and all 51 hits were
  `<objectgroup name="Waypoints">` - a Tiled LAYER name - not `<property name="Waypoints">`, of which there are
  zero in this plane and zero in `common/`. `waypoint_routes_qa.py`'s own CASE check reports 0 and always did.
  The paragraph below is kept as written so the error is legible rather than quietly deleted. The enemy loader reads its patrol with `prop.get("waypoints")`, and libGDX's `MapProperties` is
  case-sensitive, so the 22 objects in this plane (and 29 in `common/`) authored as **`Waypoints`** are silently
  ignored — 51 enemies that have never walked a step of their route, all in story maps. Adding a
  `prop.get("Waypoints")` fallback is two lines and is **the wrong move today**: routes that never ran were never
  tested, and `dev-tools/waypoint_routes_qa.py` shows `templeofchandra`'s Magma Elemental route alone carrying
  ~23 legs that are blocked or outside the playable area. The typo is currently the only thing keeping those
  routes dormant. Repair the routes, THEN flip the case, then play the story maps — in that order.
- **`forge-gui-mobile/src/forge/adventure/util/MapDialog.java`** — round 279 added a watchdog beside the existing
  `TypingAdapter.end()` listener that reveals the option buttons if the typing animation never ends. Stock relies
  on that callback alone, which makes a stalled `TypingLabel` an unrecoverable softlock; the watchdog is additive
  and does nothing on the normal path. Round 281 also **overrides `TypingListener.onChar(long)`** (calling
  `super`) purely to count typed characters — the only supported way to watch typing progress, since
  `TypingLabel.glyphCharIndex` is private with no accessor. Upstream conflict notes: the watchdog reads
  `TextraButton.getStage()` to tell a live option from one belonging to a superseded `loadDialog()` call, so it
  must stay AFTER the buttons are added; and it depends on no dialog text using a `{WAIT}` or speed token, which
  is true of all seven shipped planes — if a future plane adds one, the 2-second stall signal needs a longer
  window or an `isPaused()` guard.
- **`forge-gui-mobile/src/forge/adventure/world/World.java`** — round 272 replaced the THIRD copy of stock's
  minimap-tile drawing rule. `generateNew()`'s own "draw mini map" loop (stock, ~34 lines decoding every tile
  against `highestBiome()`) is now a two-line call to the mod's `drawMinimapTile()`, which is also what
  `redrawMinimapTile()` and `rebakeMinimapAfterTerritoryControl()` call — one rule, so the three cannot drift
  again (they had, and that was the reported minimap specks). The stock loop's behaviour is preserved for every
  tile whose terrain value is in its owner's index space; it changes only for a tile carrying the wasteland's bit
  under a colour's, which stock never had a concept of. Upstream conflict note: if the daily moves that loop, take
  upstream's frame and keep the `drawMinimapTile(pix, x, y)` body.
- **`forge-gui-mobile/src/forge/adventure/world/World.java`** — the single most-touched file.
  Added: `repaintBiomeAroundTown()` (live terrain recolor, #7), fog-of-war state/rendering
  (`explored`/`fogOfWarPixmap`/`isCurrentlyVisible`, #3), day/night clock (`dayProgress`/
  `dayCount`/`advanceTime()`, #6), per-color attack countdown (`colorNextAttackDay`, #7). **Also a
  bug fix, not a feature**: the async structure-generation task now always marks itself done even
  on failure, so a crash there can't hang world-gen forever (previously could, regardless of cause
  - see the "world-gen hang" entry in `MOD_CHANGELOG.md`). Territory Control's current approach
  (#7, generate normally then sweep - see `MOD_CHANGELOG.md`'s "world-gen approach redesigned")
  added `neutralizeTerritoryOutsideRadius()` (inverse of `repaintBiomeAroundTown()`),
  `isTerritoryControlEnabled()`, and `redrawAllPoiMarkers()` (fixes the sweep clipping nearby POI
  minimap icons), plus one call near the end of `generateNew()` into
  `TerritoryControl.neutralizeAfterGeneration()`. Territory Expansion (#7, same feature, later same
  day) added `claimWastelandRing()` (daily incremental version of `neutralizeTerritoryOutsideRadius
  ()` - claims an annulus of currently-wasteland tiles for a color instead of a one-time full
  sweep), gave `regenerateDoodadsInRadius()` an `innerRadiusTiles` parameter so a ring-only claim
  doesn't re-randomize the whole already-claimed interior, and added persisted per-color state
  `colorTerritoryRadius` (same save/load pattern as `colorNextAttackDay`). Terrain Switch-Out (#7,
  same feature, later same day - see `MOD_CHANGELOG.md`) added the structure-translation machinery
  (`translateStructure()`, `buildStructureSwapTable()`/`getStructureSwapTable()`, `pickReplacement()`,
  `candidatesByName()`/`candidatesForCategory()`, `STRUCTURE_CATEGORY`, `structureSwapCache`) that
  all 3 repaint methods now call instead of zeroing `terrainMap` outright - reskins a repainted
  tile's existing mountain/rock/tree/water structure to the new biome's closest equivalent instead
  of deleting it. Territory Control playtest round 7 (#7, same day) gave `claimWastelandRing()` a
  `List<Vector2> otherAnchors` parameter and switched its claim condition from "am I within my own
  radius" to a Voronoi-style "is my anchor the nearest of all colors' castles and the player's
  Spawn" check - Spawn is now baked into the method as a permanent rival anchor, replacing the
  removed `SPAWN_PROTECTION_RADIUS_TILES` constant/hard-block entirely. Also changed all 3 repaint
  methods to carry a road tile's existing road bit forward into a repaint instead of skipping the
  tile outright (fixes a border that traced roads specifically). Territory Control's placement (#7,
  redesigned 2026-08-06, current approach - see `MOD_CHANGELOG.md` for the two earlier approaches
  this replaced, both fully removed, not left behind as dead code) splits `generateNew()`'s per-tile
  placement loop into Pass A (claim only - `biomeMap` bit-setting, unchanged from the original
  single-pass logic) and Pass B (terrain/structure computation, moved to run after POI placement so
  every AI color's real castle position is already known, no prediction involved). Pass B computes
  each AI color's real content within `TerritoryControl.CASTLE_KEEP_RADIUS_TILES` of its real castle
  and colorless's own content everywhere else in that color's claim, via a per-color clone of
  colorless's `structures[]` built at that color's own scale (`cloneStructures()`, reused from the
  prior approach - still needed, still avoids a `structureDataMap` identity collision if colorless's
  own objects were shared directly). `neutralizeTerritoryOutsideRadius()` lost its reskinning half
  (the `translateStructure()` call and `terrainMap` rewrite) - it now only flips `biomeMap`'s
  ownership bit and repaints the minimap/fog-of-war outside the radius, since Pass B already
  computed correct content the first time. `TerritoryControl.findCastle()`/`.COLORS`/
  `.CASTLE_KEEP_RADIUS_TILES` made `public` so `World.java` calls/reads them directly instead of
  duplicating the same lookup/constants (a duplicated radius specifically would risk Pass B and the
  post-generation ownership pass disagreeing about the boundary - a real rendering bug, not just a
  style mismatch, since rendering interprets `terrainMap`'s index using whichever biome `biomeMap`'s
  bit currently names). Two follow-up fixes same day: `rebakeMinimapAfterTerritoryControl()` (full
  minimap re-derive from final `biomeMap`/`terrainMap` state, called once after the neutralize
  sweep) and a `redrawAllPoiMarkers()` call added to the end of `repaintBiomeAroundTown()` (a live
  town-capture repaint used to leave that town's own minimap marker painted over - the one-time
  world-gen sweep already called this, live captures never had). Extended Pass B's approach to daily
  territory expansion (#7, same day - `claimWastelandRing()` still used the old
  `translateStructure()` reskin, the same density ceiling Pass B was built to eliminate for the
  initial circle, just never extended past it): added three lazily-built, persistent caches
  (`nativeStructurePatternCache`/`getOrBuildNativePattern()`, `territoryNoise`/`getTerritoryNoise()`,
  `colorlessRedirectStructureCache`/`getOrBuildColorlessRedirectStructures()`) standing in for
  `generateNew()`'s own `structureDataMap`/`noise`/redirect-structures map, all three of which are
  local variables unreachable from a method called repeatedly during actual gameplay (and never
  populated at all for a game loaded from a save, since loading skips `generateNew()` entirely).
  Pass B's own inline redirect-structures precompute was replaced with a call to the new shared
  helper, so the initial circle and later expansion read from the same cache instead of two
  independently-built copies that could drift apart. **Same-round regression fix**: that redirect-
  structures build moved from a plain synchronous call to a background `CompletableFuture.runAsync()`
  one (`getColorlessRedirectStructuresIfReady()`, non-blocking - returns `null` if not built yet
  instead of waiting), after the synchronous version caused a real freeze calling it from
  `claimWastelandRing()` mid-gameplay (see `MOD_CHANGELOG.md`). `buildColorlessRedirectStructuresBlocking()`
  keeps the old synchronous behavior for Pass B, where it's still safe. `nativeStructurePatternCache`/
  `colorlessRedirectStructureCache` changed from `HashMap` to `ConcurrentHashMap` accordingly (now
  touched by concurrent background builds, one potential per color). New public
  `World.prewarmTerritoryControlCaches()`, called once from `WorldSave.load()` right after a save
  finishes loading, to give those background builds a head start before gameplay could trigger them.
  **Same-round bug fix, pre-existing, not caused by this week's work**: `regenerateDoodadsInRadius()`
  gained a `Set<Long> claimedTiles` overload (plus a small `packTile(x,y)` helper) - it used to
  re-derive "which tiles does this color own" using only the geometric annulus, silently ignoring
  the nearest-anchor (Voronoi) check `claimWastelandRing()`'s own ground-ownership loop applies, so a
  tile geometrically in range but actually closer to a rival got that color's doodads placed on it
  (and had a rival's legitimate doodads incorrectly removed) even though ground ownership correctly
  stayed with the rival. `claimWastelandRing()` now collects its own loop's actual claimed-tile set
  and passes it straight through, so there's one definition of ownership, not two that can disagree.
  `repaintBiomeAroundTown()` (the only other caller) is unaffected - a 4-argument overload preserves
  its old geometric-only behavior by forwarding `null`. **Same-round bug fix**: `generateNew()`
  never reset `dayCount`/`dayProgress`/`colorNextAttackDay`/`colorTerritoryRadius` - only `load()`
  did. Since `WorldSave.currentSave` (and its `World`) is a singleton constructed once per app run,
  starting a new game without restarting the app reused the same object with all four still carrying
  over from the previous session (confirmed: a fresh game started on day 31, matching where the
  prior save had left off). Now explicitly reset alongside the existing cache-clearing block at the
  top of `generateNew()`. **Same-round follow-up (next round)**: `claimWastelandRing()`'s single
  `otherAnchors` rival list split into two - `otherAnchors` (other AI castles + Spawn, unchanged,
  still unbounded) and a new `boundedRivalAnchors` parameter (player-owned captured towns, each
  capped to `TerritoryControl.CASTLE_KEEP_RADIUS_TILES` instead of an unbounded Voronoi cell, per
  user decision after an unbounded town's cell was confirmed to grow into a large, fully-enclosed
  hole once a color's own circle passed it on every side). Internally, each rival tile now carries
  `{x, y, capRadiusSq}` (`-1` = unbounded). **Caught and fixed immediately (same round)**: that cap
  used `CASTLE_KEEP_RADIUS_TILES` (20) at first, which didn't match the radius
  `repaintBiomeAroundTown()` actually repaints on capture (`TerritoryControl.RECOLOR_RADIUS`, 10) -
  changed to derive from `RECOLOR_RADIUS` instead, so protection never exceeds what's visibly
  recolored. Minimap-detail + blue-border round (2026-08-08, from the other machine - entry added
  retroactively by the cross-machine review, the round itself missed the ledger): new private
  `redrawMinimapTile(x, rawY[, decodeBiome])` (per-tile version of the full minimap bake, sits right
  next to the stock bake code - upstream-collision-prone) replacing the flat index-0 stamp in all 3
  live repaint paths; `claimWastelandRing()`'s ownership write changed from single-bit to
  `existingRoadBit | colorlessBit | colorBit` (keeping waste underneath the color is the actual
  blue-border fix - restores the neighbor-bit symmetry `generateBiomeSprite()`'s base-layer
  promotion logic needs, so ocean stops getting promoted at claim edges); `claimWastelandRing()`
  also now calls `redrawAllPoiMarkers()` after a claiming ring. The review also fixed a decode bug
  in that round's own fix: an expansion-claimed tile's `terrainMap` is written in colorless index
  space, so `redrawMinimapTile()` gained the optional `decodeBiome` parameter to resolve the
  structure portion against colorless's tables instead of the claiming color's differently-sized
  ones (which drew wrong-or-no structure pixels - the flat-minimap symptom persisting). Blocky-creep
  fix (same day): both `claimWastelandRing()` and `repaintBiomeAroundTown()` now fire their
  `onTileRepainted` chunk-patch callbacks AFTER their loops complete (claimed tiles + 1-tile border,
  deduped) instead of per tile mid-loop - a mid-loop patch blended each tile against
  not-yet-processed neighbors and never revisited it, leaving claims a grid of stale hard-edged
  squares until the player walked over them. Five-request round (same day): new persisted
  `townTerritoryRadius` map (per-captured-town territory radius, save/load/generateNew-reset like
  `colorTerritoryRadius`); `claimWastelandRing()`'s `boundedRivalAnchors` retyped to
  `List<Pair<Vector2,Integer>>` (per-anchor protection cap = that town's current radius); new
  fog-of-war Revealed-areas support - `playerTownVisionAreas` cache + public
  `rebuildPlayerTownVision()`, and `isCurrentlyVisible()` now also returns true inside any
  player-owned town's current territory radius (new `TownRestoration` import). Same-round
  verification fixes: `claimWastelandRing()` returns its claimed-tile count (callers revert a
  town's radius on zero-ground rings), skips the Spawn rival for the player's own claims, and
  accepts "player" as a claiming color (redirect pattern built at COLORLESS's extent - see
  `isClaimingColor()`). Blue-border completion: `repaintBiomeAroundTown()` keeps the waste bit
  underneath a "player"-over-former-waste repaint (dual-bit, same mechanism as
  `claimWastelandRing()`'s fix - player's tables are exact colorless clones so the kept layer
  decodes coherently; AI captures deliberately stay single-bit). Resource spawns (new feature):
  persisted `resourceSpawns` list + `resourceSpawnsSeeded` flag, save/load/generateNew-reset like
  the Territory Control maps, logic in the new `ResourceSpawns` util class. Dungeon rotation (#15):
  three more persisted maps (`poiDespawnDay`/`poiRespawnDay`/`poiFailedAttempts`, keyed by POI id),
  `redrawAllPoiMarkers()` now skips inactive POIs, and a new public `refreshWorldMapMarkers()`
  (ground rebake + marker redraw) so a runtime POI hide/show can repaint its baked minimap icon
  away. Playtest-fix round: `updateFogOfWarPixmap()` paints solid black for UNEXPLORED tiles
  (it unconditionally painted the hazed "discovered" look, which leaked AI territory onto a fresh
  fog-of-war minimap via Territory Control's per-tile calls); the POI placement loop multiplies
  rotatable dungeon/cave counts by `DungeonRotation.POOL_MULTIPLIER` (pool rotation, new worlds
  only) and calls `DungeonRotation.initializeNewWorld()` right after placement; new persisted
  `poiActiveTarget` int and `questAcceptedDay` map (side-quest timers, kept off AdventureQuestData
  for serialization compat). Capture-roads round (2026-08-09): new public
  `buildRoad(List<PointOfInterest> waypoints, onTileRepainted)` - runtime version of
  `generateNew()`'s town-road pass (same Bresenham/`roadBit`/`terrainMap=0` treatment AND its
  `[x][height - y]` raw index convention, so runtime roads line up with the generated network),
  skips already-road tiles, updates minimap + fog pixmap per changed tile, chunk-patches changed
  tiles + a 2-tile blend ring; called from `TerritoryControl.connectCapturedTownByRoad()`.
  FoW discovery-flash round (2026-08-10): new time-limited "temporarily revealed" tier on top of
  the existing 3 (`temporaryRevealTimers`/`temporarilyReveal()`/`isTemporarilyRevealed()`/
  `tickTemporaryReveals()`), checked from `isCurrentlyVisible()` alongside the live vision circle
  and the persistent tier - a newly-discovered tile flashes fully bright for a few seconds before
  settling into its ordinary tier, instead of jumping straight there (#3).
  Progressive Set Unlocks round (2026-08-12, #4): new persisted `colorEditionShards`
  (`Map<String, List<String>>`, same save/load/NG+-reset pattern as `colorTerritoryRadius`) and
  `isEditionProgressionEnabled()`. `EditionProgression.seedColorShards(this)` called once near the
  end of `generateNew()` (after the Territory Control sweep, gated behind the new flag).
- **`forge-gui-mobile/src/forge/adventure/pointofintrest/PointOfInterest.java`** — Dungeon
  rotation (#15): `getActive()` now honors the persisted `active` field (previously write-only -
  saved/loaded but never consulted; no data entry ships `active:false`, verified, so stock behavior
  is unchanged), plus a `setActive(boolean)` setter. This is the whole despawn/respawn mechanism -
  sprite draw, entry collision, and quest target selection all already consult `getActive()`.
- **`forge-gui-mobile/src/forge/adventure/world/BiomeStructure.java`** — **bug fix**: guards
  against a wave-function-collapse chunk smaller than the pattern size (`N`), which used to throw
  `ArrayIndexOutOfBoundsException`; also fixed a pre-existing typo (`my < targetWidth` should've
  been `targetHeight`, harmless until now but wrong regardless).
- **`forge-gui-mobile/src/forge/adventure/world/WorldSave.java`** — added
  `getAllPointOfInterestChanges()`, a small accessor so a global per-day sweep (Economy Buildings,
  #10) can iterate every town's state without knowing ids in advance. Also added one call,
  `currentSave.world.prewarmTerritoryControlCaches()`, right after a successful `world.load()` inside
  `WorldSave.load()` (#7, freeze-regression fix - see `World.java`'s own entry above). **Same-round
  bug fix (next round)**: `WorldStage`/`WorldBackground` are long-lived singletons for the whole app
  session, and a chunk's decoration Actor list is only ever built once and cached (see
  `WorldBackground.reloadChunkObjects()`'s own pre-existing comment) - a plain load never invalidated
  any of that, so loading an earlier save mid-session while standing at the same spot could still show
  doodads left over from a later, abandoned session (confirmed, reported bug). Fixed by looping over
  every chunk coordinate right after a load succeeds and calling the existing (already safe/no-op for
  an unloaded chunk) `WorldStage.reloadBackgroundChunkObjects(cx, cy)` for each. Also added
  `peekPointOfInterestChanges(String id)` (2026-08-08, from the other machine - entry added
  retroactively by the cross-machine review): a read-only lookup returning null when a POI has no
  recorded changes, unlike the get-or-create accessor above - Territory Control's daily sweep and the
  World Standings town count query every POI on the map, and pure reads materializing an empty
  `PointOfInterestChanges` per scanned POI was permanently growing the save file. Five-request round:
  `load()` now calls `world.rebuildPlayerTownVision()` right after `pointOfInterestChanges` loads -
  the fog-of-war Revealed-areas cache reads town-ownership flags from it, so `World.load()` alone
  runs too early (see its own comment). Six-report round (2026-08-08 evening, duplicate-town-names
  root cause): the "Can not place POI ...Rerunning" placement-restart block now calls
  `resetTownNamePool()` on every biome - each discarded pass consumed town names it never kept, so
  enough reruns (frequent since pool rotation's 5x density) drained the pool dry and every later
  town fell back to its template's generic name. `load()` also calls
  `TownRestoration.migrateGenericTownNames(this)` to repair saves generated while the bug was
  live (inert on stock planes via the `townReconstructionEnabled` gate). Pentagon-stall round
  (2026-08-08 late): `claimWastelandRing()`'s Spawn rival anchor is now BOUNDED
  (`TerritoryControl.SPAWN_PROTECTION_RADIUS_TILES` cap) - unbounded, Spawn at map center
  (playerStartPos 0.5/0.5) out-Voronoi'd every castle for the entire central wasteland, so AI
  expansion visibly stalled along the castle-vs-Spawn bisector polygon (the user's "perfect
  upside down pentagon"). POI placement: each biome's template list is placement-priority sorted
  (essentials -> towns -> bulk, `poiPlacementPriority()`/`isEssentialPoi()`), and the attempt
  loop no longer SILENTLY drops a POI whose 500 attempts all failed the out-of-bounds/wrong-biome
  check (that path never reached the counter==499 rerun; a world shipped missing White's Capital
  and the Emrakul castle) - an essential drop reruns placement (10-rerun budget guards against an
  impossible-layout hang), a non-essential drop at least logs. New public
  `addPointOfInterestNear()` (places + registers a brand-new POI at a free tile near a position,
  with minimap repaint) for `TerritoryControl.ensureCapital()`'s no-town-to-promote fallback.
  Night round (2026-08-08): `claimWastelandRing()` redesigned to the weighted-pull contested
  model - signature now takes `Map<String, List<float[]>> allPullSources` (built by
  `TerritoryControl.buildPullSources()`) instead of otherAnchors/boundedRivalAnchors; owned
  tiles are contested (strictly stronger pull takes over, both sides compute identical pulls so
  ownership converges), castle keeps + every town's inner half-radius are hard floors, and
  Spawn projects nothing at all anymore (its leftover central bubble was the user-reported
  unclaimed circle). `load()` additionally calls `TerritoryControl.repairMissingCapitals()`.
  Capitol-polish round (2026-08-09): `load()` calls `TownRestoration.repairCapitolState()` and
  `TownRestoration.updateTownLifeBonus(false)` right after `rebuildPlayerTownVision()` - both
  read pointOfInterestChanges flags, so they share its both-halves-loaded requirement; both
  idempotent and inert without the mod plane's config flags. Outlook round (2026-08-09, same
  day): `rebuildPlayerTownVision()` doubles a town's cached vision radius if
  `EconomyBuildings.OUTLOOK` is registered there - vision only, `townTerritoryRadius` (ownership/
  expansion) itself is untouched, so a town can see twice as far without claiming twice as much
  ground. FoW-repair round (2026-08-09 playtest): the Revealed-tier model redesigned - new
  `getTownVisionRadiusTiles()` (Capitol capped at its keep radius, NOT the huge mirrored
  territory radius that collapsed fog to 2 states; Outlook x2 town / x3 Capitol),
  `isPersistentlyRevealed()` (owned-ground player-biome-bit check + town circles, split from
  `isCurrentlyVisible()` so the minimap can use it), lazily-cached `playerBiomeBit()`;
  `updateFogOfWarPixmap()` gained the third full-brightness tier for persistently-Revealed
  tiles; `refreshWorldMapMarkers()` ends with `rebuildFogOfWarPixmap()` (the fog overlay holds
  tile COPIES - markers redrawn only into biomeImage never reached it, the missing-Capitol-icon
  bug); new `refreshFogInRadius()` (re-tier fog + re-bake ground for a radius whose Revealed
  state changed without any explored[][] change - Outlook build/destroy). `WorldSave.load()`
  re-derives the fog overlay once after the vision cache is real (World.load()'s own rebuild
  runs before pointOfInterestChanges loads).
- **`forge-gui-mobile/src/forge/adventure/data/BiomeData.java`** — bug fix in
  `getEnemy()`'s weighted-random selection: a biome whose only matching enemies all have 0 spawn
  weight used to always pick the same one deterministically instead of randomly (found via the
  `player` placeholder biome, #7, but a general engine bug, not player-biome-specific).
  **Second bug fix (2026-08-08, duplicate-town-names report)**: `getNewTownName()` now reloads the
  full `town_names_<biome>.txt` list when the pool runs dry instead of returning null (which
  silently baked the POI template's generic name - "Waste Town Generic" - into every remaining
  town); added `resetTownNamePool()` for World-gen's placement-restart path (see `World.java`).
- **`forge-gui-mobile/src/forge/adventure/data/BiomeStructureData.java`** — **bug fix**: the
  `BiomeStructureData(BiomeStructureData)` copy constructor copied every field except `N` (WFC
  pattern size), silently reverting a clone to the class default (`3`) instead of the source's real
  value. Found via the generate-as-wasteland redesign's `World.cloneStructures()` (#7, 2026-08-06 -
  see `MOD_CHANGELOG.md`), the first real caller of this constructor, so fixing it carried no risk
  to any existing behavior.
- **`forge-gui-mobile/src/forge/adventure/stage/WorldBackground.java`** — added chunk-reload/tile-
  patch hooks (`onTileRevealed`, `reloadChunkObjects`) so a live terrain repaint (#7) or fog
  reveal (#3) shows up immediately instead of only on map reload. FoW discovery-flash round
  (2026-08-10): the POI-discovery `revealArea()` call now flags each newly-revealed tile via
  `World.temporarilyReveal()` in its callback, and `draw()` calls the new
  `World.tickTemporaryReveals()` once per frame to decay/repaint expired flashes (#3). Playtest
  round (2026-08-11, three bugs in the same loop): skips POIs with `getActive() == false`
  (Dungeon Rotation's reserve pool - was lifting fog around empty reserve slots, #15); split
  `DISCOVERY_REVEAL_RADIUS` into a town/capital/castle tier (unchanged, 11) and a smaller
  dungeon/cave/sideboss tier (6, ~50%); centers the vision-radius proximity check and the reveal
  burst on the POI's bounding-rectangle CENTER instead of its raw top-left position - a large
  town/capital sprite's top-left corner could sit many tiles from where the player can actually
  stand, silently making the discovery trigger far harder to reach for big POIs than small ones
  (explains "dungeons lift fog, towns don't"). **Playtest round 2, same day: center-distance
  itself was still inconsistent** ("have to approach the town from just the exact angle... maybe
  create a radius around the town to trigger" - user's own diagnosis, correct). A large sprite's
  center can be several tiles from an edge the player is standing right next to, so the effective
  trigger radius varied by approach angle and footprint size. Replaced with proper closest-point-
  on-rectangle distance (clamp the player's world position into the POI's bounds, then measure
  from there) - 0 distance anywhere inside/touching the footprint, true edge distance outside it,
  identical to the old math for a 1-tile POI. The reveal-burst CENTER is still the rectangle
  center (unchanged) - only the trigger gate's distance metric changed.
- **`forge-gui-mobile/src/forge/adventure/stage/MapSprite.java`** — overworld POI icons (towns/
  castles) now hide until the tile under their *center* has been explored (fog of war, #3) -
  previously checked the sprite's bottom-left corner, which could leave multi-tile buildings'
  icons permanently hidden even while standing at the entrance.
- **`forge-gui-mobile/src/forge/adventure/stage/PointOfInterestMapSprite.java`** — draws the
  broken-town overlay (#2) when applicable; also a bug fix - used to cache a POI's sprite once at
  construction (a `final` field), so Territory Control's `transformInto()` (#7, a POI becoming a
  different town) couldn't ever update the rendered icon. Now reads the sprite fresh each frame.
  Guard indicator (#22, from the other machine's 2026-08-11 round, undocumented here until now):
  `drawGuardIndicator()` draws a small tier icon in the sprite's corner for a hired guard.
  **Playtest round 2 fix, same day:** it only ever drew the single strongest guard's icon, even at
  the Capitol (which allows 2 hired guards) - user report: "only 1 icon appeared... will need up
  to two icons." Now loops every hired guard and draws one icon per, offset left-to-right.
  **Round 3, same day:** each icon now draws at a fixed 12x12 (`GUARD_ICON_DRAW_SIZE`) instead of
  the source art's native 8x8 - user: "a little small... let's try 12x12." Draw-time upscale only,
  source crop untouched.
- **`forge-gui-mobile/src/forge/adventure/pointofintrest/PointOfInterest.java`** — added
  `transformInto(PointOfInterestData, Random)` (#7): rebuilds a POI's sprite/rectangle/active-state
  from a *different* data definition in place, used when a captured neutral town becomes a real
  instance of the capturing color's own town. Night round (2026-08-08): new
  `transformInto(..., preserveDisplayName)` overload - the unconditional `displayName = null`
  wipe was why the gen-time sweep and every mage capture reverted uniquely-named towns to their
  template's generic name; the sweep and captures now preserve, capital promotion still resets.
- **`forge-gui-mobile/src/forge/adventure/pointofintrest/PointOfInterestChanges.java`** — added
  persisted per-town fields: `bankBalance`, `economyBuildingObjectIds` (#10). Playtest round
  (2026-08-09): persisted `pinnedShopNames` (objectId -> ShopData name; missing-key-safe load) -
  pins a shop object to a fixed shop identity instead of the per-load random roll, used by the
  Capitol migration to carry the source town's exact shop lineup over. Capitol reserved-slots
  round (2026-08-10): new `removePinnedShopName(objectId)` - lets `TownRestoration.
  repairCapitolState()` strip a stale pin an older migration left on Armory/Booster so those slots
  self-correct back to their tmx-defined shop type on an existing save (#13). Building-level round
  (2026-08-11, #8/#13): persisted `buildingLevels` (objectId -> level, missing = 1) for Arena/
  Armory L1->L2 upgrades. Guard round (same day, #22): persisted `guardTiers`/`guardLastPaidDay`
  parallel lists. Archaeologist round (same day, #24): persisted `archaeologistExpeditionSentDay`
  (plain int, -1 = none active, missing-key-safe load like `bankBalance`) - not objectId-keyed like
  the two fields just above, since there's only ever one Archaeologist per save. Armory Re-roll
  round (2026-08-11, round 7): persisted `shopManualRerollLastDay` (objectId -> day, missing-key-
  safe load) plus `canManuallyRerollShop()`/`manuallyRerollShop()` - a SEPARATE cooldown clock from
  the pre-existing `shopLastRefreshDay`/`getWeeklyShopSeed()` (the automatic weekly reseed), per
  user spec that the manual button's cooldown must not interact with the automatic one's own
  schedule.
- **`forge-gui-mobile/src/forge/adventure/scene/TileMapScene.java`** — `enter()`'s
  `isAutoHealLocation()` block grants a Partner-tier free overheal (#1, from the other machine's
  2026-08-10 round). Playtest round (2026-08-11) fixed a real bug found there: the base
  `Current.player().fullHeal()` a few lines above was unconditional - the reputation check only
  ever gated the Partner BONUS on top of it, never the base heal itself, so life was still fully
  restored entering an Unhappy- or War-tier town (user report: "still getting life restored...
  unhappy/at war with"). Now shares one `repColor`/`playerOwned`/status-derived gate
  (`ColorReputation.isFreeHealBlocked()`, new) with the Partner-bonus check just below it.

### Towns, shops, and buildings (Town Reconstruction / Economy Buildings, #2 & #10)
- **`forge-gui-mobile/src/forge/adventure/character/ShopActor.java`** — heaviest content-logic
  file after World.java: ruin/rebuilt-building icon rendering, special/armory shop dialogs, shop
  overhead-tile hide/restore. Color Reputation (#1) added a third factor to `getPriceModifier()`
  (`colorReputationModifier()` - tier-based card price scaling in a color's towns).
  Capitol-polish round (2026-08-09): new `fixedShop` flag (set by MapStage from the tmx
  property) - a fixed shop repairs via the simple dialog only (never the economy-building
  conversion menu) and draws no overlay icon once rebuilt (its hut art is baked into the map).
  Outlook/Teleporter/Destroy round (2026-08-09, same day): `onPlayerCollide()`'s economy-type
  switch gained OUTLOOK and TELEPORTER cases. Playtest round (same day, user revision): the
  short-lived Enter/Destroy/Leave pre-gate is gone again - every plain shop goes straight into
  RewardScene, which now hosts the Destroy button itself, driven by the new
  `isDestroyable()` (plain/booster in wasteland towns; Armory/fixedShop excluded).
  Teleporter-animation round (2026-08-10): `draw()` intercepts the TELEPORTER economy type before
  the generic building-sprite path, picking `EconomyBuildings.getTeleporterClosedSprite()` or the
  current frame of `getTeleporterActiveAnimation()` (based on `isTeleporterNetworkActive()`) via a
  new per-actor `teleporterAnimTime` clock ticked in `act()`. Archaeologist round (2026-08-11,
  playtest round 2): `onPlayerCollide()`'s economy-type switch gained an ARCHAEOLOGIST case
  (`EconomyBuildings.openArchaeologistDialog()`) - the building moved from a standalone map
  object to a Utility-submenu economy type this same round, so it now flows through this switch
  like Outlook/Teleporter instead of its own dedicated `OnCollide`/MapStage case.
  **Shop Type Re-Roll round (2026-08-11, round 8):** added `setShopData(ShopData)` (a mutator
  alongside the pre-existing `getShopData()` - lets `RewardScene.promptRerollShopType()` swap this
  actor's identity in place after a re-roll instead of tearing down and reconstructing the whole
  actor). `getMapStage()` (pre-existing) is now also called from `RewardScene` for the same
  feature, reachable since it's `public`.
- **`forge-gui-mobile/src/forge/adventure/scene/RewardScene.java`** — already hosted the Destroy
  button (see ShopActor's entry above). Playtest round (2026-08-11): new `armoryRestockNote()`
  appends a small "Restocks weekly" line to the shop header for Armory-type shops
  (`EconomyBuildings.isArmoryShop()`) - user request, since Armory shops restock via the weekly
  reseed instead of the ordinary paid restock button and had no on-screen indication of that.
  **Playtest round 2, same day:** exact wording corrected to "Inventory will refresh weekly" per
  the user's precise request (also independently extended to land shops by the other machine's
  session the same day - see the other `RewardScene.java` entry further down).
- **`forge-gui-mobile/src/forge/adventure/character/OnCollide.java`** — added an optional
  town-restoration-gated constructor overload (Job Board building specifically) - the original
  single-arg constructor is unchanged/still used everywhere else unmodified. Capitol-polish
  round (2026-08-09): a destroyed gated building in the Capitol draws the 32x32 broken-shop art
  (same placement as ShopActor's) instead of the translucent RubbleOverlay; regular towns keep
  the overlay. Playtest round (same day): `withRebuiltIcon(TextureRegion)` builder - drawn
  over-footprint once the gated building is rebuilt in a wasteland-template map (a restored
  Arena/Spellsmith was invisible, no baked art exists there); null (the default) draws nothing.
- **`forge-gui-mobile/src/forge/adventure/character/QuestActor.java`** — same gating pattern as
  `OnCollide.java` for the Job Board's own quest-giver interaction, plus triggers the terrain
  recolor prototype (#7) once a town's restored. Night round (2026-08-08): a RESTORED wasteland
  town's Job Board now opens `TownRestoration.openJobBoardMenu()` before the quest offer - quest
  flow extracted to `showQuestBoard()`, stock towns unchanged. Night round 2: the menu only
  shows while the Capitol upgrade offer is live (`shouldShowJobBoardMenu()`) - once a Capitol
  exists, straight to quests.
- **`forge-gui-mobile/src/forge/adventure/stage/MapStage.java`** — largest diff after World.java:
  shop overhead-tile detection/hide (`findOverheadTiles`/`setShopOverheadTilesHidden`), sign
  visibility live-updates. Capitol-polish round (2026-08-09): the "shop" case reads the new
  `fixedShop` tmx property onto `ShopActor.setFixedShop()`. Playtest round (same day): the
  "inn" case reverted to the ungated single-arg OnCollide (user decision - the Inn always works,
  never rubble); "arena"/"spellsmith" cases attach `withRebuiltIcon()` art; the "shop" case
  honors `PointOfInterestChanges.getPinnedShopName()` over the random roll (roll still executes
  so the shared world RNG advances identically); new `getShopActors()` accessor (the Capitol
  migration snapshots the live rolled shops). **Bug fix, same round**:
  `showDialog()` fully duplicated `GameStage.showDialog()`'s body instead of calling it, which
  meant the 2026-08-08 "stop player movement on dialog open" fix (added only to the base class)
  never ran for any shop/building/quest interaction - every one of those goes through THIS
  override, not the base class. Reduced to `super.showDialog()` + the one line MapStage actually
  adds (`freezeAllEnemyBehaviors = true`), so any future base-class dialog fix reaches MapStage
  automatically. Dropped the now-unused `Actions` import. Stone-pickup round (2026-08-10): the
  single-resource walkover fast-path switch (`onActing()`'s `RewardSprite` branch) gained a
  `case Stone:` alongside the existing Life/Shards/Gold group - Stone has no font-registered
  `[+Stone]` bracket icon, so its status message passes a null icon rather than a broken glyph.

### HUD & UI
- **`forge-gui-mobile/src/forge/adventure/stage/GameHUD.java`** — clock readout (#6), resource
  panel (Wood/Stone, #9), fog-of-war/speed-toggle debug checkboxes (#3/#6). Territory Control (#7)
  added a per-mage colored minimap dot (`updateMageMinimapMarkers()`, dynamic set mirroring the
  existing `miniMapPlayer` marker) and a `worldStandingsActor` button (opens the new
  `WorldStandingsScene`) - replaced an earlier `TownCountActor` HUD panel version of this, since
  removed. 2026-08-08 tighten-up per user mockups: Day/Time + 100x/Wait consolidated into one
  column under the Zoom button, World button moved up in line with the top menu bar (left of the
  ESC/menu button, no longer chained off bookmarkActor). Territory Control playtest round 7 (same day) wired `worldStandingsActor`'s
  visibility into the existing `showHideMap(boolean)` method (right next to `bookmarkActor`/
  `exitToWorldMapActor`'s own `MapStage.isInMap()`-based toggles) so the button hides while inside
  a town instead of staying visible everywhere. **Bug fix, same-round as the day-reset fix below**:
  the corner minimap's `Texture` (`refreshMiniMap()`) was only ever re-snapshotted from `World.
  biomeImage` on HUD `enter()` - fine for a town capture, but daily Territory Control expansion
  keeps editing that same Pixmap in the background while the player just stays on the overworld
  screen, so the displayed minimap silently went stale ("map details wiped out by the expansion
  creep"). `draw()` (already runs every frame) now compares `World.getCurrentDay()` against a new
  `lastMiniMapRefreshDayCount` field and calls `refreshMiniMap()` whenever it changes - once per
  in-game day, not per frame. Cross-machine review round (2026-08-07): `touchDown()` now forwards
  clicks landing on the visible World standings button before the minimap-bounds interception
  swallows them (the relocated button overlaps the minimap's corner in desktop landscape - its
  left half was click-dead); both standings-button visibility gates accept
  `isTerritoryControlEnabled() || ColorReputation.isEnabled()` (the standings page is reputation's
  only UI, documented as working without territory control); `MAGE_MARKER_COLORS` exposed via a
  new public static `getMageMarkerColor()` so MapViewScene's zoomed-view mage dots share the exact
  palette. Five-request round: `updateMageMinimapMarkers()` gates each dot on
  `World.isCurrentlyVisible()` at the mage's tile (fog-of-war Revealed rule - always true with fog
  off, preserving old behavior). `addNotification()` briefly used a `[BLACK]`-markup-prefix + WHITE tint
  (to let inline colors through the multiplying black tint) and was REVERTED to plain tint-BLACK:
  quest texts carry their own style/reset tokens, and any reset snapped the remainder white (a
  reported regression) - notification emphasis was bold-only for a round. Six-report round
  (2026-08-08 evening): added an opt-in `addNotification(text, authoredMarkup)` overload - WHITE
  tint for that one message only, caller must open with a color tag and fully author the string
  (no quest payloads); ordinary notifications keep the safe tint-BLACK path. Used by the
  mage-attack warning's `[RED]PLAYER OWNED TOWN!` (the bold-caps version rendered as smeared
  double-struck glyphs at pixel-font size).
- **`forge-gui-mobile/src/forge/adventure/data/AdventureQuestData.java`** — the stage-activation
  notification in `activateNextStages()` now opens with a "Quest Updated:" header (2026-08-08).
  It fires on accept AND whenever a later objective unlocks mid-quest (any quest event can trigger
  it - at 100x fast-forward even a roaming monster's despawn sweep); without the header those
  mid-quest firings read as unexplained quest popups (user report).
- **`forge-gui-mobile/src/forge/adventure/scene/QuestLogScene.java`** — Side-quest timers (#16):
  both quest-name labels (list + detail) append `QuestExpiry.questLogSuffix()` - "(N days left)",
  empty when no timer applies.
- **`forge-gui-mobile/src/forge/adventure/scene/SettingsScene.java`** — fog-of-war on/off setting
  (#3, a real Settings-screen checkbox, not just the in-game HUD debug toggle).
- **`forge-gui-mobile/src/forge/adventure/scene/MapViewScene.java`** — extracted the minimap
  texture refresh into its own `refreshMap()` method so the fog-of-war debug toggle can force an
  immediate update instead of waiting for the next scene entry. Territory Control (#7, per direct
  request): one colored dot per in-flight capture mage on the zoomed map view, rebuilt from
  `WorldStage.getTerritoryMages()` on every `enter()`, tinted via `GameHUD.getMageMarkerColor()`
  (shared palette with the corner minimap's dots), riding the same zoom transform as the player
  marker/quest labels, removed in `done()`. Five-request round: the same
  `World.isCurrentlyVisible()` fog-of-war gate as the corner minimap - a mage outside Revealed
  territory gets no dot here either. Night round (2026-08-08): the Details overlay additionally
  labels every VISITED town/capital with its display name (visited-only to keep 400+ labels off
  the map at once).
- **`forge-gui-mobile/src/forge/adventure/data/SettingData.java`** — added the persisted
  `fogOfWarEnabled` setting field backing the above.
- **`forge-gui/res/languages/en-US.properties`** — **the one shared (non-mod-plane) asset file
  that had to be edited directly** - Forge's localization strings aren't overridable per-plane, so
  3 new label keys (`lblFogOfWar`, `lblFastTimeToggle`, `lblWait`) were added directly to the
  shared file. Low conflict risk (pure additions at the end of a large file, plus later value edits
  - `lblFastTimeToggle`'s text updated 10x -> 50x -> 100x across two rounds to match the actual
  multiplier, most recently per an explicit request to speed up Territory Control playtesting, then
  changed a 4th time (2026-08-14) from the numeric "100x Speed" wording to plain "Speed-Up" - the
  multiplier itself moved into `tuning.json` the same round (`TuningData.speedUpMultiplier`,
  defaulted down to 50x from the hardcoded 100x) and no longer belongs in the button's own label at
  all, since it's now a tunable rather than a fixed number) but worth knowing this is the one
  exception to "everything lives in the mod folder." **Deploy note**:
  unlike `.java` changes, this file isn't bundled inside the jar - Forge loads it directly from
  `res/languages/en-US.properties` next to the executable, so a source edit here needs a plain file
  copy to the deploy directory, not a `jar uf`.

### Player / config
- **`forge-gui-mobile/src/forge/adventure/util/Paths.java`** — added `GOLD_ATLAS = "sprites/
  gold.atlas"` (2026-08-09, #14) - the stock Gold-pickup atlas, read by
  `WorldStage.getGoldSparkleAnimation()`; no path previously pointed at it from mod code.
- **`forge-gui-mobile/src/forge/adventure/player/AdventurePlayer.java`** — added Wood/Stone
  resource fields alongside existing Gold/Shards (#9), same pattern (get/add/take/onChange).
  Color Reputation (#1) added `colorReputationHalfPoints` (Map<String,Integer>, save/load/clear
  like the resources) with get/add accessors, plus one `ColorReputation.applyStartingDeckBonus()`
  call in `create()` right after the starting deck's color identity is set. Territory Effects
  (#17, 2026-08-09): persisted `townLifeBonus` field + `applyTownLifeBonus(target)` (applies
  only the delta to maxLife; gain heals by the gain, loss clamps life to new max, never below
  1) - driven by `TownRestoration.updateTownLifeBonus()`. Stone-pickup round (2026-08-10):
  `addReward(Reward)` gained `case Stone: addStone(reward.getCount()); break;`.
  Progressive Set Unlocks round (2026-08-12, #4): new persisted `unlockedEditions` (`Set<String>`),
  `researchEditionInProgress`/`researchStartDay` (single-slot timer, mirrors the Archaeologist's
  pattern) with get/set/`clear()` wiring; `checkResearchCompletion(int)` auto-unlocks once
  `RESEARCH_DAYS` (7) elapse, called both lazily (`ResearchScene.enter()`) and from
  `EconomyBuildings.processDaysPassed()`'s daily tick. `create()` gained difficulty-scaled starting
  `unlockedEditions` seeding from this plane's own `starterEditions` list.
- **`forge-gui-mobile/src/forge/adventure/util/Reward.java`** — added `Stone` to the `Type` enum
  (2026-08-10) - a walkover-only reward type (see `MapStage.java`'s onActing() entry); no new
  constructor needed, the existing `Reward(Type, int)` covers it like `Life`/`Shards`.
- **`forge-gui-mobile/src/forge/adventure/data/RewardData.java`** — added a `"stone"` case to
  `generate()`'s switch (2026-08-10), mirroring the existing `"shards"` case exactly
  (`new Reward(Reward.Type.Stone, count + addedCount)`). **No-duplicate-items bug fix (2026-08-11,
  round 8, user report: "There should never be 2 of the same item for sale"):** the `"item"` case's
  `itemNames` branch used to pick `count+addedCount` times independently at random with no
  exclusion tracking, so the same name could (and did) come up twice in one roll. Now shuffles a
  copy of the pool once (`Collections.shuffle(list, rewardRandom)` - same seeded `Random`, so
  determinism/stability across visits is unaffected) and takes the front, gracefully capping at
  the pool's own size if asked for more unique items than it actually has.
- **`forge-gui-mobile/src/forge/adventure/data/ConfigData.java`** — added the opt-in mod flags:
  `fogOfWarEnabled`, `dayNightCycleEnabled`, `townReconstructionEnabled`, `territoryControlEnabled`,
  `colorReputationEnabled`, `resourceSpawnsEnabled`, `dungeonRotationEnabled`, `sideQuestTimerEnabled`,
  `resourceLootVarietyEnabled`, and (2026-08-12, #4) `editionProgressionEnabled` (all default
  `false` - see `CLAUDE.md`'s ground rules for why this pattern matters).
- **`forge-gui-mobile/src/forge/adventure/stage/ConsoleCommandInterpreter.java`** — debug
  console additions: `count towns` (#7 - was missing from this doc until now, added when the
  `give rep` change touched the same file), `give rep <color> <amount>` (#1,
  net-zero-preserving reputation shift for tier testing), `give wood`/`give lumber`
  (alias)/`give stone` (#9), and `spawn resource` (drops one random resource pickup next to the
  player for testing the spawn mechanic without hunting the map).
- **`forge-gui-mobile/src/forge/adventure/scene/DuelScene.java`** — Color Reputation (#1): one
  guarded hook at the top of `afterGameEnd()` (`winner && !isArena && eventData == null`) calling
  `ColorReputation.onPlayerWonDuel()`. That method is the single funnel every duel's end passes
  through, and the only spot where win/loss, Arena, and Inn-event status are all knowable at once
  - if upstream restructures `GameEnd()`/`afterGameEnd()`, this hook needs to move with whatever
  replaces that funnel. Ante-off round (2026-08-11, #20 - missing from this doc until now, added
  when the same file was touched again for Arena Challenge): `initDuels()`'s `rules.
  setPlayForAnte(...)` now also checks `!enemy.getData().noAnte` (new field, see `EnemyData.java`
  below) alongside the existing global Ante preference. **Deck Tester round (2026-08-11, round 3):**
  the AI-deck-resolution ternary in the match-building loop gained a new branch, inserted
  immediately before the chain's final `else` (after the pre-existing `chaosBattle`/
  `arenaBattleChallenge`/`eventData != null` checks): `else if (currentEnemy.fixedDeck != null)
  deck = currentEnemy.fixedDeck;` - lets `ArenaScene.launchDeckTester()` hand the AI an exact,
  arbitrary `Deck` object (see `EnemyData.java` below) instead of anything resolved by name.
- **`forge-gui-mobile/src/forge/adventure/data/EnemyData.java`** — added `noAnte` (boolean, default
  false, #20) - lets a single fight force Ante off regardless of the player's global preference,
  without touching that preference itself; set only on a per-fight clone (`new EnemyData(enemyData)`
  then `.noAnte = true`), never on the shared roster data, so the enemy's other appearances are
  unaffected. Read by `DuelScene.initDuels()` (see above). `gamesPerMatch` (the field
  `ArenaScene.loadArenaData()`'s new `isChallenge` flag also overrides per-fight, same clone
  pattern) is pre-existing stock Forge, not a mod addition - confirmed via `git log -p` on this
  file, listed here only for context since both fields are touched by the same clone-and-override
  pattern. **Deck Tester round (2026-08-11, round 3):** added `fixedDeck` (`transient Deck`,
  default null) - when set, `DuelScene`'s AI-deck-resolution logic uses this exact `Deck` object
  verbatim instead of resolving one from `deck[]`/`randomizeDeck`/`copyPlayerDeck`. Deliberately
  NOT copied by the `EnemyData(EnemyData)` clone constructor (unlike `noAnte`/`gamesPerMatch`,
  which are) - always set explicitly on a fresh per-fight clone right after construction, in
  `ArenaScene.launchDeckTester()`, never expected to propagate through a second-generation clone.
  **Upgrade/Challenge-toggle round (2026-08-11, playtest round 2):** the pre-entry
  MapStage dialog (`EconomyBuildings.openArenaEntryDialog()`) that used to gate Upgrade/Challenge
  choices before ArenaScene even loaded is gone (user request: "have the Upgrade be an option
  inside the arena interface vs. a gating menu"). New entry point `enterArenaBuilding(MapStage,
  int objectId, String regularJson, String challengeJson)` called directly from `MapStage`'s
  "arena" case - stashes the stage/objectId/both raw ArenaData JSON strings, then loads the
  Normal pool by default. Two new programmatic buttons (`arenaUpgradeButton`/
  `arenaModeToggleButton`, same positioned-above-doneButton pattern `RewardScene`'s
  guardsButton/upgradeButton established) live directly on the Arena screen: `promptUpgradeArena()`
  (confirm dialog, spends `EconomyBuildings.BUILDING_UPGRADE_COST`, sets the building to Level 2)
  shown while level < 2, `toggleArenaMode()` (re-parses whichever JSON isn't currently showing and
  calls the existing `loadArenaData()` again - a full bracket reload, same as a fresh entry) shown
  once level >= 2 AND a Challenge pool exists for this arena - single button whose label reflects
  which mode it would switch TO. `refreshArenaBuildingButtons()` hides both once a run is actually
  in progress (`arenaStarted || roundsWon != 0`) - upgrading or switching modes mid-tournament was
  never a sensible thing to allow.
- **`forge-gui-mobile/src/forge/adventure/scene/ArenaScene.java`** — Ante-off round (2026-08-11,
  #20 - also missing from this doc until now): `loadArenaData()`'s enemy-cloning loop sets
  `arenaEnemyData.noAnte = true` on each per-fight `EnemyData` clone. Challenge Arena round (same
  day, later): new `loadArenaData(ArenaData, long, boolean isChallenge)` overload (the original
  2-arg signature delegates to it with `false`) - when `isChallenge` is true, the same clone also
  gets `gamesPerMatch = 1` forced, overriding the roughly 30% of the Challenge enemy pool that
  otherwise defaults to best-of-3 in `enemies.json`. **Deck Tester round (2026-08-11, round 3):**
  new `deckTesterButton` (visible whenever `level >= 2 && !midMatch`, independent of whether this
  arena has a Challenge pool), `promptDeckTester()`/`promptDeckTesterAiDeck()` (two sequential
  raw-`Dialog` deck pickers, same pattern `EconomyBuildings.buildManageGuardsDialog()` established),
  and `launchDeckTester(int playerDeckIndex, int aiDeckIndex)` - clones the stock "Doppelganger"
  enemy (colorless, already-valid sprite, ships with `copyPlayerDeck: true` as its own "mirror
  match" flavor - reused as a low-risk shell) and overrides `copyPlayerDeck = false`, `fixedDeck`
  (see `EnemyData.java` above), `nameOverride = "Deck Tester"`, `noAnte = true`,
  `rewards = new RewardData[0]`; temporarily swaps `AdventurePlayer`'s selected deck slot around the
  `initDuels()` call (restored immediately after - safe since `initDuels()` copies the deck
  synchronously) so the player pilots a specific saved deck rather than whichever one happens to be
  globally selected. New `deckTesterMatch` boolean guards the top of the existing `setWinner()`
  override (`DuelScene.afterGameEnd()`'s automatic `IAfterMatch` callback fires for ANY duel
  launched while this scene was active, not just bracket duels) - when true, skips all bracket-
  advancement logic entirely instead of indexing into bracket state that has nothing to do with a
  Deck Tester match. **Pricing round (2026-08-11, round 4):** `arenaUpgradeButton`'s cost now flows
  through `EconomyBuildings.scaledCost()` (difficulty price multiplier) with `[+Gold]` markup
  instead of the raw `BUILDING_UPGRADE_COST` constant - at 3 sites: the constructor's initial label,
  `promptUpgradeArena()`'s cost variable, and (new) a text refresh inside
  `refreshArenaBuildingButtons()` itself, since the label previously never updated after
  construction and would otherwise go stale once the cost became difficulty-dependent.
  **Off-screen bug fix (2026-08-11, round 5 - user report: "Upgrade / switch Arena button is off
  the screen on the left"):** the 3 wide programmatic buttons (`arenaUpgradeButton`/
  `arenaModeToggleButton`/`deckTesterButton`) were positioned by right-aligning to `doneButton`'s
  right edge while sized at 2.2x its width - fine for a button narrower than `doneButton`, but
  `doneButton` sits at `x=5` in the 480-wide `ui/arena.json` canvas (near the left edge), so a
  wider button right-aligned to it computed a negative left-edge X (`5 + 48 - 105.6 = -52.6`),
  genuinely off-canvas, not just visually cramped. Fixed by left-aligning all three to
  `doneButton.getX()` instead (confirmed ~325 units of open space to the right before the
  gold/start buttons at x=380) and replacing the doneButton-relative width multiplier with an
  explicit `ARENA_WIDE_BUTTON_WIDTH = 220f` constant, plus a `[%80]` text-scale prefix on the
  longer labels for margin. **Round 7 (2026-08-11), user report** ("the arena text for Deck Tester
  should be moved to next to Arena type switch"): `deckTesterButton` moved off its own separate row
  (which overlapped the bracket-tree view) onto the SAME row as `arenaModeToggleButton`, immediately
  to its right - new `ARENA_DECK_TESTER_BUTTON_WIDTH = 140f` (narrower than the other two, "Deck
  Tester" is a short label) sized to fit the space actually left between the toggle's right edge and
  the gold/start buttons at x=380. Safe since the two buttons that could occupy that row
  (`arenaUpgradeButton` and `arenaModeToggleButton`) are already mutually exclusive by level, and
  `deckTesterButton` is only ever visible under the SAME level condition as the toggle.
- **`forge-gui-mobile/src/forge/adventure/character/EnemySprite.java`** — added `territoryTarget`/
  `territoryColor` fields (#7, null for every ordinary enemy - only set on a Territory Control
  mage). Combat gold variance (2026-08-09, #9): new `applyGoldVariance()`, called at the end of
  `getRewards()` - 25% of any Gold reward in the assembled list is swapped for an immediate Wood/
  Stone grant (see MOD_CHANGELOG.md for why this bypasses Reward.Type entirely).
  Progressive Set Unlocks round (2026-08-12, #4): `getRewards()`'s standard-rewards loop now
  restricts `data.rewards` (never `this.rewards`) to the defeated enemy's color's edition shard via
  `EditionProgression.restrictToEditions()`, skipped for bosses/quest-tagged enemies.
- **`forge-gui-mobile/src/forge/adventure/stage/WorldStage.java`** — day-counter-driven hooks for
  Economy Buildings (#10) and Territory Control (#7), the mage movement/arrival branch and
  `spawnAt()` (#7, also exempts a mage from the ordinary roaming-monster despawn timer - it has
  its own lifecycle). `FAST_TIME_MULTIPLIER` raised 10 -> 50 -> 100 across two rounds per request
  (#6), most recently to speed up Territory Control (#7) playtesting. Mage persistence: `save()`/
  `load()` now carry `territoryColors`/`territoryTargetIds` so a mid-flight mage survives a
  save/load (#7, cross-machine review fix). Color Reputation (#1): severe-tier entry
  interception in `handlePointsOfInterestCollision()` plus `entryBarredColor()`/
  `showCapitalTollDialog()` helpers. New public `getTerritoryMages()` accessor (#7): filters the
  `protected` enemies list down to in-flight capture mages, for MapViewScene's zoomed-view mage
  dots (different package - can't read the list directly the way same-package GameHUD does).
  Resource spawns (new feature): `ResourceSpawnActor` (lightweight pickup actor in
  `foregroundSprites`), `refreshResourceSpawnActors()` (clear-and-rebuild sync from World's spawn
  list), a per-frame `ResourceSpawns.tick()` call in `onActing()`'s moving branch, and a
  `ResourceSpawns.forceResync()` in `clearCache()`. Resource-spawn twinkle (2026-08-08 polish):
  `ResourceSpawnActor.draw()` now oscillates the `Batch`'s transient draw color's alpha instead of
  drawing at a flat alpha - doesn't touch the shared, cached `Sprite` any actor's `sprite` field
  points to. **Twinkle flicker bug fix (same day)**: the first version "restored" the batch color
  via the reference `batch.getColor()` returns - but that IS the batch's live internal `Color`
  object, already mutated by the time it was reassigned, so the twinkle's faded alpha leaked into
  every subsequent draw call that frame (towns/dungeons/rocks all pulsing). Now snapshots the
  four primitive components before `setColor` and restores from those. Six-report round
  (2026-08-08 evening): new `showQuestsFailedDialog(List<String>)` (#16) - blocking dialog in the
  war-entry/capital-toll style listing every side quest that expired on a day tick, replacing
  QuestExpiry's easy-to-miss corner toast. Dungeon rotation (#15): a
  `DungeonRotation.processDaysPassed()` call in the day-change block, and the ordinary-town entry
  bar swapped its corner notification for a real blocking dialog (`showEntryBarredDialog()`, same
  styling as the capital-toll dialog). Gold-sparkle round (2026-08-09, #14): new
  `getGoldSparkleAnimation()` (lazily builds a 4-frame `Animation<TextureRegion>` from the stock
  `sprites/gold.atlas`, same art `templeofchandra.tmx`'s Gold pickup already uses) and
  `ResourceSpawnActor` gained an optional `Animation<TextureRegion>` field - when set (Gold-type
  spawns only), `draw()` plays the real animation instead of the alpha-twinkle.
- **`forge-gui-mobile/src/forge/adventure/stage/GameStage.java`** — `showDialog()` now stops the
  player sprite's in-flight movement (2026-08-08 night 2) - the player kept walking behind every
  dialog; OnCollide's rebuild path had its own stop(), this generalizes it to all dialogs.
  Playtest round (2026-08-09), the REAL fix for that same complaint: `touchDown()`/
  `touchDragged()`/`keyDown()`'s movement handling and `act()`'s touch-steering now all check
  `dialogOnlyInput` - input is multiplexed with the HUD stage the dialog lives on, so clicking a
  dialog button also reached this stage's touchDown and walked the player toward the click; the
  earlier stop() only halted movement at dialog-open time, not input DURING the dialog.
- **`forge-gui-mobile/src/forge/adventure/scene/RewardScene.java`** — Destroy-on-shop-page
  (2026-08-09, mod feature): new programmatic `destroyButton` (built in the constructor, NOT
  added to the shared ui/items.json every plane loads; positioned above the done button), shown
  only for `type == Shop` when `ShopActor.isDestroyable()` (mod-plane wasteland shops only -
  inert everywhere else), confirm dialog via the existing `createGenericDialog()`, destruction
  routed through `EconomyBuildings.destroyShopFromRewardScene()`. **Pricing round (2026-08-11,
  round 4):** same treatment as `ArenaScene.java`'s own entry above - `upgradeButton`'s (Armory)
  cost now flows through `EconomyBuildings.scaledCost()` with `[+Gold]` markup at 3 sites
  (constructor, `promptUpgradeArmory()`, and a new text refresh alongside the existing visibility
  refresh in the shop-page switch, fixing the same "label never updates after construction" gap).
  **Round 5 (2026-08-11):** checked this file's equivalent right-aligned-to-doneButton positioning
  formula against the off-screen bug just found in `ArenaScene.java` - NOT broken here, since this
  screen's `done` button sits at `x=420` in the same 480-wide canvas (`ui/items.json`, near the
  RIGHT edge), so right-aligning a wider button to it pulls the button leftward INTO the canvas
  rather than off of it. Left the position formula alone; added the same defensive `[%80]` scale
  prefix to `upgradeButton`'s label anyway, since it carries similarly long cost text at the same
  105.6-unit width. **Armory Re-roll round (2026-08-11, round 7, user spec):** new `rerollButton` -
  Armory-only, any level (unlike `guardsButton`/`upgradeButton`, not level-gated), same right-
  aligned-to-`doneButton` positioning (proven safe above) one row higher than those two.
  `promptRerollArmory()` deliberately bypasses `shopActor.canRestock()`/`getRestockPrice()` (the
  ordinary paid-restock path Armory is blocked from as a `noRestock` shop) - gated instead by the
  new `PointOfInterestChanges.canManuallyRerollShop()` cooldown and a fixed
  `EconomyBuildings.scaledCost(ARMORY_REROLL_SHARD_COST)` shard cost, then rebuilds the displayed
  inventory the same way `restockShop()` already does. `refreshRerollButton()` toggles disabled
  state (cooldown or unaffordable) both on page load and after a successful reroll.
  **Shop Type Re-Roll round (2026-08-11, round 8, user spec):** new `shopTypeRerollButton` -
  ordinary card shops only, shares `rerollButton`'s (Armory) row position since a shop is never
  both at once. `promptRerollShopType()` delegates the actual pick/persistence/sign-swap to the
  new `MapStage.rerollShopType()` (see that file's own entry), then refreshes what this scene
  itself owns: `shopActor.setShopData()`, a fresh `changes.generateNewShopSeed()` (the old seed's
  picks don't apply to a newly-different shop identity), and `loadRewards()` to redraw the page.
- **`forge-gui-mobile/src/forge/adventure/stage/MapStage.java`** — Player Capitol round
  (2026-08-08 late night): the "arena" object case switched to the gated 3-arg OnCollide
  constructor (inn/spellsmith already used it) so an arena in a wasteland town/capital starts as
  rubble; inert outside wasteland towns. Dungeon rotation (#15): the
  defeat hook lives at the match-loss handler (the branch calling `updateQuestsLose()`) - an
  earlier `exitDungeon()` hook keyed on its `defeated` parameter never fired for concedes or
  ordinary losses with life remaining (only life-hit-zero sets it). Still BEFORE quest updates so
  the 3-attempts rule sees its protecting quest. No-op for story dungeons/bosses/towns and any
  non-rotatable POI. Arena upgrade round (2026-08-11, #8/#20): "arena" case wraps its parse-and-
  switch-scene logic in a `Runnable` passed to `EconomyBuildings.openArenaEntryDialog()` instead of
  running unconditionally on collision. Challenge Arena round (same day, later): that call gained a
  second `Runnable` parameter, `prop.containsKey("arenaChallenge") ? (...) : null` - null wherever
  a town's arena has no `arenaChallenge` tmx property (every arena but the player Capitol's).
  Archaeologist round (same day): new `"archaeologist"` case (#24), same gated 3-arg `OnCollide` +
  `withRebuiltIcon()` pattern as "arena"/"spellsmith". **Playtest round 2 (2026-08-11, same day,
  different machine):** the standalone `"archaeologist"` case above is GONE - user request to
  move it into the Utility build-submenu instead (see `EconomyBuildings.ARCHAEOLOGIST`); the
  `archaeologist.tx` template and its `player_capital.tmx` object are both deleted, no longer
  referenced anywhere. The "arena" case's `EconomyBuildings.openArenaEntryDialog()` pre-entry
  dialog wrapper is also gone (see `ArenaScene.java`'s own new entry below) - collision now calls
  `ArenaScene.enterArenaBuilding()` directly and switches scene immediately, no dialog stop first.
  "spellsmith" case fixed to actually call `EconomyBuildings.getSpellsmithSprite()` - it had been
  hardcoded to the generic `SpecialShop` placeholder ever since the real Spellsmith art was added
  in an earlier round; the atlas region was already correct, this case just never read it.
  **Round 8 (2026-08-11), two user-driven changes to the shared "shop" case:** (1) Armory
  level-based slot count (user spec: "Lvl 1 has 6 and level 2 has 8. Regardless of where they
  are") - after `shopList` is resolved, a new check (`shopList.endsWith("Equipment") ||
  shopList.startsWith("Armory")`, mirroring `EconomyBuildings.isArmoryShop()`'s own logic since
  that method needs an already-resolved `ShopData` not available yet here) appends `"L2"` once
  `changes.getBuildingLevel(id) >= 2`, redirecting to a matching higher-count `shops.json` entry -
  covers both the Town's `"Equipment"` shop and the Capitol's tiered `"ArmoryCommon"`/etc names
  with one check. (2) Shop Type Re-Roll (user spec: re-roll a card shop's type for 50 shards,
  updating its sign) - new fields `shopCandidatePools` (objectId -> the raw, unfiltered comma-list
  a shop object could roll from, captured once at load right where `possibleShops` is already
  computed - naturally excludes Armory/land shops, whose tmx properties are always single names,
  and Rotating shops, which have their own separate date-seeded mechanism) and `shopSigns`
  (objectId -> the actual on-screen sign `TextureSprite`, captured where it's created, so a re-roll
  can swap its artwork live). New public `isShopTypeRerollable(objectId)`/`rerollShopType(objectId,
  currentName)` - the latter picks a new `ShopData` from the recorded candidate pool (excluding the
  current name), pins it via the pre-existing `PointOfInterestChanges.setPinnedShopName()`
  mechanism (previously only used by the Capitol migration), and calls the sign sprite's new
  `setRegion()`.
  Progressive Set Unlocks round (2026-08-12, #4): new `"researchlab"` case - a PLAIN single-arg
  `OnCollide` (no gate, no `withRebuiltIcon()` - see `MOD_CHANGELOG.md` for why, its art is already
  baked into this map's tile layers). The `"shop"` case's card-roll generation now clones and
  restricts each `RewardData` to a color/player edition list via `EditionProgression.
  restrictToEditions()` before calling `.generate()`, gated on `World.isEditionProgressionEnabled()`.
- **`forge-gui-mobile/src/forge/adventure/character/TextureSprite.java`** — mod addition (round 8,
  Shop Type Re-Roll): `region` un-`final`'d and a new `setRegion(TextureRegion)` mutator added -
  previously an immutable-region sprite with no way to change its art after construction, needed
  so `MapStage.rerollShopType()` can update a shop's sign live instead of tearing down and
  recreating the actor. Deliberately doesn't touch width/height (position/footprint stays put,
  only the artwork changes) - the one pre-existing caller never needed to resize after construction
  either, so this isn't a behavior change for it.
- **`forge-gui-mobile/src/forge/adventure/data/DialogData.java`** — Skip Tutorial (2026-08-11,
  round 6): added `ActionData.runCommand` (`String`, default null) - when set, the dialog action
  runs it through `ConsoleCommandInterpreter`, reusing that class's existing command set (e.g.
  `"teleport to poi Spawn"`) from inside a quest dialog action instead of only from the debug
  console or an item's `commandOnUse`. Deliberately generic rather than a single-purpose
  `teleportToPOI` field - see the field's own comment.
- **`forge-gui-mobile/src/forge/adventure/util/MapDialog.java`** — Skip Tutorial (2026-08-11,
  round 6): `setEffects()` gained one new branch, `if (E.runCommand != null && !E.runCommand.
  isEmpty()) ConsoleCommandInterpreter.getInstance().command(E.runCommand);`, mirroring exactly
  how `InventoryScene.java` already dispatches an item's `commandOnUse` - same interpreter
  singleton, same call shape, just reachable from `DialogData.ActionData` too now.

### 2026-08-12 QC round deltas (files above already have entries; this indexes the day's edits)
One round: first Progressive Set Unlocks playtest fixes + a Fable deep-dive review of the prior
4 days (full detail in `MOD_CHANGELOG.md`'s 2026-08-12 entry). Per-file deltas:
- **`scene/SpellSmithScene.java`** — **first-ever edit to this stock scene** (no prior entry):
  `enter()` populates the edition dropdown from a new `visibleEditions()` filter, and
  `filterResults()` restricts the card pool to `unlockedEditions` — both no-ops unless
  `editionProgressionEnabled` (#4), so stock planes see the unfiltered stock behavior.
- **`data/RewardData.java`** — `cardPackShop` case: empty-`allEditions` guard (skip + stderr)
  instead of `nextInt(0)` crash when an edition restriction leaves no booster-capable edition.
- **`data/ConfigData.java`** — 3 new opt-in flags: `armoryGuardsEnabled`, `shopTypeRerollEnabled`,
  `arenaUpgradesEnabled` (review found those features reaching stock planes ungated).
- **`scene/RewardScene.java`** — the three shop-regeneration paths route through
  `EditionProgression.restrictShopRewardsForCurrentTown()`; Armory/shop-type-re-roll buttons now
  behind the new flags; booster-shop "go research" note + Refresh refusal (before charging) when
  no unlocked edition can make a booster.
- **`scene/ArenaScene.java`** — `refreshArenaBuildingButtons()` hides all upgrade-economy buttons
  unless `arenaUpgradesEnabled`.
- **`scene/WorldStandingsScene.java`** — reputation label tint WHITE-when-markup (BLACK tint was
  multiplying the tier colors away).
- **`character/EnemySprite.java`** — overworld fog gate now requires `isExploredWorld()` AND
  `isCurrentlyVisible()` (owned-but-unexplored ground renders black yet counted as visible).
- **`stage/WorldStage.java`** — `ResourceSpawnActor.draw()` gained an `isExploredWorld()` fog
  gate (was entirely ungated), tile coords via `getTileSize()`.
- **`stage/MapStage.java`** — inline shop edition-restriction block extracted to
  `EditionProgression.restrictShopRewardsForCurrentTown()` (behavior-identical).
- **`world/World.java`** — `isCurrentlyVisible()` uses the difficulty-scaled radius (was reading
  the raw baseline field), cached per frame (`cachedVisionRadius` in `setPlayerTilePosition()`);
  `isTemporarilyRevealed()` `isEmpty()` fast path.
- **`util/TownRestoration.java`** — Capitol upgrade routes a built Armory onto the reserved
  Capitol Armory slot (new `readCapitolArmorySlotId()`), migrates hired guards, and memoizes
  `readMapObjects()` per mapPath. Same-day follow-up: armory detection now via the shared
  `EconomyBuildings.isArmoryShopName()` (the "EquipmentL2" L2-variant escape), excludes every
  armory-named rebuilt shop, and `repairCapitolState()` strips armory pins off regular slots.
- **`util/EconomyBuildings.java`** — new `isArmoryShopName(String)` single shared armory-family
  matcher (strips the "L2" suffix); `isArmoryShop(ShopData)` now delegates to it.
- **`scene/WorldStandingsScene.java`** (also above) — info dialogs rebuilt with wrapped,
  width-capped labels via a local `showInfoDialog()` (unwrapped long text overflowed the stage
  and soft-locked the scene).
- **`data/RewardData.java`** (also above) — Union branch's allCardVariants re-fetch now preserves
  the pool pick's edition (`getCardByNameAndEdition`), matching `CardUtil.generateCards()`.
- **`util/EditionProgression.java`** (mod-added, inventoried below) — deep-clones `cardUnion` in
  `restrictToEditions()`; new `restrictShopRewardsForCurrentTown()` +
  `playerHasBoosterCapableUnlockedEdition()`.
- **`scene/ResearchScene.java`** (mod-added, inventoried below) — scroll focus, filter toggles,
  researched-only view, `clearSelectable()` per rebuild, `switchToLast()` exit.

### 2026-08-12 Content Filter Tables (see MOD_CHANGELOG's entry for the design)
- **`util/ContentFilterTables.java`** — NEW mod file (inventoried below): CSV generate/merge/read
  + exclusion lookups for the three user-editable content tables.
- **`util/Config.java`** — `loadResources()` opens with
  `ContentFilterTables.applyEditionExclusions(configData)` (folds table exclusions into
  `restrictedEditions` before the token filter and card-pool init).
- **`data/ConfigData.java`** — new opt-in flag `contentFilterTablesEnabled`.
- **`data/ItemListData.java`** — static loader hands the freshly-loaded list to
  `ContentFilterTables.filterItems()` (quest items protected).
- **`data/WorldData.java`** — `getAllEnemies()` registers the catalog with
  `ContentFilterTables.registerEnemies()` (registration only - catalog deliberately unfiltered).
- **`data/BiomeData.java`** — `getEnemyList()` skips excluded enemies (roaming pool only).
- **`stage/MapStage.java`** — tmx enemy case skips excluded ORDINARY (non-boss, non-quest)
  dungeon population.
- **`scene/ArenaScene.java`** — `loadArenaData()` pre-filters the enemy pool with an
  empty-pool fallback (also removes an infinite-loop hazard when a pool name can't resolve).

### 2026-08-12 race expansions + Inn tournament lock
- **`data/AdventureEventData.java`** — first mod edit to this stock file: both event-pool pickers
  (`pickWeightedCardBlock`, `pickJumpstartCardBlock`) now apply
  `EditionProgression.eventAllowedEditionCodes()` (null = no restriction, so stock planes and
  pre-feature saves are untouched).
- **`data/HeroListData.java`** — first mod edit: new `getRawRaceName(int)` accessor (raw
  heroes.json name; `getRaces()` returns localized labels).
- **`player/AdventurePlayer.java`** — `create()`'s starting-unlock seeding is race-driven with
  random pick-N (see MOD_CHANGELOG); added `forge.util.MyRandom` import.
- **`data/ConfigData.java`** — new `raceEditions` array field (`RaceEditionData[]`).
- **`data/RaceEditionData.java`** — NEW mod file (race -> 4 edition codes).

### 2026-08-12 multi-resource cost overhaul
- **`data/DialogData.java`** — `ActionData` gained `addWood`/`addStone` (+copy-ctor lines).
- **`util/MapDialog.java`** — `setEffects()` handles the two new fields.
- **`character/OnCollide.java`** — new `withRebuildCost()` (per-building rebuild price for gated
  non-shop buildings; Arena uses it via MapStage's arena case).
- **`util/EconomyBuildings.java`** — multi-resource cost core (`costLabel`/`canAffordCost`/
  `payCost`/`spendCostAction`), per-type `buildCostFor()`, per-shop-type repair costs; flat
  BUILD_COST/BUILDING_UPGRADE_COST retired (ARMORY_UPGRADE_STONE/ARENA_UPGRADE_* replace them).
- **`util/TownRestoration.java`** — restore/rebuild/Capitol costs re-priced (multi-resource),
  custom-cost `buildRebuildShopDialog` overload; dead gold-only helpers removed.
- **`scene/RewardScene.java` / `scene/ArenaScene.java` / `scene/ResearchScene.java`** — upgrade/
  research buttons re-priced (stone/wood/shards) with glyph labels.
- **Plane assets** (not engine, listed for completeness): `The Forsaken Realms/sprites/
  items.png/.atlas` gained "Wood"/"Stone" 16x16 regions so [+Wood]/[+Stone] font tags resolve.

### 2026-08-12 dynamic armory item pools
- **`data/RewardData.java`** — new `itemRarity` field (+copy-ctor); the "item" reward case
  expands it to the full catalog-by-rarity pool when no explicit itemNames list is given.
- **`data/ItemListData.java`** — new `getItemNamesByRarity()` (excludes quest items and
  Landscape Sketchbooks; reads the live, content-filter-aware list).

### 2026-08-12 day/night terrain life modifier
- **`world/World.java`** — new `applyDayNightTerrainLife()`; `NIGHT_START_HOUR` 20 -> 18
  (day/night now 6am-6pm / 6pm-6am per user spec; isNight() had no consumers before this).
- **`scene/DuelScene.java`** — the enemy starting-life line routes through the modifier for
  overworld fights only (`eventData == null && !MapStage.isInMap()`); added MapStage import.

### 2026-08-12 Armory weighted-rarity mix
- **`data/RewardData.java`** — new `rollWeightedItemRarity()` (60/30/8/2 cumulative) and a
  `"Weighted"` sentinel branch in the "item" reward case (per-slot independent rarity roll,
  no-duplicate-within-roll preserved).
- **`util/ContentFilterTables.java`** (mod file, inventoried below) — items.csv gained a Notes
  column flagging 23 confirmed-unreachable items "Currently Unused" (informational, not excluded).

### 2026-08-13 Guard payment priority + Bank preferences
- **`player/AdventurePlayer.java`** — two new persisted booleans, `payGuardsFromBankFirst` /
  `goldMineDepositsToBankDirectly` (both default true; `clear()`/`save()`/`load()` updated, old
  saves default true via an inverted containsKey guard).
- **`util/EconomyBuildings.java`** (mod file, inventoried above) — guard-salary payment split into
  its own pass over towns sorted Capitol-first-then-nearest (`townsByCapitolPriority()`), split
  per-guard between that town's bank and the player's inventory (`payGuardGold()`); Gold Mine
  production redirects to the town's bank when it has one and the checkbox is set; two new
  CheckBoxes added to `refreshBankDialog()` (first Dialog-embedded CheckBox in the mod). See
  MOD_CHANGELOG.md.

### 2026-08-13 Capitol FoW Stage-3 reveal fix + Bank dialog compaction
- **`util/TownRestoration.java`** (mod file, inventoried below) — new `applyCapitolVisionReveal()`
  helper (one-time `revealArea()` + `refreshFogInRadius()` over the Capitol's
  `getTownVisionRadiusTiles()` circle), called from `upgradeToCapitol()` (new upgrades) and
  `repairCapitolState()` (self-heals existing saves on every load). See MOD_CHANGELOG.md.
- **`util/EconomyBuildings.java`** (mod file, inventoried below) — `refreshBankDialog()`'s 4
  Deposit/Withdraw buttons switched from `addButtonRow()` (full-width) to `addHalfButton()`
  (half-width, 2 per row) to stop the dialog running taller than the screen. See MOD_CHANGELOG.md.

### 2026-08-13 Capitol land-shop ruins, Torch item, resource-pickup sparkle for all 5 types
- **`util/TownRestoration.java`** (mod file, inventoried below) — new `LAND_SHOP_RUIN_REGIONS`/
  `getLandShopRuinSprite()`, called from `getBrokenShopSprite()` before its existing generic-pool
  fallback - the Capitol's 6 fixed land shops (ids 55/77/78/79/80/81) now get their own
  color-matched 16x16 ruin instead of a random pick from the shared 64-variant pool. Guarded on
  `isCurrentTownCapitol()` specifically to avoid the exact objectId-collision bug class the
  existing generic picker's own comment already documents (shared .tmx templates reuse raw ids
  across unrelated towns).
- **`data/EffectData.java`** — **first-ever mod edit to this file.** New `visionRadiusMultiplier`
  field (default 1.0f, same "Map only" effect category as the pre-existing `moveSpeed`), plus a
  `getDescription()` line for it, following that field's exact pattern. Backs the new Torch item.
- **`player/AdventurePlayer.java`** — new `visionRadiusMultiplier()`, exact structural copy of the
  pre-existing `equipmentSpeed()`/`goldModifier()` equipped-item-effect-product pattern.
- **`world/World.java`** — `getVisionRadius()` now multiplies in
  `Current.player().visionRadiusMultiplier()` - the exact extension point `visionRadius`'s own
  field comment already flagged ("items will raise this later").
- **`util/Paths.java`** — added `WOOD_ATLAS`/`STONE_ATLAS`/`SHARDS_ATLAS`/`MYSTERY_ATLAS` (new
  plane-scoped sparkle atlases, see `WorldStage.java` below). Pre-existing `GOLD_ATLAS`'s VALUE is
  unchanged, but the plane now has its own `sprites/gold.atlas` (pointing at the user's new
  `resource_drop.png` sheet, not the stock `treasure.png`) that shadows the stock one via the
  ordinary plane-first file resolution every other plane-scoped asset already uses - no code
  change needed for Gold's art to switch over.
- **`stage/WorldStage.java`** — `goldSparkleAnimation`/`getGoldSparkleAnimation()` generalized to a
  `Map<Integer, Animation>` cache + `getSparkleAnimation(int type)` keyed by `ResourceSpawns.TYPE_*`;
  `refreshResourceSpawnActors()` now calls it unconditionally instead of gating on `isGold`. All 5
  resource-pickup types get the real sparkle animation now; the alpha-twinkle fallback in
  `ResourceSpawnActor.draw()` is untouched (kept as a defensive fallback if an atlas ever fails to
  load, not expected in practice).

### 2026-08-13 (later) Playtest round: FoW gap, Armory L2 refresh, trophy items
- **`world/WorldSave.java`** — `load()` gained a call to `TownRestoration.
  repairAllTownVisionReveal(world)` right after `repairCapitolState()`, self-healing every
  restored town's fog-of-war vision-circle reveal (not just the Capitol's) on every load.
- **`scene/RewardScene.java`** — `promptUpgradeArmory()` now resolves the shop's L2-suffixed
  `ShopData` (via `WorldData.getShopList()`) BEFORE charging/flipping the level flag (no-charge-
  no-change if no L2 entry exists - a real pre-existing shops.json gap for 5 AI-capital colored
  armory shops), then swaps it onto the actor and regenerates+redraws the reward grid immediately
  instead of only on the next full map rebuild.
- **`data/ItemData.java`** — new `excludeFromGeneralSale` boolean field (+ copy-constructor line).
- **`data/ItemListData.java`** — `getItemNamesByRarity()`'s skip condition gained
  `|| item.excludeFromGeneralSale` alongside the existing `questItem` check.
- **`util/TerritoryControl.java`** / **`util/TownRestoration.java`** (both mod files, already
  inventoried below - listed here anyway per this file's own per-round convention) —
  `TownRestoration.applyCapitolVisionReveal()` generalized to package-private
  `applyTownVisionReveal(world, poi, changes)` (works for any restored town, not just the
  Capitol); new `TownRestoration.repairAllTownVisionReveal(world)`;
  `TerritoryControl.processTerritoryExpansion()`'s player-town growth block now calls the shared
  helper instead of a raw `revealArea(..., newTownRadius, ...)`, fixing the reveal radius to
  match the actual (Outlook-aware) vision circle.
- **`util/EconomyBuildings.java`** (mod file, inventoried below) — guard-salary payday moved from
  a per-guard rolling timer to a shared calendar schedule (`nextPayday` formula in
  `processDaysPassed()`); `NON_MYTHIC_ITEM_POOL` lost 3 trophy-item names (see MOD_CHANGELOG.md).

### 2026-08-13 (later still) AI-town gate + diagnostic logging
- **`scene/RewardScene.java`** — Armory-family button visibility (`guardsButton`/`upgradeButton`/
  `rerollButton`/`shopTypeRerollButton`) and their 4 click handlers now gated on
  `TownRestoration.isCurrentTownPlayerOwned(changes)` — previously the only economy-building
  action path reachable at AI-owned towns (Re-roll Inventory/Re-roll Shop Type were live and
  functional there; Upgrade Armory only failed by an unrelated data gap).
- **`util/TownRestoration.java`** (mod file, inventoried below) — new
  `isCurrentTownPlayerOwned(PointOfInterestChanges)` helper.
- **`util/TerritoryControl.java`** (mod file, inventoried below) — `maxActiveMagesPerColor()`
  gained `[TFR-MageCap]`; `dispatch()` gained `[TFR-Targeting]` (captures the roll into a new
  `originalRoll` local before the existing roll-consuming loop, no behavior change).
- **`stage/WorldStage.java`** — `handleMonsterSpawn()`'s existing `[TFR-Spawn]` line extended
  with `speed=`/`life=` fields.
- **`scene/DuelScene.java`** — new unconditional `[TFR-EnemyLife]` line after the difficulty-scaled
  starting-life computation (raw life, difficulty factor, scaled result, terrain-adjusted result
  if different).

### 2026-08-13 (evening) FoW real root cause, button greyout, Torch redesign, Deck Tester AI-vs-AI
- **`util/TerritoryControl.java`** / **`util/TownRestoration.java`** (both mod files, already
  inventoried below) — Capitol daily-territory-expansion block's own `revealArea()`/
  `refreshFogInRadius()` re-added (removed 2026-08-11, superseded by today's changed user spec),
  gated on the radius having actually grown that tick (adversarial-review perf fix);
  `repairAllTownVisionReveal()` gained a Capitol-specific extra sweep of the live territory
  radius.
- **`scene/RewardScene.java`** — `upgradeButton`/`shopTypeRerollButton` gained the missing
  `.setDisabled(...)` calls that every other cost-gated button already had.
- **`character/ShopActor.java`** — `onPlayerCollide()`'s default case gained the guaranteed-
  first-Armory-Torch grant (`AdventurePlayer.addItem("Torch")`, characterFlags-gated).
- **`data/RewardData.java`** — a same-day generation-time forcing approach for the Torch feature
  above was implemented then fully reverted after adversarial review found it blocking (see
  MOD_CHANGELOG.md); net change to this file today is zero (confirmed via `git status`).
- **`scene/DuelScene.java`** — new `initDuels(..., boolean aiControlsPlayerSide)` overload;
  `enter()`'s player-seat construction branches to `GamePlayerUtil.createAiPlayer(...)` when set;
  `GameEnd()`'s pre-existing mana-shard-persistence line gained a null-check (a fully-simulated
  match's spectator controller has no `Player`, previously an every-time caught-but-logged NPE).
- **`scene/ArenaScene.java`** — Deck Tester flow restructured with a mode-choice dialog ahead of
  the existing deck pickers; new `launchDeckTesterSimulated()`.

### 2026-08-13 (late night) DuelScene race fix, Temple-icon root cause, Progressive Set Unlocks bugs, Mysterious Mage, edition-restriction logging
- **`scene/DuelScene.java`** — `GameEnd()` gained a second null-guard, this time around
  `hostedMatch.getGame()` itself (a real race against stock `HostedMatch.endCurrentGame()`,
  confirmed via 2 stack traces in the user's own forge.log) — logs `[TFR-DuelEndRace]` when it
  fires, `winner` defaults false rather than aborting the whole persistence block.
- **`world/World.java`** — new private `mapMarkerKey(PointOfInterestData)` helper, called from both
  minimap-marker-drawing sites (`generateNew()`'s POI-placement loop, `redrawAllPoiMarkers()`) —
  Story-tagged `type="castle"` POIs (excluding the 5 "Boss"-tagged Chapter-1 castles) resolve to
  the "dungeon" marker instead of "castle" (Temple-icon collision root cause — see
  MOD_CHANGELOG.md).
- **`character/EnemySprite.java`** — the existing edition-restriction loot check gained an
  `EXEMPT`-logging else-branch for the pre-existing boss/quest-tagged skip (was silent before).
- **`data/RewardData.java`** — `cardPackShop` case's `colors!=null` branch now passes `this.editions`
  through to `AdventureEventController.generateBoosterByColor()`'s new restricted overload instead
  of the old always-unrestricted call (colored-booster edition-restriction bypass fix).
- **`data/AdventureEventData.java`** — new private `logInnEditions()` helper; `pickWeightedCardBlock()`
  gained a `formatForLogging` parameter (still routes to the same restriction logic, just labeled
  for the new log line); both it and `pickJumpstartCardBlock()` now log the new `[TFR-InnEditions]`
  tag.
- **`data/DialogData.java`** — `ActionData` gained a new `String refreshShopRewardsTrigger` field
  (null = off; non-null = trigger label consumed by `MapStage.refreshAllShopRewards(String)`),
  wired into the copy constructor.
- **`util/MapDialog.java`** — action-execution loop gained one new branch dispatching
  `refreshShopRewardsTrigger` to `stage.refreshAllShopRewards(trigger)`.
- **`util/AdventureEventController.java`** — new `generateBoosterByColor(String, String[])` overload
  building its own `BoosterPack`/`SealedTemplate` with a `fromSets("...")` predicate clause per slot
  (a pre-existing stock `BoosterGenerator` operator) when an edition restriction is supplied; the
  old single-arg method now delegates to it with `null`.
- **`scene/RewardScene.java`** — its 4 existing `EditionProgression.restrictShopRewardsForCurrentTown()`
  call sites (`promptRerollShopType`/`promptUpgradeArmory`/`promptRerollArmory`/`restockShop`) each
  now pass an explicit trigger label instead of relying on a removed default.
- **`stage/MapStage.java`** — its existing `restrictShopRewardsForCurrentTown()` call site (initial
  shop-build) now passes `trigger="init"`; new public `refreshAllShopRewards(String trigger)`
  method (re-derives every `ShopActor`'s rewards in the current town from its existing seed) — see
  MOD_SCOPE.md #55 for why.
- **`util/EconomyBuildings.java`** / **`util/TownRestoration.java`** / **`util/EditionProgression.java`**
  (all 3 mod files, already inventoried below) — `EconomyBuildings.buildOption(NONE,...)` and
  `buildSimpleRepairDialog()`, and `TownRestoration.buildRestoreTownDialog()`/`buildRebuildShopDialog()`,
  each now set `refreshShopRewardsTrigger` on their "yes"/"repair" dialog action (stale
  edition-restriction bake-in fix); `EditionProgression.restrictShopRewardsForCurrentTown()` gained
  a `trigger` parameter (the old 3-arg overload was removed, all 6 call sites updated) plus a
  `reason` field and the town name on its `[TFR-ShopEditions]` log line.

### 2026-08-13 Deck Tester 50x speed, "AI vs. AI - No Watch" headless batch mode, mode rename
- **`gui/control/PlaybackSpeed.java`** (`forge-gui`, shared/global, NOT under `forge/adventure/`) —
  new `SUPERFAST(.02)` enum constant inserted into the existing 3-way speed cycle
  (`NORMAL->FAST->SLOW->NORMAL` → `NORMAL->FAST->SUPERFAST->SLOW->NORMAL`), labeled "50x speed".
  Affects every spectated/AI-vs-AI match in Forge (this control has no per-caller scoping), not just
  Adventure's Deck Tester — user-requested, low-risk (a strictly-faster tier added to an existing
  cycle, no other behavior changed).
- **`toolbox/FCardPanel.java`** (`forge-gui-mobile`, shared UI, NOT under `forge/adventure/`) — a
  pre-existing `== PlaybackSpeed.FAST` animation-skip check extended to also match `SUPERFAST`
  (adversarial-review-adjacent self-catch, not a review finding — the fastest tier needs to skip at
  least as much as FAST, not silently re-enable animation).
- **`scene/ArenaScene.java`** (mod file) — Deck Tester's `boolean simulated` parameter became a
  3-value `DeckTesterMode` enum; new `promptMatchCount()` and `launchDeckTesterBatch()` methods for
  the new "AI vs. AI - No Watch" flow; `promptDeckTester()` gained a `|| !enable` guard.
- **`util/DeckTesterSimulator.java`** (new mod file) — headless AI-vs-AI batch runner, drives
  forge-game's `Match`/`Game` engine directly on a background thread, bypassing
  `HostedMatch`/`MatchController`/`DuelScene` entirely. See MOD_CHANGELOG.md for the adversarial-
  review-caught blocking exception-handling fix.

### 2026-08-13 (later still) Deck Tester real freeze fix, Arena ownership gate, dungeon-loot edition gap, edition status command
- **`util/DeckTesterSimulator.java`** (new mod file) — the earlier round's adversarial-review fix
  only guarded against exceptions; a genuine hang (`Match.createGame()` called synchronously on the
  batch thread, outside the timeout-protected executor) could still freeze the whole batch forever,
  which is what the user hit. `createGame()` moved inside the same per-game executor `startGame()`
  already used; the single blocking `future.get(90s)` replaced with a 500ms poll loop against the
  real deadline. `runBatch()` signature changed `void` → new `DeckTesterSimulator.Handle`
  (an `AtomicBoolean` cancel flag) for the new "End Test" button.
- **`scene/ArenaScene.java`** (mod file) — `launchDeckTesterBatch()` captures the new `Handle` and
  wires an "End Test" button into the progress dialog. `refreshArenaBuildingButtons()`/
  `promptUpgradeArena()` gained a `TownRestoration.isCurrentTownPlayerOwned(...)` check (nested
  inside the pre-existing `arenaUpgradesEnabled` flag, so inert wherever that flag is already off) —
  previously the 5 AI-color capitals showed the same Upgrade-to-Level-2 button as the player's own
  Capitol, same exploit shape the Armory buttons were fixed for on 2026-08-13 (see that entry above).
- **`util/TerritoryControl.java`** (new mod file) — `currentColorAtPoi()` changed `private` → `public`
  (zero behavior change), so `EditionProgression` can reuse it for dungeon-loot restriction below.
- **`util/EditionProgression.java`** (new mod file) — new `restrictDungeonRewardsForCurrentPoi()`,
  keyed off `TerritoryControl.currentColorAtPoi()`; early-returns the source unchanged when
  `editionProgressionEnabled` is off, same fail-open contract as the rest of this class.
- **`character/RewardSprite.java`** (mod file) — `getRewards()` (dungeon treasure/chest pickups) now
  routes through `EditionProgression.restrictDungeonRewardsForCurrentPoi()` before generating -
  previously drew from every edition unconditionally, unlike roaming-monster loot and AI-town shops
  (real gap, found by a background QC-design pass, not a user report).
- **`util/ResourceSpawns.java`** (new mod file) — `checkPickup()` switched from an exact-tile-
  equality check on the player sprite's raw (corner) `getX()/getY()` to a real distance check from
  the sprite's center (matching how `WorldStage`'s nav-arrow already computes it) to the spawn
  tile's center, plus a small added tolerance (`PICKUP_RADIUS_TILES = 0.75`). User report: "I feel
  like I run over it a few times before it picks up" — the corner-vs-center gap was the actual bug.
- **`stage/ConsoleCommandInterpreter.java`** (mod file) — new `edition status` command: dumps every
  color's shard, the player's unlocked editions, and (if standing at a PoI) that PoI's current
  territory color - a QC-design-agent proposal, on-demand alternative to grepping `forge.log` for
  the right `[TFR-ShopEditions]`/`[TFR-LootEditions]` line.

### 2026-08-13 (late night 2) Grandmaster rename, tiered enemy names, holistic-review fixes
- **`data/EnemyData.java`** / **`data/ConfigData.java`** / **`character/EnemySprite.java`** (mod
  files) — new `tierDisplayName()`/`getTieredDisplayName()` + `showEnemyTierInName` flag.
- **`scene/DuelScene.java`** — tiered opponent nameplate/boss-dialog titles (raw for event duels);
  Deck Tester matches no longer write duel statistics (`fixedDeck` discriminator).
- **`stage/WorldStage.java`** — vs-screen names tiered; roaming-enemy save now stores the raw
  `name` field instead of `getName()` (pre-existing nameOverride save/load collision fix).
- **`stage/MapStage.java`** / **`scene/ArenaScene.java`** / **`scene/WorldStandingsScene.java`** /
  **`util/EconomyBuildings.java`** / **`util/TerritoryControl.java`** /
  **`pointofintrest/PointOfInterestChanges.java`** — display-site swaps, guardTierDisplayName
  delegation, Grandmaster label text/comments.
- **`util/EditionProgression.java`** — dungeon-chest restriction fixes: authored `editions` themes
  pass through untouched; non-shard territory colors ("waste"/"player"/"ocean") now fall back to
  NEUTRAL instead of silently unrestricting.
- **`util/DeckTesterSimulator.java`** — End Test abort no longer tallied as a completed draw;
  abandoned games stopped via `setGameOver(Draw)` (stock SimulateMatch's own mechanism).
- **`util/Config.java`** — null-guard on `commanderDecks` in `starterDeck()`'s pre-existing
  Pile→Commander fall-through (armed by this plane's Commander-mode removal).
- **`stage/ConsoleCommandInterpreter.java`** — "edition status" gated on isInMap() (stale
  rootPoint from the overworld).
- **`toolbox/FCardPanel.java`** / **`gui/control/PlaybackSpeed.java`** (shared files, entries
  above) — comment date corrections only (08-14 → 08-13).

### 2026-08-13 (late night 3) FoW threshold fix, castle strength, printing remap, renames, icons, shops
- **`world/World.java`** — `claimWastelandRing()` gained an optional `outClaimedTiles` output
  param (old signature delegates with null); new `isLandTile()`/cached land-tile denominator for
  `checkFogOfWarStage2()`; new `revealPlayerOwnedTiles()`/`resetFogOfWarToOwnership()`; new
  `[TFR-FoW]` logging; `cachedLandTileTotal` reset added to both `load()` and `generateNew()`
  (adversarial-review fix); `redrawAllPoiMarkers()` special-cases the Capitol POI's own sprite.
- **`util/TerritoryControl.java`** — new `AI_CASTLE_PULL_WEIGHT`/`AI_CASTLE_EXCLUSION_RADIUS_TILES`
  constants, applied only to the 5 AI castle pull sources; Capitol daily-expansion block now
  advances its radius only when a ring claims something and reveals exactly the claimed tiles.
  An initial companion change (`rivalCastleKeepSkip()`, applying the castle exclusion to
  `repaintBiomeAroundTown()`) was added then fully reverted after adversarial review found it
  caused a permanent territory-radius/actual-paint desync near rival castles - see
  MOD_CHANGELOG.md for the full writeup.
- **`util/TownRestoration.java`** — load-time Capitol vision sweep uses the new
  `revealPlayerOwnedTiles()` instead of a blind radius-disc reveal.
- **`stage/WorldStage.java`** — the `[TFR-Intrusion]` roll moved below the `spawnDelay` gate (was
  running every frame); `load()` gained a null-guard for an unresolvable saved roaming-enemy name.
- **`util/CardUtil.java`** — new `remapToEditionList()`, called from `generateCards()` and
  `RewardData`'s Union branch; logging deduped per (card, from, to) triple (adversarial-review
  fix).
- **`data/RewardData.java`** — Union branch (both `allCardVariants` and plain paths) now calls
  `CardUtil.remapToEditionList()` before generating the final card.
- **`util/EconomyBuildings.java`** — the 3 Challenge Coin item names removed from
  `NON_MYTHIC_ITEM_POOL` (the Archaeologist expedition table).
- **`stage/ConsoleCommandInterpreter.java`** — `give wood`/`give stone` now play
  `SoundEffectType.CoinsDrop` + log `[TFR-Give]`; new `fog reset` command.

### 2026-08-14 Territory pacing split, Guard Info dialog, dialog text-wrap fix, Spellsmith editions
- **`util/MapDialog.java`** — shared `DialogData` option-button renderer now prefixes every button
  label with `[%88]` (text-wrap fix, see MOD_CHANGELOG.md).
- **`util/TerritoryControl.java`** (mod file, inventoried below) — `EXPANSION_TILES_PER_DAY` split
  into 3 rates (AI castles unchanged at 9/day, new `CAPITOL_EXPANSION_TILES_PER_DAY = 1`, ordinary
  towns moved to a day-tracked 1-tile/7-days mechanism via `World.townLastGrowthDay`). Also:
  `dispatch()`'s hardcoded "Adept `<Color>` Wizard" replaced with a weighted tier roll
  (`rollDispatchMageTier()`) + a new `pickGrandmasterMage()` (that color's own Mythic-tier roaming
  pool, since no color has a named Grandmaster wizard).
- **`world/World.java`** — new `townLastGrowthDay` field (`Map<String, Integer>`, get/set/save/
  load/NG+-clear(), same pattern as `townTerritoryRadius` immediately above it).
- **`util/EconomyBuildings.java`** (mod file, inventoried below) — new `buildGuardInfoDialog()` +
  "Info" button on the Manage Guards dialog.
- **`util/ColorReputation.java`** — new `isSpellsmithAccessible(color)` (Happy/Partner only).
- **`scene/SpellSmithScene.java`** — edition filter now branches player-owned-town vs. AI-color-town
  (via `EditionProgression.getEditionsForColor()`) instead of always using the player's own
  unlockedEditions.
- **`stage/MapStage.java`** — "spellsmith" collision case gated on `isSpellsmithAccessible()`,
  showing a blocking dialog below Happy/Partner standing instead of opening the scene.

### Trivial / non-gameplay
- **`.gitignore`** — stopped ignoring `.claude/skills/` specifically so project skills travel with
  the repo, while still ignoring the rest of `.claude/`. Not engine code, listed for completeness.

### 2026-08-14 (later) Color Defeat endgame consequence, colorless spawn mix-in, 8 dead enemy refs
- **`util/TerritoryControl.java`** (mod file, inventoried below) — new `defeatColor(World, String)`
  (the whole endgame consequence: full-map terrain/town revert to neutral via
  `neutralizeTerritoryOutsideRadius(color, castlePos, 0, ...)` + per-POI `transformInto()`,
  `regenerateDoodadsForBiome("waste")`, reputation penalty, forced-ally-targeting), new public
  `onCastleQuestFlagSet(String, int)` and `castleCompleteFlagName(String)`. `maxActiveMagesPerColor()`
  gained a `World` parameter (+1 cap per `World.getDefeatedColorCount()`) and `rollDispatchMageTier()`
  gained one too (tier-shift via new `dispatchTierCumulative(World)`) - every call site updated.
  `dispatch()`'s target-selection was restructured to hoist `candidates`/`weights`/`originalRoll`/
  `totalWeight` above the (now-conditional) weighted-pick block so the forced-player-targeting branch
  can bypass it while the existing `[TFR-Targeting]` diagnostic log below still compiles.
  `processDaysPassed()` and `buildPullSources()` both skip a color once `World.isColorDefeated()`.
- **`world/World.java`** — new `defeatedColors`/`forcedPlayerTargetPending` (`Set<String>`) with
  get/set/save (`storeObject`)/load (`readObject` + `containsKey` guard)/new-game-`.clear()`, same
  persistence pattern as `colorNextAttackDay` immediately above them.
- **`util/ColorReputation.java`** — new `applyColorDefeatPenalty(color)`: flat -50
  (`DEFEAT_PENALTY_HALF_POINTS = -100`), deliberately NOT zero-sum (the class's own net-zero
  invariant is documented as being for duel events specifically).
- **`stage/MapStage.java`** — `setQuestFlag()` now also calls `TerritoryControl.onCastleQuestFlagSet()`
  (the one real call site every castle's boss-defeat dialog action fires).
- **`stage/ConsoleCommandInterpreter.java`** — new `defeat castle <color>` command, **testing-only,
  marked for removal** once the feature is playtested (user request 2026-08-14) - replicates the
  real flag-write + quest notification, then calls `defeatColor()` directly.
- **`stage/WorldStage.java`** — new `PLAYER_COLORLESS_MIX_CHANCE` (8%): `handleMonsterSpawn()` can
  now substitute the colorless/Wasteland roster for a roll on the player's own biome, independent of
  the existing foreign-color intrusion mechanism.

### 2026-08-14 (even later) Adversarial-review fixes, in-flight-mage fix, SpellSmith/Arena/Torch/Armory/Guard-dialog/shop-reroll round
- **`util/TerritoryControl.java`** (mod file, inventoried above) — 9 fixes from adversarial review
  (`onCastleQuestFlagSet()`'s real hook moved OUT of this file entirely, to `player/AdventurePlayer.
  java` - see below; `repairMissingCapitals()`/`processTerritoryExpansion()` both gained
  `isColorDefeated()` skips; `defeatColor()` no longer calls `regenerateDoodadsForBiome()`, clears
  its own `forcedPlayerTargetPending` entry, and its ally-arming comment corrected; `dispatch()`'s
  forced-target Capitol add now deduped; `dispatchTierCumulative()`'s `grandmasterShare` no longer
  dead code; `findNearbyForeignColor()` gained an `isColorDefeated()` check). Separately, a real
  playtest found ANOTHER bug the review missed: `onMageArrived()` now checks `isColorDefeated()`
  first (before even the Capitol-defense branch) so an already-in-flight mage from a just-defeated
  color can't still capture a town or trigger the Capitol's forced duel.
- **`player/AdventurePlayer.java`** — `setQuestFlag()` now calls `TerritoryControl.
  onCastleQuestFlagSet()` (the REAL call site the boss-defeat dialog action fires, via
  `Current.player().setQuestFlag()` - `stage/MapStage.java`'s identically-named but unrelated
  method was the original, incorrect hook, reverted below).
- **`stage/MapStage.java`** — the incorrect `onCastleQuestFlagSet()` hook removed from
  `setQuestFlag()` (see above). Separately: `rerollShopType()` now requires
  `EconomyBuildings.isBoosterShop(candidateData) == currentIsBooster` (Booster/regular shops kept
  separate on reroll, MOD_SCOPE.md #32); both `refreshAllShopRewards()` and the initial-load shop
  generation now call `EconomyBuildings.injectGuaranteedTorchIfOwed()`.
- **`stage/ConsoleCommandInterpreter.java`** — `defeat castle <color>` now calls `Current.player().
  setQuestFlag()` directly (the real path) instead of manually replicating the old, wrong one.
- **`scene/SpellSmithScene.java`** — new shared `currentEditionRestriction()` helper; both
  `visibleEditions()` (previously unbranched - the actual bug) and `filterResults()` now call it.
- **`scene/RewardScene.java`** — `promptRerollShopType()`/`promptUpgradeArmory()`/
  `promptRerollArmory()` all now call `EconomyBuildings.injectGuaranteedTorchIfOwed()`; the
  `BuyButton` click listener now marks the Torch guarantee fulfilled on purchase.
- **`character/ShopActor.java`** — the old direct-to-inventory Torch grant removed from
  `onPlayerCollide()`'s default case entirely (unused `AdventurePlayer`/`GameHUD` imports removed
  too - caught by checkstyle).
- **`util/EconomyBuildings.java`** — new `injectGuaranteedTorchIfOwed()`; Guards dialog's Info/Close
  buttons now `addHalfButton()`-paired instead of full-width-stacked; new `addTableRow()` +
  `buildGuardInfoDialog()`'s content now wrapped in a `ScrollPane`.
- **`util/TownRestoration.java`** — `buildRebuildShopDialog()`'s body text no longer repeats the
  cost (Arena/Spellsmith/Shard Trader all share this template).
- **`util/AdventureQuestController.java`** (first tracked edit here, 2026-08-18, MOD_SCOPE.md
  #79) — `updateQuestsWin(EnemySprite, ArrayList<EnemySprite>)` now calls `DungeonRotation.
  onDungeonClear(TileMapScene.instance().rootPoint)` right after it computes its own
  `allEnemiesCleared` boolean for quest "Clear" objectives, nested inside the existing
  `enemies != null` branch specifically (the single-enemy overworld-duel overload of this same
  method passes `enemies=null`, and a bare `allEnemiesCleared` check would misfire on every
  ordinary overworld win since that boolean defaults `true` with no list to check against).
- **`util/TownRestoration.java`** — reputation bonus for upgrading a town to the Capitol
  (`upgradeToCapitol()`, see the #13/#1 entries above) raised from +1 to +2 (2026-08-18, user
  spec) - `newChanges.addMapReputation(oldChanges.getMapReputation() + 2)`, was `+ 1`.

### Shared (non-plane-scoped) card data
- **`forge-gui/res/adventure/common/custom_cards/tibalt_boss_effect.txt`** (2026-08-22) — real
  bug fix, not a mod feature: the 11-15 D20 result was chaining `DBDamageBis` into `DBChangeZone`
  (a random-graveyard-creature reanimation onto the caster's own battlefield) before `DBCleanup`,
  a silent bonus effect the card's own Oracle text never mentions ("Tibalt deals seven damage to a
  creature chosen at random" - nothing about reanimating anything). Now chains straight to
  `DBCleanup`, so 11-15 only deals damage, matching the documented text. Genuinely shared (custom
  card scripts load into the global card database, not per-plane) - no plane-scoped alternative
  exists, per `CLAUDE.md`'s exception clause. Found by comparing against a fix on an external fork
  (`github.com/tchntm43/forge`, "mods" branch) the user asked to review; confirmed as a real
  behavioral bug rather than a stylistic diff before applying.
  **Follow-up (2026-08-22, post-v1.00 review):** the fix above only changed the SubAbility chain -
  `SVar:DBDamage`'s own `SpellDescription$` (the text `RollDiceEffect.makeFormatedDescription()`
  actually shows the player in the boss-fight roll tooltip) still promised "Then Tibalt returns a
  random creature card to the battlefield." Removed that clause so the tooltip matches both the
  Oracle text (already correct) and the real, no-longer-reanimating behavior.

## New files (won't conflict with an upstream merge, but worth an inventory)

Under `forge-gui-mobile/src/forge/adventure/util/` - upstream doesn't have these paths, so there's
nothing to reconcile, but they're stock-adjacent code (not mod-plane assets) so they're listed here
rather than assumed-safe by omission:
`ColorReputation.java` (#1), `DungeonRotation.java` (#15, rotating dungeons/caves),
`QuestExpiry.java` (#16, side-quest timers),
`EconomyBuildings.java`, `ResourceDisplayActor.java`,
`ResourceSpawns.java` (random overworld resource pickups), `RubbleOverlay.java`,
`TerritoryControl.java`, `TimeOfDayActor.java`, `TownRestoration.java`,
`DeckTesterSimulator.java` (#20/#52, "AI vs. AI - No Watch" headless batch mode, 2026-08-13),
`EditionProgression.java` (#4, Progressive Set Unlocks - edition sharding + the clone-and-restrict
RewardData mechanism, 2026-08-12).
(`TownCountActor.java` existed briefly, removed the same day - see `MOD_CHANGELOG.md`'s "World
Standings page" entry.)

Under `forge-gui-mobile/src/forge/adventure/scene/`, same reasoning:
`WorldStandingsScene.java` (#7) - its own JSON layout lives in the mod's plane folder
(`The Forsaken Realms/ui/world_standings.json`), not `common/ui/`, so that part needs no tracking
here either - see "Everything else" below. `ResearchScene.java` (#4, 2026-08-12) - same reasoning,
its own layout lives at `The Forsaken Realms/ui/research.json`/`research_portrait.json`.

## Everything else (not tracked here - genuinely safe)

Every file under `forge-gui/res/adventure/The Forsaken Realms/` is mod-owned content (JSON
overrides, custom art, maps) - upstream Forge has no path collisions with that folder at all, so
none of it needs tracking here. See `MOD_SCOPE.md`/`MOD_CHANGELOG.md` for what's in it and why.

## Retroactive entries — ledger-gap audit, 2026-08-19 (found during the 2.0.15 upstream merge)

A file-by-file verification pass while merging upstream `forge-2.0.15` (commit `06019e99eed6`)
found these stock-engine edits that never got their entries when their rounds shipped (full
reasoning for each lives in `MOD_CHANGELOG.md`, rounds 10-17):

- **`forge-game/src/main/java/forge/game/Game.java`** (MOD_SCOPE.md #73) — new `rerollAnte()`
  method: returns every player's current ante to their library and re-picks via the existing
  `chooseCardsForAnte()`, honoring the match's ante-rarity/basic-land rules. Only invoked through
  the ante-reveal dialog's re-roll supplier; no stock code path calls it.
- **`forge-gui/src/main/java/forge/gui/interfaces/IGuiGame.java`** (#73) — new `revealAnteCards()`
  DEFAULT method delegating to plain `reveal()`, so every stock client behaves exactly as before;
  exists purely as an override point for the Adventure ante-re-roll UI.
- **`forge-gui/src/main/java/forge/gui/control/FControlGameEventHandler.java`** (#73) —
  `visit(GameEventAnteCardsSelected)` now routes through `getGui().revealAnteCards(...)`, passing a
  `Game.rerollAnte()` supplier.
- **`forge-gui-mobile/src/forge/screens/match/MatchController.java`** (#73-#75) —
  `revealAnteCards()` override: Adventure-plane-gated re-roll confirm dialog with escalating shard
  cost (`TuningData.anteRerollBaseShardCost`/`anteRerollEscalationRate` via
  `EconomyBuildings.scaledCost()`), post-choice affordability check, `[TFR-AnteReroll]` logging.
- **`forge-gui-mobile/src/forge/adventure/scene/EventScene.java`** (#75/#76) — Inn tournaments:
  Ante removed from all tournament matches; opt-in "simulate AI matches" checkbox (off by default,
  placed above the entry-fee button) runs real `Match`/`Game` AI-vs-AI resolution instead of the
  stock coin flip, `[TFR-InnAISim]` logging.
- **`forge-gui-mobile/src/forge/adventure/scene/NewGameScene.java`** (#70) — race-selection "?"
  help button: dialog listing each race's four starting expansions and how difficulty affects the
  number granted.
- **`forge-gui/src/main/java/forge/localinstance/properties/ForgeConstants.java`** (#76) — new
  `ADV_WORLDGEN_BG_FILE` constant (world-generation background image path).
- **`forge-gui-mobile/src/forge/assets/FSkinTexture.java`** (#76) — new `ADV_WORLDGEN_BG` entry
  backing the world-gen background.
- **`forge-gui-mobile/src/forge/screens/TransitionScreen.java`** (#76) — world-generation screen
  uses the user's `Main_Image.png` background; loading screens use the `Icon.png`-derived art.
- **`forge-gui-mobile-dev/src/forge/app/GameLauncher.java`** (#76) — running-window/taskbar icon:
  loads `res/skins/default/adv_icon_{256,128,64,32,16}.png` as absolute paths and calls
  `config.setWindowIcon()`; nothing set a window icon before.

New-files inventory additions (same reasoning as the "New files" section above):
`forge-gui-mobile/src/forge/adventure/scene/InfoTextScene.java` (#63, scrollable info-text scene
replacing broken oversized Dialogs; layouts live in the plane's `ui/info_text*.json`) and
`forge-gui-mobile/src/forge/adventure/data/TuningData.java` (#63/#74, numeric balance knobs loaded
from the plane's `config tables/settings.json`).

### 2026-09-06 Looted-dungeon despawn timer (round 128)

- **`forge-gui-mobile/src/forge/adventure/stage/MapStage.java`** — the private
  `clearDungeonIfEmptied()` (added 2026-08-30) is now `applyDungeonExitRules()` and branches: loot
  still on the floor returns early as before; all loot gone with enemies still alive calls the new
  `DungeonRotation.onDungeonLooted()`; nothing left at all keeps the existing `onDungeonClear()`
  path and its round-122 `[TFR-DungeonClear]` gate. One call site, unchanged, in `exitDungeon()`.
- **`forge-gui-mobile/src/forge/adventure/world/World.java`** — new persisted
  `Map<String,Integer> poiLootedDay` + `getPoiLootedDay()`, alongside the existing
  `poiDespawnDay`/`poiRespawnDay`/`poiFailedAttempts`: same `SaveFileData.storeObject`/`readObject`
  pattern, same `containsKey` load guard (so pre-round-128 saves load unchanged), and cleared in
  `generateNew()`'s reset block with the other three.
- **`forge-gui-mobile/src/forge/adventure/util/DungeonRotation.java`** (mod-new file, listed here
  because the round touches stock files with it) — new `onDungeonLooted()`; `hidePoi()`,
  `activateFromReserve()` and `onQuestTargetBound()`'s force-spawn branch also clear the new marker.
- **`forge-gui-mobile/src/forge/adventure/data/TuningData.java`** (mod-new) — new
  `dungeonLootedDespawnFactor` (0.5), read from the plane's `config tables/settings.json`.

### 2026-09-06 Stale pickup labels + winged enemies (round 129)

- **`forge-gui-mobile/src/forge/adventure/stage/GameStage.java`** - new tracked `statusMessages`
  list with `addStatusMessage(Actor)` / `clearStatusMessages()`. Floating pickup labels used to be
  added straight to the stage by `AdventurePlayer.addStatusMessage()`, so nothing ever removed one
  whose 3-second action had not finished when the player left the map; the next map loaded into the
  `MapStage` singleton resumed it. `[TFR-StatusMessage]`.
- **`forge-gui-mobile/src/forge/adventure/player/AdventurePlayer.java`** - `addStatusMessage()` now
  hands the label to `getCurrentGameStage().addStatusMessage(...)` instead of `addActor(...)`.
- **`forge-gui-mobile/src/forge/adventure/stage/MapStage.java`** - `loadMap()` calls
  `clearStatusMessages()` beside the existing actor sweep.
- **`forge-gui-mobile/src/forge/adventure/stage/WorldStage.java`** - `clearCache()` clears both
  stages' labels, next to round 126's `cancelPendingActions()` pair.
- Plane data (not an engine file, noted for the round): 51 `enemies.json` entries gain
  `"flying": true`. `flying` is a MOVEMENT flag - a flying enemy skips the collision test and the
  navigation mesh and beelines at the player - not the MTG keyword.

### 2026-09-06 Genetic deck override gate (round 130)

- **`forge-gui-mobile/src/forge/adventure/data/ConfigData.java`** - new
  `disableGeneticDeckOverrides` (default **false**, so stock planes are untouched; only this
  plane's config.json sets it true).
- **`forge-gui-mobile/src/forge/adventure/data/EnemyData.java`** - `generateDeck()` clears
  `canUseGeneticAI` when that flag is on, which disables BOTH of upstream's Hard/Insane deck
  substitutions at once: the LDA archetype branch here, and the
  `DeckgenUtil.getRandomOrPreconOrThemeDeck` branch inside `CardUtil.getDeck()` that the same
  boolean is passed into. Plus a `private static` once-per-session log guard
  (`[TFR-DeckOverride]`); the class's explicit `serialVersionUID` (round 90) means that cannot
  move the save format.
- Not changed, deliberately: `DuelScene`'s genetic fallback for a MISSING deck file (an error
  path), and `CardUtil.getDeck`'s `isFantasyMode` half (Chaos mode).

### 2026-09-07 Capital-visit flag + quest offer gate (round 132)

- **`forge-gui-mobile/src/forge/adventure/scene/TileMapScene.java`** - sets
  `visitedCapital_<colour>` on entering a `type: "capital"` POI whose name resolves through
  `ColorReputation.colorOfTown()`, beside the existing Ring City / surviving-town entry flags.
  Drives quests 87-91 (both their completion objective and their offer gate). `[TFR-MainQuest]`.
- **`forge-gui-mobile/src/forge/adventure/util/AdventureQuestController.java`** - new out-of-band
  `requiresCharacterFlagUnset` template gate (`questRequiresFlagUnset` map + `flagGateBlocks()`),
  populated by the same untyped quests.json pass that reads `offerProbability`, and applied both in
  the tag-matching filter and in the no-tag-match fallback. Deliberately NOT a field on
  `AdventureQuestData` - see that class's own note on save corruption.

### 2026-09-07 Arena payout rebuild (round 133)

- **`forge-gui-mobile/src/forge/adventure/scene/ArenaScene.java`** - new `defeatedThisBracket`
  (every opponent beaten this bracket, in round order) and `capitolPayoutBracket` (set from the
  same `tierWeighted` expression round 125 uses). `done()` pays one rare+ card themed to EACH
  beaten opponent for Player-Capitol-level-1 and AI-capital brackets, where the pre-existing drop
  paid a single card themed to the last one and only in Challenge mode. `[TFR-ArenaPayout]`.
  Mutually exclusive with the Challenge drop, which requires `challengeMode`.
- Plane data (not engine files, noted for the round): the `arena` property's reward tables in the
  five AI capital maps and `player_capital.tmx` are now 200/150/150 gold (the engine sums tables
  0..roundsWon-1, so cumulative 200/350/500) plus each arena's own guaranteed win item. The Player
  Capitol's twelve probabilistic item rolls are gone. `arenaChallenge` (level 2) is untouched.

### 2026-09-07 Medal slot, Arena payout tiers, Torch banner (round 134)

- **`forge-gui-mobile/src/forge/adventure/scene/ArenaScene.java`** - `capitolPayoutBracket` widened
  to `!isChallenge && fromBuilding && (playerOwnedArena || isAiCapitalArena())` (a level-2 arena in
  Normal mode plays the level-1 tables and must pay the level-1 way); new
  `challengePayoutBracket` (level-2 Challenging, two-Mythic cap on the themed cards) and
  `chestArenaBracket` (the standalone Illegal Arena, bonus roll 0.4/Uncommon instead of
  0.3/Common). The bonus-item roll lives in `done()` because a reward table cannot cap an item
  across rounds.
- **`forge-gui-mobile/src/forge/adventure/util/ChestEvents.java`** - the Illegal Arena's tables are
  now 200/150/150 gold plus its existing win item, instead of two empty tables and an item.
- **`forge-gui-mobile/src/forge/adventure/stage/ConsoleCommandInterpreter.java`** - the Torch pulse
  banner is gated on a new `torchPulseSeen` character flag (first use only).
- Plane data: `ui/inventory.json` + `ui/inventory_portrait.json` gain `Equipment_Medal`;
  `world/items.json` Jewel of Blessings 30,000/Uncommon -> 12,000/Rare;
  `maps/map/towns/player_capital.tmx` `arenaChallenge` rebuilt (300/200/300 gold, four item tiers
  0.25/0.40/0.15/0.05, one guaranteed win item, card entries removed).

### 2026-09-07 Tier-title display + weekly arena win (round 135)

- **`forge-gui-mobile/src/forge/adventure/data/EnemyData.java`** - `getTieredDisplayName()` strips
  ANY of the four tier labels from the front of a name, not only one that already matches this
  enemy's tier, so a stale title left by the round-116/118 re-tier cannot reach the screen. New
  `TIER_LABELS`. Identity is untouched - the raw name still keys quests, `.tmx` references,
  deck numbers and the save's kill-count/coin-ransom maps.
- **`forge-gui-mobile/src/forge/adventure/world/World.java`** - new persisted
  `Map<String,Integer> arenaWinWeek` + `getArenaWinWeek()` + `getCurrentWeek()` (day/7), following
  the poi* maps' store/read/containsKey/clear pattern. `World` is `SaveFileContent`, not
  `java.io.Serializable`, so the field cannot affect any save format.
- **`forge-gui-mobile/src/forge/adventure/scene/ArenaScene.java`** - `weeklyArenaKey()`
  (`<POI id>:L1|:L2`, null for a bracket with no POI) and the check at the top of `done()`: a full
  bracket win records the week, and a second full win at the same venue in the same week is
  refused with a notification and no payout. `[TFR-ArenaWeekly]`.

### 2026-09-07 Arena two-item cap (round 136)

- **`forge-gui-mobile/src/forge/adventure/scene/ArenaScene.java`** - new `capArenaItems(data, max)`
  called from `done()`: keeps at most two Item rewards, the two with the highest catalog `cost`,
  removing the rest back-to-front. Applied to the whole assembled payout (round tables + champion
  bounty + bonus roll) because only the total is capped, and deliberately BEFORE the Bronze Coin
  ransom reclaim, which returns the player's own item rather than paying loot.

### 2026-09-07 Granted equipment slots (round 137)

- **`forge-gui-mobile/src/forge/adventure/data/ItemData.java`** - new `grantsEquipmentSlot`, the
  slot name an item unlocks while worn. The class has an explicit serialVersionUID, so this cannot
  move the save format.
- **`forge-gui-mobile/src/forge/adventure/player/AdventurePlayer.java`** - `grantedEquipmentSlots()`,
  `slotCandidates()`, `dropUngrantedSlots()`, and `equip()` reworked to fill the first free
  candidate slot and to unequip from whichever candidate actually holds the item. `equip()` now
  also clears `isEquipped` on a DISPLACED item, which it never did before. `[TFR-EquipSlot]`.
- **`forge-gui-mobile/src/forge/adventure/scene/InventoryScene.java`** - a `*2` paperdoll slot is
  hidden unless something currently grants it.

### 2026-09-07 Teleporter reprice + exact (un-scaled) costs (round 138)

- **`forge-gui-mobile/src/forge/adventure/util/EconomyBuildings.java`** (mod file) - `buildCostFor()`
  gained its first location-dependent entry: `teleporterCost()` returns 100 shards (a scaled base,
  75/100/125/150 across Easy..Insane) at the Capitol and an exact 10 shards in a town.
  `MAX_TOWN_TELEPORTERS` 4 -> 5, so the network is six sites. New `exactCostLabel()`,
  `canAffordExactCost()` and `spendExactCostAction()` sit beside the 2026-08-12 multi-resource cost
  core as its un-scaled siblings, for prices pinned to a literal figure rather than to a base -
  Insane's x1.5 cannot land on 10 from any integer. `buildOption()` resolves the label, the
  affordability check and the deduction from one flag so they still cannot disagree.

### 2026-09-07 Cave champions + war champions (round 139)

- **`forge-gui-mobile/src/forge/adventure/data/ConfigData.java`** - new `caveChampionChance`
  (float, 0 = off), the per-cave chance of hosting one arena-exclusive champion.
- **`forge-gui-mobile/src/forge/adventure/util/Config.java`** - loads
  `config tables/war_champions.json` into a new `WarChampionData`, same plane-local /
  fallback-to-common pattern as spawn_tier_weighting.json; absent leaves it null (feature off).
- **`forge-gui-mobile/src/forge/adventure/data/BiomeData.java`** - `getEnemy()` appends the
  biome colour's war champions AFTER its difficulty filter (every arena champion is difficulty 3,
  which rank() only reaches at 150 wins) and, after the weighting branches, grants them a
  combined weight computed from the rest of the distribution so their share stays at the
  configured percentage as the tier targets move.
- **`forge-gui-mobile/src/forge/adventure/world/World.java`** - new persisted
  `Map<String,String> caveChampion` + `getCaveChampion()`, following the poi* maps'
  store/read/containsKey/clear pattern. Records BOTH outcomes of a cave's roll so re-entry can
  neither re-roll nor farm. `World` is `SaveFileContent`, not `java.io.Serializable`.
- **`forge-gui-mobile/src/forge/adventure/stage/MapStage.java`** - `prepareCaveChampion()` runs
  before the layer loop and picks one enemy placement for promotion; the `case "enemy"` branch
  swaps that placement's EnemyData after the territory re-theme. Bosses and quest-tagged enemies
  are never displaced. `[TFR-CaveChampion]`.
- New mod files: `data/WarChampionData.java`, `util/WarChampions.java`, `util/CaveChampions.java`.

### 2026-09-07 Review fixes S1-1/S2-4/S2-6 and the round-141 batch

- **`forge-gui-mobile/src/forge/adventure/world/WorldSave.java`** - S1-1: the world-load catch no
  longer regenerates; it logs `[TFR-Load] WORLD LOAD FAILED`, prints the exception and returns
  false. New `getLastLoadError()`/`clearLastLoadError()` and `removePointOfInterestChanges()`.
- **`forge-gui-mobile/src/forge/adventure/world/World.java`** - S2-4: new `purgePoiState()`,
  forgetting every id-keyed record a re-keyed POI leaves behind.
- **`forge-gui-mobile/src/forge/adventure/util/TerritoryControl.java`** - S2-4:
  `forgetTownState()` and its call from the capture/sack/revert path.
- **`forge-gui-mobile/src/forge/adventure/util/TownRestoration.java`** - S2-4: the same destroy on
  `captureTownForPlayer()`.
- **`forge-gui-mobile/src/forge/adventure/util/Config.java`** - S2-6: `fatalDataError` recorded
  when config.json or settings.json exists but does not parse.
- **`forge-gui-mobile/src/forge/adventure/scene/SaveLoadScene.java`** - shows both of the above.
- **`forge-gui-mobile/src/forge/adventure/scene/ArenaScene.java`** - round 141:
  `weeklyArenaLocked()`/`notifyWeeklyArenaLocked()` gate ENTRY at the button, the click and the
  fee point, replacing round 135's payout-only gate.
- **`forge-gui-mobile/src/forge/adventure/scene/InventoryScene.java`** - round 141: `itemLocation`
  is cleared on every refresh (it never was - a repeatable-gold sell exploit), `setSelected(null)`
  after sell/delete, and sell() verifies the player still holds the item.
- **`forge-gui-mobile/src/forge/adventure/data/RewardData.java`** - round 141: new `cardNames`
  pool field, drawing `count` distinct cards at random. Card-side twin of `itemNames`.
- **`forge-gui-mobile/src/forge/adventure/util/ChestEvents.java`** - round 141:
  `pickRandomArchmage()` falls back to arena-exclusive enemies with 100+ life, so Arzakon and
  Nephilim Epochal stop being unreachable.

### 2026-09-07 Frontier spawns (round 142)

- **`forge-gui-mobile/src/forge/adventure/data/BiomeData.java`** - `getEnemy()` also injects
  `FrontierSpawns.injectFor(name, filteredEnemies, difficultyFactor)` and grants it a share.
  Both injected groups (war champions, frontier spawns) are now weighted against the ordinary
  pool total captured before either is added, so their configured shares are independent.
- **`forge-gui-mobile/src/forge/adventure/util/Config.java`** - loads
  `config tables/frontier_spawns.json` into a new `FrontierSpawnData`; absent leaves it null (off).
- New mod files: `data/FrontierSpawnData.java`, `util/FrontierSpawns.java`.

### 2026-09-07 S4-6 and reputation with the player's own colours (round 143)

- **`forge-gui-mobile/src/forge/Adventure.java`** - the render loop's
  `catch (IllegalStateException | NullPointerException)` no longer silences outright. First
  occurrence of each distinct exception (class + top stack frame) is logged with its trace, then a
  count every 600 repeats. `[TFR-Render]`. Closes code review S4-6.
- **`forge-gui-mobile/src/forge/adventure/data/DialogData.java`** - new ActionData field
  `addColorReputationPlayerColors` (displayed points).
- **`forge-gui-mobile/src/forge/adventure/util/MapDialog.java`** - handles it.
- **`forge-gui-mobile/src/forge/adventure/util/ColorReputation.java`** - new
  `addToPlayerColors(displayPoints, why)`: a FLAT add to each colour of the player's own identity,
  deliberately not the zero-sum applyPattern() wheel (a five-colour player would net zero).

### 2026-09-07 Save format version + memory line (round 144)

- **`forge-gui-mobile/src/forge/adventure/world/WorldSave.java`** - `SAVE_FORMAT_VERSION` /
  `MIN_READABLE_SAVE_FORMAT`, written into mainData by `save()` and checked at the top of `load()`
  BEFORE any sub-object is read. A refusal sets `lastLoadError`, which the menu already surfaces.
  Absent key reads as version 1, so older saves are unaffected. Code review 4.7.
- **`forge-gui-mobile/src/forge/adventure/stage/WorldStage.java`** - `[TFR-Mem]` native/Java heap
  line on the day tick, next to `[TFR-DayTick]`. Code review 4.1.

### 2026-09-07 Roaming guards (round 145)

- **`forge-gui-mobile/src/forge/adventure/player/AdventurePlayer.java`** - holds the roster
  (`getRoamingGuards()`), saved/loaded through RoamingGuards, cleared in clear(). New
  `clearDeck(int)` and `setDeck(int, name, cardList)` for the guard deck round-trip.
- **`forge-gui-mobile/src/forge/adventure/scene/DuelScene.java`** - `useGuardLoadout(deck, life)`:
  the "player" seat can fight with a deck that is in no deck slot, at its own starting life.
  Cleared by initDuels() on every ordinary duel so it cannot leak into the player's next fight.
- **`forge-gui-mobile/src/forge/adventure/stage/WorldStage.java`** - five edits: the
  `currentMobIsGuardDuel` flag, interception before `TerritoryControl.onMageArrived()`, the
  per-frame `RoamingGuardRuntime.update()` on the same clock as the mages, `startGuardDuel()` /
  `simulateGuardDuel()`, and the guard branch at the top of `setWinner()`.
- **`forge-gui-mobile/src/forge/adventure/util/EconomyBuildings.java`** - Capitol-only Local/Roaming
  fork in `openManageGuardsDialog()`; the original dialog is now `openLocalGuardsDialog()`,
  unchanged. Four dialog helpers relaxed to package-private for RoamingGuardUI. New
  `payRoamingGuards()` in the weekly salary sweep.
- **`forge-gui-mobile/src/forge/adventure/util/DeckTesterSimulator.java`** - `runBatch` overload
  taking a starting life per seat, so a simulated guard fight matches a watched one.
- **`forge-gui-mobile/src/forge/adventure/util/Config.java`** - loads
  `config tables/roaming_guards.json`; absent leaves the feature off.
- New mod files: `data/RoamingGuardData.java`, `data/RoamingGuardConfig.java`,
  `util/RoamingGuards.java`, `util/RoamingGuardUI.java`, `util/RoamingGuardRuntime.java`.

### 2026-09-08 Roaming guard fixes + balance sheet (rounds 146-147)

- **`forge-gui-mobile/src/forge/adventure/scene/RewardScene.java`** - `enter()` re-opens the
  roaming-guard roster when returning from its Info scene (one-shot flag, same shape as the
  existing pendingEmptyBoosterNote).
- **`forge-gui-mobile/src/forge/adventure/scene/MapViewScene.java`** - the Details overlay also
  labels each player-owned town with its garrison (local guards plus any roaming guard assigned
  there), behind the same fog-of-war gate the Under Attack label uses.
- **`forge-gui-mobile/src/forge/adventure/scene/WorldStandingsScene.java`** - `balanceSheet` button.
- **`forge-gui-mobile/src/forge/adventure/stage/WorldStage.java`** - a guard duel fights an
  ante-free clone of the mage.
- **`forge-gui-mobile/src/forge/adventure/util/EconomyBuildings.java`** - `weeklyMineOutput()` /
  `weeklyBankInterest()` for the balance sheet, Balance Sheet buttons on the Bank and Exchange
  dialogs, and no salary for an unarmed roaming guard.
- New mod file: `util/BalanceSheet.java`.

### 2026-09-08 Weekly resource ledger + guard engagement colors (round 148)

- **`forge-gui-mobile/src/forge/adventure/player/AdventurePlayer.java`** - the four resource
  mutators (`takeGold`, `takeShards`, `setShards`, `takeWood`, `takeStone`) report the actual delta
  to `ResourceLedger`, and `defeated()` reports the gold it burns by direct field write. Holds a
  `ResourceLedger.Book`, saved/loaded/cleared beside the roaming guards.
- **`forge-gui-mobile/src/forge/adventure/util/EconomyBuildings.java`** - `processDaysPassed` and
  `payRoamingGuards` declare which ledger bucket their payouts belong to; the bank dialog's
  deposit/withdraw and the Exchange's trade declare IGNORED.
- New mod file: `util/ResourceLedger.java`.

### 2026-09-08 Constructed starter decks generated from race editions (round 149)

- **`forge-gui-mobile/src/forge/adventure/util/CardUtil.java`** - `generateDeck`/`getDeck` gained an
  edition-LIST flavour with a `restrictRewards` flag that stamps the mainDeck/template reward
  filters as well as the jumpstart pack pool. The single-`CardEdition` overloads delegate with the
  flag off, so existing behavior is unchanged.
- **`forge-gui-mobile/src/forge/adventure/util/EditionProgression.java`** - `raceEditionCodes(int)`.
- **`forge-gui-mobile/src/forge/adventure/util/Config.java`** - `starterDeck(..., int race)`; the
  Constructed branch builds from the race's expansions and falls back to an unrestricted rebuild if
  the result is under `minDeckSize`.
- **`forge-gui-mobile/src/forge/adventure/world/WorldSave.java`** - passes the race through.

### 2026-09-08 Standard + Pile starter decks follow the race sets (round 150)

- **`forge-gui-mobile/src/forge/adventure/util/Config.java`** - `racedStarterDeck()` (requested sets
  -> race's four -> unrestricted, logged at each widening), used by the Standard, Constructed and
  Pile branches of `starterDeck`.
- **`forge-gui-mobile/src/forge/adventure/scene/NewGameScene.java`** - Standard's starter-edition
  dropdown lists the chosen race's expansions plus an "all of them" entry and is rebuilt on race
  change; `getStartingEdition()` reads that list.

### 2026-09-08 Playtest fixes for the generated starter decks (round 151)

- **`forge-gui-mobile/src/forge/adventure/util/CardUtil.java`** - the card predicate requires rarity
  AND edition on one printing when editions are constrained (rarity-only behavior unchanged);
  `remapToEditionList` gained a rarity-preference overload; `generateCards` honours
  `RewardData.maxCopies`; deck generation stamps that at 4.
- **`forge-gui-mobile/src/forge/adventure/data/RewardData.java`** - `maxCopies` field + copy ctor.
- **`forge-gui-mobile/src/forge/adventure/stage/GameHUD.java`** - `clearNotifications()` clears the
  pane's queued Actions, not just the label.
- **`forge-gui-mobile/src/forge/adventure/scene/InfoTextScene.java`** - the decorative Window frame
  is `Touchable.disabled` so its toFront() cannot bury the page.
- **`forge-gui-mobile/src/forge/adventure/player/AdventurePlayer.java`** - `grantRingGift("all")` is
  once per character, gated on a `ringGiftGranted` flag.

### 2026-09-08 Guard duel result + item dialog + guard travel (round 152)

- **`forge-gui-mobile/src/forge/adventure/scene/DuelScene.java`** - when `hostedMatch.getGame()` is
  already null in GameEnd(), the winner is read from `hostedMatch.getMatch()` (which outlives the
  game) instead of defaulting to false. Fixes every watched AI-vs-AI duel being scored a loss.
- **`forge-gui-mobile/src/forge/adventure/scene/InventoryScene.java`** - the use-confirmation dialog
  is rebuilt per item instead of cached in a field, and its label wraps.
- **`forge-gui-mobile/src/forge/adventure/scene/MapViewScene.java`** - roaming guard dots; minZoom
  0.25 -> 0.12.

## Upstream merge log

- **2026-12-16 - merged upstream `master` @ `da421d4c337` (Forge 2.0.17-SNAPSHOT, 12.16 daily; 62 first-parent commits
  since `909943efef7`; round 1136).** Twenty-one text conflicts and four silent ones - see "Round 1136" above and
  `C:\CLAUDE\PROJECTS\TFR1\notes\r1136\conflicts.md`. Base install `E:\GAMES\Forge_2`: `build.txt` `2026-12-16
  18:14:21`, `CHANGES.txt` headed by #13354 (`da421d4c337`; the install's `en-US.properties` matches it and not its
  parent, and its `MapViewScene.class` holds the commit's `typeLabel`). Upstream's tip after a fetch is `da421d4c337`;
  the next merge starts after it.

- **2026-12-10 - merged upstream `master` @ `909943efef7` (Forge 2.0.17-SNAPSHOT, 12.09 daily; 80 first-parent commits
  since `b6f011636d5`; round 1133).** Fifteen text conflicts and three silent ones - see "Round 1133" above and
  `C:\CLAUDE\PROJECTS\TFR1\notes\r1133\conflicts.md`. Base install `E:\GAMES\Forge_2`: `build.txt` `2026-12-09
  18:16:59`, `CHANGES.txt` headed by #13282 (`909943efef7`; the install holds its `rogue_commander_banlist.txt`,
  `RogueCustomDeckGenerator$CommanderInfo` and `getManaGroup`, which its parent lacks). The next upstream commit,
  `c900f0df1aa` (#13251), is not in the install (its data files match `909943efef7`'s); the next merge starts after
  `909943efef7`.

- **2026-12-01 - merged upstream `master` @ `b6f011636d5` (Forge 2.0.17-SNAPSHOT, 12.01 daily; 35 first-parent commits
  since `6c75e33a404`; round 1121).** Two text conflicts, none from the compile - see "Round 1121" above and
  `C:\CLAUDE\PROJECTS\TFR1\notes\r1121\conflicts.md`. Base install `E:\GAMES\Forge_2`: `build.txt` `2026-12-01
  18:21:50`, jars `2.0.17-SNAPSHOT-12.01`, `CHANGES.txt` headed by #13167 (`b6f011636d5`; its card file matches the
  install's `cardsfolder.zip`). Upstream's tip `692908ca845` (Duel Commander #12090) is not in the install (its
  `en-US.properties` strings, `DuelCommander.txt` and `GameType` entry are missing there); the next merge starts after
  `b6f011636d5`.

- **2026-11-28 - merged upstream `master` @ `6c75e33a404` (Forge 2.0.17-SNAPSHOT, 11.28 daily; 52 first-parent commits
  since `6a8f0ad6601`; round 1104).** Twenty text conflicts, none from the compile - see "Round 1104" above and
  `C:\CLAUDE\PROJECTS\TFR1\notes\r1104\conflicts.md`. One user choice: upstream's Excluded Sets taken on TFR's plane.
  Base install `E:\GAMES\Forge_2`: `build.txt` `2026-11-28 18:15:25`, jars `2.0.17-SNAPSHOT-11.28`, `CHANGES.txt` headed
  by #13111 (`6c75e33a404`; the install jar holds its `AiPlayDecision.WouldBeRecast` and
  `ComputerUtilCost.checkExileFromHandCost`, which its parent `4d1c49dfb09` lacks). `6c75e33a404` was upstream's tip
  after a fresh fetch, so the next merge starts after it.

- **2026-11-23 - merged upstream `master` @ `6a8f0ad6601` (Forge 2.0.17-SNAPSHOT, 11.23 daily; 57 first-parent commits
  since `d9ae6615afc`; round 1096).** Twelve text conflicts and two the compile found - see "Round 1096" above and
  `C:\CLAUDE\PROJECTS\TFR1\notes\r1096\conflicts.md`. Base install `E:\GAMES\Forge_2`: `build.txt` `2026-11-23 18:16:33`,
  jars `2.0.17-SNAPSHOT-11.23`, `CHANGES.txt` headed by #13013 (`6a8f0ad6601`; its `en-US.properties` and
  `ProtocolMethod.class` match the install). The next upstream commit, `5a041810364` (#13031), is not in the install
  (its edition file matches `6a8f0ad6601`'s); the next merge starts after `6a8f0ad6601`. (Round 1049, the 11.18 merge of
  `d9ae6615afc`, is recorded in its own entry above.)

- **2026-11-14 - merged upstream `master` @ `a8695ac23e2` (Forge 2.0.17-SNAPSHOT, 11.13 daily; 49 first-parent commits
  since `7d0acc8aa92`; round 1031).** Ten text conflicts - see "Round 1031" above. Base install `E:\GAMES\Forge_2`:
  `build.txt` `2026-11-13 18:15:27`, jars `2.0.17-SNAPSHOT-11.13`, `CHANGES.txt` headed by #12859 (`a8695ac23e2`). The
  next upstream commit, `3cfec26d1ed` (#12856, 18:39:48 UTC), is not in the install (its 14 edition files match
  `a8695ac23e2`); the next merge starts after `a8695ac23e2`. (Rounds 978 and 994 are recorded in their own entries above.)

- **2026-11-04 - merged upstream `master` @ `a4281f7e58b` (Forge 2.0.16-SNAPSHOT, 11.04 daily; 36 commits since
  `5a09fa8cc5d`; round 961).** One conflict (`RewardData.java`, ours kept) - see "Round 961" above. Base install
  `E:\GAMES\Forge_2`: `build.txt` `2026-11-04 18:16:19`, jars `2.0.16-SNAPSHOT-11.04`, `CHANGES.txt` headed by #12680
  (`a4281f7e58b`). Upstream's head at the fetch was `6e226b123a9` (#12681), one commit past the install; the next merge
  starts after `a4281f7e58b`.

- **2026-10-26 - merged upstream `master` @ `0dc8c66996e` (Forge 2.0.16-SNAPSHOT, 10.26 daily; 78 commits since
  `bc67f70ffbc`; round 769).** 17 conflicts, four of them choices (R1-R4 kept ours, R5 took upstream's) - see "Round
  769" above. Base install `E:\GAMES\Forge_2`: `build.txt` `2026-10-26 18:31:26`, jars 2.0.16-SNAPSHOT (manifest
  `-10.26`); `0dc8c66996e` was upstream's head at the fetch. The next merge starts after `0dc8c66996e`.

- **2026-10-21 - merged upstream `master` @ `bc67f70ffbc` (Forge 2.0.16-SNAPSHOT, 10.21 daily; 53 non-merge commits
  since `ea5fe47050d`; round 701).** Six conflicts, all from `2f2ea0b8e72` - see "Round 701" above. Base install
  `E:\GAMES\Forge_2`: `build.txt` `2026-10-21 18:38:13`, jars 2.0.16-SNAPSHOT, `CHANGES.txt` headed by #12356
  (`bc67f70ffbc`). Upstream's head at the fetch was `ddb4b95510a`, 4 commits past the install; the next merge starts
  after `bc67f70ffbc`.

- **2026-10-04 - merged upstream `master` @ `f9aafc5315e` (Forge 2.0.16-SNAPSHOT, 10.04 daily; 17 first-parent commits
  since `da9e24cb3a0`; round 440).** Two conflicts (`WorldBackground.java`, `World.java`), ours kept - see "Round 440"
  above. Base install `E:\GAMES\Forge_2`: `build.txt` `2026-10-04 21:14:32`, jars 2.0.16-SNAPSHOT, installer APP_VER
  10.04; probe: HAS `f9aafc5315e` (`forge/Graphics.endClip()` returns when `clipDepth == 0`, javap). `f9aafc5315e` was
  upstream's head at the fetch, so the next merge starts after it.

- **2026-10-02 - merged upstream `master` @ `da9e24cb3a0` (Forge 2.0.16-SNAPSHOT, 10.01 daily; 10 first-parent commits
  since `fd5c996b843`; round 403).** Three conflicts (`AdventureQuestData.java`, `DialogData.java`, `UIScene.java`) -
  see "Round 403" above. Base install `E:\GAMES\Forge_2`: `build.txt` `2026-10-01 18:28:31`, jars 2.0.16-SNAPSHOT;
  probes: HAS `da9e24cb3a0` (`forge/gamemodes/net/ProtocolGuiGame.class`), LACKS `d381b8765b8`
  (`forge/game/staticability/StaticAbilityDrawFromBottom.class`). The next merge starts at `d381b8765b8` (upstream head
  at the fetch: `fb4d8091126`).

- **2026-10-01 - merged upstream `master` @ `fd5c996b843` (Forge 2.0.16-SNAPSHOT, 09.30 daily; round 385).** Five
  conflicts (`Forge.java`, `TransitionScreen.java`, `RewardActor.java`, `RewardScene.java`, `ArenaScene.java`) - see
  "Round 385" above. Base install `E:\GAMES\Forge_2`: `build.txt` `2026-09-30 18:27:14`, jars 2.0.16-SNAPSHOT; probes:
  HAS `fd5c996b843` (`dungeonMasterQuestGiven` in `AdventurePlayer.class`), LACKS `07adf4d5483` (`nlDeckUrlGhostText`
  in `res/languages/en-US.properties`). The next merge starts at `07adf4d5483` (upstream head at the fetch:
  `153b545fa43`).

- **2026-09-26 - merged upstream `master` @ `95dc682bf92` (Forge 2.0.15-SNAPSHOT, 09.26 daily; 30 first-parent
  commits / 43 in all since `3a1b16089da`; round 353).** Three conflicts (`MapStage.java`, `Reward.java`,
  `FBufferedImage.java`) - see "Round 353: the 09.26 engine merge" above. Base install `E:\GAMES\Forge_2`:
  `.installationinformation` `2.0.15-SNAPSHOT-09.26`, `build.txt` `2026-09-26 18:23:27`; probes: HAS `95dc682bf92`
  (`forge/util/storage/StorageBase` in `CardCollections.class`) and `394f56f42a5` (`GameLog.markMatchStartIfNeeded`);
  `95dc682bf92` was upstream's head at the fetch, so the next merge starts after it.

- **2026-09-23 - merged upstream `master` @ `3a1b16089da` (Forge 2.0.15-SNAPSHOT, 09.23 daily; 12 first-parent
  commits / 27 in all since `6eb449b787d`; round 316).** Three conflicts (`Adventure.java`, `DeckEditScene.java`,
  `GameHUD.java`) - see "Round 316: the 09.23 engine merge" above. Base install `E:\GAMES\Forge_2`:
  `.installationinformation` `2.0.15-SNAPSHOT-09.23`, `build.txt` `2026-09-23 18:26:42`; probes: HAS `56c6e67fb7d`
  (`emperor_apatzec_intli_iv.txt`) and `3a1b16089da` (`isMacroActive` in `PlayerControllerHuman.class`), LACKS
  `ac48090d4f3` (`MagicFest 2027.txt`, PF27). The three commits after it (`ac48090d4f3`, `b16b077ce1f`,
  `ed0333fecb1`) are the next merge's first items. Nothing under `res/adventure` or Android changed upstream.
- **2026-09-10 - merged upstream `master` @ `06a3c05731c` (Forge 2.0.15-SNAPSHOT, 09.09 daily; 35 commits,
  162 files, 122 `.java` since the previous merge point `6155ef58a50`).** **One conflict** - `UIScene.enter()`:
  upstream `b09a3d3f009` replaced the last-screenshot backdrop body with a pixelating-shader `BaseDrawable` on the
  lines carrying the mod's `Forge.lastPreview != null` guard (2026-08-26); resolved by keeping the guard above
  upstream's body, with a merge note in the comment.
  - The base install `E:\GAMES\Forge_2` is this exact commit: `.installationinformation` `2.0.15-SNAPSHOT-09.09`,
    `build.txt` `2026-09-09 18:24:56`; probes: HAS `c8630845165` (`withering_curse.txt`) and `8aa0c3d0a35`
    (`Reality Fracture.txt`), LACKS `43e6b5a1397` (`dead_ringers.txt`). The 22 upstream commits after it were
    deliberately NOT merged (ten carry Java: UIScene backdrop/deck-editor colours `e6476f9ee7b`, edition code on the
    rewards screen `63852c37ae0`, server-URL dialog on mobile `a5f4f9e4796`, auto-pass network `5b4ae4601a2`,
    GdxRuntimeException buffer fix `a8cf0d3b78c`, bulk image download `e79c785f809`, online draft polish
    `2481801e679`) - they are the next merge's first item.
  - Files touched by both sides, all auto-merged except UIScene, mod-added lines re-checked and all present:
    `forge-game/.../player/Player.java` 11, `Forge.java` 7, `UIScene.java` 50, `en-US.properties` 5,
    `ForgeConstants.java` 7, `ForgePreferences.java` 4.
  - Upstream's changes worth knowing about, per file this doc tracks: `Forge.java` gained the CDN language
    download flow and the adventure-mode CDN-popup suppression (`7a55a0bcee7`); `UIScene.java` the shader backdrop
    and scene disposal on exit; `Player.java` lost six hidden-keyword lines (`cda00a3b96f`); `ForgeConstants`/
    `ForgePreferences` gained CDN language keys. `forge-gui/pom.xml` adds `gson 2.13.2`.
  - Nothing under `res/adventure` changed upstream in this range; no Android file either.
- **2026-09-06 - merged upstream `master` @ `6155ef58a50` (Forge 2.0.15-SNAPSHOT, 09.06 daily;
  14 commits, 37 files, 15 `.java` since the previous merge point `042b3267af7`).** **Zero
  conflicts** - all seven files both sides had touched auto-merged.
  - The base install `E:\GAMES\Forge_2` was already at this daily (`.installationinformation`:
    `forge-installer-2.0.15-SNAPSHOT-09.06.jar`, `build.txt` `2026-09-06 18:21:40`). Content
    probes place it at upstream `53a103721d6` exactly - it HAS `53a103721d6`'s `exhume.txt` edit
    and LACKS the tip's `Crypt_of_Broken_Rules.tmx` - so the daily is 13 of the 14 commits. The
    14th is data-only (Realm of Legends plane) with no `.java`, so repo and install run identical
    engine code.
  - Files touched by both sides, all auto-merged, 354 mod-added lines re-checked and all present:
    `GameLauncher` 19, `Forge` 4, `SaveLoadScene` 43, `UIScene` 50, `GameHUD` 227, `SaveFileData` 4,
    `FSkin` 7. The merge delta on each was also read in the other direction: only upstream hunks.
  - Upstream's changes worth knowing about, per file this doc tracks:
    - `UIScene.java` - upstream appended `FrameRate.getInstance().sampleAdventure(stage.getBatch(),
      Forge.showFPS)` to `render()`. The mod's round-120 `toFront()` z-order re-assert in `act()`,
      its `dialogBodyMaxWidth()` wrap and its `Forge.lastPreview` null guard in `enter()` are all
      outside that hunk and untouched.
    - `GameHUD.java` - the stage no longer borrows `gameStage.getBatch()`; it builds its own and
      exposes the game stage's through a new `getBatch()` override, so callers are unaffected. The
      singleton is created once per process, so the extra `SpriteBatch` is not a per-load leak.
    - `Forge.java` - `delayedSwitchBack()` -> `delayedSwitchBack(String title, String message)`,
      four new `FrameRate.updateHistoricalPeak()` calls, `HIGH_SPRITES_CAP` 700 -> 800, scene
      imports collapsed to `forge.adventure.scene.*`. The mod's four added lines are elsewhere.
    - `SaveLoadScene.java` - new `showMessage(title, message)` used by the above.
    - `SaveFileData.java` - the one `delayedSwitchBack` call site, updated by upstream itself.
    - `GameLauncher.java` - `Lwjgl3ApplicationConfiguration.useGlfwAsync()` replaces the
      `SharedLibraryLoader.isMac` GLFW check; the mod's window-icon block is untouched.
    - `FSkin.java` - a `/` separator added to five theme-missing messages; the mod's `mkdirs()`
      fix for the skins cache dir is intact.
  - Stock files the mod does not edit, changed by upstream and worth noting because they change
    play: `AiBlockController` (won't block with creatures that die before dealing damage) and
    `ChangeZoneAi` (shared fetches when other players have nothing to retrieve).
  - Android identity: upstream's delta contains **no** Android file. The full revert-watch list in
    ANDROID_RELEASE.md was re-checked anyway and every item is intact (manifest package,
    `app_name`, publicfileprovider authority, Sentry deleted/disabled, `GITHUB_FORGE_URL`,
    `GitLogs`/`AssetsDownloader` `tfr-v` markers, `ASSETS_DIR`, `RES_PKG_FALLBACK`, the
    `setUsingAppDirectory` sniff, `AutoUpdater` force-disabled).
  - No edition-code renames (only `Reality Fracture.txt` changed, in place). `README.md` untouched
    by upstream - no "keep ours" resolution needed this round.
  - **Shared (non-plane-scoped) note:** the tip commit fixes
    `forge-gui/res/adventure/common/sprites/enemy/beast/smallmammals/weasel.atlas` (first line said
    `rabbit.png`). The 09.06 daily predates the fix and the packager takes `adventure/common` from
    `BASE_INSTALL`, so the plane's two weasel enemies still render as a rabbit until the base
    install is refreshed. Upstream's bug, upstream's fix, no mod action.
  - `engineBuildVersion` bumped to `2.0.15-SNAPSHOT-09.06` in the plane's config.json. Round 127 in
    MOD_CHANGELOG.md.

- **2026-09-04 - merged upstream `master` @ `042b3267af7` (Forge 2.0.15-SNAPSHOT, 09.05 daily
  build = the exact commit `E:\GAMES\Forge_2` was built from; 25 commits, 101 files, 63 `.java`
  since the previous merge point `c817743ecbd`).** One textual conflict:
  - `WorldSaveHeader.java`: the round-90 `serialVersionUID` pin vs upstream's new comment on
    `previewImageWidth` - kept OURS (the pin), adopted the comment.
  Thirteen files touched by both sides auto-merged; every mod-added line verified present
  afterwards (2,010 lines, 0 missing). Android identity files unchanged by upstream. No edition
  code renames. Round 114 in MOD_CHANGELOG.md.

- **2026-09-02 — merged upstream `master` @ `c817743ecbd` (Forge 2.0.15-SNAPSHOT, 09.01 daily
  build - the exact commit `E:\GAMES\Forge_2` was built from; 34 commits, 133 files, 80 `.java`
  since the previous merge point `8c7e9afb8e6`).** Four textual conflicts, all one cause: upstream
  renamed `Forge.takeScreenshot()` -> `ScreenUtil.getInstance().takeScreenshot()` and
  `Assets.getFileHandle()` -> `Forge.getAssets().getFileHandle()` on lines the mod had extended.
  - `ArenaScene.java`, `MapStage.java`, `WorldStage.java` (x1 each): the `TransitionScreen` duel
    intro line where the mod passes `getTieredDisplayName()` and `.withEnemyStatKey()` - kept OURS,
    adopted the `ScreenUtil` call. The mod's other `Forge.takeScreenshot()` sites in the same files
    (Arena rematch/leave, Capitol-defense and chest duels, console `teleport`) were outside the
    conflicts and were renamed by hand, as was the mod-new `EconomyBuildings.travelTo()`.
  - `WorldStage.java` imports: upstream added `GameScene` on the line the mod added `InfoTextScene`
    - kept both.
  - `WorldStage.java` POI-entry block: the mod's color-standing entry bar, capital toll and
    Legendary warning checks precede upstream's new `OverlayText` "L O A D I N G" + `startPause(1f)`
    wrapper around `autoSave/loadPOI/checkOut/visit` - kept the mod's checks (each `continue`s
    before the load) and adopted upstream's wrapper for the load itself.
  - `FSkin.java`: the mod's `mkdirs()` fix for the missing skins cache dir (2026-08-19) vs
    upstream's accessor rename - kept the fix with the new accessor.
  - Verified: a script re-checked every mod-added line (merge-base -> round 83) in the 19 files
    both sides touched - 4,422 lines, all present, the only differences being the six deliberate
    rewrites above. Android identity trio, `GITHUB_FORGE_URL`, `AssetsDownloader` tags,
    `forge-gui-android/pom.xml` stamps, icons, splash, `Zone.java`: none in upstream's delta, all
    intact. `README.md` untouched by upstream.
  - Data consequence: Conflux's edition code is now `CFX` (`Alias=CON`). The plane's 20 `CON`
    references (enemy reward `editions`, `Kaleidostone|CON` item printing, 17 legend decks) were
    swept to `CFX` - plane data, so not otherwise tracked here, but the trigger was upstream.
  - `engineBuildVersion` bumped to `2.0.15-SNAPSHOT-09.01` in the plane's config.json.
  - `standalone-packaging/build_standalone.py` (not an engine file; listed because it gates
    deploys): the static-asset marker now includes `BASE_INSTALL/build.txt`'s stamp, so a
    same-jar-name snapshot reinstall forces the full stock-asset copy.

- **2026-08-27 — merged upstream `master` @ `8c7e9afb8e6` (Forge 2.0.15-SNAPSHOT, 08.26 daily
  build; 55 commits, 160 files since the previous merge point `06019e99eed6`).** Seven textual
  conflicts across four Java files plus two binary PNGs:
  - `GameStage.java` (×2): upstream rewrote movement input around per-source vectors
    (`keyboardInput`/`controllerInput`/`touchInput`/`touchKnobInput`) with a central every-frame
    gate that zeroes everything while paused / dialog-up / controls-frozen. That gate SUBSUMES the
    mod's 2026-08-09 `dialogOnlyInput` guards on touch-steering and keyDown movement, so both
    hunks took upstream's side (a comment at the gate records the subsumption). The mod's
    Capitol-defense check, showDialog `stop()`, and touchDown/touchDragged early-outs all
    survived outside the conflicts.
  - `DuelScene.java` (×2): upstream's `Localizer localizer` local-variable refactor vs the mod's
    Auto-Sell/Buy Back buttons and tiered boss names - kept the mod's logic, adopted the
    `localizer` naming. Upstream's plain `enemy.getName()` in the boss intro rejected in favor of
    the mod's `enemy.getTieredDisplayName()`.
  - `SettingsScene.java` (×2): same localizer refactor vs the mod's Fog of War and Inn-tournament
    simulation setting rows - kept both rows, adopted `localizer`.
  - `TransitionScreen.java`: upstream draws its new full-art logo at 1x with landscape
    recentering; the fork keeps its 300x300 TFR icon, so the mod's 4x sizing + worldgen skip
    stayed (kept HEAD).
  - `adv_logo.png`: kept the fork's TFR icon (round-16 rebrand) over upstream's new logo art.
  - `sprite_adventure.png`: upstream's art refresh grew the atlas 304x606 -> 320x620 and redrew
    the lower half; `FSkinProp` regions unchanged. Took upstream's atlas and re-baked the TFR
    icon into `ICO_ADVLOGO` (2,2,300,300); pixel-verified logo region == ours, everything
    outside == upstream.
  - Auto-merged art worth knowing about: upstream's adventure art refresh (`title_bg.png` /
    `title_bg_portrait.png` start-menu background, `adv_bg_*.jpg` duel backdrops,
    `adv_bg_splash.png`, shop/tavern/arena `common/ui` art) came in clean - the fork never
    touched those files, and the plane has no overrides for them. `engineBuildVersion` bumped to
    `2.0.15-SNAPSHOT-08.26` in the plane's config.json.

- **2026-08-19 — merged upstream `master` @ `06019e99eed6` (Forge 2.0.15-SNAPSHOT, 2.0.15-08.19
  daily build; 200 commits, 732 files since merge-base `8c52e257e999`).** Only two textual
  conflicts: `GameLauncher.java` (upstream consolidated `setHdpiMode` while we added the
  window-icon block next to it - kept both, one `setHdpiMode`) and `QuestLogScene.java` (upstream
  added quest tracking with a `[BLACK]`/gradient header on the same line as our `QuestExpiry`
  countdown suffix - combined: `headerCode + name + suffix`). Everything else auto-merged; a
  12-agent verification pass confirmed every documented mod edit above survived and is still
  invoked. Upstream's only overlaps with mod-edited files were benign: `isAndroid()`→`isMobile()`
  swaps (World.java, adventure Config.java), an additive `PointOfInterest.getCenter()` +
  nav-arrow accuracy fix (WorldStage.java), a desktop-only pause-music checkbox
  (SettingsScene.java), mindslave/counter-cleanup refactors in untouched regions of `Game.java`,
  and a whitespace fix in `MatchController.java`. Our 61 hand-extracted round-22 card files and
  the resynced `buildingsbosses.atlas` were byte-identical to upstream's canonical copies.

## Standalone-game identity round (2026-08-19, MOD_SCOPE.md #89 part 2)

- **`forge-gui/src/main/java/forge/localinstance/properties/ForgeProfileProperties.java`** —
  the fork's data-dir identity: `getDefaultDirs()` now defaults to `ForsakenRealms` app folders
  (originally `ForgottenRealms`; renamed with the round-53 "Forsaken Realms" rebrand, commit
  3180f4aa6b7 - update greps accordingly)
  (`%APPDATA%\ForsakenRealms` / `%LOCALAPPDATA%\ForsakenRealms\Cache` on Windows, equivalent
  renames on mac/linux) so a stock Forge install on the same machine is never touched; new private
  `getStockForgeCacheDir()` reproduces upstream's unrebranded cache logic, and `load()`'s
  `cardPicsDir` DEFAULT now points at stock Forge's `pics/cards` (user decision 2026-08-19: card
  art is gigabytes and must be shared with an existing Forge install rather than re-downloaded);
  `save()`'s default-comparison updated to match. A `forge.profile.properties` file still
  overrides all of it. NOTE for dev machines: 2.0.15+ builds of this fork read/write
  `%APPDATA%\ForgottenRealms` — existing test saves under `%APPDATA%\Forge\adventure\The
  Forsaken Realms` must be copied over once (the old 2.0.14 install at `E:\GAMES\FORGE` is
  unaffected, its jars predate this change).
- **`forge-gui-mobile/src/forge/adventure/stage/MapStage.java`** — round 286 changed
  `applyDefaultReactionRange()` from `boolean` to an int returning `REACTION_NONE` / `REACTION_THREAT` /
  `REACTION_PURSUE`, and `loadObjects()` keeps two counters so the `[TFR-Threat]` line no longer reports
  round 279's pursue-only fills as "reacted to nothing". Behaviour of the fills themselves is unchanged —
  this is diagnostics only. Upstream conflict note: if a merge reverts the signature, the two cases collapse
  back into one misleading count; the fills must stay independent (honouring an authored `threatRange` never
  meant leaving `pursueRange` at zero, which was the round-279 bug).
- **`forge-gui-mobile/src/forge/adventure/scene/RewardScene.java`** — round 285 added
  `layoutPortraitModButtons()` and one call to it between the `case Shop:` visibility switch and the
  card-fitting loop, where it adjusts `yOff`/`targetHeight`/`targetArea`. In PORTRAIT the mod buttons
  (Storage / Re-roll / Guards / Upgrade / Re-assign / Blueprint / Destroy) become a bottom block
  instead of `placeModButton()`'s upward stack, which overlapped the card grid. Upstream conflict
  notes: the reservation MUST stay after the switch and before the loop — earlier and the button
  visibilities are unknown, later and the grid has already been fitted; `targetArea` must be
  recomputed alongside `targetHeight` or the fitting loop's `newArea <= targetArea` test silently
  keeps the old budget; and the block's geometry is taken from the `cards` actor, so it follows the
  grid if that layout ever moves. Landscape still goes through `placeModButton()` unchanged.
- **`forge-gui-mobile/src/forge/assets/AssetsDownloader.java`** — round 284 added `localAssetsZip()` and
  routed the asset extraction through it: a hand-placed `assets.zip` found on the device is extracted instead
  of downloading, which is the only way to test a build whose GitHub release does not exist yet (the URL is
  built from the APK's own versionName, so an unreleased version always 404s). Accepted ONLY when the zip's
  `res/build.txt` equals the APK's, which is this file's existing matched-pair rule, so a stale zip in
  Downloads cannot be extracted over good assets; the file is copied before `extract()`, which deletes the zip
  it is handed. The download prompt is wrapped in `if (localZip == null)`. Upstream conflict note: the wrap and
  the `downloadAndUnzip()` call site are the two places a merge will touch — keep the prompt skipped and keep
  the copy, or testers lose their 210 MB file on the first run.
- **`forge-gui-mobile/src/forge/assets/AssetsDownloader.java`** — round 282 added `isRemoteNewer()` and
  routed BOTH `verifyUpdatable` assignments through it, replacing stock's
  `!versionString.equals(version)`. Stock asks whether the installed version DIFFERS from the newest
  published release, so any build ahead of the latest tag is offered a DOWNGRADE on every launch — a 1.13
  test APK against `tfr-v1.12` downloaded the 1.12 APK, and since stock deliberately exits after
  `openFile(installer)` the game appeared to close on "update" while Android refused the install
  (versionCode 11200 < 11300). Segments compare numerically; anything unparseable ("GIT", SNAPSHOT) keeps
  stock's inequality, so the only changed behavior is local-ahead-of-remote. Upstream conflict note: if a
  merge restores the `equals` test, the symptom returns only for unreleased builds, which is precisely when
  nobody is watching for it. Also in this file, `checkForUpdates()` gets a
  desktop-only early-out (`if (!GuiBase.isAndroid()) { run(runnable); return; }`) killing the
  stock-Forge updater: on a pinned fork the "New Version Available" prompt would fire on nearly
  every launch (upstream ships daily snapshots) and accepting it downloads PLAIN Forge over the
  game. Every desktop path in the stock method ends in `run(runnable)` anyway — the entire
  remainder of the method is Android asset plumbing — so nothing else changes; Android (not
  shipped) keeps stock behavior. Upstream-merge watch: if upstream ever moves desktop update
  logic out of this method, re-apply the kill there.
- **`forge-gui-mobile-dev/src/forge/app/GameLauncher.java`** — window title `"Forge - <version>"`
  → `"The Forsaken Realms (Forge <version>)"` (rebrand decision 2026-08-19; engine version kept
  visible for bug reports).

New non-engine files (repo root `standalone-packaging/`, no upstream collision):
`build_standalone.py` (one-command package assembly: base install shells + repo jar + slimmed
res/adventure [common + plane only] + git-derived res overlay + docs; self-verifying),
`README.md` + `CREDITS.md` (player-facing, shipped in the package root and mirrored into the
plane folder alongside LICENSE.txt).

## Release-gate round (2026-08-19, MOD_SCOPE.md #89, twenty-seventh round)

- **`forge-gui/src/main/java/forge/localinstance/properties/AbstractPreferences.java`** — bug
  fix: `save()` now mkdirs the parent before writing; on a fresh data dir the preferences/
  folder didn't exist and FileWriter threw FileNotFoundException, silently losing the first
  save on every fresh install's first launch. Upstream-relevant fix (stock Forge has the same
  latent bug on a truly clean machine).
- **`forge-gui-mobile/src/forge/assets/FSkin.java`** — bug fix: `loadLight()` now creates
  `CACHE_SKINS_DIR` when missing (its own comment always said "ensure skins directory exists"
  but nothing did); a fresh cache dir short-circuited every launch to the jar's fallback_skin
  before `res/skins/default` was considered. iOS excluded (read-only bundle). Upstream-relevant.
- **`forge-gui/src/main/java/forge/localinstance/properties/ForgePreferences.java`** — fork
  default: `UI_ANTE` and `UI_ANTE_MATCH_RARITY` default "true" (upstream: "false"); the game is
  balanced around ante (user decision 2026-08-19). Watch on upstream merges: enum default
  strings.
- **`data/SettingData.java`** — `fogOfWarEnabled` initializes true (fork default; the per-plane
  fogOfWar config flag still gates the feature so stock planes unaffected).
- **`data/ConfigData.java`** — two new per-plane fields, both null on stock planes:
  `modVersion` (start-menu version tag) and `welcomePopupText` (one-time welcome dialog).
- **`scene/StartScene.java`** — appends " | TFR - v<modVersion>" to the version label when the
  selected plane sets modVersion.
- **`stage/MapStage.java`** — new `showWelcomePopup(String)` (dungeonFailedDialog idiom, plain
  OK dialog).
- **`scene/TileMapScene.java`** — `initializeDialogs()` shows the welcome popup once per save
  (questFlag `TFR_WelcomeShown`) before quest dialogs.

## v1.00 final playtest round (2026-08-20, MOD_SCOPE.md #89, twenty-eighth round)

- **`data/TuningData.java`** — two new tunables: `sideQuestDays` (default 30) and
  `baseAttackingMagesPerColor` (default 3, Normal-difficulty base).
- **`util/QuestExpiry.java`** — hardcoded `SIDE_QUEST_DAYS = 30` replaced by a
  `TuningData.sideQuestDays` read (no external references existed).
- **`util/TerritoryControl.java`** — `maxActiveMagesPerColor()` difficulty base now
  `TuningData.baseAttackingMagesPerColor` + fixed offsets (Easy -1/Normal 0/Hard +1/Insane +2);
  default reproduces the old `2 + index` ladder exactly. Log line extended.
- **`forge-gui-mobile/src/forge/screens/match/MatchController.java`** — ante re-roll confirm now
  `SOptionPane.showOptionDialog(["Keep","Re-roll"])` so Keep sits left / Re-roll right (user
  request); default selection unchanged (Keep).
- **`scene/DuelScene.java`** — ante Buy Back also re-adds the card to
  `getSelectedDeck().getMain()` (was collection-only).
- **`scene/TileMapScene.java`** — welcome popup skips the "Spawn" POI (tutorial intro dialog
  replaced it there; the intro menu's new Welcome option covers new games).

## Welcome-popup relocation (2026-08-20, MOD_SCOPE.md #89, twenty-ninth round)

- **`scene/TileMapScene.java`** — welcome-popup hook removed entirely (both spawn-dungeon
  placements collided with the tutorial intro dialog; a quests.json option variant soft-locked
  the tutorial).
- **`stage/WorldStage.java`** — new `showWelcomeDialog(String)` (showQuestsFailedDialog idiom).
- **`scene/GameScene.java`** — `enter()` shows the welcome dialog once per save
  (TFR_WelcomeShown) on first world-map entry; Config import added.
- (`stage/MapStage.java`'s `showWelcomePopup()` from round 27 is now uncalled - left in place
  as a harmless utility rather than churning the diff again this close to release.)

## Public-repo identity (2026-08-20, thirtieth round)

- **`README.md`** (repo root) — upstream Forge's readme REPLACED with The Forsaken Realms' own
  page (pitch, features, install, Discord/Ko-fi, build-from-source, Forge credit + GPL). Upstream
  merges will conflict here every time upstream touches their readme - always resolve to OURS.
- Repo renamed/made public: `TheSAguy/mtg-forge-mod` → **`TheSAguy/The-Forsaken-Realms`**
  (old URLs redirect; origin remote + all doc references updated).

## v1.00 feedback round (2026-08-21, thirty-first round)

- **`forge-game/src/main/java/forge/game/Game.java`** — `rerollAnte()` gained a per-Game
  recent-ante memory (ArrayDeque, 5-roll window) and a bounded re-draw loop preferring
  no-repeats + Uncommon-or-better; new private helpers `isUncommonPlus`/`rememberAnteRoll`.
  Only reachable via the adventure ante-re-roll UI - stock clients never call rerollAnte().
- **`world/World.java`** — `mapMarkerKey()`: name-based case for "Eldrazi Prison" ->
  "sidebosshard" minimap glyph (the Story-castle remap sent it to the generic dungeon glyph;
  minimap markers never read POI sprites, which is why four sprite fixes changed nothing there).
- **`util/EconomyBuildings.java` / `util/TownRestoration.java`** — all Wood/Stone cost
  components halved (build table, repair table, upgrade constants, town restore, Capitol).

## v1.01 round (2026-08-21, thirty-second round)

- **`stage/WorldStage.java`** — new `isLegendaryPoi()` + `showLegendaryWarningDialog()` and a
  Legendary gate in `handlePointsOfInterestCollision()` (after the reputation bars, before
  normal entry; Enter replicates the standard autoSave->loadPOI->checkOut->visit sequence).
- **`world/World.java`** — `mapMarkerKey()` Eldrazi name-check generalized to the "Legendary"
  questTag (9 POIs).
- **`scene/DuelScene.java`** — [TFR-AnteResult] probe extended: raw won/lost counts plus
  hasLost/anteZone/humanNotFound from the live Game, discriminating the two remaining suspects
  for the dungeon buy-back skip.

## Android round (2026-08-27, round 61) - engine files touched

Full rationale in MOD_CHANGELOG.md round 61; procedure in ANDROID_RELEASE.md. Files:
`ForgeConstants.java` (GITHUB_FORGE_URL -> fork repo; NETWORK_PLAY_WIKI_URL pinned to
Card-Forge), `AssetsDownloader.java` (tfr-v tags, GitHub release-download URLs, TFR update
message, version.txt stamp guard), `GitLogs.java` (tfr-v tag parse), `Forge.java`
(isUsingAppDirectory package sniff), `Config.java` (default plane prefers The Forsaken
Realms), `ForgeProfileProperties.java` (stock-Forge cardPicsDir default now desktop-only),
`AutoUpdater.java` (force-disabled - fork pins its engine), `HelpMenu.java` (wiki link pinned
to Card-Forge), plus the whole forge-gui-android module (manifest identity, Main.java
strings/paths/authority, pom release profile, icons, fallback skin). Upstream-merge watch:
every one of these is a revert target - see ANDROID_RELEASE.md "Landmines".

## Round 65 (2026-08-29) - save/load state-bleed fixes + player WFC model breakout

- **`stage/GameStage.java`** - the `WorldSave.onLoad()` handler now also clears
  `currentModifications` (the fly/sprint/hide debug-command timers). That map is runtime-only by
  design and correctly never persisted, but nothing told this long-lived singleton the timer was
  stale on a mid-session load, so an active `fly` survived loading a save. No `onRemoveEffect()`
  cleanup needed - the same handler discards and recreates the player Actor, taking any visual
  side effect with it.
- **`stage/WorldBackground.java`** - new `invalidateChunkTexture(chunkX, chunkY)`: disposes a
  chunk's baked GROUND texture and nulls the slot so `getChunkTexture()` lazily rebuilds it.
  Same evict-and-rebuild pattern as `onTileRevealed()`'s off-window branch. This is a SECOND,
  independent per-chunk cache from `chunksSprites`/`chunksSpritesBackground` (decoration Actors) -
  the distinction that caused the bug below.
- **`stage/WorldStage.java`** - new `invalidateBackgroundChunkTexture()` bridge, package-boundary
  twin of the existing `reloadBackgroundChunkObjects()`.
- **`world/WorldSave.java`** - `load()`'s post-load chunk sweep now refreshes BOTH per-chunk
  caches, not just the decoration-Actor one. Real, reported bug: after capturing a neutral town
  (which recolors terrain to the `player` biome) and then loading a save from before the capture
  WITHOUT quitting, the ground stayed player-tinted - only the doodads reverted. The 2026-08-25
  fix added the decoration-Actor half of this sweep; the ground-texture cache was never covered.

  Both bugs share one root cause worth remembering: `WorldStage`/`WorldBackground` are app-session
  singletons that outlive a save load, so ANY build-once cache or runtime timer they hold is a
  bleed-over candidate unless `load()` explicitly resets it. Quitting to the OS always looked fine
  precisely because that tears the singletons down.

### Round 65 addendum (2026-08-29) - VS-screen win/loss record always "0 - 0"

- **`forge-gui-mobile/src/forge/screens/TransitionScreen.java`** - new `enemyStatKey` field +
  fluent `withEnemyStatKey()` setter; the win/loss lookup in `drawBackground()` now keys off it
  instead of `enemyAvatarName`. `enemyAvatarName` was doing double duty as BOTH the on-screen
  label AND the statistics map key - fine in stock Forge where they are the same string, wrong
  here since `showEnemyTierInName` made the label `"Red Wizard (Adept)"` while
  `DuelScene.afterGameEnd()` stores the record under the raw `"Adept Red Wizard"`. Defaults to
  `enemyAvatarName`, so every un-updated caller (and stock planes) behave exactly as before.
- **`stage/WorldStage.java` (x3), `stage/MapStage.java`, `scene/ArenaScene.java`** - the five
  match-transition construction sites that pass `getTieredDisplayName()` as the label now chain
  `.withEnemyStatKey(<sprite>.getName())` to supply the raw identity key alongside it.
  `EventScene.java` deliberately NOT changed: it already passes the raw `getName()` and its own
  bracket records, so it was never affected.

### Round 65 addendum 2 (2026-08-29) - tournaments excluded from win/loss totals

- **`scene/DuelScene.java`** - `afterGameEnd()`'s statistics guard now also requires
  `eventData == null`, excluding Inn tournament matches from `PlayerStatistic.setResult()` and
  (same block) `SpawnTierWeighting.registerKill()`. Tournaments are played with
  `eventData.registeredDeck`, and `completedEvents`/`eventMatchWins()` already counted them
  separately - they were being double-counted into `winLossRecord`. Knock-on: `rank()` (overworld
  spawn difficulty) and the `winLossRatio()`-scaled sell price both read those totals.
- **`forge-gui-mobile/src/forge/screens/TransitionScreen.java`** - the caller-supplied
  `playerRecord`/`enemyRecord` branch and the global-record lookup are now if/else rather than
  the lookup unconditionally overwriting the explicit values; lets EventScene's bracket standings
  actually reach the screen.

### Round 65 addendum 3 (2026-08-29) - New Game / New Game+ statistics reset

- **`player/PlayerStatistic.java`** - `clear()` now also clears `completedEvents`, not just
  `winLossRecord`. Both are persisted/restored; a new game reuses the same final PlayerStatistic
  instance, so event stats leaked across characters.
- **`scene/SaveLoadScene.java`** - the `NewGamePlus` branch now calls
  `Current.player().getStatistic().clear()` with the other per-run resets. That path never calls
  `AdventurePlayer.clear()` (by design - it keeps cards/decks), so nothing else reset stats there.

## Round 66 (2026-08-29) - duel-win Wood/Stone loot tile

- **`character/EnemySprite.java`** - `applyGoldVariance()` now substitutes the Gold reward in
  place (`rewards.set(i, new Reward(Reward.Type.Wood|Stone, amount))`) instead of removing it from
  the array and calling `addWood()`/`addStone()` directly. Routes duel-win resources through the
  ordinary RewardScene/RewardActor loot-tile path (tile, glyph, grant on dismiss via
  `clearGenerated()` -> `AdventurePlayer.addReward()`, which has real Stone/Wood arms). The old
  direct-grant path and its null-icon floating status message are gone; the stale comment that
  justified them (claimed no Reward.Type and no atlas art - both untrue since 2026-08-10/27) is
  replaced with the real history.

## Round 67 (2026-08-30) - coin ransom, neutral town defense, engine crash fix

- **`forge-game/src/main/java/forge/game/zone/Zone.java`** (NEW stock-engine file for this fork)
  - `getCardsAdded()`'s empty-zone fast path returned an immutable `List.of()` while its other
  two returns hand back mutable `ArrayList` copies; `CardProperty.cardHasProperty()`'s
  "ExiledWithSourceLKI" branch sorts the result in place, so that path threw
  `UnsupportedOperationException` and killed the AI's `chooseSpellAbilityToPlay` future mid-turn
  (8 occurrences in one user session log). Now returns `Lists.newArrayList()`. Upstream
  Card-Forge bug, fixed locally - **revert-watch on the next upstream merge.**
- **`util/AdventureEventController.java`** - Jumpstart offer gate 10 -> 25 wins, extracted to
  `JUMPSTART_MAX_WINS`.
- **`player/AdventurePlayer.java`** - new persisted `coinRansomedEnemies` (Set<String>, saved as
  an ArrayList like `unlockedEditions`, containsKey-guarded on load for old saves) +
  `payCoinRansom()`/`owesCoinRansom()`/`reclaimCoinRansom()`/`BRONZE_COIN_ITEM`; new transient
  `suppressDefeatGoldLoss` consumed one-shot inside `defeated()` (gold only - life loss still
  applies). Both cleared in `clear()`.
- **`scene/DuelScene.java`** - "Use Bronze Coin" button on the ante-loss popup beside Buy Back;
  `coinRansomEligible()` (ordinary duels only - no events/Arena/bosses, and requires a coin),
  `payCoinRansomForAll()` (refunds the WHOLE ante, restoring to the active deck like Buy Back
  does, then skips the remaining per-card popups). `showAnteCardPopup()` gained an
  `onCoinRansom` parameter. Reclaim-on-win added to `afterGameEnd()`'s existing guarded funnel.
- **`util/TownRestoration.java`** - new `ARMORY_SHOP_OBJECT_ID` (48) + `hasWorkingArmory()`,
  reading the same `permanentlyBrokenShop_<id>` flag `seedFunctioningNeutralTowns()` writes.
- **`util/TerritoryControl.java`** - `NEUTRAL_TOWN_BASE_DEFENSE` (0.15) /
  `NEUTRAL_TOWN_ARMORY_DEFENSE` (0.05) / `NEUTRAL_TOWN_TARGET_WEIGHT` (0.85) +
  `isFunctioningNeutralTown()`; a defense roll in `onMageArrived()`'s neutral branch (flat repel
  chance, deliberately NOT a modifier on `attackerWinChance()` - see its comment) and the
  targeting weight applied in `dispatch()`'s existing weighted pick.

## Round 70 (2026-08-30) - doodad bleed, cave despawn, restricted-edition art

- **`stage/WorldBackground.java`** - `initialize()` now also clears `stage.getBackgroundSprites()`,
  not just `getSpriteGroup()`. loadChunk() parents doodads into BOTH groups (SpriteLayer ->
  foreground, BackgroundLayer -> background); only the foreground was cleared on reset, so
  background actors from a previous game survived into the next one for every chunk that had been
  loaded, and the array reallocation put them permanently beyond unLoadChunk()'s reach. This is the
  actor-parenting counterpart to round 65's two per-chunk cache resets.
- **`stage/MapStage.java`** - new `clearDungeonIfEmptied()`, called from `exitDungeon()`. Fires
  `DungeonRotation.onDungeonClear()` when a dungeon is left with no live enemies AND no uncollected
  RewardSprites. Previously onDungeonClear had exactly one trigger (the combat win where the killed
  enemy was the last standing), so a dungeon emptied any other way never despawned.
- **`util/MapDialog.java`** - option lists above `MAX_UNSCROLLED_OPTIONS` (6) are wrapped in a
  vertical ScrollPane instead of being added straight to the button table; at or below the
  threshold the original direct-add path is used unchanged, so no existing dialog's layout shifts.
  Also handles the new `DialogData.ActionData.pinShopType` action.
- **`util/CardUtil.java`** - new `remapAwayFromRestrictedEditions()`, called last inside
  `finishCandidate()` (after the variant roll, which can otherwise undo it). Swaps a
  restricted-edition printing for an unrestricted printing of the same card, preferring matching
  rarity and failing open. Needed because `isObtainableNotRestricted` is CARD-level and lets a
  restricted PRINTING through whenever the card has any unrestricted printing.
- **`data/SettingData.java` / `scene/SettingsScene.java`** - new `avoidRestrictedEditionArt`
  (default true) plus its Settings checkbox; `en-US.properties` gains
  `lblAvoidRestrictedEditionArt`.
- **`util/TerritoryControl.java`** - neutral-town [TFR-CaptureOdds] lines now carry a running
  session repel tally with the per-roll accumulated expectation, so the observed-vs-designed rate
  is readable without grepping and hand-computing it.
- **`standalone-packaging/build_standalone.py`** (not an engine file, but a revert-watch item all
  the same) - `assert_jar_is_fresh()` and `assert_target_not_in_use()`, both ordered before
  PACKAGE_OK.txt is removed and before any delete, so either abort leaves the live folder intact.

## Round 71 (2026-08-30) - shop-type blueprints + dialog crash fix

- **`stage/GameStage.java`** - `showDialog()` no longer blind-casts every button-table cell to
  TextraButton; new `collectDialogButtons()` descends through ScrollPane/Table. Round 70's
  scrollable option list put a ScrollPane in that table and made EVERY long dialog throw
  ClassCastException on open.
- **`util/MapDialog.java`** - honours `DialogData.pinLastOption`: when the list scrolls, the final
  option (Back / Not now) is added BELOW the scroll pane instead of inside it, so a long menu can
  never look like it has no way out.
- **`data/DialogData.java`** - new `pinLastOption` flag (opt-in; quest dialogs unaffected).
- **`player/AdventurePlayer.java`** - new persisted `unlockedShopTypes` (empty = legacy save = all
  unlocked) and `startingColorId`; `seedStartingShopTypes()` grants the color trio + race tribal
  shops at creation; `create()` gained a `startingColorId` parameter.
- **`world/WorldSave.java`** - `generateNewWorld()` gained a `startingColorId` parameter and passes
  it to `create()`. The ColorSet it already received is only a starter-deck lookup key.
- **`scene/NewGameScene.java`** - new `getStartingColorId()` returning the ACTUAL pick, or null for
  Chaos/Precon/CommanderPrecon/Custom (which all report a hardcoded White in getStartingColor()).
- **`util/EconomyBuildings.java`** - `isShopTypeUnlocked()` made public and given a real body;
  `shopTierOf()`, `blueprintShardCost()`, `shopDisplayName()`, `buyableCardCount()` (cached),
  `allChooserShopNames()`; chooser now sorts known-first, greys locked entries and shows card
  counts.
- **`stage/MapStage.java`** - `rerollShopType()` filters on `isShopTypeUnlocked` (closing the
  destroy-and-rebuild bypass); new `getShopTierPoolObjectIds()`.
- **`scene/RewardScene.java`** - new Buy Blueprint button, shown at ANY shop with an unknown type
  including AI towns, priced by tier in shards.
- **`util/ResourceSpawns.java`** - `grantRandomBlueprint()` + a 25% blueprint outcome on Mystery
  pickups, self-disabling via the existing ambush short-circuit idiom.
- **`util/ChestEvents.java`** - 25% blueprint roll ahead of the ordinary 1-of-6 event.
- **`data/ConfigData.java` / `data/RaceShopData.java` (new)** - `shopBlueprintsEnabled`,
  `raceShops`, `startingColorShopSuffixes`, and the three blueprint shard costs.

## Round 72 (2026-08-31) - live shop identity, blueprint fixes, ruined-town Inn

- **`stage/MapStage.java`** - new `applyShopType()` applies a type change to all six places identity
  lives (pin, ShopActor's ShopData, regenerated inventory, sign art, color-bar overlay, purchase
  history); `setShopType()`/`rerollShopType()` both delegate to it. New `ShopSignSprite` inner class
  replaces two drifted anonymous copies of the sign-visibility rule - the overlay's copy was missing
  `isPermanentlyBrokenShop()`, which is why ruined slots showed naked color bars. New
  `shopSignOverlays`/`shopSignAnchors` (so an overlay can be created later), `getShopActor(int)`,
  `getBuiltShopTypeNames()`. `rerollShopType()` now also filters out types already standing in the
  town. Feeds `EconomyBuildings.registerShopTiers()` as each map loads.
- **`character/ShopActor.java`** - `isDestroyed()` made public (the one-type-per-town scan needs to
  tell a built shop from rubble).
- **`util/EconomyBuildings.java`** - process-wide `globalShopTiers` accumulator +
  `registerShopTiers()`; `shopTierOf()` falls back to it (AI capitals have no per-slot tier pools);
  `allChooserShopNames()` unions it in so blueprint drops work in AI capitals;
  `blueprintStandingBlock()` / `blueprintShardCostHere()` implement the reputation ladder;
  chooser gained tier-level affordability greying, built-type greying, and Available/Built/Locked
  ranking via `chooserRank()`.
- **`scene/RewardScene.java`** - Buy Blueprint moved from row 4 (off-screen, past the 270-unit
  layout ceiling) to row 3; standing gate and standing-scaled price applied on the button, in the
  prompt, and again inside the confirm handler.
- **`scene/InnScene.java`** - new `isRuinedTown()`; card sales and Potion of False Life disabled in
  a still-ruined town, tournament untouched. Guarded in both click handlers, not just the buttons.
- **`util/Reward.java` / `util/RewardActor.java` / `player/AdventurePlayer.java`** - new
  `Reward.Type.Blueprint` with a `blueprint(String)` factory, its own RewardActor face (borrowed
  scroll/map icon with fallbacks) and label case, and an idempotent `addReward()` grant.
- **`util/ResourceSpawns.java`** - blueprint drops now reveal through `RewardScene` (loadRewards +
  `Forge.switchScene`, the two-step ChestEvents' card reveal already uses) instead of a HUD line.
- **`res/adventure/common/ui/items.json` + `items_portrait.json`** - `shopName` label y 0 -> 7.
- **`res/adventure/The Forsaken Realms/config tables/settings.json`** - `mineWeeklyGoldPayout`
  50 -> 75.

## Round 73 (2026-08-31) - map registry leak, Cartographer/coin/Inn rules, NG+ coin top-up

> *Rounds 73-76 were backfilled on 2026-09-01; they shipped with their detail in the commit
> messages rather than in this file. Reconstructed from those commits and their diffs.*

- **`stage/MapStage.java`** - `loadMap()` now also clears `shopSigns`, `shopSignOverlays`,
  `shopSignAnchors`, `shopCandidatePools` and `shopTierPools`. These are keyed by tmx object id, a
  number every town reuses, so a fresh town was inheriting the previous town's entries under the
  same id (stale sign overlays, and `isShopTypeRerollable()` answering from another town's pool).
  `refreshShopSignArt()`'s diagnostic now reports what happened to the ACTOR
  (created/swapped/suppressed/FAILED) rather than a fact about shops.json.
- **`util/EconomyBuildings.java`** - Cartographer land shops excluded from the blueprint system,
  keyed on `ShopData.sprite == "LandShop"` (the 5 basics only; `"NonbasicLandShop"` untouched), and
  filtered out of `allChooserShopNames()`. `buyableCardCount()` fixed to sum `min(count, pool)` per
  shelf instead of unioning every shelf's legal pool.
- **`data/AdventureEventData.java`** + **`util/AdventureEventController.java`** - player-town
  tournaments draw from race editions UNION unlocked sets; new `playerTownPoolStamp` re-rolls a
  cached Available event when the pool fingerprint changes; draft-block legality requires EVERY set
  in the block to be inside the pool, with a logged fallback to the global pool. Dead
  `localPriceModifier` parameter removed.
- **`scene/DuelScene.java`** - Bronze Coin ante refused when that enemy already holds one, with the
  dialog saying so instead of claiming "you have none".
- **`player/AdventurePlayer.java`** - New Game+ challenge-coin top-up (1 gold / 1 silver / 3
  bronze, granting only what is missing).
- **`scene/InnScene.java`**, **`scene/RewardScene.java`**, **`scene/SaveLoadScene.java`**,
  **`scene/GameScene.java`**, **`scene/TileMapScene.java`**, **`util/EditionProgression.java`** -
  `currentLocationChanges` now tracks the map the player is standing in rather than whichever shop
  screen was opened last (two callers spend real gold on it).

## Round 74 (2026-08-31) - New Game+ is now a new game

- **`player/AdventurePlayer.java`** - new `resetForNewGamePlus()` re-runs the nine per-run resets
  New Game does and NG+ was silently inheriting (`unlockedShopTypes`, `unlockedEditions`, research
  timers, `characterFlags`, `colorReputation`, `coinRansomedEnemies`, `events`, `blessing`,
  `partnerOverhealActive`, plus `reservePlayerEditions()`), and LOGS what it deliberately keeps.
  Root cause: `seedStartingShopTypes()` runs only from `create()`, which the NG+ path never calls.
  `updateDifficulty()` now copies `rewardMaxFactor`.
- **`scene/SaveLoadScene.java`** - NG+ branch calls `resetForNewGamePlus()`. Deliberately NOT
  `clear()`/`create()` - either would destroy the collection the player is carrying forward.

## Round 75 (2026-08-31) - timed Armory rarity, Capitol cooldown

- **`data/ArmoryRarityData.java`** (NEW) and **`util/ArmoryRarity.java`** (NEW) - week/venue rarity
  weight table. A banned rarity is expressed as a zero weight rather than a separate gate, so no
  Armory slot is ever dropped. Still exactly one `nextFloat()` per slot, preserving the seeded
  weekly stock.
- **`util/Config.java`** - loader for the plane's `config tables/armory_rarity.json`.
- **`data/ConfigData.java`** - new `armoryRarityGatingEnabled` flag (default false).
- **`data/TuningData.java`** - new `capitolTargetCooldownDays` (default 7).
- **`data/RewardData.java`** - `armoryRarityVenue` stamp; rarity roll swapped for the table lookup.
- **`util/EditionProgression.java`** - venue stamped onto the cloned `RewardData` in
  `restrictShopRewardsForCurrentTown`, the single point all six shop-generation call sites route
  through.
- **`util/TerritoryControl.java`** - per-color Capitol-attack cooldown, stamped at DISPATCH (not at
  resolution - a mage can be in transit for days). Three filter sites, the load-bearing one AFTER
  the in-flight exclusion block, which self-waives and would otherwise undo an earlier filter.
- **`world/World.java`** - `capitolTargetedDay` persistence for the above.

## Round 76 (2026-08-31) - Archaeologist blueprints, coin marker

- **`scene/PlayerStatisticScene.java`** - enemies holding one of the player's Bronze Coins draw the
  coin in the 16px spacer cell that row already reserved, so no other row moves. Keyed on the
  statistic's own map key, the same name DuelScene stamps the ransom with.
- **`util/EconomyBuildings.java`** - Archaeologist expeditions can return a shop-type blueprint
  (15%), drawn from the live chooser pool so Armory/fixed-land/Cartographer types can never appear;
  self-disables once every type is known. Does NOT unlock on generation - the RewardScene page
  grants what it shows, so unlocking here too would double-grant.
- *(The quest-28 spawn-dialog rework lives entirely in the plane's own `world/quests.json` - no
  engine file involved.)*

## Round 77 (2026-09-01) - 1-vs-N unblocked, Bronze Coin loot, Status button, spawn declustering

- **`character/CharacterSprite.java`** - `getAvatar(int)` clamps to the last Avatar frame the atlas
  actually carries and returns null when it has none (`monstrosity/umber_hulk.atlas` has zero);
  new `getAvatarCount()`. Unblocks every chained `EnemyData.nextEnemy` duel, which previously threw
  `IndexOutOfBoundsException` at seat 2 on 491 of 493 atlases.
- **`scene/DuelScene.java`** - per-seat avatar wiring flips a COPY of the cached Sprite (it is
  shared process-wide, so the in-place flip was alternating the portrait's facing between duels),
  skips wiring entirely for a null avatar, and applies the head sprite's `displayNameOverride` to
  seat 0 only. The Bronze Coin reclaim was REMOVED from here - it now happens at the payout sites.
- **`player/AdventurePlayer.java`** - new `appendCoinRansomReward(Array<Reward>, String)` clears
  the ransom mark and appends a `Reward.Type.Item` tile for the coin in one call;
  `reclaimCoinRansom()` demoted to its fallback for a failed item lookup.
- **`stage/WorldStage.java`** - calls `appendCoinRansomReward` on the overworld win payout (plus a
  new `com.badlogic.gdx.utils.Array` import). New `pickNonClusteringEnemy()` /
  `countSameEnemyNearby()`: re-rolls the ordinary weighted biome pick while the chosen enemy
  already has too many of itself alive near the player. War-tier bosses and quest-tag extra spawns
  are untouched.
- **`stage/MapStage.java`** - `getReward()` calls `appendCoinRansomReward` for dungeon/town wins.
- **`scene/ArenaScene.java`** - new `coinRansomFoesBeaten` notes coin-holding foes as rounds are
  won; the marks are cleared and the coins appended in `done()` with the bracket payout. Cleared at
  bracket start and on a zero-round exit so notes cannot leak between runs.
- **`scene/EventScene.java`** - the Inn tutorial coin refund is now a blocking dialog on this scene
  (new `showPendingCoinRefundDialog()` + `pendingCoinRefundItem`), raised after `finishRound()`.
  It was a `GameHUD.addNotification(...)`, and GameHUD's stage is not rendered while the player is
  in this scene, so the message animated and expired unseen.
- **`scene/WorldStandingsScene.java`** - new `status` button handler and a `lastGameScene` field;
  `instance()` gained a `Scene` overload (the no-arg one delegates).
- **`stage/GameHUD.java`** - `openWorldStandings()` passes `Forge.getCurrentScene()`, mirroring
  `logbook()`.
- **`data/ConfigData.java`** - new `spawnDuplicateLimitEnabled` flag (default false).
- **`data/TuningData.java`** - new `maxSameEnemyNearby` (2), `sameEnemyNearbyRadius` (220f),
  `sameEnemySpawnRerolls` (4).
- **`CLAUDE.md`** (repo root, not an engine file but tracked here for completeness) - Deploy
  section rewritten for the standalone packaging workflow; the retired `E:\GAMES\FORGE` splice
  procedure removed; `origin` corrected to `TheSAguy/The-Forsaken-Realms`.

## Round 78 (2026-09-01) - pre-release review fixes, v1.04 stamped

> *Backfilled in round 79 - round 78 shipped with its detail in the commit message only.*

- **`util/EconomyBuildings.java`** - both blueprint drop filters now use the legacy-aware
  `isShopTypeUnlocked()` (the raw `hasShopTypeUnlocked()` now has zero callers); the three pool
  `removeIf` calls moved AFTER the `globalShopTiers` union that was re-adding what they stripped,
  and widened to cover Armory-family names and names with no ShopData; new `shopTypeExists()`;
  `allChooserShopNames()` refuses to cache an empty universe.
- **`util/ResourceSpawns.java`** - same legacy-aware predicate on `grantRandomBlueprint`'s filter.
- **`stage/MapStage.java`** - `loadMap()` now calls `EconomyBuildings.invalidateChooserShopNames()`
  alongside the shop-pool clears; that method had never been called by anything.
- **`util/AdventureEventController.java`** - new `clearNextEventDate(String)` so an Inn pool-change
  re-roll can replace an event instead of deleting it.
- **`scene/InnScene.java`** - the re-roll path clears the date gate and restores the previous event
  if `createEvent()` still returns null.
- **`scene/EventScene.java`** - tutorial Coin refund clears `enteredWithCoinItem` (one refund per
  entry, not per losable round); the WIN nudge moved off `GameHUD.addNotification` onto a dialog via
  new `pendingWinNudge` / `showPendingWinNudgeDialog()`.
- **`scene/DuelScene.java`** - new `anteAlreadyRecovered` list stops a Buy Back followed by a Bronze
  Coin ransom duplicating the same ante card.
- **`player/AdventurePlayer.java`** - new `clearSuppressDefeatGoldLoss()`.
- **`stage/WorldStage.java`** - the Capitol-defense loss branch clears that flag before ending the
  run; it never reaches `defeated()`, which is what normally consumes it.
- **`data/ArmoryRarityData.java`** - javadoc records that `armoryRarityGatingEnabled` is inert
  unless `editionProgressionEnabled` is also true.
- **`standalone-packaging/build_standalone.py`** - the stale-jar guard now walks
  `forge-gui-mobile-dev`, the module whose build it instructs you to re-run.
- **`forge-gui-android/pom.xml`** - `tfr.version` 1.03 -> 1.04, `manifestVersionCode` 10300 -> 10400.

## Round 79 (2026-09-01) - Skip Tutorial dialog fix

- **No engine files changed.** The one code-adjacent fix is data: the plane's own
  `world/quests.json` (quest 28's skip option restructured so its text renders before its actions
  fire). Recorded here only to state that explicitly - the round's other work is documentation.

## Round 80 (2026-09-01) - dialog soft-lock, central dialog wrapping, #92 tier gate

- **`scene/MenuScene.java`** - `hideDialog()` now unwinds EVERY `UIScene.dialogs` entry for the
  shared Dialog instance plus the matching `possibleSelectionStack` frame, with a `[TFR-Dialog]`
  log line. It previously only faded the actor and cleared listeners, leaving a stack entry that
  `UIScene.removeDialog()` would later `show(stage)` again - resurrecting an emptied, buttonless,
  MODAL, immovable window that nothing could dismiss (user-reported hard-quit soft-lock).
  `showDialog(Array<DialogData>)` gained a guard refusing to re-show an instance that is no longer
  on the stack. **This leak predates the mod's own dialogs** - NewGameScene and
  EventScene.validateDeck() leak identically and are fixed by the same change.
- **`scene/UIScene.java`** - `createGenericDialog()` measures its body label and, only when it
  overflows, sets wrap and an explicit cell width; new `dialogBodyMaxWidth()` derives that cap from
  the live viewport (480 landscape / 270 portrait) rather than a constant. Fixes 10 at-risk call
  sites across StartScene, SettingsScene, InventoryScene, ArenaScene, RewardScene,
  WorldStandingsScene and EventScene; short one-line confirms lay out unchanged.
- **`util/EconomyBuildings.java`** - new `FLAT_TOWN_SHOP_TIERS` static tier table + its
  `buildFlatTownShopTiers()` generator and `auditFlatTownTierFallback()` drift check;
  `shopTierOf()` now consults slot pools -> static table -> `globalShopTiers` in that order, and
  logs once per unrecognised shop name. The static table deliberately outranks the accumulator,
  which is visit-order dependent (`putIfAbsent`).
- **`stage/MapStage.java`** - calls `EconomyBuildings.auditFlatTownTierFallback()` once per map
  load, after the layer loop so the pools describe the whole file.

## Round 81 (2026-09-01) - Inn tutorial messaging and Coin refund threshold

- **`scene/EventScene.java`** - the tutorial win nudge is now a FINAL-ROUND nudge that fires on a
  win or a loss (`pendingWinNudge` -> `pendingFinalRoundNudge`, `showPendingWinNudgeDialog` ->
  `showPendingFinalRoundDialog`), gated by new `isFinalRound()`. The Coin refund no longer uses a
  hardcoded `currentRound < 3`: new `coinRewardWinThreshold()` reads the lowest `minWins` of any
  reward tier whose `itemRewards` names a Coin (Draft 2, Sealed 2, Jumpstart none) and
  `hasEarnedCoinFromEvent()` compares it to `matchesWon`, so the rule is keyed on wins rather than
  rounds and is therefore correct under RoundRobin as well as SingleElimination. The refund
  suppresses the wrap-up when both would fire in one round.
- *(The quest-74 prologue reword lives in the plane's own `world/quests.json` - no engine file.)*

## Round 82 (2026-09-01) - Inn Coin refund diagnostics and one-time messaging

- **`scene/EventScene.java`** - new `[TFR-InnRefund]` line on every tournament loss, naming all
  three refund gates (paidWithCoin / alreadyEarnedCoin / tutorialQuestActive) plus round, wins and
  the event's coin-reward threshold. The refund dialog copy now states the net is one-time, and
  `innTutorialQuestActive()` carries a javadoc explaining why the quest gate must not be removed.
- *(Quest 74's prologue reword is in the plane's own `world/quests.json` - no engine file.)*
- **`CLAUDE.md`** (not an engine file; tracked here for completeness) - new "Release rule: take the
  upstream engine update FIRST" section ahead of Build/toolchain.

## New folder (2026-09-02) - dev-tools/save-editing/

- **`dev-tools/save-editing/`** (NEW, outside the plane folder, hence recorded here) - `README.md`,
  `Inspect.java` (read-only save dump: player, deck slots, full collection with counts),
  `BuildDecks2.java` (writes decklists into deck slots; dry-run by default, takes its own .bak),
  `DumpSave.java` (lower-level structural dump). Not part of any build - these are compiled ad hoc
  against the shipped game jar. Moved out of an ephemeral session scratchpad because the method had
  already been lost once that way; see MOD_CHANGELOG's "Technique: editing a save file".

## Round 83 (2026-09-02) - New Game+ and Arena-coin diagnostics

- **`player/AdventurePlayer.java`** - the `[TFR-NewGamePlus] reset done` summary now prints all nine
  fields the round-74 audit found leaking, each with its POST-reset value (`SET(LEAK)` if `blessing`
  survived), so one grep proves or disproves a New Game+ reset.
- **`scene/ArenaScene.java`** - new `[TFR-ArenaCoin]` lines at the round-win note, the bracket
  payout (paid vs mark-already-gone, plus an explicit "nothing owed" line) and the 0-rounds-won
  branch that drops pending notes unpaid.
- **`CLAUDE.md`, `ANDROID_RELEASE.md`** (not engine files; tracked for completeness) - the Android
  release build leaves `forge-game`/`forge-core` `target/classes` partial and the next desktop
  compile fails in untouched files; `mvn -pl forge-gui-mobile -am clean compile -DskipTests` is now
  the mandatory final step of every Android release. Round 81's concurrent-Maven diagnosis corrected.

## Round 86 (2026-09-02) - post-merge review/research fixes

- **`world/World.java`** - `generateNew()` resets `fogOfWarStage2Revealed` (new-run reveal re-armed).
- **`util/DungeonRotation.java`** (mod-new) - `resetSessionState()`.
- **`util/TerritoryControl.java`** (mod-new) - `clearPendingCapitolDefense()`; `[TFR-MageCap]` line
  de-duplicated via `lastMageCapLine`.
- **`stage/WorldStage.java`** - `clearCache()` calls both resets; `triggerGameLost()` clears the
  Bronze Coin defeat-gold suppression for all loss paths.
- **`player/AdventurePlayer.java`** - `[TFR-NewGamePlus]` label fix only.
- **`standalone-packaging/build_standalone.py`** (not engine; deploy gate) - daily-stamp guard,
  early launcher checks, `--allow-base-mismatch`.

## Round 87 (2026-09-02) - life-total diagnostics

- **`player/AdventurePlayer.java`** - `logLife()` helper; `[TFR-Life]` at every life/maxLife
  mutation and on load. Diagnostic only, no behavior change.

## Round 88 (2026-09-03) - multi-slot research, War town assault

- **`forge-game/.../player/RegisteredPlayer.java`** - `extraCardsOnBattlefieldTapped` +
  `getCardsOnBattlefieldTapped()` / `addExtraCardsOnBattlefieldTapped()`.
- **`forge-game/.../player/Player.java`** - `initVariantsZones()` places the tapped list and
  `setTapped(true)` on each (before the stock untapped loop).
- **`data/EffectData.java`** - `startBattleWithCardTapped`, copy ctor, `startBattleWithCardsTapped()`;
  the resolver is now a shared private `resolveCards()`.
- **`scene/DuelScene.java`** - `addEffects()` plumbs the tapped list.
- **`data/ConfigData.java`** - `warTownAssaultEnabled` (default false; on in the plane config).
- **`data/TuningData.java`** - `researchDays`, `researchShardCost`.
- **`player/AdventurePlayer.java`** - research map (see MOD_CHANGELOG), save key `researchInProgressList`.
- **`scene/ResearchScene.java`** (mod-new) - multi-edition list, tunable cost.
- **`stage/WorldStage.java`** - Attack button in `showEntryBarredDialog`, `startTownAssault()`,
  `[TFR-TownAssault]` in `setWinner()`.
- **`util/TerritoryControl.java`** (mod-new) - `pickRandomRoamer()`, `basicLandFor()`.

## Round 90 (2026-09-03) - serialVersionUID pins (save-integrity fix)

- **`data/EffectData.java`** - `serialVersionUID = -5573686949131910962L` (the v1.04 derived value;
  round 88's added field had changed it and wiped inventories on load).
- **`data/PointOfInterestData.java`, `data/WorldData.java`, `data/BiomeData.java`,
  `player/AdventurePlayer.java`, `pointofintrest/PointOfInterest.java`,
  `util/AdventureEventController.java`, `util/AdventureQuestController.java`,
  `world/BiomeTexture.java`, `world/WorldSaveHeader.java`** - explicit `serialVersionUID` pinned at
  each class's current derived value (all unchanged since v1.04). Upstream merges may re-touch
  these files; keep the pins.

## Round 91 (2026-09-03) - town assault capture

- **`util/TownRestoration.java`** (mod-new) - `captureTownForPlayer()`.
- **`util/TerritoryControl.java`** (mod-new) - `matchingWasteData()` package-private.
- **`stage/WorldStage.java`** - `townAssaultPoi`/`townAssaultColor`; `setWinner()` win path calls
  the capture; `startTownAssault()` records the POI.

## Round 92 (2026-09-03) - AI guard dots

- **`pointofintrest/PointOfInterestChanges.java`** - `aiGuardLevel` / `aiHeldSinceDay` (+ save/load keys, accessors).
- **`stage/PointOfInterestMapSprite.java`** - `drawGuardIndicator()` draws AI dots (`aiGuardDots()`).
- **`util/TerritoryControl.java`** (mod-new) - `updateAiTownGuardLevels()` from `processDaysPassed()`,
  tier-filtered `pickRandomRoamer()`, `AI_GUARD_MAX_LEVEL`.
- **`stage/WorldStage.java`** - `startTownAssault()` maps guard level -> defender tier / lands.
- **`data/TuningData.java`** - `aiTownGuardDaysPerLevel`.

## Round 93 (2026-09-03) - town assault weekly cooldown

- **`pointofintrest/PointOfInterestChanges.java`** - `aiLastAssaultDay` (+ save/load key, accessors).
- **`util/TerritoryControl.java`** (mod-new) - `assaultCooldownDaysLeft()`, `recordAssault()`.
- **`stage/WorldStage.java`** - `showEntryBarredDialog()` gates Attack on the cooldown and shows the
  remaining days; `startTownAssault()` records the attempt.
- **`data/TuningData.java`** - `aiTownAssaultCooldownDays`.

## Round 94 (2026-09-03) - assault defender rules

- **`util/ColorReputation.java`** (mod-new) - `applyTownAssaultPenalty()`.
- **`util/TerritoryControl.java`** (mod-new) - kill-decay weighted `pickRandomRoamer`, `difficultyIndex()`,
  `dispatchRetaliation()`.
- **`util/TownRestoration.java`** (mod-new) - capture penalty + retaliation in `captureTownForPlayer`.
- **`stage/WorldStage.java`** - defender life factor and attack penalty in `startTownAssault`.
- **`data/TuningData.java`** - `townDefenderLifeFactorByDifficulty`, `townAssaultReputationPenalty`,
  `townCaptureReputationPenalty`.

## Round 95 (2026-09-03) - Center Towns

- **`world/World.java`** - `starTownTiles` (+ save/load/reset), `recordStarTowns()` before
  `DungeonRotation.initializeNewWorld`, campfire->star edges added to the road pass.
- **`util/TerritoryControl.java`** (mod-new) - `checkStarTownLoss()`, `starTownOwner()`.
- **`data/TuningData.java`** - `starTownsLossCount`.

## Round 96 (2026-09-03) - star rim roads

- **`world/World.java`** - road pass adds the ten pairwise Center Town edges next to the five spokes.

## Round 97 (2026-09-03) - Center Towns fixes

- **`world/World.java`** - placement-loop exclusion (`isOrdinaryTownData`, `starTownExclusionRadius`);
  minimap draws Center Town art at 32x32.
- **`util/TownRestoration.java`** (mod-new) - star towns seeded first in `seedFunctioningNeutralTowns`;
  `getBrokenTownSprite` skips them.
- **`util/TerritoryControl.java`** (mod-new) - `onMageArrived` re-flags a reverted star town neutral-seeded.
- **`data/TuningData.java`** - `starTownExclusionRadiusTiles`.

## Round 98 (2026-09-03) - spacing, road trees, water-preserving repaint

- **`world/World.java`** - `tooCloseToPlacedTown` + placement reject; per-capital road tree before the
  nearest-neighbor pass (which now skips tree-covered towns as sources); `repaintBiomeAroundTown`
  skips water tiles.
- **`util/TerritoryControl.java`** (mod-new) - TEST-ONLY Center Town targeting override before the roll.
- **`data/TuningData.java`** - `townMinSpacingTiles`, `debugStarTownTargetChance` (TEST ONLY).

## Round 99 (2026-09-03) - Ring Towns, roads, AI guard fights, 1v2

- **`world/World.java`** - nearest-neighbor road pass restored and thinned (round-98 tree removed);
  `ringTargetDays` (+ save/load/reset); `roadConnectedTownIds` flood fill.
- **`util/TerritoryControl.java`** (mod-new) - ring cooldown filter + weight bonus + targeting record;
  `isRingTown`; `resolveAiGuardDefense` in the AI-vs-AI branch; no sacking of Ring Towns;
  `connectCapturedTownByRoad` targets only seat-connected towns; TEST override removed.
- **`stage/WorldStage.java`** - `entryBarredColor` challenges at AI-held Ring Towns; gate text;
  `startTownAssault` seats a second defender (`nextEnemy`, team 1) at Ring Towns.
- **`data/TuningData.java`** - `initialTownRoadSkipFraction`, `ringTownTargetCooldownDays`,
  `ringTownTargetWeightBonus`, `aiTownGuardDefenseEnabled`, `aiGuardTwoLandPowerFactor`;
  `debugStarTownTargetChance` removed.

## Round 100 (2026-09-03) - road links, capital assaults, victory, Ring life, perf, portrait layout

- **`world/World.java`** - degree-capped nearest-neighbor pass + rescue pass; `capitolLostColors`,
  `ringVisitedTiles` (+ save/load/reset).
- **`util/TerritoryControl.java`** (mod-new) - mage cap halved for capital-lost colors; `pickRandomRoamer`
  exclusion overload; `checkPlayerVictory`; `[TFR-Perf]` timings.
- **`util/TownRestoration.java`** (mod-new) - capital-lost marking, victory check, `updateRingLifeBonus`.
- **`stage/WorldStage.java`** - capital toll dialog Attack; `startTownAssault` capital/1v2/distinct defenders;
  `triggerGameWon`; Ring visit hook in `loadPOI`.
- **`player/AdventurePlayer.java`** - `ringLifeBonus` + `applyRingLifeBonus` (serialVersionUID pinned, additive field).
- **`world/WorldSave.java`** - ring life recompute on load.
- **`scene/ResearchScene.java`, `util/EconomyBuildings.java`, `scene/WorldStandingsScene.java`** - portrait sizing.
- **`data/TuningData.java`** - `townMaxRoadLinks`.

## Round 101 (2026-09-03) - Ring gifts / start with nothing

- **`data/DialogData.java`** - `ActionData.grantRingGift` (serialVersionUID pinned; additive).
- **`scene/MenuScene.java`, `util/MapDialog.java`** - execute `grantRingGift` next to the resource actions.
- **`player/AdventurePlayer.java`** - `grantRingGift(kind)`, creation grants nothing when `ringGiftStart`.
- **`data/ConfigData.java`** - `ringGiftStart`.

## Round 102 (2026-09-04) - gifts as rewards, nav filter, victory by castles

- **`player/AdventurePlayer.java`** - `grantRingGift` builds RewardData from the config difficulty and opens the RewardScene.
- **`data/AdventureQuestStage.java`** - `navPOIFilter` case "tagged".
- **`util/TerritoryControl.java`** (mod-new) - victory uses `getDefeatedColorCount`; checked in `defeatColor` too.
- **`world/World.java`** - `tooCloseToPlacedTown` per-neighbor minimum (Ring Cities 14 tiles).
- **`data/TuningData.java`** - `ringCityTownExclusionTiles`.

## Round 103 (2026-09-04) - skip-intro direct grants

- **`player/AdventurePlayer.java`** - `grantRingGift("all")` grants directly + marks the Ring visited.

## Round 105 (2026-09-04) - end-game splashes, Ring entry flags

- **`stage/WorldStage.java`** - `showEndSplash`/`hideEndSplash`, `showGameWonDialog` + deferral in `enter()`.
- **`scene/TileMapScene.java`** - `enteredRingCity<N>` character flags on Ring City entry.
- **`util/TownRestoration.java`, `player/AdventurePlayer.java`** - black notification text.

## Round 106 (2026-09-04) - Ring City layouts/shops

- **`scene/TileMapScene.java`** - `resolveMapPath` (Ring City layouts); **`stage/MapStage.java`** uses it for map resets.
- **`character/ShopActor.java`** - Ring shop price multiplier; **`scene/RewardScene.java`** - `restockPriceNow`.
- **`util/EditionProgression.java`** - Ring shops bypass the edition restriction.
- **`util/EconomyBuildings.java`** - `isRingShop` (special); **`player/AdventurePlayer.java`** - no Ring blueprints.
- **`player/AdventurePlayer.java`** - round 112: `ringLifeBonus` saved/loaded (-1 = pre-fix save, adopted without re-adding); `addMaxLife` clamps life to [1, max] on negative amounts.
- **`player/AdventurePlayer.java`** - round 113: `grantRingGift` NG+ handling (no coin re-grant, no duplicate start items); **`stage/MapSprite.java`** - magnifier for `sideboss*` POI types.
- **`data/AdventureQuestStage.java`** - round 115: `survivingTown` / `ruinedTown` nav filters exclude Ring Cities; **`player/AdventurePlayer.java`** - `addGold` / `addWood` / `addStone` play `CoinsDrop` on positive amounts; **`util/ResourceSpawns.java`** - the explicit wood/stone sound calls removed (now inside the adds).
- **`scene/TileMapScene.java`** - round 118: the ruined-town flag skips Ring Cities too; **`util/AdventureEventController.java`** - Jumpstart roll gated on the `jumpstartPlayed` flag; **`data/AdventureEventData.java`** - `startEvent()` sets `jumpstartPlayed` for Jumpstart events.
- **`scene/UIScene.java`** - round 120: `showDialog()` ends with `toFront()`; `act()` re-asserts the top dialog's z-order each frame (RewardScene re-adds card actors above open dialogs).
- **`util/EconomyBuildings.java`** - round 121: the Financial submenu offers the Trader only while neither TRADER nor EXCHANGE is built (the Exchange upgrade clears the Trader flag); the Trader build option carries both not-built conditions.
- **`world/World.java`** - round 121: new `flashArea(cx, cy, radius, cb)` - flashes every tile in the circle bright for `TEMPORARY_REVEAL_SECONDS` (explored or not) after a `revealArea()` for permanence.
- **`stage/WorldBackground.java`** - round 121: `flashDiscoveryAround(poi)` replays the discovery burst on demand with the POI's discovery radius; `isTownLikePoi` is package-private now.
- **`stage/WorldStage.java`** - round 121: `flashDiscoveryAround(poi)` delegate to the background.
- **`stage/MapStage.java`** - round 121: `exitDungeon()` fires the town-exit flash for town/capital/castle maps when the player was not defeated.
- **`util/TerritoryControl.java`** - `ringPullDivisor`; **`stage/WorldStage.java`** - no lands at Ring assaults.
- **`util/MapDialog.java`** - option pane height from the HUD stage.

## Round 107 (2026-09-04) - capture quests, hero enemies

- **`data/AdventureQuestData.java`** - `giverColor`, `requiredColorStatus` (UID pinned 1L; additive).
- **`util/AdventureQuestController.java`** - Partner gate in the board template selection.
- **`util/TownRestoration.java`** - Ring Cities: 0 broken slots, `isPermanentlyBrokenShop` guard; `capturedFrom_<color>` flag.
- **`scene/TileMapScene.java`** - drops stale broken-slot flags in Ring Cities.
- **`scene/TileMapScene.java`** - round 111: `enteredSurvivingTown` is not set for Ring Cities (quest 30 pre-completion fix).


## Round 122 (2026-09-05) - DungeonClear log gate, cave icon sets, Rally rune

- **`stage/MapStage.java`** - `clearDungeonIfEmptied()` prints its `[TFR-DungeonClear]` line only when `DungeonRotation.isRotatableData()` holds (towns, the Capitol and castles no longer claim a despawn).
- **`pointofintrest/PointOfInterest.java`** - new private static `spreadZeroSpriteIndex()`: a zero `spriteIndex` against a multi-sprite set is re-derived from the POI's name + position, in the constructor and in `load()`; the serialVersionUID pin is unchanged.
- **`world/World.java`** - `rallyLastTargetId` (String: `store`d when set, `containsKey`-guarded read, reset with the Territory Control state) + getter/setter.
- **`util/TerritoryControl.java`** (mod-new) - `playerTownsUnderAttack()`, `nextRallyTarget(world, targets)`.
- **`stage/ConsoleCommandInterpreter.java`** - `teleport rally` command (the Rally rune's `commandOnUse`; refunds the rune's shards and posts a notification when no player town is under attack).

## Round 123 (2026-09-05) - code-review fixes, Rally rune quest reward

Review: `docs/review/2026-09-05-code-review.md` (finding ids below). Every change is a few lines with a
`round 123 review S…` comment at the site.

- **`util/SaveFileData.java`** - `serialVersionUID = 2370928267361276519L` pinned (S1-4; the derived v1.05 value).
- **`data/DialogData.java`** - `ActionData.QuestFlag.serialVersionUID = -3808510202986416615L` pinned (S1-3).
- **`data/AdventureEventData.java`** - `AdventureEventHuman.serialVersionUID = -6819102903640880265L` pinned (S1-3).
- **`world/WorldSave.java`** - `save()` also catches `RuntimeException`: restores the `.old` backup, `[TFR-Save]` line, error dialog (S1-2).
- **`world/World.java`** - `generateNew()` and `rebakeMinimapAfterTerritoryControl()` dispose the previous `biomeImage` (S2-1); `getBiomeSprite()` now returns a caller-owned pixmap (new `copyTile()` for the shared fog tile; `hazeTile()`'s input disposed); `generateBiomeSprite()`'s map-edge case draws the shared tile into the already-allocated pixmap instead of leaking it and returning the shared one (S2-2).
- **`stage/WorldBackground.java`** - `getChunkTexture()` and `onTileRevealed()` dispose each tile pixmap after `draw()` (S2-2).
- **`world/BiomeStructure.java`** (upstream file) - WFC failure branch loops over `chunkWidth`/`chunkHeight`, not `dataMap.length` (S2-7).
- **`util/TerritoryControl.java`** (mod-new) - `onMageArrived()` removes `TOWN_RESTORED_FLAG` from the old-id changes when a player town is captured, sacked or reverted (`[TFR-Ownership]`, S2-3); new `resetSessionState()` clears the pull-source fingerprints, re-contest days and neutral-defense tally, called from `neutralizeAfterGeneration()` (S2-5).
- **`stage/WorldStage.java`** - `clearCache()` calls `TerritoryControl.resetSessionState()` (S2-5).
- **`scene/DuelScene.java`** - new `chargeInGameManaShards(int)`: lowers the human seat's in-match mana shards so `GameEnd()`'s write-back keeps an Ante Re-roll charge (S3-1).
- **`forge-gui-mobile/src/forge/screens/match/MatchController.java`** - `revealAnteCards()` calls it after `takeShards(cost)` (S3-1).
- **`scene/TileMapScene.java`** - new `disposePreviousMap()` before both `TemplateTmxMapLoader().load(...)` calls (S4-1).
- **`stage/MapStage.java`** - `resetMapRecursive()` disposes each parsed map in a `finally` (S4-2).
- **Data** - `world/quests.json` quest 43 stage 2 epilogue (guard briefing + `grantRewards` "Rally rune"); `GUIDE.md`; `MOD_SCOPE.md` #104.
- **Tooling** - `dev-tools/validate_plane_data.py` + `validate_plane_data_stage_fields.txt` (plane data validator); `docs/review/` (the review, data report, Phase 0 logs).

## Round 124 (2026-09-06) - Torch pulse, saved-item refresh, review data fixes

- **`data/TuningData.java`** - `torchPulseMultiplier` (3), `torchPulseSeconds` (2), `torchPulseMaxRadiusTiles` (24); mirrored in `config tables/settings.json`.
- **`world/World.java`** - `temporarilyReveal(x, y, seconds)` and `flashArea(cx, cy, radius, seconds, callback)` overloads (the 4-arg versions delegate with the 3 s discovery constant); `isFogOfWarEnabled()` made public.
- **`stage/WorldBackground.java`** - `pulseVision(multiplier, seconds, maxRadiusTiles)`: the Torch flare (`[TFR-TorchPulse]`).
- **`stage/WorldStage.java`** - `pulseVision(...)` bridge.
- **`stage/ConsoleCommandInterpreter.java`** - `torch pulse` command (refunds the shard off the world map / with fog off).
- **`player/AdventurePlayer.java`** - `refreshItemDefinitionsFromCatalog()` called from `load()`: saved ItemData objects take the catalog's definition fields (`[TFR-ItemRefresh]`).
- **Data** - `items.json` (Torch, Grand Torch: usableOnWorldMap, shardsNeeded 1, commandOnUse, description), `enemies.json` (56 dangling item rewards removed, Slobad `card`, 3 colors upper-cased), `shops.json` (Horror shop added, Random sign -> CardShop), `maps/map/skep/skep_outer.tmx`, `temple_of_liliana/bog.tmx`, `forest.tmx`, `fort/fort_colorless_3_human.tmx`, `fort/fort_white_4_farm.tmx` (enemy names), `towns/plains_town_generic.tmx` (object 51 shop lists).
- **Tooling** - `dev-tools/validate_plane_data.py` knows the `torch` command root and the three tuning keys.

## Round 125 (2026-09-06) - Arena decks and tiers, generated caves, mage base

- **`scene/DuelScene.java`** - the `arenaBattleChallenge` flag, its `isArena && isHardorInsaneDifficulty()` assignment and the branch that dealt Arena fighters a random genetic-AI deck are removed; Arena fighters take the same final branch as roaming enemies.
- **`scene/ArenaScene.java`** - `loadArenaData()` tier-weighted seat fill (Adept 50 / Master 35 / Archmage 15, Common excluded) gated on AI-capital arenas and level-1 player-owned arenas in Regular mode; new `pickTierWeighted()`, `isAiCapitalArena()`; `[TFR-ArenaTier]` per bracket.
- **`data/TuningData.java`** - `baseAttackingMagesPerColor` default 3 -> 2; `util/TerritoryControl.java` comment only. Mirrored in `config tables/settings.json`.
- **Data** - 78 new maps `maps/map/cave/cave_<biome>_01..13.tmx`; `points_of_interest.json` +78 `Cave<L>Gen<nn>` entries; `biomes/<biome>.json` `pointsOfInterest` +13 each; `GUIDE.md`.
- **Tooling** - `dev-tools/gen_caves.py` (the generator; regenerates the same files from the same seeds) + `dev-tools/gen_caves_manifest.txt`; `dev-tools/save-editing/WriteDecks.java` backup name = first free `.prededit<N>.bak`; deck lists v6 in `dev-tools/save-editing/`.

## Round 126 (2026-09-06) - pending match result cancelled on load, mis-sized sprites

- **`stage/GameStage.java`** - `pendingResultTask` + `scheduleResultTask()` (the match-result / defeat `Timer` tasks go through it), `cancelPendingActions()` (`[TFR-LoadReset]`); `resetPlayerLocation()` and `defeatedFromBoss()` use `scheduleResultTask()`.
- **`stage/MapStage.java`** - win-path `Timer` via `scheduleResultTask()`; `cancelPendingActions()` override (currentMob, enemy freeze, loading-match flag).
- **`stage/WorldStage.java`** - win-path `Timer` via `scheduleResultTask()`; `cancelPendingActions()` override (currentMob, Capitol-defense / town-assault flags); `clearCache()` cancels both stages' pending actions on every load and new game.
- **Data** - `enemies.json`: Arcane Golem `scale` 3 -> 0.5; Shorikai, Dementia Beast, Blech `scale` 0.5.

## Round 159 (2026-09-09) - enemy tier size cue

- **`character/CharacterSprite.java`** - `draw()` now sizes the frame at `atlasRegionSize x EnemyData.scale x TuningData.tierScale(tier)` instead of `atlasRegionSize x scale`. Tier is a separate multiplier on purpose: `scale` carries the artist's per-creature intent and folding tier into it would destroy that. Neutral (all tiers 1.0) restores stock behaviour exactly.
- **`data/TuningData.java`** - `enemyTierScaleCommon/Uncommon/Rare/Mythic` + `tierScale(String)`, returning 1.0 for any unrecognised tier so a stock plane is never resized.
- **Data** - `enemies.json`: 10 sub-tile `scale` values on humanoid/large-monster art normalised to 1.0 (Zo-Zu the Punisher 0.3, Arabella 0.5, Syr Ginger 0.5, Aminatou 0.6, Devil of Tibalt 0.7, Bria 0.8, Horror of Tibalt 0.8, Geistmage 0.9, Heart-Piercer Manticore 0.9, Lion 0.9). The other 17 sub-1.0 entries are deliberately small creatures and were left alone.

## Round 160 (2026-09-09) - tile-anchored tier cue, guard cue, code-review fixes

- **`character/CharacterSprite.java`** - `draw()` multiplies by `TuningData.tierSizeMultiplier(tier, frameHeight x scale)` instead of `tierScale(tier)`, null-guards `getData()`, and a new `tierCue` field + `setTierCue(String)` lets a non-EnemySprite (the roaming guards) carry the cue. Neutral settings still restore stock behaviour exactly.
- **`player/AdventurePlayer.java`** - `dropUngrantedSlots()` tests `"Left2"`/`"Right2"` explicitly instead of `endsWith("2")` (which also matched the stock `Ability2` slot and un-equipped every item placed there) and loops until stable; `removeItem(ItemData)` calls it after un-equipping; `resetForNewGamePlus()` zeroes the roaming guards' day fields. Mod-only logic on a stock file.
- **`scene/DuelScene.java`** - `initDuels()` recomputes `chaosBattle` and clears the extras lists again (the v1.08 tail, which round 145 had moved into `useGuardLoadout`); `addEffects()` logs `[TFR-DuelEffects]` per seat. Both inside mod-touched regions; upstream's `initDuels` tail is byte-identical to v1.08 again.
- **`stage/WorldStage.java`** - `simulateGuardDuel()` scales the mage's life like DuelScene does (enemyLifeFactor + terrain), `startGuardDuel()` positions the foe clone on the mage's tile. Mod-added methods.
- **`util/CardUtil.java`** - `remapToEditionList()`'s in-list early return now also requires an allowed rarity. Mod-added method.
- **`scene/InventoryScene.java`** - `equip()` re-selects the item's rebuilt button via new `reselect(ItemData)`. Small edit to a stock method.
- **`stage/GameHUD.java`** - `updateAbility()` applies the round-158 in-map hiding when it rebuilds the buttons. Small edit to a stock method.
- `data/TuningData.java`, `util/EconomyBuildings.java`, `util/RoamingGuardRuntime.java`, `util/RoamingGuards.java` are mod-added files (no merge burden); see MOD_CHANGELOG.

## Round 161 (2026-09-09) - agent bridge hooks

- **`forge/Forge.java`** - `render()` calls `AgentBridge.startIfConfigured()` first thing (a static boolean check after the first frame) and `AgentBridge.afterRender()` at both exits (frame counter; screenshot capture point). Three lines. The start must be here rather than in Adventure mode because the splash's mode selector precedes Adventure mode; the end-of-frame hook must be here so screenshots work during matches.
- **`screens/match/MatchController.java`** - `revealAnteCards()` returns before its reveal and Re-roll prompts when `AgentBridge.aiPilotsPlayer()` (three lines inside the mod's own override).
- **`scene/DuelScene.java`** - the player's LobbyPlayer is the AI one when `aiControlsPlayerSide || AgentBridge.aiPilotsPlayer()`; nothing else in the seat construction changes, so with the bridge's auto-battle the fight stays the player's (equipment, ante, rewards, statistics).
- **`stage/GameHUD.java`** - `addNotification(String, boolean)` first hands the text to `AgentBridge.noteNotification()` (a no-op when the bridge is off).
- New mod-added files, no merge burden: `agent/*`, `stage/AgentStageAccess.java` (reads `WorldStage.enemies`, `MapStage.actors`, `MapStage.navMapSize`), `scene/AgentSceneAccess.java` (reads `UIScene.stage` / `HudScene.stage`, starts a new game).

## Round 162 (2026-09-10) - minimap overlays, JSON Windows

- **`scene/MapViewScene.java`** (stock file; the overlay views are mod-added from round 156 on) - the Attacks view's lines moved out of `mageMarkers` into their own lists (`attackEnds`/`attackColors`/`attackLines`) with `clearAttacks()` and `layoutAttacks()`; the overlay labels keep world anchors (`detailAnchors`) and `layoutDetails()` re-lays them on zoom; the five views' clear blocks became `clearDetails(); clearAttacks();`; `done()` clears the anchors and lines; `zoomIn()/zoomOut()` call `layoutDetails()` + `layoutAttacks()` after `resolveLabelOverlaps()`, which now skips the anchored labels; `import com.badlogic.gdx.graphics.Color`. Merge burden: a handful of one-line insertions in stock methods at the "after the labels are cleared / after the overlap pass" spots.
- **`util/UIActor.java`** (stock file) - `readWindowProperties()` sets every layout-built `Window` `Touchable.disabled` after the existing `setMovable(false)`: the Window's capture listener `toFront()`s it over its flat siblings on any click. One line.

## Round 163 (2026-09-10) - Armory storage and guard equipment

- **`player/AdventurePlayer.java`** - new `armoryStorage` list + `getArmoryStorage()`; cleared in `clear()`; saved as `storeObject("armoryStorage", ItemData[])` next to the inventory and read back `containsKey`-guarded before the round-124 catalog refresh; that refresh now walks the inventory, the storage and every roaming guard's `equipment` (one combined list, loop body unchanged).
- **`scene/RewardScene.java`** - `storageButton` (same programmatic-button pattern as Destroy/Guards/Upgrade/Re-roll), positioned one row below Done, reset with the other mod buttons, shown under the `armoryFeatures` gate; `promptArmoryStorage()` / `refreshStorageButton()`.
- **`scene/DuelScene.java`** - `guardEffects` field cleared by `initDuels()`; `useGuardLoadout(Deck, int, Array<EffectData>)` (was two-arg; single caller in WorldStage); in `enter()`, the guard's effects are added to the seat lists right before the blessings block; `addEffects()` delegates to a new `public static applyEffects()` with the unchanged body.
- **`stage/WorldStage.java`** - `startGuardDuel` passes `ArmoryStorage.effectsOf(guard)`; `simulateGuardDuel` uses the new hooked `runBatch` overload and logs the gear.
- Mod-added files, no merge burden: `util/ArmoryStorage.java`, `util/ArmoryStorageUI.java` (new); `util/DeckTesterSimulator.java` (hooked overload; the old signature delegates), `util/RoamingGuards.java`, `util/RoamingGuardRuntime.java`, `util/RoamingGuardUI.java`, `util/EconomyBuildings.java` (one line), `data/RoamingGuardData.java`.

## Round 164 (2026-09-10) - portrait pass

- **`scene/RewardScene.java`** - the seven programmatic shop-page buttons (mod-added in rounds 3-163) are placed by one new `placeModButton(button, row)` with a landscape branch (the old inline formula) and a portrait branch; the seven inline `setSize`/`setPosition` pairs are gone. No stock line changed.
- **`scene/MapViewScene.java`** - `names()` (mod-added view) checks `ui.findActor("attacks")` before handing the cycle to the Attacks view, so a plane using the stock `common/ui/map.json` closes the cycle at Names.

## Round 166 (2026-09-10) - release-blocker answers

- **`scene/DuelScene.java`** - the reputation block at the top of `afterGameEnd()` and the statistics block inside its `endRunnable` moved into two new `public static` methods, `recordReputation(EnemySprite)` and `recordStatistics(EnemySprite, String, boolean)`, with the callers' conditions left in place; `clearBlessing()` / `clearPartnerOverhealIfActive()` at the match end are now inside `if (!aiControlsPlayerSide)`. Same behaviour for every player-played duel.
- **`stage/MapStage.java`** - two lines in the dungeon defeat handler (before the `defeatDialog` branch): if the fallen enemy was this cave's champion placement, `CaveChampions.onChampionDefeated(...)`.
- **`stage/WorldStage.java`** - the mage-arrival branch reads `RoamingGuardRuntime.onArrival()` (FIGHT / PASS / WAIT; WAIT `continue`s) instead of the boolean `interceptOnArrival()`; `simulateGuardDuel()`'s result callback records reputation + statistics through DuelScene's new statics.
- **`scene/RewardScene.java`** - the storage button's visibility gains `armoryLevel >= 2` and a Capitol check on `TileMapScene.instance().rootPoint`.
- Mod-added files: `util/CaveChampions.java` (+`onChampionDefeated`), `util/WarChampions.java` (`injectFor` moves a present champion to the tail), `util/RoamingGuardRuntime.java` (`onArrival`, `Arrival`, `waitingMage`, gate hold in `onDuelFinished`, `reset` clears the wait), `util/RoamingGuardUI.java` (paged `openDeckPicker` / `openDeckReturn`, `DECK_PAGE`), `util/ArmoryStorage.java` (doc only).

## Round 167 (2026-09-10) - hotfix

- **`util/UIActor.java`** - `readWindowProperties()`: the round-162 `setTouchable(Touchable.disabled)` became `getCaptureListeners().clear()` - drops only the Window's toFront-on-touch capture listener; the window and the children scenes add into it stay touchable.

## Round 168 (2026-09-10) - the Armory screen

- **`scene/RewardScene.java`** - `promptArmoryStorage()` opens `ArmoryScene`; `enter()` refreshes the Storage button's count after the round-146 re-open check. Two lines.
- New mod-added: `scene/ArmoryScene.java` (a UIScene shaped like InventoryScene, two grids), `ui/armory.json`, `ui/armory_portrait.json`.

## Round 170 (2026-09-10) - storage ownership

- **`scene/AdventureDeckEditor.java`** - the sketchbook scan iterates the pack plus `getArmoryStorage()` (three lines).
- **`player/AdventurePlayer.java`** - `hasItem()` / `countItem()` also count `armoryStorage`; `removeItem(String)` falls back to it when the pack has no such item.

## Round 172 (2026-09-10) - no engine edits; the next merge sized

No stock file changed this round. Preview of the next upstream merge, for whoever does it: upstream `master` was 22
commits past our merge point `06a3c05731c` when checked (merge only to the commit the user's Forge_2 install is at -
round 165's content-probe method). 7 commits touch Java, 55 files; the big ones are #11833 "Update UIScene Backdrop
and Adventure DeckEditor Colors" (26 files) and #11816 "Fix auto-pass network crash and consolidate logic" (18). The
14 of those files this doc lists:

| File | Upstream | What to expect |
|---|---|---|
| `adventure/scene/UIScene.java` | +33/-39 | the backdrop code again - round 165's one conflict (shader backdrop vs the round-116 null guard) |
| `adventure/scene/AdventureDeckEditor.java` | +54/-3 | a backdrop constructor parameter + `drawBackground()` overrides; the first insertion (~line 46) is near our round-170 sketchbook scan (~line 110) |
| `adventure/world/WorldSave.java` | +14/-3 | `announceError` -> a new `finish()` in the load/save error paths - where review finding E4 lives, so E4 goes AFTER the merge |
| `adventure/util/UIActor.java` | +8/-28 | the `title_bg` shader drawable becomes a `ShaderDrawable`; our `readWindowProperties()` lines (rounds 162/167) are ~100 lines above |
| `forge/Forge.java` | +7 | an `isDisposed` guard and `safeDispose(world)` on dispose; our agent hooks are in `render()` |
| `adventure/scene/EventScene.java` | +6/-2 | `DeckEditScene.getInstance(TextureRegion)` replaces the no-argument form (removed upstream) |
| `adventure/scene/MapViewScene.java` | +5/-6 | `refreshMap()`'s minimap texture comes from `getNewMiniMapTexture()` |
| `adventure/world/World.java` | +4/-3 | `biomeImage` disposal |
| `forge/Adventure.java` | +4/-3 | `dispose()` early return |
| `screens/match/MatchController.java` | +4/-2 | yield-marker long-press; our ante hook is ~70 lines below |
| `adventure/scene/InnScene.java` | +3/-2 | `ShopScene.instance(TextureRegion)` replaces the no-argument form |
| `adventure/util/RewardActor.java` | +2/-2 | edition code on the rewards screen |
| `adventure/player/AdventurePlayer.java` | +1/-1 | `refreshEditor()` calls `getInstance(null)` - a method body, no save-format effect |
| `adventure/stage/WorldStage.java` | +1/-1 | the autosave overlay text |

Every call site of the two removed no-argument accessors is in a stock file upstream updates in the same merge
(`AdventurePlayer`, `DeckSelectScene`, `EventScene`, `InnScene`). No upstream change adds a field to a save-bound class.

## Round 173 (2026-09-10) - review G10 / S8 / G6 / S1 / S4

- **`scene/DuelScene.java`** - `enter()`: the player seat's `setManaShards(advPlayer.getShards())` gains `!aiControlsPlayerSide &&` (a spectated guard fight / the Deck Tester's watched AI-vs-AI no longer run on the player's purse). One condition in a mod-touched region.
- **`data/BiomeData.java`** - `getEnemy(float)` now delegates to a new `getEnemy(float, boolean withInjectedSpawns)`; the two mod-added injection lines (war champions, frontier spawns) become conditional on the flag. The stock body is otherwise unchanged. `serialVersionUID` is pinned, so the extra method cannot move the save format.
- **`stage/WorldStage.java`** - `save()`: after the enemy loop, the mage a roaming guard is fighting (`RoamingGuardRuntime.duellingMage()`) is appended to the same eight lists if it is not already listed; `load()`: `RoamingGuardRuntime.resolveInterruptedDuels(enemies)` in its own try just before the `globalTimer` read; `spawn()`'s `[TFR-Spawn]` block adds `[TFR-Frontier]` / `[TFR-WarChampion]` lines. All inside mod-touched regions.
- **`player/AdventurePlayer.java`** - `resetForNewGamePlus()`'s guard loop clears `inDuel` (one line, mod-only logic).
- Mod-added files, no merge burden: `util/TerritoryControl.java` (re-theme passes `false`), `util/FrontierSpawns.java` (clone moved to the tail, war-cast and player-biome guards), `util/ChestEvents.java` (heavyweights as group members), `data/RoamingGuardData.java` (`inDuel`), `util/RoamingGuards.java` (persists it), `util/RoamingGuardRuntime.java` (`duellingMage()`, the flag, `resolveInterruptedDuels()`).

## Round 174 (2026-09-10) - resource glyphs, the Duplicate card

- **`stage/WorldStage.java`** - both edits are inside mod-added methods: `showCapitalTollDialog()`'s text and Pay buttons use `[+Gold]`; `showChestDuplicateDialog()` shows the offered cards (`RewardActor`s in a row table, removed and disposed when the dialog is answered) and its buttons use `[+Shards]`; new private static `addDuplicateOffer()`.
- **`forge-gui-mobile-dev/pom.xml`** - the first `<resource>` (directory `${project.basedir}`, `**/title_bg_lq.png`-style includes) gains `<excludes><exclude>target/**</exclude></excludes>`: without it every non-clean build copied the previous build's `target/classes` copies into `target/classes/target/classes/...` (the v1.09 jar held 59 levels, 52.9 MB). Upstream's pom is identical and has the same latent bug - a candidate for an upstream PR. On a merge conflict here, keep the exclude.
- Mod-added files, no merge burden: `util/ChestEvents.java` (the gold chest notification), `scene/WorldStandingsScene.java` (the reputation explainer's toll).

## Round 175 (2026-09-10) - agent play, isolated

No stock file changed. `stage/AgentStageAccess.java` (mod-added) now writes `WorldStage.collidingPoint` - a PRIVATE
stock field - by reflection (`exemptPoiUnderPlayer()`), and reads it for the `[TFR-Agent] walk start:` diagnostic.
**On an upstream merge**: if WorldStage renames or removes `collidingPoint`, nothing fails to compile - the walk-start
line then reports `collidingPoint ?` and `exemptPoiUnderPlayer()` returns "failed: ...", and agent walks may walk back
into the town just left. It also leans on `TileMapScene.leave()` clearing the world player's collision height and
`GameHUD` restoring it (the reason the exemption is needed). `agent/WalkController.java` is mod-added.

## Round 176 (2026-09-11) - no engine edits

Client only (`dev-tools/agent/tfr_agent.py`: `settle` stops at a lost ante's Bronze Coin / Buy Back prompt).

## Round 387 (2026-10-01) - commander-only cards out of enemy decks and boosters

Adventure-side, small hooks in upstream files (a merge keeps the wrapping call): `data/EnemyData.generateDeck()` wraps
its three returns in `CommanderCards.stripEnemyDeck(...)`; `util/AdventureEventController` - `generateBooster`,
`generateBoosterByColor` and `getJumpstartBoosters` pass their cards through `CommanderCards.cleanPack(...)`;
`data/AdventureEventData` - the sealed human and AI packs likewise; `util/Config` / `data/ConfigData` /
`data/RestrictedCardsData` - the `commanderOnlyCards` field. New: `util/CommanderCards.java`. No Forge-core file.

## Round 385 (2026-10-01) - the 09.30 engine merge (upstream `fd5c996b843`, Forge 2.0.16-SNAPSHOT)

- **`forge-gui-mobile/src/forge/Forge.java`** - `render()`: our `AgentBridge.startIfConfigured()` line and upstream's
  new `ScreenUtil.getInstance().onRenderFrame()` both kept (ours first).
- **`forge-gui-mobile/src/forge/screens/TransitionScreen.java`** - upstream declares `bgTexture` once for every branch;
  the loading branch now only overrides it with `ADV_WORLDGEN_BG` on the "Generating World" screen (was our own local
  declaration there).
- **`forge-gui-mobile/src/forge/adventure/util/RewardActor.java`** - `renderPlaceholder()`: our round-321 wrapper
  (closes and reopens the shared batch) kept; upstream #12054's guard (GUI thread or headless only, else null) placed
  at its top, before the batch is touched.
- **`forge-gui-mobile/src/forge/adventure/scene/RewardScene.java`** - upstream's `origDrawable = getBGDrawable()` added
  at the end of our (much longer) constructor; the rest of upstream's changes (the `EventReward` type, the last-duel
  picture behind Loot) merged cleanly.
- **`forge-gui-mobile/src/forge/adventure/scene/ArenaScene.java`** - our round-311 payout block kept; its reward screen
  now opens as upstream's new `RewardScene.Type.EventReward` (was `Loot`).
- Not a conflict, but needed: upstream deleted `common/decks/standard/bluewizard_hard_control2.dck` (#11732), which the
  TFR plane's Master Blue Wizard still listed - swapped for upstream's replacement `bluewizard_hard_tempo.dck`.
- Version 2.0.15-SNAPSHOT -> **2.0.16-SNAPSHOT** (upstream released 2.0.15): the jar is
  `forge-gui-mobile-dev-2.0.16-SNAPSHOT-jar-with-dependencies.jar`. The packager finds it by pattern;
  `dev-tools/agent/agent_launch.cmd` now does too (it named 2.0.15). Delete the old jar from
  `forge-gui-mobile-dev/target/` before a package (the packager wants exactly one).

## Round 403 (2026-10-02) - the 10.01 engine merge (upstream `da9e24cb3a0`, Forge 2.0.16-SNAPSHOT)

- **`forge-gui-mobile/src/forge/adventure/data/AdventureQuestData.java`** + **`data/DialogData.java`** - upstream #11719
  ("Fix adventure quest dialogs repeating after load") fixed the bug we fixed on 2026-08-15, its own way: a `displayed`
  flag on the DialogData (saved with it), read by `getPrologue()`/`getEpilogue()`, and our two transient-turned-saved
  fields deleted. Kept BOTH: our `prologueDisplayed`/`epilogueDisplayed` stay beside upstream's flag and either one counts
  as shown. Every save since 2026-08-15 carries ours and none carries upstream's yet - upstream's check alone would replay
  each active quest's opening once after loading one. DialogData's copy constructor copies both its round-185 field and
  upstream's `displayed`; its serialVersionUID (1L) is unchanged on both sides.
- **`forge-gui-mobile/src/forge/adventure/scene/UIScene.java`** - upstream #12088 (its data-backup screens) added a
  `wrap` parameter to `createGenericDialog` (9 arguments) and made the 6-argument form call it. Ours kept: the body wraps
  whenever it would overflow (2026-09-01); upstream's `wrap` now forces the wrap. Our 8-argument form delegates to the
  9-argument one with `wrap` false.
- Not a conflict, but needed: upstream added the edition `SUNF` (Unfinity Sticker Sheets, type Funny) - added to
  config.json `restrictedEditions` beside UNF. No upstream file was deleted or renamed; no Android file changed.

## Round 396 (2026-10-02) - a corner button keeps its own line break

- **`toolbox/FButton.java`** (Forge's own, `draw()`): a BottomLeft/BottomRight corner label is split at its first space
  only when it has no `
` of its own (`if (!displayText.contains("
"))` before the `replaceFirst`). The lost-ante
  row's coin button reads "(Save: N gold)" over "Bronze Coin". On a merge: one guard on one line.

## Round 383 (2026-09-30) - corner buttons keep off the screen edge

- **`toolbox/FButton.java`** (Forge's own, `draw()`): the BottomLeft corner case adds `x += PADDING; w -= PADDING;` and
  BottomRight `w -= PADDING;` after the corner offsets - the text box no longer runs to the screen edge, and drawText's
  shrink loop fits the label inside it. Every corner button (the lost-ante row's OK / Bronze Coin, the duel's OK /
  Cancel) draws its text a padding in from the edge; a long label slightly smaller. On a merge: three lines in two
  switch cases; if upstream reworks the corner geometry, re-apply as "keep PADDING off the screen side".
- Not engine: `stage/WorldStage.java` is mod-heavy (spawn budget, spawn clock, crowd limit, autoSaveHere at the eight
  world-map autosaves - stock calls `WorldSave.getCurrentSave().autoSave()` there; keep autoSaveHere on a merge),
  `util/DungeonSources`, `util/PlaceRewards`, `util/RoadNetwork`, `agent/AgentActions` (mod-added), the four doll
  layouts.

## Round 366 (2026-09-28) - the Inn panel wraps; the coin button's label

- **`scene/EventScene.java`** - the blessingInfo block: the Simulate checkbox label wraps (setWrap, growX, image cell
  top) and `blessing.setScrollingDisabled(true, false)` before setActor. Mod-touched region (the checkbox is TFR's).
- **`scene/DuelScene.java`** - the lost-ante prompt's coin button text is `COIN_BUTTON` = "Bronze Coin". TFR code.

## Round 365 (2026-09-28) - corner-only road joints

- **`world/World.java`** - world-gen's road pass: `RoadNetwork.joinCorners(this, null)` right before
  `roadsNormalized = VERSION` (one line); new mod-added `canJoinRoadRaw()` beside repaintRoadTiles. On a merge keep the
  call after the road futures join.
- Mod-added, no merge burden: `util/RoadNetwork.java` (`joinCorners`, VERSION 3, `migrateOnLoad` split into the rule-3
  pass + `normalizeAndRebuild`).

## Round 360 (2026-09-28) - an Inn's saved tournament takes the current fee

- **`scene/InnScene.java`** - `initLocalEvent()`'s cached-event return calls the new mod-added `refreshEntryFee(data)`
  (Available events only: goldToEnter/shardsToEnter from a fresh `AdventureEventRules(format, pairingStyle)`). One added
  line in the stock loop; keep it before `localEvent = data` on a merge.

## Round 359 (2026-09-28) - defeat gold = a percentage with a minimum

- **`player/AdventurePlayer.java`** - `defeated()`'s gold `else` (round 177's region): the loss comes from
  `TuningData.defeatGoldLoss(difficultyData.name, gold)` - `defeatGoldLossPercent*` % of the gold carried, at least
  `defeatGoldLossMin*`, never more than carried; -1 = neither set = the stock `gold - gold * goldLoss`. Same region,
  same merge rule as round 177 (Bronze Coin branch first).
- **`scene/NewGameScene.java`** - `goldLossText` reads "15%, at least 200 [+Gold] ...". Stock line, as round 177.
- Mod-added, no merge burden: `data/TuningData.java` (`defeatGoldLoss*` ints renamed `defeatGoldLossMin*`, four
  `defeatGoldLossPercent*` floats, `defeatGoldLossPercentFor()`, `defeatGoldLoss()`).

## Round 177 (2026-09-11) - flat defeat gold, the Wasteland mix-in

- **`player/AdventurePlayer.java`** - `defeated()`'s gold branch (the non-Bronze-Coin `else`): a flat loss from
  `TuningData.defeatGoldLossFor(difficultyData.name)` when it is > 0 (`gold = max(0, gold - flat)`), the stock
  `gold - gold * goldLoss` otherwise; the `[TFR-DefeatGold]` line. Stock method, mod-touched region since the Bronze Coin
  (2026-08-29); on a merge keep the Bronze Coin branch first and this `else`.
- **`scene/NewGameScene.java`** - the Duels tab's `matchImpacts.text`: the gold-loss value is a `goldLossText` string
  (flat amount with the `[+Gold]` glyph, or the stock percentage). Stock line.
- **`stage/WorldStage.java`** - `handleMonsterSpawn()`'s player-territory colorless mix-in (mod-added block): biome
  name "waste" (fallback "colorless") and the chance from `TuningData.playerColorlessMixChance`.
- Mod-added files, no merge burden: `data/TuningData.java` (four `defeatGoldLoss*` ints, `defeatGoldLossFor()`,
  `playerColorlessMixChance`), `util/TerritoryControl.java` (`pickGrandmasterMage()` keeps roster names only),
  `util/ChestEvents.java` (`archmageCount(World)` counts the five color rosters).

## Round 178 (2026-09-11) - one size per rank, the race reward, the loading glyph

- **`data/EnemyData.java`** - two new booleans, `legend` and `keepSize`, and their copy-constructor lines (the
  `serialVersionUID` is pinned; new fields default false on old data).
- **`data/RewardData.java`** - new `raceEditions` boolean (copy constructor too) and a guard at the top of the 4-arg
  `generate()`: when set, generate from a copy whose `editions` are the player's race editions. Stock class, additions
  only; on a merge keep the guard ahead of stock's body.
- **`character/EnemySprite.java`** - `updateBoundingRect()`: `unfreezeRange` from the drawn size instead of `30 x scale`.
- **`character/MapActor.java`** - `getCenter()`: no second multiplication by `EnemyData.scale` (a stock bug: the width is
  already the drawn width). If upstream fixes it their own way, take theirs.
- **`scene/GameScene.java`** - `getAdventurePlayerLocation()`'s color-glyph switch gains `case "player" -> "[+tfr]"`.
- Mod-added files, no merge burden: `data/TuningData.java` (straight tier cue, new defaults, TILE_PX gone),
  `util/CaveChampions.java` / `util/FrontierSpawns.java` (read `legend`), `util/TerritoryControl.java` (mage scale
  override removed).

## Round 179 (2026-09-11) - no engine edits

Data and tooling only: 197 new enemies (`world/enemies.json`, biome rosters, capital arena pools, the generated caves,
`sprites/enemy/tfr/`, `decks/standard/tfr/`), `dev-tools/enemy_scale.py` (POSE_CAP), `dev-tools/agent/tfr_agent.py`
(`settle` collects loot through Done). No Java changed.

## Round 180 (2026-09-11) - loot restriction exemption

- **`character/EnemySprite.java`** - `getRewards()`, the mod-added Progressive Set Unlocks block: the exemption test is
  `SpawnTierWeighting.isExempt(data)` (boss or spawnRate <= 0) instead of "boss or any quest tag"; the EXEMPT log line
  prints spawnRate. Stock method, mod-added block (since 2026-08-12); on a merge keep the block after the deck pools.
- Mod-added, no merge burden: `util/SpawnTierWeighting.java` (comment on `isExempt()`).

## Round 181 (2026-09-11) - scripted map placements

- **`stage/MapStage.java`** - new private `isScriptedPlacement(EnemyData)` + `STORY_TAGS`; `prepareCaveChampion()`'s
  candidate test and `loadObjects()`'s content-filter / re-theme branch call it instead of "boss or any quest tag".
  Both call sites are mod-added code inside stock methods (rounds 139 and 2026-08-10/12); on a merge keep the helper
  with them.

## Round 182 (2026-09-11) - upstream merge @ 26d8aff8750 (the 09.11 daily)

30 commits / 178 files / 84 Java since `06a3c05731c`. Conflicts, and how each was resolved:
- **`forge/Forge.java`** `render()` - upstream's `isDisposed` early return first, then `AgentBridge.startIfConfigured()`.
- **`adventure/scene/EventScene.java`** - imports only (upstream's `TextureRegion` + our `Actor`).
- **`adventure/scene/InnScene.java`** `sell()` - our `isRuinedTown()` guard, then upstream's
  `ShopScene.instance(getUIBackground())` (the no-argument accessor is gone upstream).
- **`adventure/scene/MapViewScene.java`** - OUR `refreshMap()` kept (own `miniMapTexture`, rebuilt every refresh);
  upstream's `Assets.getNewMiniMapTexture()` is NOT used: it skips the upload when the Pixmap object is unchanged,
  and fog of war / territory repaint mutate that Pixmap in place. On the next merge, keep this unless upstream's
  cache learns a dirty flag.
- **`adventure/world/World.java`** `dispose()` - `Forge.safeDispose(biomeImage, fogOfWarPixmap, fogTilePixmap)`.
Both-sides files (16) re-checked line by line: every mod addition present. No new dependency; no Android file.

## Round 183 (2026-09-11) - one engine file: the render loop's exception key

- **`forge/Adventure.java`** `reportSilencedRenderException()` - the swallowed-exception key is now the top stack frame
  PLUS the first `forge.` frame (code review D6). Keying on the top frame alone put every call site throwing from the
  same JDK/libGDX method under one key, so only the first of them ever printed a trace. Same first-occurrence-then-count
  behavior otherwise.

Everything else this round is adventure-side (`adventure/util/SpawnTierWeighting`, `adventure/util/TerritoryControl`,
`adventure/world/WorldSave`, the roaming-guard classes, `adventure/scene/MapViewScene`, `adventure/scene/NewGameScene`,
`adventure/data/SpawnTierWeightData`, `adventure/data/TuningData`, `adventure/stage/{GameStage,MapStage,WorldStage}`)
plus `dev-tools/save-editing/Inv.java`.

## Round 184 (2026-09-11) - no engine edits

Adventure-side only: `adventure/data/BiomeData` (`getEnemy()` initializes the lazily-built enemy list itself - the
cave-load crash), `adventure/util/CardUtil` (the absolute copy cap in `generate()`, the new `"startingColor"`
predicate token and `templateMainSize()`), `adventure/util/Config` (`racedStarterDeck()`'s widening trigger),
`adventure/util/DungeonRotation` (the `NoRotate` tag), `adventure/util/SpawnTierWeighting` (the color-skew label),
and the plane's `world/items.json`, `world/points_of_interest.json`, `maps/map/main_story/spawn.tmx` and two
`sprites/enemy/basic/humanoid` atlases.

## Round 185 (2026-09-12) - no engine edits

Adventure-side only: `adventure/world/World` (new `hasUnexploredIn()`), `adventure/stage/WorldBackground` (the
discovery flash uses `flashArea` gated on it), `adventure/data/DialogData` + `adventure/util/MapDialog` (the
opt-in `greyOutIfUnavailable` disabled-button path), and plane data (`ancient_diamond_mine.tmx`, 14 maps' stray
`Collision` cells, version stamps).

## Rounds 266-267 (2026-09-20) - adventure-side only

`world/World.java` - `drawMinimapTile(Pixmap, int, int, BiomeData)` is now the single tile-drawing rule;
`redrawMinimapTile()` delegates to it and `rebakeMinimapAfterTerritoryControl()` calls it per tile with a decode
biome derived from `isClaimedWasteland()`. New `[TFR-Minimap]` re-bake line.

`util/TerritoryControl.java` - the Capitol surge no longer posts a notification.

`res/adventure/The Forsaken Realms/config.json` - `playerBaseSpeed` 40 -> 44.

`dev-tools/agent/agent_stop.ps1` - matches the agent by its own folder, and never anything under `C:\TFR\live`.

## Rounds 264-265 (2026-09-20) - adventure-side only

`stage/WorldStage.java` - the roaming-enemy load path no longer forces `scale = 1.0f` on territory mages; they
rebuild from the template's own round-178 normalized scale.

`util/TerritoryControl.java` - a lost capture roll against an enemy colour's town is a repel: notification, and
return without transforming the town. `isRevert`/`revertedFromColor` and the revert notification are removed.

## Rounds 262-263 (2026-09-20) - adventure-side only

`util/EditionProgression.java` - `cardsPerEdition()` (session cache of the reward pool's per-edition counts) and
a filter in `getMasterEditionList()` dropping editions the pool holds none of. An empty tally (card DB not
loaded) skips the filter.

`scene/ArenaScene.java` - the Level 2 button row wraps to two rows when three across would not fit the stage;
sizes and positions come from `stage.getWidth()` rather than the landscape canvas's constants.

`util/TerritoryControl.java` - the revert notification names the attacking colour as well as the former owner.

## Round 261 (2026-09-20) - adventure-side only

`data/TuningData.java` - `enemySpriteFrameCap` (settings.json) and the three-argument
`tierSizeMultiplier(String, float, boolean)`: the rank cue, scaled down when the frame would draw past
`enemySpriteFrameCap` x the rank's body. The two-argument form delegates to it with `keepNativeSize=false`.

`character/CharacterSprite.java` - the draw path passes `enemyData.boss || enemyData.keepSize` through.

`character/EnemySprite.java` - the constructor does the same, so the collision box follows the capped art.

## Round 260 (2026-09-20) - adventure-side only

`util/TerritoryControl.java` - the `towardCapitol` branch of `dispatch()` now ranks `attackable` by
`distToNearestSource()`, cuts it to `NEAREST_CANDIDATES`, and only then takes the member closest to the Capitol.

## Round 259 (2026-09-20) - adventure-side only

`player/AdventurePlayer.java` - `INN_TOURNAMENT_QUEST_FLAG`, stamped in `addQuest(int, boolean)` when quest 74 is
issued or already resolved, checked there before the event-count gate, and carried through
`resetForNewGamePlus()` alongside `jumpstartPlayed`.

## Round 256 (2026-09-20) - adventure-side only

`world/World.java` - `clearObstaclesAroundSettlements()` replaces `clearGroundAroundSettlements()` and runs at the
END of `generateNew()`; `clearTilesFor()` sizes the sweep from the POI's own sprite (`CLEAR_MARGIN_TILES`);
`clearObstacles()` zeroes only cells carrying `collisionBit`/`isStructureBit`; `obstaclesSwept` is persisted and
`load()` runs the sweep once for older saves. Plane data: the four set-piece maps (`threatRange -1` on 39
enemies), `quests.json` (the coin-flip rares of quests 10-16).

## Round 255 (2026-09-20) - adventure-side only

`stage/PointOfInterestMapSprite.java` - the capped entry box is centred in both axes. `world/World.java` -
`clearGroundAroundSettlements()` (towns, capitals and castles; `SETTLEMENT_CLEAR_TILES`), and
`repaintBiomeAroundTown()` / `playerTownVisionAreas` centre on `getCenter()`. `util/TownRestoration.java` +
`util/EconomyBuildings.java` - the same centre for `applyTownVisionReveal()`, the Capitol's reveal disc and the
Outlook refresh. `util/TerritoryControl.java` - `dispatch()`'s fourth argument is `towardCapitol` (nearest the
player's Capitol, Capitol excluded), and the surge log roots its distance. Plane data: `quests.json` (quest 53
stage 3), `maps/map/towns/orazca.tmx` + `maps/map/towns/player_capital.tmx` (the Warden's Ring send-off).

## Round 254 (2026-09-20) - adventure-side only

`stage/PointOfInterestMapSprite.java` - `ENTRY_BOX_MAX` caps the POI entry rectangle at two tiles, centred on the
sprite and on its base. `world/World.java` - `clearGroundAroundOrazca()` after `recordStarTowns()`, plus
`ORAZCA_CLEAR_TILES`. `util/TerritoryControl.java` - `dispatch(world, color, forceArchmage, furthestTarget)` (the
two-arg form delegates), the furthest-target pick, the forced Archmage tier with a fallback, and
`onPlayerCapitolBuilt()` asking for both. Plane data: `quests.json` (quest 53 stage 1 tags),
`points_of_interest.json` (the Capitol's `Orazca` tag), `maps/map/towns/orazca.tmx` and
`maps/map/towns/player_capital.tmx` (the Warden).

## Round 253 (2026-09-19) - adventure-side only

`world/World.java` - the star's spokes radiate from Orazca (campfire fallback), and Orazca is exempt from
`isOrdinaryTownData()`/`isRingOrSpawnTown()`. `util/TownRestoration.java` - `ORAZCA_POI_NAME`, `isOrazca()`,
`findOrazca()`, `findHome()`; Orazca skipped by `migrateGenericTownNames()` and `seedFunctioningNeutralTowns()`;
the Capitol upgrade is offered at Orazca alone. `util/TerritoryControl.java` - `findAttackableTowns()` skips Orazca.
`stage/GameStage.java` - `resetPlayerLocation()` uses `findHome()`. `stage/ConsoleCommandInterpreter.java` -
"teleport home" is one position-only branch on `findHome()`. `stage/MapStage.java` - `applyDefaultReactionRange()`
returns early for an enemy with a dialog (round 252 correction). Plane data: `points_of_interest.json` (new Orazca
POI, the cave's offsets), `biomes/colorless.json`, `quests.json` (28/43/52), `items.json` (rune + five keys),
new `maps/map/towns/orazca.tmx`, `maps/map/main_story/spawn.tmx`.

`data/AdventureEventData.java` + `util/AdventureEventController.java` + `player/AdventurePlayer.java` -
`jumpstartPlayed` survives `resetForNewGamePlus()` (one Jumpstart per player, round 253c).
`scene/RewardScene.java` - the card row is clamped to its card region so it cannot cover the shop's buttons
(round 253d, Android). `world/World.java` - the spawn POI is inactive and out of the road pass on an Orazca plane.

## Round 252 (2026-09-19) - adventure-side only

`stage/MapStage.java` - `loadObjects()` reads `pursueRange` under its OWN key (stock tested `threatRange`, an NPE
waiting for an enemy object made without `obj/enemy.tx`), new `applyDefaultReactionRange()` + the `[TFR-Threat]`
summary line. `data/TuningData.java` - `mapEnemyDefaultThreatRange` / `mapEnemyDefaultPursueRange`. Plane data:
`config tables/settings.json` (the two keys). `dev-tools/validate_plane_data.py` (the two names).

## Round 251 (2026-09-19) - adventure-side only

`scene/MapViewScene.java` - `miniMapPlayer` is an `Image` subclass whose `draw()` calls the new static
`drawPlayerRing()` first; two imports (`Batch`, `TimeUtils`). New plane asset `ui/player_ring.png`. Nothing else.

## Round 250 (2026-09-19) - adventure-side only

`world/World.java` - new `mapIconPixelRect()` (mirrors `redrawPoiMarkers()`'s icon sizes) and `revealWithItsIcon()`.
`stage/WorldBackground.java` - `draw()`: the visibility-patch test is kept in a `movedTile` local, and the nearby-POI
loop calls `revealWithItsIcon()` on those frames. Plane data: `crypt_3`, `teferi`, `yule_town`, `vampirecastle_4C`
(patrol routes, 6 new waypoints).

## Round 249 (2026-09-19) - adventure-side only

`world/World.java` - `MAP_ICON_LAYOUT` + `mapIconLayout` (load/save/`generateNew()` reset), `redrawPoiMarkers()` centers
each icon on `PointOfInterest.getCenter()`, new `migrateMapIconLayout()`. `world/WorldSave.java` - `load()` calls it
before the fog rebuild. `scene/MapViewScene.java` - 26 `getPosition()` -> `getCenter()` (labels, lines, fog gates;
NOTE two of them are STOCK lines in `enter()`, the quest-marker and bookmark placement - merge friction if upstream
edits those), a comment on `getMapX()`. Stock's own marker pass in `generateNew()` (corner-anchored) is untouched.

## Round 248 (2026-09-19) - plane data only

Fifteen plane `.tmx` maps (patrol waypoints: `magetower_7_church` gains waypoints 76-83; six maps gain a home waypoint;
dead route steps dropped) and `dev-tools/validate_plane_data.py` (`ref-waypoint`). No Java. Stock's own copies under
`common/maps/` still carry these routes - upstream's bug, untouched here.

## Round 247 (2026-09-19) - adventure-side only

`player/AdventurePlayer.java` - new `HOMEWARD_RUNE_ITEM`; a `topUpChallengeCoins(String)` overload that returns the
count (the no-arg form keeps the `[TFR-NewGamePlus]` tag); `grantRingGift("all")` grants the rune and tops the coins
up, and its start-item loop skips carried items in New Game+; a comment in `resetForNewGamePlus()`. Plane data:
`world/quests.json` (quest 28's skip option loses six `addItem` actions), nine `sprites/enemy/tfr/*.png` (animation
frames mirrored). `dev-tools/art-import/portrait_and_facing.py`.

## Round 246 (2026-09-19) - release stamps only

`forge-gui-android/pom.xml` - `tfr.version` 1.12, `manifestVersionCode` 11200. Plane `config.json` - `modVersion`
1.12, `modVersionDate` 09.19. No Java.

## Round 245 (2026-09-19) - adventure-side only

`player/AdventurePlayer.java` - `addQuest(int, boolean)` does not issue quest 74 after a finished tournament.
`util/AdventureQuestController.java` - `showQuestDialogs()` holds quest 74 in a ruined town.
`util/TownRestoration.java` - `isCurrentTownRuined()`, `logInnQuestHeldInRuin()`. `scene/EventScene.java` -
`INN_TOURNAMENT_TUTORIAL_QUEST_ID` is public. Five `sprites/enemy/tfr/*.png` Avatar cells.

## Round 244 (2026-09-19) - adventure-side only

`util/DungeonRotation.java` - the four lifespan constants replaced by TuningData-backed helpers
(`despawnMinDays()` ...), the ceiling pull-in in `processDaysPassed()`, the looted factor's fallback 0.25.
`data/AdventureQuestStage.java` + `data/AdventureQuestData.java` - `adoptDungeonKillsForColorHunt()`;
`player/AdventurePlayer.java` - `load()` calls it. `data/TuningData.java`, `config tables/settings.json`,
`dev-tools/validate_plane_data.py` - four `dungeon*Days` keys, `dungeonLootedDespawnFactor` 0.25, ruined cuts
6/9/18. `world/quests.json` - seven card payouts trimmed, quests 54-63 `anyPOI`. `GUIDE.md`,
`RELEASE_NOTES_v1.12.md`.

## Round 243 (2026-09-19) - adventure-side only

`util/ResourcePurse.java` - `hadBetterRecord()`, the record factor in `pay()` (now takes the losses too), the HUD line
in `generate()`. `data/TuningData.java`, `config tables/settings.json`, `dev-tools/validate_plane_data.py` -
`resourcePurseLosingRecordFactor`. `GUIDE.md` - eight edits.

## Round 242 (2026-09-19) - ENGINE MERGE to upstream 3146e4b1036 (the 09.18 daily)

19 upstream commits, 64 files, 23 Java. Stock files of ours that upstream also edited: `forge-gui-mobile/src/forge/
adventure/stage/GameHUD.java` (CONFLICT in `touchDown()` - upstream's `touchDownDirection` field replaces the local
`c`; our World-standings-button guard kept, renamed), `forge-gui-mobile/src/forge/adventure/util/RewardActor.java`
and `forge-gui-mobile/src/forge/toolbox/FCardPanel.java` (both auto-merged; upstream's foil shader removed
`shaderGrayscale` / `shaderRoundRect` / `graphics` / `fetcher` from RewardActor, none used by our edits). Plane
`config.json`: `engineBuildVersion` 09.16 -> 09.18.

## Round 241 (2026-09-19) - adventure-side only

New `util/ResourcePurse.java`. `character/EnemySprite.java` - `getRewards()` skips the type's resource entries and
adds the purse; `applyGoldVariance()` only runs with the purse off. `util/CardBudget.java` - `base()` holds the
counts to 1-5 (`configuredBase()`). `scene/ArenaScene.java` - Coin Challenge shard fee (`coinChallengePrice()`).
`world/World.java` - `setGenerationDifficulty()` / `getGenerationDifficulty()`, `wasteTownPlacementCuts()`, the
placement loop's `placeCount`. `world/WorldSave.java` and `scene/SaveLoadScene.java` - hand the difficulty to the
World before `generateNew()`. `util/TownRestoration.java` - the Neutral seed target by difficulty;
`isInnClosedByRuin()`, `buildInnClosedDialog()`. `stage/MapStage.java` - the `inn` actor. `character/OnCollide.java`
- `withRuinOverlay()`. `scene/InnScene.java` - no new tournament starts in a ruin. `data/TuningData.java`,
`config tables/settings.json`, `dev-tools/validate_plane_data.py` - 28 keys and four per-difficulty lookups.
(All Java paths under `forge-gui-mobile/src/forge/adventure/`.) No engine module touched.

## Round 240 (2026-09-18) - adventure-side only

`util/AdventureQuestEventType.java` - `DUNGEONCLEARED`. `util/AdventureQuestController.java` - objective
`ClearDungeons`, new `updateDungeonCleared()`. `data/AdventureQuestStage.java` - `handleEvent()` case
`ClearDungeons`, progress HUD line on `Defeat`, new `getProgressText()` / `announceProgress()`.
`util/DungeonRotation.java` - `onDungeonClear()` fires the event on a real despawn. `scene/QuestLogScene.java` -
progress text on active stages. `world/quests.json` - quest 92 added, quests 54-63 raised to five kills.

## Round 239 (2026-09-18) - adventure-side only

`util/TerritoryControl.java` - `maxActiveMagesPerColor()` adds `capitolBonus`; new public `onPlayerCapitolBuilt()`.
`util/TownRestoration.java` - `upgradeToCapitol()` calls it. `util/ResourceSpawns.java` - Mystery outcome
`grantVigor()` (+ `MYSTERY_VIGOR_CHANCE`, `MYSTERY_VIGOR_LIFE`). `character/EnemySprite.java` - `getLifetime()`
multiplies a frontier legend's by `legendLifetimeFactor`. `stage/WorldStage.java` - `spawn(EnemyData)` announces a
legend; new `announceLegendSighting()`, public `getLegendSightings()`. `stage/GameHUD.java` and
`scene/MapViewScene.java` - gold legend dots. `data/TuningData.java`, `config tables/settings.json`,
`dev-tools/validate_plane_data.py` - three keys. (All paths under `forge-gui-mobile/src/forge/adventure/`.)

## Round 238 (2026-09-18) - repo only, log-only

`forge-gui-mobile/src/forge/adventure/world/World.java` - `drawableTerrainIndex()` returns early for a layer biome
with no structures.

## Round 237 (2026-09-18) - adventure-side only

New `forge-gui-mobile/src/forge/adventure/util/CardBudget.java`.

`forge-gui-mobile/src/forge/adventure/character/EnemySprite.java` - `getRewards()` generates the type's standard
rewards into their own array, passes them through `CardBudget.apply()` (with the enemy's deck and the color's
edition restriction), then adds the map-instance rewards untouched.

`forge-gui-mobile/src/forge/adventure/data/TuningData.java` - fourteen `cardBudget*` fields.

`forge-gui/res/adventure/The Forsaken Realms/config tables/settings.json` - the same fourteen keys.
`dev-tools/validate_plane_data.py` - the keys added to the TuningData field list.

## Round 236 (2026-09-18) - adventure-side only

`forge-gui-mobile/src/forge/adventure/world/World.java` - `generateBiomeSprite()` draws a layer's terrain through
new private `drawableTerrainIndex(layer, index)` (with `drawableTerrainIndexCache` and the static
`highestOwnTerrainIndex()`); reuses `candidatesByName()`, `candidatesForCategory()` and `STRUCTURE_CATEGORY`.
Draw-time only - no terrainMap, biomeMap, collision or minimap change.

## Round 235 (2026-09-18) - adventure-side only

`forge-gui-mobile/src/forge/adventure/data/AdventureQuestStage.java` - `retroCompleteIfFlagSatisfied()` tests
against new private `retroFlagThreshold()`; new public `reopenIfCompletedByUnsetFlag()` and
`deactivateIfPrerequisiteOpen()`.

`forge-gui-mobile/src/forge/adventure/data/AdventureQuestData.java` - new public
`reopenStagesCompletedByUnsetFlag()`.

`forge-gui-mobile/src/forge/adventure/player/AdventurePlayer.java` - `load()` runs it over the loaded quests.

`forge-gui/res/adventure/The Forsaken Realms/world/quests.json` - `"mapFlagValue": 1` on quest 52's five Rescue
stages.

## Round 234 (2026-09-18) - repo only, adventure-side only

`forge-gui-mobile/src/forge/adventure/stage/PointOfInterestMapSprite.java` - the `[TFR-MapIcon]` line is gated by a
static `TELEPORTER_ICON_LOGGED_FOR` set of POI ids instead of a per-sprite boolean. Log-only.

## Round 233 (2026-09-18) - repo only, adventure-side only

`forge-gui-mobile/src/forge/adventure/util/RoamingGuardRuntime.java` - new private `Stroll` class and `strolls`
map, `spriteFor()`, `isOffDuty()`, `strollStep()`, `pickStrollPoint()`, `strollable()`, public `standStill()`;
`moveGuards()` keeps a sprite for an off-duty guard and starts a stroll when one arrives home; `assignMissions()`
hands a stroller's position to `guard.x/y` on dispatch; `reset()` clears the strolls.

`forge-gui-mobile/src/forge/adventure/stage/WorldStage.java` - `onActing()`'s world-stopped branch calls
`RoamingGuardRuntime.standStill()`.

## Round 232 (2026-09-18) - adventure-side only

`forge-gui-mobile/src/forge/adventure/stage/PointOfInterestMapSprite.java` - new private `drawnGrowth()`,
`drawnLeft()`, `drawnRight()`, `drawnBottom()`; `drawGuardIndicator()` and `drawTeleporterIndicator()` position
against them instead of `getX()` / `getY()`.

## Round 231 (2026-09-18) - adventure-side only

`forge-gui-mobile/src/forge/adventure/stage/PointOfInterestMapSprite.java` - `draw()` calls new
`drawTeleporterIndicator()` after `drawGuardIndicator()`.

`forge-gui-mobile/src/forge/adventure/util/EconomyBuildings.java` - new public static `getTeleporterMapIcon()` and
its one-second network-active cache.

## Round 230 (2026-09-18) - adventure-side only

`forge-gui-mobile/src/forge/adventure/player/AdventurePlayer.java` - new public statics `beginQuietSfx()` /
`endQuietSfx()`, private `playSfx()`; `addGold`, `takeGold`, `takeShards`, `addWood`, `addStone` play through it.

`forge-gui-mobile/src/forge/adventure/util/EconomyBuildings.java` - `processDaysPassed()` is now a wrapper that
opens the quiet scope around the old body (renamed `processPaydays()`) and plays one sound afterwards.

Not touched: `forge-gui-mobile/src/forge/sound/AudioClip.java` (the 30 ms sleep is upstream's).

## Round 229 (2026-09-18) - adventure-side only

`forge-gui-mobile/src/forge/adventure/util/DungeonRotation.java` - new public `notRotatableReason()` (the rule;
`isRotatableData()` delegates to it), private `isDungeonOrCave()` and `logStays()`; `onDungeonDefeat()` and
`onDungeonClear()` log instead of returning silently. Log lines and a refactor only.

## Round 228 (2026-09-18) - data only, no Java

`forge-gui/res/adventure/The Forsaken Realms/world/points_of_interest.json` - `NoRotate` removed from eleven POIs
and added to two (see MOD_CHANGELOG). New `dev-tools/norotate_scan.py`. No engine or adventure code touched.

## Round 227 (2026-09-18) - adventure-side only

`forge-gui-mobile/src/forge/adventure/player/AdventurePlayer.java` - new public static
`resolveStatusGlyph(String)`; `addStatusMessage()` emits the `[+name]` tag only when it returns non-null.

`forge-gui-mobile/src/forge/adventure/stage/MapStage.java` - the single-reward pickup passes
`reward.getType().name()` as the icon for all five resource types (the Stone/Wood exclusion is gone).

`forge-gui-mobile/src/forge/adventure/util/ResourceSpawns.java` - `award()` calls new `showPickupLabel()`;
new `pickupLabelsThisPass` counter, reset in `checkPickup()`.

## Round 226 (2026-09-18) - repo only

`forge-gui-mobile/src/forge/adventure/scene/ArenaScene.java` - new public statics `weeklyArenaKeyFor()`,
`daysUntilWeeklyReset()`, `weeklyLockDaysLeft()` (the instance `weeklyArenaKey()` / `weeklyArenaDaysLeft()`
delegate to them), the `ARENA_SEEN_FLAG` / `ARENA_LEVEL2_FLAG` mapFlag names, and `rememberArenaOnMapFlags()`
called from `enterArenaBuilding()` and `refreshArenaBuildingButtons()`.

`forge-gui-mobile/src/forge/adventure/scene/MapViewScene.java` - `events()` (the "Reputation" view) ends with
`addArenaCountdowns()`; new `addArenaCountdowns()` and `placeArenaLine()`.

## Round 225 (2026-09-17) - hotfix, adventure-side only

`forge-gui-mobile/src/forge/adventure/scene/MapViewScene.java` - `ensurePortalGlyph()` registers the portal
image through a one-region `TextureAtlas` and `Font.addAtlas()` instead of `Font.addImage()` (which maps the
image onto the last character of its name argument and registers no `[+name]`).

## Round 224 (2026-09-16) - the v1.11 release

`forge-gui-mobile/src/forge/adventure/util/CardUtil.java` - `generateCards()`'s copy-cap exemption tests
`getRules().getType().isBasicLand()` (the Basic supertype, snow basics included) instead of
`isVeryBasicLand()`. `forge-gui-android/pom.xml` - `tfr.version` 1.11, `manifestVersionCode` 11100 (stamps
only). Plane `config.json` modVersion 1.11 / modVersionDate 09.16.

## Round 223 (2026-09-16) - repo only

`forge-gui-mobile/src/forge/adventure/scene/MapViewScene.java` only: `names()` prefixes `[+Portal]` to a
player holding's name when it has a Teleporter (restored town or the Capitol, `hasEconomyBuildingOfType`);
new `ensurePortalGlyph()` registers that image on `Controls.getTextraFont()` via `Font.addImage()` from
`EconomyBuildings.getTeleporterActiveAnimation()`'s first frame, guarded by `Font.nameLookup`. Three new
imports (`PointOfInterestChanges`, `EconomyBuildings`, `TownRestoration`).

## Round 222 (2026-09-16) - upstream merge @ 994c5d9eb2d (the 09.16 daily)

103 commits / 327 files / 58 Java since `26d8aff8750`. Conflicts, and how each was resolved:
- **`adventure/scene/NewGameScene.java`** Duels tab - OURS (round 177's flat defeat-gold `goldLossText`);
  upstream's `advDifficultyMatchImpacts` format has no slot for it.
- **`adventure/scene/SettingsScene.java`** plane combobox - OURS (no-op callback, persist in the confirm
  dialog), plus upstream's `Forge.getLocalizer().loadAdventureBundle(...)` in the confirm dialog's OK branch.
- **`adventure/world/WorldSave.java`** `generateNewWorld()` - OURS (extra `startingColorId` parameter,
  `pointOfInterestChanges.clear()` before `generateNew()`), plus upstream's bundle line ahead of the clear.
Both-sides files (11 + `en-US.properties`) re-checked: every removed line is upstream's own rewrite; every mod
addition present. No new dependency; no Android file; README untouched. Plane `config.json`
`engineBuildVersion` -> `2.0.15-SNAPSHOT-09.16`. New upstream API this plane now calls on every new game and
load: `forge-core Localizer.loadAdventureBundle(String)` - null bundle when the folder is missing, safe.

## Round 221 (2026-09-16)

`forge-gui-mobile/src/forge/adventure/scene/ArenaScene.java` only. New `goldLabelHomeX`/`goldLabelHomeWidth`
fields captured in the constructor; the Level 2 row and the Level 1 upgrade button are positioned from
`tripleRowLeft`/`wideLeft` (centered on `stage.getWidth()`, clamped to `doneButton.getX()`) instead of
`doneButton.getX()`; `loadArenaData()` restores the gold label's json box for the fee and, when weekly-locked,
widens it left (up to 220 units, right-aligned, short text under 150) so the lock text never reaches the
start button; `setWinner()`'s Coin Challenge win branch opens `RewardScene` on `appendCoinRansomReward()`'s
loot tile instead of calling `reclaimCoinRansom()` directly.

## Round 220 (2026-09-16)

`forge-gui-mobile/src/forge/adventure/util/CardUtil.java` - `generateCards()`'s random-draw branch:
`pinnedNames` (a reward with `cardName`/`cardNames`) disables both `rewardDuplicateRerolls` and
`rewardMaxCopiesPerName` and silences the duplicate log line; the cap check also exempts
`isVeryBasicLand()`.

`forge-gui-mobile/src/forge/adventure/scene/ArenaScene.java` - `setWinner()`'s Coin Challenge branch
clears the defeat-gold waiver on BOTH outcomes (it used to clear it on a loss only);
`launchCoinChallenge()` passes `isArena = true` to `DuelScene.initDuels()` so a win records no color
reputation, and its `[TFR-CoinChallenge]` launch line says "arena-flagged".

`forge-gui-mobile/src/forge/adventure/stage/MapStage.java` - `loadObjects()`: after the champion
promotion block, a fixed roster (round 201) re-attaches `caveChampionObjectId`/`caveChampionData` to
the placement whose stored name is the cave's recorded champion, so `onChampionDefeated()` fires on
a second visit too.

`forge-gui-mobile/src/forge/adventure/util/CaveChampions.java` - new
`isRecordedChampion(PointOfInterest, String)`.

`forge-gui-mobile/src/forge/adventure/data/AdventureQuestStage.java` -
`retroCompleteIfPoiAlreadyVisited()` returns false for `count3 > 1`.

Not engine: `standalone-packaging/build_standalone.py` (the plane copy ignores backup patterns and
lists what it skipped) and `.gitignore` (`*.bak`, `*.orig`).

## Round 219 (2026-09-16) - no engine edits

Cleanup. `forge-gui/res/adventure/common/maps/tileset/buildings.png` reverted to its round-217 bytes
(pixels were already identical), its stray `.spritebak` removed from the repo and the live folder,
`*.spritebak` added to `.gitignore`, and `dev-tools/sprite_artifact_audit.py` now takes its backup
with `shutil.copy2` instead of a PIL re-save.

## Round 218 (2026-09-16) - no engine edits

Art and tooling only. New `dev-tools/sprite_artifact_audit.py` (parses libGDX atlases, profiles each
region's rows, classifies a detached trailing island as "artifact" only when it is <= 80 px, sits
after a >= 2-row gap and is anchored to the frame's last rows; `--fix` erases only those, and only
rewrites a sheet it actually changed). 21 enemy sprite PNGs under
`forge-gui/res/adventure/The Forsaken Realms/sprites/enemy/` had their stray bottom islands cleared
to full transparency. No atlas file changed - the frame grids were always correct. No Java, no plane
data, and `common/` untouched.

## Round 217 (2026-09-16) - no engine edits

Player save data and decklists only. New `dev-tools/save-editing/gempalm_legion_v3.txt`,
`warchiefs_cleave_v2.txt`, `dawnbreak_tribunal_v2.txt` and `gravebound_v2.txt`, written into the
player's saves with `WriteDecks.java` (game closed, `.bak` per save: `1_save_slot.sav.prededit14.bak`,
`2_save_slot.sav.prededit4.bak`, `3_save_slot.sav.prededit6.bak`, `4_save_slot.sav.prededit5.bak`).
No Java changed, no plane data changed.

## Round 216 (2026-09-16)

`forge-gui-mobile/src/forge/adventure/scene/ArenaScene.java` - new `coinChallengeButton` (third on
the Level 2 row; `ARENA_TRIPLE_BUTTON_WIDTH`/`ARENA_TRIPLE_BUTTON_GAP` re-space the toggle and Deck
Tester into equal thirds), `promptCoinChallenge()` (lists coin holders, disabling rows already used
this week or unaffordable) and `launchCoinChallenge()` (re-checks every gate, takes the fee, waives
the defeat gold loss, records the week, launches a `noAnte` reward-less duel against the real enemy).
`setWinner()` gained a `coinChallengeMatch` branch beside the existing Deck Tester one - a win calls
`reclaimCoinRansom()`, a loss clears the waiver so it cannot leak into an unrelated defeat. New
`weeklyArenaDaysLeft()`, and `loadArenaData()` now writes the lock state into the gold label.

`forge-gui-mobile/src/forge/adventure/player/AdventurePlayer.java` - new `coinRansomHolders()`,
`suppressNextDefeatGoldLoss()`, `coinChallengeWeek()`, `recordCoinChallenge()`, and the persisted
`coinChallengeWeeks` map (stored as parallel `coinChallengeNames`/`coinChallengeWeeks` lists, cleared
in the same three places `coinRansomedEnemies` is: `clear()`, New Game+, and `load()`).

`forge-gui-mobile/src/forge/adventure/data/TuningData.java` - `coinChallengeFeeEasy/Normal/Hard/
Insane` (50/50/100/100) and `coinChallengeFeeFor(String)`, which falls back to the Normal fee rather
than to free for an unrecognised difficulty.

Plane data: the four fee keys in `config tables/settings.json`, and the same four added to
`dev-tools/validate_plane_data.py`'s hardcoded TuningData field list.

## Round 215 (2026-09-16) - no engine edits

Tooling and data only. New `dev-tools/deck_legality_audit.py` (reads copy limits from
`forge-gui/res/cardsfolder`, scans every `*.dck`, adventure deck `*.json` and save-editing decklist,
skips `decks/rewards/` and `decks/shop/` pools, accepts `--save-dump` files, exits 1 on any
violation) and new read-only `dev-tools/save-editing/DumpDecks.java` (prints a save's deck slots as
plain decklists so the audit can read them). Four decklists under `dev-tools/save-editing/` corrected.
No Java in the game engine changed, no plane data changed.

## Round 214 (2026-09-16)

`forge-gui-mobile/src/forge/adventure/agent/AgentActions.java` - `back()` and `key()` gained a
`ForgeScene` branch calling `Forge.back()` (`Forge.java:713`, what the app's own back button uses).
`key()` restricts it to ESCAPE/BACK. Previously a ForgeScene matched neither `UIScene` nor `HudScene`,
and since AgentObserver reports no clickable UI for one, the deck editor could not be left at all.
New import: `forge.adventure.scene.ForgeScene`.

`forge-gui-mobile/src/forge/adventure/agent/WalkController.java` - new
`ARRIVAL_COLLISION_GRACE = 3.5f` and an `arrivalWait` accumulator (reset alongside `walkTime` when a
walk starts). In `tick()`, the arrival branch now holds instead of finishing while
`worldWalk && player.getCollisionHeight() <= 0f && arrivalWait < ARRIVAL_COLLISION_GRACE`, zeroing the
touch knob so the player does not drift, and logging once. Collision is normally on at arrival, so the
branch is inert on an ordinary walk; the bound guarantees a walk cannot hang on it.

No plane data changed this round.

## Round 213 (2026-09-16)

`forge-gui-mobile/src/forge/adventure/agent/AgentObserver.java` - the map actor list no longer drops
deliberately-invisible trigger actors. `if (!a.isVisible()) continue;` became
`if (!a.isVisible() && !(a instanceof DialogActor)) continue;`. `MapStage`:1353 builds every Job Board
as a `QuestActor` with `setVisible(false)`, so the old filter hid every quest giver in the game from
`/state`; `QuestActor extends DialogActor`, so the single added clause covers quest boards and dialog
NPCs alike. Hidden enemies are still filtered by their own `hidden || inactive` check above.

`forge-gui-mobile/src/forge/adventure/data/AdventureQuestStage.java` - new
`retroCompleteIfEventAlreadyFinished()`, sibling of `retroCompleteIfFlagSatisfied()` and round 208's
`retroCompleteIfPoiAlreadyVisited()`. For an `EventFinish` stage it reads
`Current.player().getStatistic().completedEventCount()` at activation: >= `count3` completes the stage,
a smaller non-zero count seeds `progress3` so a live `EVENTCOMPLETE` still adds on top. Requires at
least one genuinely completed event, which also guards `count3 == 0`.

`forge-gui-mobile/src/forge/adventure/data/AdventureQuestData.java` - `activateNextStages()` calls the
new retro-check one line below `retroCompleteIfPoiAlreadyVisited()`, inside the same stabilization loop.

`forge-gui-mobile/src/forge/adventure/player/PlayerStatistic.java` - new `completedEventCount()`. Purely
an accessor over the existing persisted `completedEvents` list; no new state, no save-format change.

Plane data: `world/quests.json` (five "Oaths at the Ring" objective lines), `config.json` (Easy and
Normal repointed to the `_50` starters), and `decks/starter/constructed_*_40.json` renamed to `_50.json`
with counts 17/10/6/2/4/1 -> 21/12/8/3/5/1. `minDeckSize` unchanged at 40.

## Round 212 (2026-09-15) - no engine edits

Plane data only: `world/quests.json` (Raise the Banner stage 6, the five-castles quest, and the guard quest's
take-back clause) plus the user's own edits to `Planeswalker_Dueling_Club.tmx` and `Witherbloom_Classroom.tmx`.
No Java changed.

## Round 211 (2026-09-15) - no engine edits

Plane data only: `world/quests.json` (the hire-a-guard objective and prologue). No Java changed. Plus a user map
edit (`cave_amphin.tmx`).

## Round 210 (2026-09-15) - no engine edits

Adventure-side only: `adventure/stage/WorldStage` (new `showStarTownWarning()` / `showStarTownWarningDialog()`
with the round-209 in-map deferral) and `adventure/util/TerritoryControl` (the warning is a dialog, gated by the
new `starTownWarningCounts` session map). No plane data changed. Plus one save-editing deck list.

## Round 209 (2026-09-15) - no engine edits

Adventure-side only: `adventure/stage/WorldStage` - `triggerGameLost()` split into a trigger plus
`showGameLostDialog()` with an in-map deferral (`pendingDefeatMessage`, drained in `enter()`), the end splash
made `Touchable.disabled`, `dialog.toFront()` on both end dialogs, and a confirmation log line on the defeat
path. No plane data changed.

## Round 208 (2026-09-15) - no engine edits

Adventure-side only: `adventure/data/AdventureQuestStage` (new `retroCompleteIfPoiAlreadyVisited()`) and
`adventure/data/AdventureQuestData` (calls it from `activateNextStages()`). No plane data changed.

## Round 207 (2026-09-14) - no engine edits

Adventure-side only: `adventure/util/EconomyBuildings` (Shard Mine cost), `adventure/util/TerritoryControl`
(the capture floor and the Capitol repel cap), `adventure/data/TuningData`, and plane data
(`config tables/settings.json`). Plus one save-editing deck list. Tooling: `dev-tools/validate_plane_data.py`
knows the new key.

## Round 206 (2026-09-14) - no engine edits

Adventure-side only: `adventure/util/CardUtil` (new `claimRewardCardBonus()` + payout-scoped flag),
`adventure/data/RewardData` (the "deckCard" branch claims it), `adventure/character/EnemySprite` (one payout
scope around both reward loops), `adventure/data/TuningData` and `config tables/settings.json` (comment fix only).

## Round 205 (2026-09-14) - no engine edits

Adventure-side only: `adventure/util/TerritoryControl` (new `reputationDefenseBonus()`, applied at the
player-town capture roll and as a pre-duel Capitol repel), `adventure/data/TuningData`, and plane data
(`config tables/settings.json`). Plus a user map edit (`fort_colorless_5_evil.tmx`) and two save-editing deck
lists. Tooling: `dev-tools/validate_plane_data.py` knows the two new keys.

## Round 204 (2026-09-14) - no engine edits

Adventure-side only: `adventure/data/RewardData` (new `isLandOnlyReward()`; the "deckCard" branch skips
`bonusDeckCards()` for it). No plane data changed.

## Round 203 (2026-09-14) - no engine edits

Adventure-side only: `adventure/util/CardUtil` (new `relaxRarityForThinDeck()` + `distinctNameCount()`),
`adventure/data/RewardData` (the "deckCard" branch), `adventure/data/TuningData`, and plane data
(`config tables/settings.json`). Tooling: `dev-tools/deckcard_fallback_sim.py` (new),
`dev-tools/validate_plane_data.py` (knows the new key).

## Round 202 (2026-09-14) - no engine edits

Adventure-side only: `adventure/util/CardUtil` (per-name copy cap; payout scope is now a count map),
`adventure/data/TuningData`, and plane data (`config tables/settings.json`, `world/quests.json`).

## Round 201 (2026-09-14) - no engine edits

Adventure-side only: `adventure/pointofintrest/PointOfInterestChanges` (new `dungeonRoster` map plus its
save/load, containsKey-guarded), `adventure/stage/MapStage` (stored roster wins in `loadObjects()`;
`prepareCaveChampion()` returns early when one exists), `adventure/util/DungeonRotation` (`hidePoi()`
clears the roster).

Worth knowing: `BiomeData.getEnemy()` and everything under it (SpawnTierWeighting, Aggregates.random)
take no Random parameter, so per-POI reproducible rolls are not available without threading one
through that whole chain. Recording resolved outcomes is the practical alternative.

## Round 200 (2026-09-14) - no engine edits

Adventure-side only: `adventure/scene/MapViewScene` (new `activePointsOfInterest()`, used by all four POI
label loops), `adventure/stage/MapStage` (new `hasDungeonEffect()`), `adventure/character/EnemySprite`
(the dungeon-effect pip), `adventure/util/EconomyBuildings` (LUMBER_MILL mirrored).

Worth knowing: a despawned dungeon/cave is NOT removed from `World.getAllPointOfInterest()` - only
`setActive(false)`. Anything that draws or lists POIs must filter on `getActive()`, as
`redrawAllPoiMarkers()` already did and four label loops did not.

## Round 199 (2026-09-13) - no engine edits

Adventure-side only: `adventure/util/EconomyBuildings` (`buildCostFor()` - LUMBER_MILL shares the mines'
cost line again).

## Round 198 (2026-09-13) - no engine edits

Adventure-side only: `adventure/util/EconomyBuildings` (`buildCostFor()` - the three mines split a third of
their stone cost into wood; LUMBER_MILL keeps the old all-stone price and no longer shares the line).

## Round 197 (2026-09-13) - no engine edits

Adventure-side only: `adventure/util/TerritoryControl` (`isAiCapital()`, `townMaxTerritoryRadiusFor()`,
and the town-growth loop seeding AI capitals), `adventure/data/TuningData`, and plane data
(`config tables/settings.json`).

## Round 196 (2026-09-13) - no engine edits

Adventure-side only: `adventure/character/EnemySprite` (the crown size floor now skips a sprite already
drawn at or above a Master's height).

## Round 195 (2026-09-13) - no engine edits

Tooling and plane data only: `dev-tools/gen_caves.py` (per-tile collision reading, connectivity checked
against the PAINTED map, widen-and-repaint repair, a hard failure instead of writing a disconnected
cave, and a `__main__` guard) plus the 7 regenerated cave maps and the manifest.

## Round 194 (2026-09-13) - no engine edits

Adventure-side only: `adventure/stage/MapStage` (`isScriptedPlacement()` null-guards the tag before the
Set.of lookup) and plane data (`world/enemies.json`, 17 null questTag entries removed).

Worth knowing: `Set.of(...)`/`List.of(...)` are java.util.ImmutableCollections, and their `contains()`
THROWS NullPointerException on null rather than answering false. Any such set fed values straight out
of plane data needs a null guard - plane arrays legitimately contain nulls.

## Round 193 (2026-09-13) - no engine edits

Adventure-side only: `adventure/world/World` (`claimWastelandRing()`'s rival scan short-circuits;
the comparison counter now measures real work). Behaviour-preserving - see
`dev-tools/ClaimEquiv.java` for the differential proof.

## Round 192 (2026-09-13) - no engine edits

Adventure-side only: `adventure/util/CardUtil` (payout-scoped duplicate suppression +
`[TFR-RewardDup]`), `adventure/character/EnemySprite` (opens one payout scope around its reward
loops), `adventure/scene/InventoryScene` (sell button hidden).

## Round 191 (2026-09-13) - no engine edits

Adventure-side only: `adventure/world/World` (counters inside `claimWastelandRing`'s per-tile loop)
and `adventure/util/TerritoryControl` (the `[TFR-ClaimPerf]` line, read-and-reset each day).
Diagnostic only - no behaviour change.

## Round 190 (2026-09-12) - no engine edits

Adventure-side only: new `adventure/util/MapMarkerRefresh` (the shared batched minimap refresh),
`adventure/util/TerritoryControl` (guard pass marks dirty instead of rebaking),
`adventure/util/DungeonRotation` (its local batching state moved into the shared one),
`adventure/stage/WorldStage` (flush once per day rollover + reset in clearCache),
`adventure/scene/ArenaScene` + `adventure/data/EnemyData` + `adventure/data/TuningData` (the arena
tier weighting), and plane data (`config tables/settings.json`).

Worth knowing for future perf work: `World.refreshWorldMapMarkers()` is a full minimap ground rebake
+ marker redraw + fog pixmap rebuild, ~140ms on a developed world. It has now been caught twice as a
per-day cost by log instrumentation (DungeonRotation 2026-08-26, TerritoryControl's guard pass
2026-09-12). Anything that wants it on a daily schedule should go through MapMarkerRefresh; only
rare, player-visible moments should call it directly.

## Round 189 (2026-09-12) - no engine edits

Adventure-side only: `adventure/util/TerritoryControl` (a `[TFR-TerritoryPerf]` line per in-game day
and the phase timers behind it). Diagnostic only - no behaviour change.

## Round 188 (2026-09-12) - no engine edits

Adventure-side only: `adventure/stage/WorldStage` (`clearCache()` now clears `waitingForTime` and
`fastTimeEnabled`, plus a corrected comment about which paths reach that reset) and
`adventure/stage/GameHUD` (one `syncCheckBox()` helper; the Speed-Up box is now read back from
WorldStage the way the Wait box always was).

Worth knowing: `WorldStage.clearCache()` is reached by BOTH a save load (`WorldStage.load()` calls it
first) and a new game (World's generation calls it last), so it is the right home for any singleton
state that must not outlive a save. A comment in WorldStage used to claim new games bypassed it; that
was wrong and is now fixed.

## Round 187 (2026-09-12) - ONE engine file: the startup mode selector

`forge/Forge.java` (startup, ~line 218). User: "Have the game go directly to the Adventure Main screen
(Load/Save screen), not need to ask for Forge/Adventure selection." The boot reads
`FPref.UI_SELECTOR_MODE` into `Forge.selector`, and the Forge/Adventure picker is shown only when that
value is neither "Classic" nor "Adventure" - i.e. when it is the shipped default "Default". Three lines
now map "Default" to "Adventure", INSIDE the existing `Files.exists(... ADV_TEXTURE_BG_FILE)` guard so a
build without adventure assets can never be forced into a mode it cannot draw.

Deliberately NOT done by changing `ForgePreferences.UI_SELECTOR_MODE`'s default (which is where the
value "Default" comes from, `forge-gui/src/main/java/forge/localinstance/properties/ForgePreferences.java`):
a default only reaches a profile that has never stored the key, and an existing player's preferences file
already holds "Default", where the stored value wins. Mapping at read time reaches both. An explicit
"Classic" in Settings is untouched, and the Settings entry still offers all three values.

MERGE NOTE: this is a small edit in a file upstream changes often. If a merge conflicts here, the whole
change is the `if ("Default".equals(selector)) selector = "Adventure";` line plus the braces around the
existing assignment.

Adventure-side for this round: `adventure/character/EnemySprite` (new `setEffect()` + `applyCrownSizeFloor()`
and its apply-once flag), its three callers `adventure/stage/MapStage`, `adventure/stage/WorldStage`
and `adventure/util/MapDialog`, `adventure/data/AdventureQuestData` (new `SOURCE_POI_TOKEN` and
`replaceSourcePOIToken()`), and plane data (`world/quests.json`: Wanderlust's epilogue).

No Forge-core file touched. Worth knowing for future quest data: MapDialog's `addMapReputation`
treats a POIReference it cannot resolve as "grant at the POI the player is standing in" (a
deliberate "the player gets *something*" fallback, see the comment there), so a token that fails to
resolve does not go nowhere - it silently redirects the grant to the current town. Any new POI
token has to fail safe by cancelling the grant instead, which is what `replaceSourcePOIToken()`
does.

## Round 186 (2026-09-12) - no engine edits

Adventure-side only: `adventure/stage/GameStage` (the F12 overlay is a tracked toggle - new `collisionDebug`
field + `isCollisionDebug()`, F12 flips it instead of only ever switching it on, and a duplicate F11 branch
removed), `adventure/stage/MapStage` (`loadMap()` ends with `debugCollision(false)` so the singleton stops
carrying the overlay's flags into the next map; `debugCollision` builds its Group only when switching ON),
`adventure/scene/ArenaScene` (new `fitToFighterSpot()` + `ARENA_PORTRAIT_FILL`, and height-based Y centring in
the bracket and in `markLostFighter`), and plane data (`cave_amphin.tmx`: three gids re-pointed from `main.tsx`
to `main-nocollide.tsx`).

No Forge-core file touched. Of note for future map work, and NOT changed: libGDX's own
`MapStage.loadCollision()` reads `cell.getTile().getObjects()` - the UNFLIPPED tile - so a TMX cell with flip
bits keeps its collision box on the original side. Real, but plane-wide it is 22 cells whose boxes are
near-full-tile walls inset by 1-3px, i.e. a 2px discrepancy. See `dev-tools/flipped_collision_qa.py`.
