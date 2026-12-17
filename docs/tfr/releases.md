# TFR release ledger

One block per release, newest first: tag, commit, assets in `C:\TFR\release\v<ver>`, Android identity
(versionCode, signer), release-notes file, what the user changed. Add the new release's block at the top when it is
published. Releases before v1.19 are in `docs/tfr/history/claude-md-rounds.md`. The procedure is in
`docs/tfr/build-and-deploy.md` and `ANDROID_RELEASE.md`.

## STATE 2026-10-08 (00:15 UTC): **v1.19 "Titans & Tides" RELEASED** - tag `tfr-v1.19` @ `9eba8fa822a`, published
00:15:04 UTC, Latest. Rounds 442-472 on top of v1.18, engine = the 10.07 daily (upstream `e7fca289313`). Assets in
`C:\TFR\release\v1.19`: `The-Forsaken-Realms-v1.19.zip` 329.9 MB, `forsaken-realms-1.19-signed-aligned.apk` 13.6 MB
(com.thesaguy.forsakenrealms, versionCode 11900, signer EE:60:39:25), `assets.zip` 281.9 MB (build.txt pair 2026-10-08
00:11:15; Android from `C:\TFR-build` via R: in 2:42). Notes = `RELEASE_NOTES_v1.19.md` (the name was my pick). Quick
agent test before release: a new world, a duel (loss path), Settings, an old save loaded - log clean. Live + agent = the
release. NOTHING is unreleased. Next merge from upstream after `e7fca289313`. Next version: 1.20 / 12000. Open for the
user: the lost-treasure design's four decisions (`docs/design/2026-10-07-lost-treasure.md`).

## STATE 2026-10-09 (16:18 UTC): **v1.20 "Power & Plunder" RELEASED** - tag `tfr-v1.20` @ `4a5633ea005`, published
16:18:22 UTC, Latest. Rounds 473-518 on top of v1.19. The engine is still the 10.07 daily (upstream `e7fca289313`): the
user chose to ship on it, so the 34 upstream commits since then (the 10.08 and 10.09 dailies, incl. an Adventure duel
soft-lock fix and the boss-dialog/coin-flip clash fix in DuelScene/MatchController) are the first work of v1.21.
Assets in `C:\TFR\release\v1.20`:
- `The-Forsaken-Realms-v1.20.zip` 351.0 MB;
- `forsaken-realms-1.20-signed-aligned.apk` 13.6 MB (com.thesaguy.forsakenrealms, versionCode 12000, signer EE:60:39:25);
- `assets.zip` 302.8 MB (build.txt pair 2026-10-09 16:14:56; Android from `C:\TFR-build` via R: in under 2 min).

Notes = `RELEASE_NOTES_v1.20.md`; the name was my pick, the user cut the Fixed and Art sections and five lines, and added
the "bigger release / share your logs" note and "You must start a new game for all the new features!". Live + agent =
the release. NOTHING is unreleased. Next version: 1.21 / 12100. Next merge from upstream after `e7fca289313`.

## STATE 2026-10-15 (16:26 UTC): **v1.21 "Faces & Fates" RELEASED** - tag `tfr-v1.21` @ `5d2157e96cc`, published
16:26:05 UTC, Latest. Rounds 519-620 on top of v1.20 (519-524 had shipped only in the Android hotfix 1.20.1). Engine =
the 10.14 daily (upstream `34a8662b796`, round 612). Assets in `C:\TFR\release\v1.21`:
- `The-Forsaken-Realms-v1.21.zip` 434.3 MB;
- `forsaken-realms-1.21-signed-aligned.apk` 13.1 MB (com.thesaguy.forsakenrealms, versionCode 12100, signer EE:60:39:25);
- `assets.zip` 388.0 MB (build.txt pair 2026-10-15 16:21:59; Android from `C:\TFR-build` via R:).

Notes = `RELEASE_NOTES_v1.21.md` (the user trimmed "New looks" to two lines and cut the raid and flee lines, added
"New game recommended"); title and Discord blurb mine. Guide/README brought up to 1.21 in round 618. Live + agent = the
release. NOTHING is unreleased. Next version: 1.22 / 12200. Next merge from upstream after `34a8662b796`.

