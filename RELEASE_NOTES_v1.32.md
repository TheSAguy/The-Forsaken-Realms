## The Forsaken Realms 1.32: Iron Will

### The freeze is fixed

- **🧊 No more freezes with Un-cards excluded:** with **Exclude Un-cards and playtest cards** ticked in Settings >
  Excluded Sets, the game could freeze for minutes or for good in three places: **after a win** (while the loot was
  built), **when an enemy fled** from you (the Intimidating perk), and **when starting a new game** (while the starter
  deck was built). Turning off the old "Enable Non-Legal Cards" setting ticked that box for you in 1.31. All three are
  fixed. If you unticked it to get around the freeze, you can tick it again.

### Iron-man mode

- **⚔️ One life, one save:** tick **Iron-man** on the New Game (or New Game+) screen. The run gets its own save slot,
  and only the game saves it: after every duel, when you open the menu, and when the game is minimized or closed. Save, F5
  and F8 are off for the run. Leaving a duel before it ends counts as losing it. When your realm falls, the run is over;
  its slot shows the day it fell, and a won run is marked in gold. Your other saves play as before.

### Desktop

- **🖥️ Borderless Fullscreen:** Settings' Fullscreen box is now a **Display Mode** list: Windowed, Fullscreen or
  Borderless Fullscreen (Windows and Linux, from the next start). Borderless fills the screen without taking it over,
  so alt-tab and a second monitor no longer minimize the game.
- **🚀 The .cmd launcher:** `The Forsaken Realms.cmd` now starts the game and closes its console window. A click in that
  window could freeze the game, and closing it closed the game. If Java is missing or too old, the window stays open
  and says so.

### Duels

- **↩️ Undo:** a card that makes tokens no longer switches Undo off (the token's art was counted as a random draw).
  On phones, Undo steps aside only when memory is really running low, not every time the phone's memory fills up
  between clean-ups.
- **🃏 Cards in prompts:** a yes/no question about several cards shows those cards beside it.

### Fixes

- The mine captain quest ("Explore the Crystal Mines") no longer fills the world map with Pirate Captains whose defeat
  could not count. Only the captain inside the mines counts, as before.
- A ruined town's town hall now looks ruined.
- Settings' Leveling, Disable Notoriety and "I won't cheat by loading after a loss" rows say, when no game is loaded,
  that they apply to your next new game; load a save to change them there.
- Ghalta's boss intro no longer shows stray formatting marks.

### Under the hood

- **Engine:** Forge's 12.01 build: AI plans for more combo loops, fixes to AI attacks and plays Forge players reported,
  16 card and rules fixes, sharper card art on Android, and more. Your adventure folder is backed up once on the first
  launch of 1.32.
- If the desktop game ever freezes, its log now records where it was stuck. Please share your logs (Settings > Export
  Logs) on Discord if it happens.

**New game?** No. Everything in 1.32 works on your current save. Iron-man needs a new game or New Game+.

## 📱 Android

**Install:**
1. On your Android device (Android 8.0+), download `forsaken-realms-1.32-signed-aligned.apk` from the assets below.
2. Tap the downloaded file and allow your browser or file manager to install unknown apps when prompted (the game is
   signed by us, not the Play Store).
3. Grant the storage permission the app asks for; it stores the game data it downloads.
4. On first launch, tap **Download** when offered the resource files (~430 MB, use Wi-Fi), and keep the game on screen
   until it finishes. The app restarts itself when finished. After that it plays offline.
5. It works alongside the official Forge app. Updating over an earlier version keeps your saves.

`assets.zip` in the file list is downloaded by the app automatically; you don't need it yourself. Problems or
cut-off layouts: Discord (https://discord.gg/TTRPKc9HYJ) with your device model.
