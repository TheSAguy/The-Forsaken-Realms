package forge.adventure.data;

import java.util.HashMap;

/**
 * Data class that will be used to read Json configuration files
 * SettingData
 * contains settings outside of the chosen adventure
 */
public class SettingData {

	public int width;
    public int height;
    public String plane;
    public boolean fullScreen;
    public boolean borderlessFullScreen; //with fullScreen: fill the screen without minimizing when another app or monitor takes focus, see GameLauncher
    public String videomode;
    public String lastActiveSave;
    // Legacy ratio adjustments, no longer used (cards keep their ratio automatically). Kept so older settings.json files still parse.
    public Float rewardCardAdj;
    public Float cardTooltipAdj;
    public Float rewardCardAdjLandscape;
    public Float cardTooltipAdjLandscape;
    public int uiScaling; // percent of the default UI size, 0 for the default
    public float worldZoom; // world camera zoom, above 1 shows more of the map, 0 for the default
    public boolean dayNightBG;
    public boolean disableWinLose;
    public boolean disableNotForSale;
    public boolean showShopOverlay;
    public boolean useAllCardVariants;
    public boolean disableCrackedItems;
    // read only to move it to the excluded sets, since an unknown field would reset every setting
    public boolean excludeAlchemyVariants;
    public boolean generateLDADecks;
    public boolean bindEquipmentLoadoutsToDecks;
    public boolean drawChevronsToHiddenEnemiesInClearQuest;
    public boolean preferEraMatchedTokenArt;
    // Default ON for The Forsaken Realms standalone (MOD_SCOPE.md #89, user decision
    // 2026-08-19); the per-plane fogOfWar config flag still gates the feature, so stock planes
    // are unaffected regardless of this user setting.
    public boolean fogOfWarEnabled = true;
    // Restricted-edition ART avoidance (2026-08-30 user request, prompted by Innistrad: Double
    // Feature - "DBL" - being genuinely printed in black-and-white). When on, a reward card that
    // resolved to a printing from config.json's restrictedEditions is swapped for an unrestricted
    // printing of the SAME card, preferring matching rarity. Purely cosmetic - see
    // CardUtil.remapAwayFromRestrictedEditions() for why no card can be lost and no gameplay
    // changes. Default ON (that is the behaviour this was asked for), and inert on any plane
    // whose restrictedEditions list is empty, so stock planes are untouched either way.
    public boolean avoidRestrictedEditionArt = true;
    // Round 723: the Font (util/TfrFonts), "Clean" (the duel screen's font, the default) or "Pixel" (LanaPixel). Read
    // once when the font is made, so a change needs a restart. Only on a plane with cleanFontEnabled.
    public String tfrFont = "Clean";
    // Inn tournament AI-vs-AI match simulation (2026-08-17 user spec: "I assume, currently it's
    // just a coin flip... have the two AI's actually simulate their match, behind the science...
    // By Default, have this unchecked"). Confirmed the assumption was correct - EventScene.
    // startRound()'s AI-vs-AI branch was a bare MyRandom.percentTrue(50) with a "//Todo: Actually
    // run match simulation here" comment. Off by default since DeckTesterSimulator.runBatch() -
    // the same real Match/Game engine the Arena's Deck Tester uses - is real gameplay, not free:
    // a full round with the human eliminated can have several AI-vs-AI pairings, each running up
    // to gamesPerMatch independent games on its own background thread.
    public boolean simulateInnTournamentAIMatches;
    // Round 410 (user: "add the digital-only cards setting"): when on, config.json's digitalOnlyEditions (MTG Arena's
    // Alchemy and Arena-only sets) are NOT folded into restrictedEditions, so their cards reach rewards, shops, boosters
    // and enemy decks. Off by default - round 395's block. Read once at startup (Config), so a change needs a restart.
    public boolean allowDigitalOnlyCards;
    // Round 493 (the user: "I do think the XP/Leveling system is going to be controversial, so maybe add an option is
    // settings to turn it all off"): true switches Ascendance off entirely - no Power, no main-slot limit, no HUD panel.
    // Stored as "disabled" so a settings file from before it reads as on (the default).
    public boolean ascendanceDisabled;
    // Round 615 (the user: "Default Undo to Single step in TFR ... keep the Settings choice"): set once the profile's
    // Undo mode was moved to Single step - every save of Forge's preferences since the 10.14 merge wrote upstream's
    // "Free" into the file. After that the player's own choice in Settings stands.
    public boolean undoDefaultApplied;
    // Round 698 (the user: the game log "automatically zipped and posted" to Discord; "Default should be 'Yes'"): log
    // sharing (util/LogShare). logShareAsked - the one-time question was answered; logShareEnabled - the player's answer
    // and the Settings switch; logShareInstallId - an anonymous random id, so posts from one install can be told apart;
    // logShareLastSent - the archived log last posted, never sent twice.
    public boolean logShareAsked;
    public boolean logShareEnabled;
    public String logShareInstallId;
    public String logShareLastSent;
    // Round 885 (the user: "Send unsent logs, oldest first, up to 3 per launch"): logShareOptInAt - when sharing was last
    // turned on (ms), nothing older goes; 0 on an install from before this round, set at its first launch of this build.
    // logShareSent - the archived logs dealt with (sent, or too big to ever send), so none goes twice.
    public long logShareOptInAt;
    public String[] logShareSent;
    // Round 756 (the user: "a little prompt in the game after a certain number of game playing hours"): util/SupportPrompt.
    // supportPlaySeconds - real play time across every save, window in focus; supportAsksShown - how many of the
    // 5/15/40/75 hour asks were used; supportNeverAsk - the player's "Not until 40 hours" (round 756's "Don't ask again";
    // since round 963 it stops only the 5 and 15 h asks); supportClicked - Support TFR was clicked in an ask (round 756
    // follow-up; since round 963 the 40 and 75 h asks become thank-yous for that player).
    public double supportPlaySeconds;
    public int supportAsksShown;
    public boolean supportNeverAsk;
    public boolean supportClicked;
    // Round 772 (the user: "Disable Notoriety system option. By default unchecked"): true switches every Notoriety
    // effect off (AdventurePlayer.notorietyDisabled) - the score still counts. Off by default, so an older file reads as on.
    public boolean notorietyDisabled;
    // Round 796 (the user: "Let's add a option in settings. 'I won't cheat by loading after a loss' Default checked"):
    // true = the player unchecked it - the reload feature (ReloadJab.optedOut) is off for them. Stored inverted, so an
    // older file reads as checked.
    public boolean reloadJabOptOut;
    // Round 778 (the user: "Make Land Drops an Settings option, by default off"): true adds a land drops cell - lands
    // played / allowed this turn - to each player's stat column in duels (VPlayerPanel.InfoTabLand).
    public boolean showLandDrops;
    // Round 777: the button picked in the last support ask (SupportPrompt.answer) - "support", "discord", "maybe later",
    // "not until 40 hours" (round 963; "don't ask again" before), "back to the realms" - for the once-a-launch [TFR-Support] status line; null before any answer.
    public String supportLastAnswer;
    // Round 849 (the user: "sort the sets by the number of cards found, then alphabetically. (Or if there is space add a
    // sort function. Cards found/Alphabetically/Research time"): the Research Lab's "Sort:" box - "found", "az" or
    // "days" (ResearchScene.SORT_KEYS); null reads as "found".
    public String researchSort;
    // Round 993 (the user, 2026-11-09: "add an option to disable them ... on by default for Easy and Normal and off for
    // Hard and Insane"): "Auto", "On" or "Off" for the hover tips (util/TfrTips). Auto = on for Easy and Normal, off for
    // Hard and Insane (a custom difficulty counts as its preset). One global value, not per save; null reads as Auto.
    public String tfrTooltips = "Auto";
    // Preserve explicitly stored global choices from the original background settings.
    public Boolean enableExtraBattleBackgrounds;
    public HashMap<String, Boolean> extraBattleBackgroundsByPlane = new HashMap<>();
    public HashMap<String, String> battleBackgroundSources = new HashMap<>();
    public HashMap<String, Boolean> useCustomBattleBackgroundSources = new HashMap<>();
}