## STATE 2026-10-17 (15:01 UTC): **v1.22 "Legends & Lairs" RELEASED** - tag `tfr-v1.22` @ `bd70a26ecb1`, published
15:01:03 UTC, Latest. Rounds 621-688 on top of v1.21 (682 reverted). Engine = the 10.17 daily (upstream `ea5fe47050d`,
round 687), packaged on the 10.16 BASE_INSTALL with round 688's base-gap overlay (Forge had not published the 10.17
daily yet; `--allow-base-mismatch`). The user play-tested targeting (#12259) before publishing. Assets in
`C:\TFR\release\v1.22`:
- `The-Forsaken-Realms-v1.22.zip` 474.8 MB;
- `forsaken-realms-1.22-signed-aligned.apk` 13.8 MB (com.thesaguy.forsakenrealms, versionCode 12200, signer EE:60:39:25);
- `assets.zip` 426.0 MB (Android from `C:\TFR-build` via R:).

Notes = `RELEASE_NOTES_v1.22.md` (the user's own wording; numbers, lists and the Android section filled in). Promo
artifact v11 updated (stats 2,150+ / 360+ / 34,000+ / 730+, three new system cards). Live + agent = the release.
NOTHING is unreleased. Next version: 1.23 / 12300. Next merge from upstream after `ea5fe47050d`; reinstall BASE_INSTALL
once Forge publishes a daily at or past it (then the base gap is empty again).

## STATE 2026-10-21 (20:00 UTC): **v1.23 "Fixes & Engine update" RELEASED** - tag `tfr-v1.23` @ `69797542f59`, published
20:00:53 UTC, Latest. Rounds 689-701 on top of v1.22. Engine = the 10.21 daily (upstream `bc67f70ffbc`, round 701),
packaged on the matching 10.21 BASE_INSTALL (no base gap). Assets in `C:\TFR\release\v1.23`:
- `The-Forsaken-Realms-v1.23.zip` 474.9 MB;
- `forsaken-realms-1.23-signed-aligned.apk` 13.8 MB (com.thesaguy.forsakenrealms, versionCode 12300, signer EE:60:39:25);
- `assets.zip` 426.0 MB (build.txt 2026-10-21 19:56:04; Android from `C:\TFR-build` via R:; carries `log_share.txt`).

Notes = `RELEASE_NOTES_v1.23.md`, kept high level at the user's request ("Just say a few bug fixes and engine update");
title mine. GUIDE What's New 1.23 is one line above 1.22's list. The webhook token was checked absent from git before
the push. Live + agent = the release. NOTHING is unreleased. Next version: 1.24 / 12400. Next merge from upstream after
`bc67f70ffbc`.

## STATE 2026-10-27 (16:13 UTC): **v1.24 "Towns & Trophies" RELEASED** - tag `tfr-v1.24` @ `6412d1a6cb6`, published
16:13:51 UTC, Latest (round 787). Rounds 702-783, 785 and 786 on top of v1.23 (761 and 784 not used). Engine = the 10.26
daily (upstream `0dc8c66996e`, round 769) on the matching 10.26 BASE_INSTALL; the user skipped a further engine merge
for 1.24. The user passed the live package of 2026-10-27 08:58. Assets in `C:\TFR\release\v1.24`:
- `The-Forsaken-Realms-v1.24.zip` 483.6 MB;
- `forsaken-realms-1.24-signed-aligned.apk` 15.6 MB (com.thesaguy.forsakenrealms, versionCode 12400, signer EE:60:39:25);
- `assets.zip` 433.9 MB (build.txt pair 2026-10-27 16:08:41, the APK's `assets/build.txt` - round 704's
  `StartScene.programBuildTime()` reads it, so the Android log prints a real build time; Android from `C:\TFR-build`
  via R:; carries `log_share.txt`).

Notes = `RELEASE_NOTES_v1.24.md`, from `notes/release-notes-1.24-draft.md` with the user's trims (no death dialog,
font, start-menu background or splash art, boss labels or Ko-fi ask) and rounds 777-785 added; title mine. GUIDE
What's New 1.24 is a short linked list above a one-line 1.23 note and 1.22's list. `modVersion` 1.24 / 10.27, so round
782's update notice stays quiet on this build (GitHub's latest is `tfr-v1.24`). The webhook token was checked absent
from git (tree and the unpushed history) before the push. The same zip and APK go to itch.io (the user). Live = the
release. NOTHING is unreleased. Next version: 1.25 / 12500. Next merge from upstream after `0dc8c66996e`.

## STATE 2026-10-29 (19:12 UTC): **v1.25 "Gauntlets & Wrath" RELEASED** - tag `tfr-v1.25` @ `8eeb5b7f5b8`, published
19:12:40 UTC, Latest. Rounds 788-864 on top of v1.24, all packaged into the user's game (2026-10-29 12:00, HEAD
`460301d3662`) and tested; the release commit takes no round number (next free stays 865). Engine = the 10.28 daily
(upstream `875333b7b78`, round 856) on the matching 10.28 BASE_INSTALL. Revert-watch after the merge clean (nothing
under `forge-gui-android/` changed since v1.24). Assets in `C:\CLAUDE\PROJECTS\TFR1\release\v1.25`:
- `The-Forsaken-Realms-v1.25.zip` 484.0 MB;
- `forsaken-realms-1.25-signed-aligned.apk` 15.7 MB (com.thesaguy.forsakenrealms, versionCode 12500, signer EE:60:39:25);
- `assets.zip` 434.1 MB (build.txt pair 2026-10-29 19:07:41; Android from `C:\TFR-build` via R:, fast-forwarded to the
  release commit; carries `log_share.txt`). Round 792's prompts ("430MB" / "16MB") still fit, so unchanged.

