## The Forsaken Realms 1.31: Second Chances

### Take it back, keep your progress

- **↩️ Two-step Undo:** with Undo in Duels on **Single step** (the default), you can take back 2 steps, twice a turn. A
  gold **Undo (2)** button shows beside End Turn whenever a press would undo, and is hidden otherwise. Undo no longer
  disappears because the music picked its next track. Draws, shuffles, coin flips and your opponent's moves still stop
  it, so nothing random can be re-rolled.
- **💾 Saved inside dungeons:** after each won duel and each chest inside a town or dungeon, the game saves on its own.
  If the game closes before you walk out (Android ending the app, say), you reload at the entrance with the enemies you
  beat and the loot you took still gone.
- **🔁 Auto-yields kept with your save:** auto-yields and Always Yes / Always No choices now last across duels and
  sessions in the same game. A New Game or New Game+ starts with none, and the duel's **Auto Yields and Triggers** dialog
  has **Remove All**.

### Quests and dungeons

- **🗺️ A quest's dungeon stays:** a dungeon an unfinished quest points at no longer vanishes, side quests included. A
  save that already lost one gets it back when you load it. A third loss at a side quest's dungeon now fails the quest
  along with the place.
- **⚔️ A clear means beaten:** a place whose enemies leave when beaten counts as cleared only once they are. Svyelunite
  Temple no longer pays its clear bonus at the door.
- **🚪 Easier entrances:** dungeons, caves and other places (not towns or capitals) are entered by touching any part of
  their icon, and a rock or lake hidden under an icon no longer stops you from walking in from that side.

### A fairer start

- **🛡️ Best-of-3 ante:** winning a best-of-3 no longer costs the card you anted in the game you lost.
- **🏳️ Concede in week 1** says what conceding costs (and names your ante card if one is at stake), with a **Keep
  playing** button.
- **Week-1 invasions** are led by an Adept at most, never a Master.

### A smarter AI

- Casts payoff creatures such as Young Pyromancer before its spells, and casts creatures whose enter trigger has
  nothing to target.
- Casts Tithe, Maelstrom Pulse, Turn to Slag and Eaten by Spiders again.
- No longer holds a blocker-only pump spell as a finisher, and keeps a fetchland only when paying the life would matter.
- Cards the AI could not use well (Patriarch's Bidding, Teferi's Protection, Meekstone and a few more) are out of the
  enemy decks, bar a few signature copies. The Teferi miniboss now has Teferi's Protege.

### New faces

- **🎨 Every race's start-game portraits** are new original paintings, and many races have more to choose from. An
  existing save of some races (Elf, Human, Goblin, Undead, Vampire, Doppelganger and a few more) may show a different
  face.

### Settings

- **🚫 Excluded Sets:** leave out whole sets or kinds of cards, such as Universes Beyond, from rewards, shops and loot.
  It replaces "Exclude Alchemy variants" (a ticked box carries over) and "Enable Non-Legal Cards". It starts empty.

### Fixes

- **🏨 Inn tournaments:** no more crash after walking out of the Inn while a round's other matches were being played;
  an event saved in that state recovers.
- The Quest Log shows a new quest's time left from the start; the landscape raid page's button reads **Show Map** and
  fits; the duel help's "Stuck?" page names the Game button the way your duel layout shows it.
- A caught AI error with fetchlands is gone.

### Under the hood

- **Engine:** Forge's 11.28 build, with Forge's 11.23 changes too: many AI improvements (attacks, mulligans, combo
  sequencing), rules and card fixes, and Android card-texture memory limits. When memory runs low in a duel, Undo steps
  aside until there is room again. Your adventure folder is backed up once on the first launch of 1.31.

**New game?** No. Everything in 1.31 works on your current save.

## 📱 Android

**Install:**
1. On your Android device (Android 8.0+), download `forsaken-realms-1.31-signed-aligned.apk` from the assets below.
2. Tap the downloaded file and allow your browser or file manager to install unknown apps when prompted (the game is
   signed by us, not the Play Store).
3. Grant the storage permission the app asks for; it stores the game data it downloads.
4. On first launch, tap **Download** when offered the resource files (~430 MB, use Wi-Fi), and keep the game on screen
   until it finishes. The app restarts itself when finished. After that it plays offline.
5. It works alongside the official Forge app. Updating over an earlier version keeps your saves.

`assets.zip` in the file list is downloaded by the app automatically; you don't need it yourself. Problems or
cut-off layouts: Discord (https://discord.gg/TTRPKc9HYJ) with your device model.
