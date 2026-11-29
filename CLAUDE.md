# START HERE — read this first, every session

**You do NOT need to read previous chat threads.** They are expensive and they are not the source
of truth. This file holds the standing rules and the current state; `MOD_CHANGELOG.md` holds what
every round built. If you find something missing, fix the docs rather than going back to chat history.

## NOW (rewrite this block each round; never append a new one)

**v1.30 "A Fair Start" is the latest release** (tag `tfr-v1.30` @ `369834d40fd`, published 2026-11-19
18:15 UTC (10:15 Pacific); rounds 1033-1054 on top of v1.29; assets, notes and the tag commit in `docs/tfr/releases.md`;
the round detail in `MOD_CHANGELOG.md`). `modVersion` 1.30 / `modVersionDate` 11.19, Android `tfr.version` 1.30 /
versionCode 13000, `RELEASE_NOTES_v1.30.md`, GUIDE's What's New in 1.30, the Discord FAQ at v1.30 (`EDITED`/`ADDED`
reset by round 1054's follow-up 2). Unreleased for 1.31: round 1055 (fetch-life-guard costs a hand spell with no
activating player; the RC's caught NPE), round 1056 (a New quest's timer, the raid page's Show Map, the primer's Game
button by duel layout), round 1057 (an Inn tournament keeps the player's match across a walk out during the AI
simulation; logs-1119b P2-6's crash), round 1060 (finisher-pump-hold skips blocker-only pumps such as Righteousness;
fetch-life-guard keeps a fetchland only when the payment crosses the board's damage; puzzles P15d and P20b, the puzzle
test's `Strengths:` line), round 1059 (three stock AI fixes from round 1058's hunt: payoff creatures cast before the
spell they pay off for (upstream #12949's line), a creature whose enter trigger has no target cast for its body, Kogla
and Yidaro's NPE; puzzles P24-P28b; two upstream PR drafts in `notes\r1059\upstream-pr`), round 1061 (the `[TFR-Duel]` line's `counters=` / `counterKinds=`, the player's main-deck counterspells, after `reason=`, so log reviews can count F12's exposure), round 1063 (a `[TFR-AiDuel]` line before each `[TFR-Duel]`: the AI seat's held cards, idle turns, caught rule and Flat Monte Carlo errors, end state; `AiDuelWatch`, no stock line), round 1066 (a won best-of-3 costs no ante card: the lost game's card stays, the won games' cards are kept; `AnteMatchRule`, logs-1119c P3-41), round 1062 (the AI regression gate, `dev-tools/ai-gate/`: 400 fixed enemy-deck games on the previous package and the merged build, a standing step of every engine merge with the puzzles; build-and-deploy.md's "Engine merge: the AI checks"), round 1065 (the trick fixes' `[TFR-AiFix]` lines once per game, turn and kind and only from the real block or attack, plus `[TFR-AiFix] this duel: trick-block N, trick-attack M` before `[TFR-AiDuel]`; logging only), round 1067 (a `[TFR-PlayerDeck]` line with the player's duel deck as card names and counts when it changes, and `deck=<hash>` last on every `[TFR-Duel]`, for a later player-deck misplay hunt; `PlayerDeckLog`, `dev-tools/ai-gate/player_decks.py` rebuilds `.dck` files; logging only), round 1068 (`[TFR-Duel]`'s `reason=` gets `altwin`, `spell`, `commander` and `draw` in place of `other`, and `via="card"` last names the card behind an alternate win or a "loses the game" spell; logs-1120 P3-42; logging only), round 1069 (credits for six card faces with Magic card art, `CREDITS.md` only), round 1064 (the held-card scan, `notes\r1064\held-scan.md`: Imposing Grandeur, Claws of Gix and Oreskos Explorer out of 16 enemy deck files; the AI gate's 36 -> 58 hold rise is seed noise, HEAD reads 54-65 and v1.29 36-73; deck data only), round 1071 (Patriarch's Bidding, Teferi's Protection and Meekstone out of enemy decks: 107 copies in 85 files, signature copies kept in wc03_wolfgang_eder and teferi_boss; the AI gate fails holds only past max(base x1.3 + 5, 85), skips X spells at X=0, and its pairs use tier-family enemies' adept tier decks, so its next run should be an A/A run; deck data and gate tooling only), round 1070 (two AI rules, each with one stock hook line: `target-only-reference` casts Tithe again (upstream #12858's TargetOnlyAi never took a "target opponent" it only reads; the merge's one regression of the four cards), `targeted-destroy-all` casts Maelstrom Pulse, Turn to Slag and Eaten by Spiders (DestroyAllAi could not read a `Targeted` ValidCards; older than the merge); Decimate and Donate were never broken; puzzles P29-P31b; upstream PR draft in `notes\r1070\upstream-pr`), round 1072 (the 24 Human start-game portraits are original ChatGPT paintings by TheSAguy in place of the card-art crops: `human.png` only, `human.atlas` unchanged so saves keep their face; credits one line; `make_portraits.py` skips a race whose JSON is `"frozen"`; sources in `C:\CLAUDE\PROJECTS\ART\notes\tfr_player_portraits_human`; TFR 2 `a519499f2b7`), round 1073 (the Teferi miniboss's 2 Teferi's Protection become 2 Teferi's Protege on the user's word, in the plane's and common's `teferi_boss.dck`; wc03_wolfgang_eder keeps its 3 Patriarch's Bidding on the user's word; deck data only), round 1074 (the 24 Dwarf start-game portraits are original ChatGPT paintings by TheSAguy in place of the card-art crops, 8 of them Universes Beyond: `dwarf.png` only, `dwarf.atlas` unchanged so saves keep their face; credits one line; `dwarf.json` is `"frozen"`; sources in `C:\CLAUDE\PROJECTS\ART\notes\tfr_player_portraits_dwarf`), round 1075 (the Elf start-game portraits are 34 original ChatGPT paintings by TheSAguy in place of the 31 card-art crops, 6 of them Universes Beyond, and Human grows to 28 with the other torchlit candidates and the men's spare: the first portrait-count change, so existing Elf_f, Human_f and Human_m saves may show a different face; old regions keep name, index and xy, new ones appended (`Elf_f` 17-19, `Human_f` 13-15, `Human_m` 11); credits one line each; `elf.json` is `"frozen"`; sources in `C:\CLAUDE\PROJECTS\ART\notes\tfr_player_portraits_elf`), round 1076 (the 24 Merfolk start-game portraits are original ChatGPT paintings by TheSAguy in place of the card-art crops, 2 of them Universes Beyond (Marvel): `merfolk.png` only, `merfolk.atlas` unchanged so saves keep their face; credits one line; `merfolk.json` is `"frozen"`; sources in `C:\CLAUDE\PROJECTS\ART\notes\tfr_player_portraits_merfolk`), round 1077 (the 34 Goblin start-game portraits are original ChatGPT paintings by TheSAguy in place of the card-art crops, 1 of them Universes Beyond (The Lord of the Rings): `Goblin_f` grows from 12 to 14, two regions appended to `goblin.atlas`, the 32 old ones unchanged; credits one line; `goblin.json` is `"frozen"`; sources in `C:\CLAUDE\PROJECTS\ART\notes\tfr_player_portraits_goblin`), round 1078 (the 30 Angel start-game portraits are original ChatGPT paintings by TheSAguy in place of the card-art crops, 1 of them Universes Beyond (Final Fantasy); wide framing that keeps a wing edge in each cell; no count change, `angel.atlas` unchanged; credits one line; `angel.json` is `"frozen"`; sources in `C:\CLAUDE\PROJECTS\ART\notes\tfr_player_portraits_angel`), round 1079 (the 12 Black Dragon start-game portraits are original ChatGPT paintings by TheSAguy in place of the card-art crops, among them the last Universes Beyond one (Fatalis, Monster Hunter): `Dragon_b` grows from 11 to 12, one region appended to `black_dragon.atlas`, the 11 old ones unchanged; credits one line; `black_dragon.json` is `"frozen"`; sources in `C:\CLAUDE\PROJECTS\ART\notes\tfr_player_portraits_black_dragon`), round 1080 (round 481's invasion leader re-pick is held in week 1 to the highest rank the week's spawn row opens, Adept with the shipped table, so a day-1 player no longer meets a Master leader; weeks 2+ unchanged, since weeks 2-3 open no Archmages; the `[TFR-Invasion]` line says `leader capped Master -> Adept (week 1)`; `InvasionLeaderCapTest`; logs-1122 P3-44), round 1081 (the 12 Blue Dragon start-game portraits are original ChatGPT paintings by TheSAguy in place of the card-art crops; `Dragon_u` 1, 3, 5, 8 and 10 mirrored; no count change, `blue_dragon.atlas` unchanged; credits one line; `blue_dragon.json` is `"frozen"`; sources in `C:\CLAUDE\PROJECTS\ART\notes\tfr_player_portraits_blue_dragon`), round 1082 (the 16 Green Dragon start-game portraits are original ChatGPT paintings by TheSAguy in place of the card-art crops: `Dragon_g` grows from 13 to 16, three regions appended to `green_dragon.atlas` (three more versions of the leafy dragon in `Dragon_g` 12), the 13 old ones unchanged; `Dragon_g` 4, 10 and 13 mirrored; credits one line; `green_dragon.json` is `"frozen"`; sources in `C:\CLAUDE\PROJECTS\ART\notes\tfr_player_portraits_green_dragon`), round 1083 (the 12 Red Dragon start-game portraits are original ChatGPT paintings by TheSAguy in place of the card-art crops; `Dragon_r` 6 and 9 mirrored; no count change, `red_dragon.atlas` unchanged; credits one line; `red_dragon.json` is `"frozen"`; sources in `C:\CLAUDE\PROJECTS\ART\notes\tfr_player_portraits_red_dragon`), round 1084 (the 13 White Dragon start-game portraits are original ChatGPT paintings by TheSAguy in place of the card-art crops: no count change, `white_dragon.atlas` unchanged, no mirroring; credits one line; `white_dragon.json` is `"frozen"`; sources in `C:\CLAUDE\PROJECTS\ART\notes\tfr_player_portraits_white_dragon`), round 1085 (the 30 Devil start-game portraits are original ChatGPT paintings by TheSAguy in place of the card-art crops: `Devil_f` 11 -> 15, 11-14 appended in the free cells, the page stays 1632x1360; `Devil_m` 4, 7 and `Devil_f` 2, 6, 8, 13 mirrored; credits one line; `devil.json` is `"frozen"`; sources in `C:\CLAUDE\PROJECTS\ART\notes\tfr_player_portraits_devil`), round 1086 (the 24 Kor start-game portraits are original ChatGPT paintings by TheSAguy in place of the card-art crops, no count change, `kor.atlas` unchanged; `Kor_m` 4 and `Kor_f` 1, 5, 8 mirrored; credits one line; `kor.json` is `"frozen"`; sources in `C:\CLAUDE\PROJECTS\ART\notes\tfr_player_portraits_kor`), round 1087 (the 28 Leonin start-game portraits are original ChatGPT paintings by TheSAguy in place of the card-art crops: `Leonin_f` 11 -> 13, 11-12 appended in free cells, the page stays 1632x1360; `Leonin_m` 4, 6, 13 and `Leonin_f` 4, 8, 12 mirrored; credits one line; `leonin.json` is `"frozen"`; sources in `C:\CLAUDE\PROJECTS\ART\notes\tfr_player_portraits_leonin`), round 1088 (the 22 Metathran start-game portraits are original ChatGPT paintings by TheSAguy in place of the card-art crops, no count change, `metathran.atlas` unchanged; `Metathran_m` 1, 3, 5, 7 and `Metathran_f` 1, 3, 6 mirrored; credits one line; `metathran.json` is `"frozen"`; sources in `C:\CLAUDE\PROJECTS\ART\notes\tfr_player_portraits_metathran`), round 1089 (the 12 shared Phyrexian start-game portraits are original ChatGPT paintings by TheSAguy in place of the card-art crops, no count change, `Phyrexian_m`/`Phyrexian_f` still share the cells, `phyrexian.atlas` unchanged; shared 3 and 7 mirrored; credits one line; `phyrexian.json` is `"frozen"`; sources in `C:\CLAUDE\PROJECTS\ART\notes\tfr_player_portraits_phyrexian`), round 1090 (the shared Undead start-game portraits are 16 original ChatGPT paintings by TheSAguy in place of the 15 card-art crops; `Undead_m`/`Undead_f` 15 appended on one new cell, old regions untouched, old Undead saves may show another face; shared 1 and 5 mirrored; credits one line; `undead.json` is `"frozen"`; sources in `C:\CLAUDE\PROJECTS\ART\notes\tfr_player_portraits_undead`), round 1091 (the Vampire start-game portraits are 28 original ChatGPT paintings by TheSAguy in place of the 26 card-art crops; `Vampire_f` 12-13 appended on two new cells, old regions untouched, old female Vampire saves may show another face; `Vampire_m` 4, 12 and `Vampire_f` 2, 4, 9 mirrored; credits one line; `vampire.json` is `"frozen"`; sources in `C:\CLAUDE\PROJECTS\ART\notes\tfr_player_portraits_vampire`), round 1092 (the shared Viashino start-game portraits are 10 original ChatGPT paintings by TheSAguy in place of the card-art crops; atlas unchanged, saves keep their face; shared 3, 5 and 8 mirrored; credits one line; `viashino.json` is `"frozen"`; sources in `C:\CLAUDE\PROJECTS\ART\notes\tfr_player_portraits_viashino`), round 1093 (the shared Werewolf start-game portraits are 18 original ChatGPT paintings by TheSAguy in place of the card-art crops; atlas unchanged, saves keep their face; shared 2, 14 and 17 mirrored; credits one line; `werewolf.json` is `"frozen"`; sources in `C:\CLAUDE\PROJECTS\ART\notes\tfr_player_portraits_werewolf`), round 1094 (the Doppelganger start-game portraits are 8 original ChatGPT paintings by TheSAguy in place of the one card-art crop, the last race; count 1 -> 8, region `Doppelganger` 0 kept at 8,8 and 1-7 appended, page 1632x544, so old Doppelganger saves likely show another face; never mirrored; credits one line; new `doppelganger.json` is `"frozen"`; sources in `C:\CLAUDE\PROJECTS\ART\notes\tfr_player_portraits_doppelganger`), round 1095 (an automatic save inside a town or dungeon after each won duel and each pickup that opens the reward screen, written once the map is back on screen and idle; a reload lands at the entrance with the place's dead enemies and taken pickups kept, nothing reset; the Save menu, F5 and Restart keep stock's in-map block; one `[TFR-Save] in-map auto save` line per save; `util/InMapAutoSave`, five hook lines in stock `MapStage`; logs-1123 P3-43), round 1096 (the engine to the 11.23 daily, upstream `6a8f0ad6601` #13013: 12 text conflicts and 2 compile ones, no user choice; round 965's card-texture registration retired for upstream #13006's own tracking, round 985's per-file unload kept; long map-dialog text scrolls (#12992) and TFR fixes its click-to-skip; RoL modifiers dormant; `notes\r1096\conflicts.md`), round 1097 (duel Undo: the game thread draws on its own random stream, so another thread's draw (the music's next track) no longer clears Undo; on TFR's plane Settings' Single step keeps 2 steps back and allows 2 undos a turn, and the prompt bar shows a gold "Undo (2)", greyed with its reason when it can't; `[TFR-Undo]` lines; TFR 2's `068bf9c6551` ported, its three engine files byte-identical to TFR 2's; `util/DuelUndo`, `duelUndoTwoSteps`, the bridge's `undoprobe`; proof in `notes\r1097`), round 1098 (the gold Undo shows only when a press would undo, "Undo (2)" / "Undo (1)"; otherwise hidden with its slot kept, so the prompt text and End Turn do not move; the reason only in the `[TFR-Undo]` log; classic matches unchanged; proof in `notes\r1098`), round 1099 (logs-1124 P2-7: when `[TFR-Memory]` reports `full` in a live duel, MemoryWatch asks `UndoManager.requestLowMemoryDrop()`; the game thread frees all of undo, baseline included, at its next prompt, game-thread barrier (each AI action, step, draw) or AI rollback mark, and keeps it off until used heap + 1.5x a baseline fits under 70% of the max; the Undo button hides meanwhile; `[TFR-Undo] low memory ...` / `memory recovered ...`, `[TFR-Memory]` gains `undoBaseKB=` and `undoOff=lowMemory`; test-only `-Dtfr.memoryWatch.fullAt`; `TfrUndoLowMemoryTest`; the bridge's `undoprobe lowmem=1`; stock `UndoManager` now differs from TFR 2's copy; proof in `notes\r1099`), round 1100 (`dev-tools/log-fetch/fetch_discord_logs.py`: a read-only Discord bot fetches new shared log zips from #tfr1-logs into `C:\Users\User\Pictures\Screenshots\LOG`; config, ledger and token stay outside git; its follow-up deletes each fetched webhook post once its zips are verified on disk, `delete_after_fetch` in the config, `--no-delete`, the bot's Manage Messages; tooling only), round 1101 (Krozzork's report: Svyelunite Temple vanished mid-quest - a clear or a walk-out with nothing left no longer hides a place an unfinished quest points at, side quests too (`DungeonRotation.clearKeepsReason`; the temple reads clear from the first step, all 70 fighters have a defeatDialog); on load a hidden rotatable dungeon a quest points at comes back as the player left it (`returnDungeonForQuest`, kills, pickups and map flags kept); its follow-up: the third loss at a side-quest target fails the quest with the place (`failQuestsLostWith`); its follow-up 2: an enemy whose defeat removes it holds the clear everywhere, not only in Gauntlets (`ClearRule`), so Svyelunite Temple no longer pays its clear bonuses at the door and the NoRotate venues stay until their duelists are beaten; Maze1's sleeping Warcaller is `optionalForClear`; `[TFR-QuestTarget]` lines; `QuestTargetHoldTest`; proof in `notes\r1101`), round 1103 (in week 1 of a TFR world the duel's one Concede confirm - stock already asked "Concede Game?" - reads "Concede this duel? It counts as a loss, the same as losing all your life." plus the ante card when one is at stake, with Keep playing; Ctrl+Q takes the menu's path; `[TFR-Concede]` shown / confirmed / backed out lines with week, turn and life on every adventure concede; `weekOneConcedeConfirm`, `util/ConcedeConfirm`, `ConcedeConfirmTest`; proof in `notes\r1103`; logs-1128 P3-44). round 1102 (Vr01's "the cavern needs to be enter backward", seen in TFR 2: a solid tile under a place's icon - rock, mountain or lake hidden by its art - stopped the feet short of the icon, so that side could never be entered; for the player's world walk such a tile no longer blocks while the feet line up with the entry box of a place it can enter, and the place underfoot only lets it back out (`stage/EntranceFooting`, two spots in stock `WorldStage`); round 254's 32 x 32 entry cap now applies to towns and capitals only, every other place is entered on touching its whole art (trimmed to the atlas `footprint`); on 75 agent worlds no entry boxes overlap, places never enterable 2 -> 0, shut sides 253 -> 243, 145 more places now entered from a road drawn under their art (2,335 in stock); `[TFR-EntranceFooting]`, `EntranceFootingTest`; proof in `notes\r1102`). round 1104 (the engine to the 11.28 daily, upstream `6c75e33a404` #13111: 20 text conflicts and one the agent check found; upstream's Excluded Sets (#12388, #13079) taken on TFR's plane on the user's word - Settings' "Excluded Sets" replaces "Exclude Alchemy variants" (a ticked box carries over as the Rebalanced tag) and "Enable Non-Legal Cards", TFR's reward paths (named-card substitutes, unique shop picks, union cards, `finishCandidate`, deferred packs via `Reward.tagDeck`, shop slots) use `CardUtil.allowedPrint`, TFR's "Allow digital-only cards" unchanged; `getPredicateResult` drops a null print (a town NPE with an exclusion set); round 1096's `skipTyping` retired for upstream #13089's fix; the Library of Varsil report no longer issues placeholder quest 34 (the main thread's call); puzzles 182/182 ok, AI gate FAIL on `held-for-loop` and `gift-exceeds-target` vetoes, judged noise and conservative; `notes\r1104\conflicts.md`). round 1105 (a player's Discord request: on TFR's plane a duel's auto-yields and Always Yes/No choices are kept per ability with the save, in the player's `SaveFileData` String key `"duelYields"` (no field, no UID change, absent when empty); a load replaces the list, a new game and New Game+ empty it; the duel's Auto Yields dialog gains Remove All with a confirm; stock's Settings mode (never shown on TFR) is overridden only during a TFR duel by three guarded lines in `YieldController`; `duelYieldsPerSave`, `forge.player.SaveScopedYields`, `util/DuelYields`, `SaveScopedYieldsTest`, the bridge's `yields` verb; `[TFR-Yield]` lines; proof in `notes\r1105`). round 1106 (test only: `DuelPrimerTest.reasonWordForEachLoss`, red since round 1068, now expects round 1068's `spell`, `commander`, `altwin` and `draw` words; the code was right; all 265 `forge.adventure.util` tests pass). Engine = the 11.28 daily (round 1104, upstream `6c75e33a404`,
Forge 2.0.17-SNAPSHOT; round 769's R1-R4 still keep TFR's synchronous auto save, eager shops, Inn events and place
entry; bosses keep the player's AI setting through `bossAiFollowsSetting`; the TFR AI rules and their stock hooks, round
1018); next merge from upstream after `6c75e33a404` (#13111, the tip when it was merged);
BASE_INSTALL is that daily, so packages need no `--allow-base-mismatch`. Next version: 1.31 / 13100. Next free round:
1107 (1058 was the misplay hunt, notes only; the main thread hands them out). The agent profile's window is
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