Notes = `RELEASE_NOTES_v1.25.md`, the user-approved content plus v1.24's Android section; the name is the user's. GUIDE
What's New 1.25 is a short linked list above 1.24's. The Discord FAQ says v1.25 (`c861d34054b`; paste list
`notes/faq-1.25-edits.md`). The webhook token was checked absent from git (tree and the unpushed history) before the
push. Live = the release (package 2026-10-29 12:07, from the release commit), agent synced 12:10. The same zip and APK
go to itch.io (the Art thread). NOTHING is unreleased. Next version: 1.26 / 12600. Next merge from upstream after
`875333b7b78`.

## STATE 2026-11-03 (14:21 UTC): **v1.26 "Journals & Doppelgangers" RELEASED** - tag `tfr-v1.26` @ `092596b65f8`,
published 14:21:56 UTC, Latest. Rounds 865-936 on top of v1.25; `main` was pushed at `81c9577492b` (round 937, a
notes-only line in `RELEASE_NOTES_v1.26.md` after the tag commit). Engine = the 11.01 daily (upstream `5a09fa8cc5d`,
round 917) on the matching BASE_INSTALL. Assets in `C:\CLAUDE\PROJECTS\TFR1\release\v1.26`, each checked on GitHub at
its exact byte size:
- `The-Forsaken-Realms-v1.26.zip` 488.8 MB (488,831,233 bytes);
- `forsaken-realms-1.26-signed-aligned.apk` 15.8 MB (15,822,700 bytes; com.thesaguy.forsakenrealms, versionCode 12600,
  signer EE:60:39:25);
- `assets.zip` 438.6 MB (438,614,161 bytes; build.txt pair 2026-11-03 05:29:06, one `mvn` run in `C:\TFR-build` via R:;
  carries `log_share.txt`). Round 792's prompts ("430MB" / "16MB") still fit, so unchanged; the APK's download URL
  `releases/download/tfr-v1.26/assets.zip` answers with the full size.

Notes = `RELEASE_NOTES_v1.26.md` (title "The Forsaken Realms v1.26 — Journals & Doppelgangers", 1.25's form). GUIDE
What's New 1.26 above "Coming from 1.24?". The Discord FAQ says v1.26 (round 936; artifact v14). The webhook token was
checked absent from git before the push. Live was packaged from the tag commit (`PACKAGE_OK.txt` verified). The user
dropped the itch.io step for this release. NOTHING is unreleased. Next version: 1.27 / 12700. Next merge from upstream
after `5a09fa8cc5d`.

## STATE 2026-11-06 (00:50 UTC): **v1.27 "Bounties & Gold" RELEASED** - tag `tfr-v1.27` @ `bd22a89e6f8`,
published 00:50:32 UTC (2026-11-05 16:50 Pacific), Latest. Rounds 939-979 on top of v1.26; `main` was pushed at
`bd22a89e6f8` (the tag commit; round 980's ledger follow-up after it). Engine = the 11.05 daily (upstream `1e8c35fca3e`,
round 978) on the matching BASE_INSTALL. Assets in `C:\CLAUDE\PROJECTS\TFR1\release\v1.27`, each checked on GitHub at
its exact byte size:
- `The-Forsaken-Realms-v1.27.zip` 518.1 MB (518,073,767 bytes; +51 MB of music from round 957, -29 MB of Classic-only
  files from round 946);
- `forsaken-realms-1.27-signed-aligned.apk` 15.9 MB (15,880,044 bytes; com.thesaguy.forsakenrealms, versionCode 12700,
  signer EE:60:39:25);
- `assets.zip` 429.0 MB (428,979,497 bytes; build.txt pair 2026-11-06 00:35:15, one `mvn` run in `C:\TFR-build` via R:;
  carries `log_share.txt`, no `pc_*.ogg`, no Classic-only files). Round 792's prompts ("430MB" / "16MB") still fit, so
  unchanged; the APK's download URL `releases/download/tfr-v1.27/assets.zip` answers with the full size.

Notes = `RELEASE_NOTES_v1.27.md` (title "The Forsaken Realms v1.27 — Bounties & Gold", 1.26's form). GUIDE What's New
1.27. The Discord FAQ says v1.27 (round 979; `EDITED` {1, 7, 9, 13}, nothing new; artifact v15). The webhook token
and the private project names were checked absent from the unpushed history and the tree before the push. Live was
packaged from the tag commit (`PACKAGE_OK.txt` verified). No itch.io upload by the session; the user posts the zip and
APK. NOTHING is unreleased. Next version: 1.28 / 12800. Next merge from upstream after `1e8c35fca3e`.

## STATE 2026-11-10 (01:55 UTC): **v1.28 "Perks & Pointers" RELEASED** - tag `tfr-v1.28` @ `21d9d577ba4` (annotated),
published 01:55:53 UTC (2026-11-09 17:55 Pacific), Latest. Rounds 981-1002 on top of v1.27; `main` was pushed at
`21d9d577ba4` (the tag commit; round 1003's ledger follow-up after it). RC built and tested 17:07-17:51 PST. Engine = the 11.09 daily (upstream `7d0acc8aa92`, round 994) on the matching
BASE_INSTALL. `modVersion` 1.28 / `modVersionDate` 11.09 (the RC's build day; reset it if the RC is built later),
Android `tfr.version` 1.28 / versionCode 12800. Assets in `C:\CLAUDE\PROJECTS\TFR1\release\v1.28`, each checked on GitHub at its exact byte size and locally against
the SHA-256s below before upload, built from `f1f97f4cf2c`
(round 1001's follow-up; the round 1002 follow-up after it is docs only):
- `The-Forsaken-Realms-v1.28.zip` 519.1 MB (519,107,645 bytes; SHA-256 `db9ee65c4293...`);
- `forsaken-realms-1.28-signed-aligned.apk` 16.0 MB (16,011,116 bytes; SHA-256 `6b53552eda13...`;
  com.thesaguy.forsakenrealms, versionCode 12800, signer EE:60:39:25);
- `assets.zip` 429.7 MB (429,743,025 bytes; SHA-256 `f0448230597f...`; build.txt pair 2026-11-10 01:07:55, one `mvn`
  run in `C:\TFR-build` via R:; carries `log_share.txt`, no `pc_*.ogg`). Round 792's prompts ("430MB" / "16MB")
  still fit, so unchanged; the APK's download URL `releases/download/tfr-v1.28/assets.zip` answers with the full size.

RC test (`C:\CLAUDE\PROJECTS\TFR1\notes\release-1.28-rc-checklist.md`): all pass - the desktop zip fresh (1.28 on
screen, a new game, 5 duels at 50x, a tip, a shop, the hidden HUD in a dungeon, save/load, a 1.27 save, `errors=0`); the
signed APK over 1.27 on LDPlayer (assets, 1.28 on screen, log sharing No, a new game, save/load); the Android 50x duel
on a test-only autopilot build of the same commit (a human seat has no speed button).

Notes = `RELEASE_NOTES_v1.28.md` (the user's text of 2026-11-09, title "The Forsaken Realms 1.28: Perks & Pointers",
1.27's Android section; the user's corrections applied in round 1002's follow-up 2). GUIDE What's New 1.28 above "Coming
from 1.26?". The Discord FAQ says v1.28 (`EDITED` {1, 3, 23}, nothing new; paste list `notes/faq-1.28-edits.md`;
`EDITED`/`ADDED` reset by round 1003). Posts: `notes/release-1.28-posts.md`. The webhook URL was checked absent from the
unpushed history and the tree before the push. No itch.io upload by the session; the user posts the zip and APK.
NOTHING is unreleased. Next version: 1.29 / 12900. Next merge from upstream after `a8695ac23e2` (round 1031, the 11.13 daily, Forge 2.0.17-SNAPSHOT; its first commit is `3cfec26d1ed`, #12856).

## STATE 2026-11-14 (18:00 UTC): **v1.29 "Sharper Foes" RELEASED** - tag `tfr-v1.29` @ `1a42b93c2a7` (annotated),
published 18:00:09 UTC (10:00 Pacific), Latest. Rounds 1004-1032 on top of v1.28 (1029 a study, no code); `main` was
pushed at `1a42b93c2a7` (the tag commit, a fast-forward from `77a3012a272`; round 1032's follow-up 2 after it). RC built
and tested 09:21-09:56 PST. Engine = the 11.13 daily (upstream `a8695ac23e2`, round 1031,
Forge 2.0.17-SNAPSHOT) on the matching BASE_INSTALL. `modVersion` 1.29 / `modVersionDate` 11.14, Android `tfr.version`
1.29 / versionCode 12900. Assets in `C:\CLAUDE\PROJECTS\TFR1\release\v1.29`, built from `e08ef0931c0` (round 1032; the
follow-up after it is docs only):
- `The-Forsaken-Realms-v1.29.zip` 518.4 MB (518,406,647 bytes; SHA-256 `78e8c9671f51...`);
- `forsaken-realms-1.29-signed-aligned.apk` 16.1 MB (16,093,036 bytes; SHA-256 `02c59577f1d9...`;
  com.thesaguy.forsakenrealms, versionCode 12900, signer EE:60:39:25);
- `assets.zip` 428.8 MB (428,845,716 bytes; SHA-256 `c62770844e62...`; build.txt pair 2026-11-14 17:21:53, one `mvn`
  run in `C:\TFR-build` via R:; carries `log_share.txt`, no `pc_*.ogg`). Round 792's prompts ("430MB" / "16MB") still
  fit, so unchanged; the APK's download URL `releases/download/tfr-v1.29/assets.zip` answers with the full size. Each
  asset's size and SHA-256 digest on GitHub match these.

RC test (`C:\CLAUDE\PROJECTS\TFR1\notes\release-1.29-rc-checklist.md`): all pass - the desktop zip fresh (1.29 on
screen, the version backup once, log sharing No, the Mirror Gear checkbox, a new game on Hard, 4 duels at 50x, a shop,
save/load, a pre-1.29 save, `errors=0`); the signed APK over 1.28 on LDPlayer (assets, 1.29 on screen, log sharing No,
a new game, save/load); the Android 50x duel on a test-only autopilot build of the same commit.

Notes = `RELEASE_NOTES_v1.29.md` (title "The Forsaken Realms 1.29: Sharper Foes", the main thread's draft the user saw,
checked against the changelog; 1.28's Android section). GUIDE What's New 1.29 above "Coming from 1.27?", and a Mirror
Gear paragraph under Enemies That Adapt to You. The Discord FAQ says v1.29 (`EDITED` {1, 7, 23}, nothing new; paste list
`notes/faq-1.29-edits.md`; `EDITED`/`ADDED` reset by round 1032's follow-up 2). Posts: `notes/release-1.29-posts.md`.
The webhook token was checked absent from the unpushed history and the tree before the push. The main thread packages
live from the tag commit. No itch.io upload by the session; the user posts the zip and APK. NOTHING is unreleased. Next
version: 1.30 / 13000. Next merge from upstream after `a8695ac23e2` (its first commit is `3cfec26d1ed`, #12856).

## STATE 2026-11-19 (18:15 UTC): **v1.30 "A Fair Start" RELEASED** - tag `tfr-v1.30` @ `369834d40fd` (annotated),
published 18:15:41 UTC (10:15 Pacific), Latest. Rounds 1033-1054 on top of v1.29; `master` was pushed at `369834d40fd`
(the tag commit, a fast-forward from `ee2e535df98`; round 1054's follow-up 2 after it). RC built and tested, GO. Engine = the 11.18 daily (upstream `d9ae6615afc`, round 1049, Forge 2.0.17-SNAPSHOT)
on the matching BASE_INSTALL. `modVersion` 1.30 / `modVersionDate` 11.19, Android `tfr.version` 1.30 / versionCode
13000. Name "A Fair Start" (the user's call; the name is in the release notes only, nothing that ships). Assets
in `C:\CLAUDE\PROJECTS\TFR1\release\v1.30`, built from `d8a85299d0f` (round 1054; the follow-up after it is docs only):
- `The-Forsaken-Realms-v1.30.zip` 518.7 MB (518,674,199 bytes; SHA-256 `a06289e9c218...`);
- `forsaken-realms-1.30-signed-aligned.apk` 16.2 MB (16,183,148 bytes; SHA-256 `57668c46e021...`;
  com.thesaguy.forsakenrealms, versionCode 13000, signer EE:60:39:25);
- `assets.zip` 428.9 MB (428,933,242 bytes; SHA-256 `04853823c071...`; build.txt pair 2026-11-19 17:24:38, one `mvn`
  run in `C:\TFR-build` via R:; carries `log_share.txt`, no `pc_*.ogg`). Round 792's prompts ("430MB" / "16MB")
  still fit (-0.3% / +1.1%), so unchanged; the APK's download URL `releases/download/tfr-v1.30/assets.zip` answers
  with the full size. Each asset's size and SHA-256 digest on GitHub match these.

RC test (`C:\CLAUDE\PROJECTS\TFR1\notes\release-1.30-rc-checklist.md`): GO, no blocker - the desktop zip fresh
(1.30 on screen, the version backup once, log sharing No, the journal in landscape and portrait with a raid page,
a legend and a timed side quest, no General Settings, the duel pages before the first duel and from the Game menu,
week-1 ante grace on Normal and ante on day 8 and on Insane, a save written by the released 1.29 loaded with its
quest, raid and legend, the Armory in portrait, 5 duels at 50x, `errors=0`); the signed APK over 1.29 on LDPlayer
(assets, 1.30 on screen, the backup notice, log sharing No, The War Begins on a pre-1.29 save and "The War" with
no crash, the duel pages in touch words, the New Game+ drop-down on touch to Insane with Mirror Gear on, a new
game, save/load); the Android 50x duel on a test-only autopilot build of the same commit. Not run: the 24+ card
grid scroll and the Android landscape journal. Four small non-blocking notes in the checklist.

Notes = `RELEASE_NOTES_v1.30.md` (checked against the changelog, rounds 1033-1053; 1.29's Android section with the
keep-on-screen line of round 1038). GUIDE What's New 1.30 above "Coming from 1.28?"; the raid page's wording follows
the round 1049 journal. The Discord FAQ says v1.30 (`EDITED` {1, 9, 10, 23}, nothing new; paste list
`notes/faq-1.30-edits.md`; `EDITED`/`ADDED` reset by round 1054's follow-up 2). Posts: `notes/release-1.30-posts.md`.
The webhook token was checked absent from the unpushed history and the tree before the push. No itch.io upload by the
session; the user posts the zip and APK. NOTHING is unreleased. Next version: 1.31 / 13100. Next merge from upstream
after `d9ae6615afc` (its first commit is `2d8fef80a0a`, #12942).

## STATE 2026-11-29 (18:55 UTC): **v1.31 "Second Chances" RELEASED** - tag `tfr-v1.31` @ `2adb1594d58` (annotated),
published 18:55:27 UTC, Latest, https://github.com/TheSAguy/The-Forsaken-Realms/releases/tag/tfr-v1.31. Rounds
1055-1107 on top of v1.30; `master` was pushed at `2adb1594d58` (the tag commit, a fast-forward from `7aea9107681`;
round 1107's follow-up after it). Each asset's size and SHA-256 digest on GitHub match the list below, and the APK's
download URL `releases/download/tfr-v1.31/assets.zip` answers with the full size. Engine = the 11.28 daily
(upstream `6c75e33a404`, round 1104, Forge 2.0.17-SNAPSHOT) on the matching BASE_INSTALL. `modVersion` 1.31 /
`modVersionDate` 11.29, Android `tfr.version` 1.31 / versionCode 13100. Proposed name "Second Chances" (the user's call;
the name is in the release notes only, nothing that ships). Assets in `C:\CLAUDE\PROJECTS\TFR1\release\v1.31`:
- `The-Forsaken-Realms-v1.31.zip` 531.1 MB (531,149,059 bytes; SHA-256 `cb2eb2fcd0631546673db5e1c41ff911388f3cd4cfd97e54ee5566da9865f800`);
- `forsaken-realms-1.31-signed-aligned.apk` 16.7 MB (16,719,782 bytes; SHA-256 `f539619f032ef8616e5da2e87c3be63ac8a7acbf311d2756e1a9429e76febaa2`;
  com.thesaguy.forsakenrealms, versionCode 13100, signer EE:60:39:25);
- `assets.zip` 440.1 MB (440,111,052 bytes; SHA-256 `a1081cdce7d3730d524e2c9f8568069c26d83a8d4635fba8cec67f5a2d93e09a`;
  build.txt pair 2026-11-29 18:07:53, one `mvn` run in `C:\TFR-build` via R:; carries `log_share.txt`, no `pc_*.ogg`).
  Round 792's prompts ("430MB" / "16MB") still fit (+2.4% / +4.5%), so unchanged.

RC test (`C:\CLAUDE\PROJECTS\TFR1\notes\release-1.31-rc-checklist.md`): GO, 19 passed (one partial), 0 failed, 4 not
run. Desktop (the zip fresh): 1.31 on screen, the version backup once from a 1.30 marker, log sharing No, Excluded Sets
in Settings, towns loaded with Universes Beyond excluded, the in-dungeon auto save, a cave entered through its icon, the
undo probe PASS, the week-1 Concede words, New Game clearing the yields, the duel pages, 3 duels at 50x, `errors=0`.
Android (LDPlayer, the signed APK over 1.30, log sharing No): assets, 1.31 on screen, the version backup from 1.30, a
1.30 save loaded, save and load; the device data restored md5-identical. Not run: quest-dungeon persistence, the Inn
walk-out, Excluded Sets and a duel on Android.

Notes = `RELEASE_NOTES_v1.31.md`. GUIDE What's New 1.31 above "Coming from 1.29?". The Discord FAQ says v1.31
(`EDITED` {1, 20, 23}, nothing new; paste list `notes/faq-1.31-edits.md`). Posts: `notes/release-1.31-posts.md`. The
webhook and bot-token patterns are absent from the unpushed history and the tree. Next version after the release: 1.32
/ 13200. Next merge from upstream after `6c75e33a404`.

## STATE 2026-12-02 (05:28 UTC): **v1.32 "Iron Will" RELEASED** - tag `tfr-v1.32` @ `c797b1c792f` (annotated),
published 05:28:38 UTC, Latest, title "v1.32 Iron Will", https://github.com/TheSAguy/The-Forsaken-Realms/releases/tag/tfr-v1.32.
`master` was pushed at `c797b1c792f` (the tag commit, a fast-forward from `5cdd6c4dd69`, 55 commits; round 1123's
follow-up after it). Each asset's size and SHA-256 digest on GitHub match the list below, and the APK's download URL
`releases/download/tfr-v1.32/assets.zip` answers with the full size; the webhook and bot-token patterns had 0 hits in
the tree, the working tree and `origin/master..c797b1c792f` before the push. Rounds
1108-1122 on top of v1.31, plus round 1123's version, notes, guide and FAQ. Engine = the 12.01 daily (upstream
`b6f011636d5`, round 1121, Forge 2.0.17-SNAPSHOT) on the matching BASE_INSTALL. `modVersion` 1.32 / `modVersionDate`
12.01, Android `tfr.version` 1.32 / versionCode 13200. Proposed name "Iron Will" (alternatives "Thaw", "Ironclad"; the
user's call at publish). Assets in `C:\CLAUDE\PROJECTS\TFR1\release\v1.32`, built from `5afd77dc2b5` plus round 1123's four
shipped files (config.json, pom.xml, GUIDE.md, GUIDE.html), which round 1123's commit holds:
- `The-Forsaken-Realms-v1.32.zip` 531.5 MB (531,463,017 bytes; SHA-256 `77f12ba7971c30d5652b1be39832b28e0bed266c48799dd2bd58b7f46cec65d6`);
- `forsaken-realms-1.32-signed-aligned.apk` 16.8 MB (16,768,934 bytes; SHA-256 `cc7d09e3b1bdbc4edfda356bbcda4840070a163eb0f818533016e805dc2971e5`;
  com.thesaguy.forsakenrealms, versionCode 13200, signer EE:60:39:25);
- `assets.zip` 440.3 MB (440,318,906 bytes; SHA-256 `89c728d74df26dac70d0b48a7a1d3fde3f76709c443fc7c4815d217c84bd0a30`;
  build.txt pair 2026-12-02 04:24:12, one `mvn` run in `C:\TFR-build` via R:; carries `log_share.txt`, no `pc_*.ogg`).
  Round 792's prompts ("430MB" / "16MB") still fit (+2.4% / +4.8%), so unchanged.

RC test (`C:\CLAUDE\PROJECTS\TFR1\notes\release-1.32-rc-checklist.md`): GO, 21 passed (one partial), 0 failed, 3 not run.
First the P2-9 proof on HEAD with `#Funny` excluded: a New Game built its starter deck with no stall (24.1 s, the normal
New Game frame), wins paid out, and an Intimidating flee showed its half loot at once. Desktop (the released 1.31 zip
wrote a save, then the 1.32 zip fresh on that profile): 1.32 on screen, the version backup once from the 1.31 marker, log
sharing No, the 1.31 save loaded, 6 duels at 50x with `#Funny` excluded and every win paid out, a Benalia shop, Display
Mode in Settings, an Iron-man New Game (its slot, Save refused, the first and the menu's saves), the shipped `.cmd`
(`launcher=cmd`, console gone), `errors=0`. Android (LDPlayer, the signed APK over 1.31, log sharing No): assets, 1.32 on
screen, the version backup, a save loaded; a duel at 50x won and paid out on a test-only autopilot build with `#Funny`
excluded; the device data restored md5-identical. Not run: quest-dungeon persistence, the Inn walk-out, Display Mode's
three choices on screen.

Notes = `RELEASE_NOTES_v1.32.md`. GUIDE What's New 1.32 above "Coming from 1.30?". The Discord FAQ says v1.32 (`EDITED`
{1, 9}, nothing new; paste list `notes/faq-1.32-edits.md`). Posts: `notes/release-1.32-posts.md` (Discord, the gnomedoom
reply, itch.io). The webhook and bot-token patterns are absent from the 54 unpushed commits and the tree. For the publish
session: tag `tfr-v1.32` (annotated) on round 1123's commit, push it to `master` with the tag, then rewrite this block as
RELEASED. Next version after the release: 1.33 / 13300. Next merge from upstream after `b6f011636d5`.

## STATE 2026-12-17 (01:26 UTC): **v1.33 "Last of '26" RELEASED** - tag `tfr-v1.33` @ `eab97a472f3` (annotated),
published 01:26:25 UTC (2026-12-16 PST), Latest, title "v1.33 Last of '26" (renamed from "Maps & Mending" after publishing, the user: "Call the update - Last of
'26. Happy Holidays."; the release title and notes were edited in place, the tag message keeps the old name),
https://github.com/TheSAguy/The-Forsaken-Realms/releases/tag/tfr-v1.33. `master` was pushed at `eab97a472f3` (the tag
commit, a fast-forward from `693e552a2a8`, 184 commits; round 1138's follow-up after it). Each asset's size and SHA-256
digest on GitHub match the list below, and the APK's download URL `releases/download/tfr-v1.33/assets.zip` answers with
the full size; the webhook and bot-token patterns had 0 hits in the tree and `origin/master..eab97a472f3` before the
push (in the assets, the log-share webhook only inside `log_share.txt` in the desktop zip and `assets.zip`, as in 1.32).
Rounds 1124-1137 on top of v1.32, plus round 1138's version, notes, guide and FAQ (the Deck Tester fix, P3-69,
is not in it; it is round 1139). Engine = the 12.16 daily (upstream `da421d4c337`, round 1136, Forge 2.0.17-SNAPSHOT)
on the matching BASE_INSTALL. `modVersion` 1.33 / `modVersionDate` 12.16, Android `tfr.version` 1.33 / versionCode
13300. Name "Last of '26" (the user's; first "Maps & Mending"). Assets in `C:\CLAUDE\PROJECTS\TFR1\release\v1.33`, built from `4c19e323956`
plus round 1138's four shipped files (config.json, pom.xml, GUIDE.md, GUIDE.html), which round 1138's commit holds:
- `The-Forsaken-Realms-v1.33.zip` 531.7 MB (531,728,276 bytes; SHA-256 `f91195318d395bfe85e8f6002e83a1e3f34611f585e2dc8549961a5f9e0f69be`);
- `forsaken-realms-1.33-signed-aligned.apk` 16.9 MB (16,916,390 bytes; SHA-256 `70690530b0f1ddfa46105eebf5cbd50f2b1826483dc67a751b1e2c583bf3138e`;
  com.thesaguy.forsakenrealms, versionCode 13300, signer EE:60:39:25);
- `assets.zip` 440.3 MB (440,296,590 bytes; SHA-256 `912f16426f39174f956cdc5a438672ea0bfa9d7278e286ba936c6a62200caef5`;
  build.txt pair 2026-12-16 21:33:50, one `mvn` run in `C:\TFR-build` via R:; carries `log_share.txt`, no `pc_*.ogg`).
  Round 792's prompts ("430MB" / "16MB") still fit (+2.4% / +5.7%), so unchanged.

RC test (`C:\CLAUDE\PROJECTS\TFR1\notes\release-1.33-rc-checklist.md`): GO, 24 passed, 0 failed, 5 not run. Desktop (the
released 1.32 zip wrote a save, then the 1.33 zip on that profile): 1.33 on screen, the version backup once, log sharing
No, the 1.32 save and its quests, The Dig Site's stage, the rule notice, quest-stage navigation, map search, UI Scaling
75%, World Scale remembered after a restart, job boards offering Wanderlust, Eviction Notice and Find the Caravan, 5
duels at 50x all paid, a shop, a cave pickup, a dungeon, the shipped `.cmd`, `errors=0` in three launches. Android
(LDPlayer, the signed APK over 1.32): assets, 1.33 on screen, the version backup, a save loaded; a duel at 50x won and
paid out on a test-only autopilot build; the device data restored md5-identical. Not run: the Arena champion and the
Temple, the research batch, the card-zoom swipe (unit tests cover them), the map tooltip and notes (no hover).

Notes = `RELEASE_NOTES_v1.33.md`. GUIDE What's New 1.33 above "Coming from 1.31?". The Discord FAQ says v1.33 (`EDITED`
{1, 13}, nothing new; paste list `notes/faq-1.33-edits.md`). Posts: `notes/release-1.33-posts.md` (GitHub, Discord,
itch.io). The webhook pattern is absent from the 183 unpushed commits and the tree. For the publish session: tag
`tfr-v1.33` (annotated) on round 1138's commit, push it to `master` with the tag (done). Next version: 1.34 / 13400. Next merge from upstream after `da421d4c337`.
