package forge.adventure.agent;

import com.badlogic.gdx.Input;
import com.badlogic.gdx.math.Vector2;
import com.badlogic.gdx.scenes.scene2d.Actor;
import com.badlogic.gdx.scenes.scene2d.Stage;
import com.badlogic.gdx.scenes.scene2d.ui.Button;
import com.badlogic.gdx.utils.JsonValue;
import forge.Forge;
import forge.adventure.character.MapActor;
import forge.adventure.data.ItemData;
import forge.adventure.player.AdventurePlayer;
import forge.adventure.pointofintrest.PointOfInterest;
import forge.adventure.scene.AgentSceneAccess;
import forge.adventure.scene.DuelScene;
import forge.adventure.scene.ForgeScene;
import forge.adventure.scene.GameScene;
import forge.adventure.scene.HudScene;
import forge.adventure.scene.RewardScene;
import forge.adventure.scene.Scene;
import forge.adventure.scene.UIScene;
import forge.adventure.stage.AgentStageAccess;
import forge.adventure.stage.ConsoleCommandInterpreter;
import forge.adventure.stage.MapStage;
import forge.adventure.stage.WorldStage;
import forge.adventure.util.AdventureQuestController;
import forge.adventure.util.Current;
import forge.adventure.world.World;
import forge.adventure.world.WorldSave;
import forge.deck.Deck;
import forge.item.PaperCard;
import forge.screens.TransitionScreen;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;

/**
 * Round 161: the agent's actions. Runs on the render thread. Long actions (a walk, a wait) return a
 * future that completes when they end; everything else completes immediately.
 */
final class AgentActions {
    private final AgentBridge bridge;
    private final AgentObserver observer;
    private final WalkController walker;

    AgentActions(AgentBridge bridge, AgentObserver observer, WalkController walker) {
        this.bridge = bridge;
        this.observer = observer;
        this.walker = walker;
    }

    CompletableFuture<Map<String, Object>> execute(String cmd, JsonValue a) {
        try {
            switch (cmd) {
                case "goto": return gotoCmd(a);
                case "warp": return warp(a);
                case "explore": return explore(a);
                case "stop": walker.cancel("stop requested"); return now(true, "stopped");
                case "wait": return walker.waitDays(a.getInt("days", 1));
                case "fasttime": return fastTime(a.getBoolean("on", true));
                case "leave": return leave();
                case "click": return click(a);
                case "advance": return advance();
                case "back": return back();
                case "key": return key(a.getString("key", "ESCAPE"));
                case "holdalt": return holdAlt(a.getBoolean("on", true)); // round 915
                case "clickenemy": return clickEnemy(a.getString("name", "")); // round 915
                case "equip": return equip(a.getString("item", ""), true);
                case "unequip": return equip(a.getString("item", ""), false);
                case "use": return use(a.getString("item", ""));
                case "sell": return sell(a.getString("item", ""));
                case "deck": return deck(a);
                case "buy": return buy(a.getInt("index", 0));
                case "save": return save(a.getInt("slot", 4), a.getString("name", "agent"));
                case "load": return load(a.getInt("slot", 1));
                case "newgame": return now(AgentSceneAccess.startNewGame(a.getString("race", ""), a.getString("gender", "")),
                        "new game requested from the New Game screen's settings (race/gender set first when given)");
                case "startingsets": return now(true, AgentSceneAccess.chooseStartingSets(a.getString("sets", ""))); // round 873
                case "autobattle": bridge.autoBattle = a.getBoolean("on", true); return now(true, "autoBattle=" + bridge.autoBattle);
                case "undoprobe": return now(true, UndoProbe.arm(a.getString("shots", ""), "1".equals(a.getString("lowmem", "")), "1".equals(a.getString("token", "")))); // rounds 1097, 1099, 1112
                case "console": { // round 1115: the bridge types into the console as a player would - it marks an Iron-man run
                    String typed = a.getString("text", "");
                    String response = ConsoleCommandInterpreter.getInstance().command(typed);
                    forge.adventure.util.Ironman.onConsole(typed, response);
                    return now(true, response);
                }
                case "yields": return yields(a.getString("do", "list")); // round 1105

                case "": return now(false, "no cmd given");
                default: return now(false, "unknown cmd: " + cmd);
            }
        } catch (Exception e) {
            return now(false, e.getClass().getSimpleName() + ": " + e.getMessage());
        }
    }

    private static CompletableFuture<Map<String, Object>> now(boolean ok, String message) {
        return CompletableFuture.completedFuture(WalkController.result(ok, message));
    }

    private boolean needGame() {
        return observer.hasGame();
    }

    /**
     * Round 1105: duel auto-yields for the agent proof. {@code do=list} names what the Auto-Yields dialog would list
     * (in a duel: the duel's controller; outside one: the per-save list) with counts; {@code do=stack} auto-yields to
     * the top stack item the way the stack's own menu does (VStack: setShouldAutoYield with the controller's scope);
     * {@code do=peek} names the top stack item and whether the game auto-yields to it, changing nothing.
     */
    private static CompletableFuture<Map<String, Object>> yields(String what) {
        forge.screens.match.MatchController mc = forge.screens.match.MatchController.instance;
        boolean inDuel = mc != null && mc.getGameView() != null && !mc.getGameView().isGameOver()
                && mc.getGameController() != null;
        if ("stack".equals(what)) {
            if (!inDuel) return now(false, "no duel running");
            forge.game.spellability.StackItemView top = mc.getGameView().peekStack();
            if (top == null) return now(false, "the stack is empty");
            if (!top.isAbility()) // the stack menu offers auto-yield for abilities only, and only they are skipped
                return now(false, "the top of the stack is a spell, not an ability: " + top.getKey());
            String key = top.getKey();
            boolean abilityScope = mc.getGameController().getYieldController().isAbilityScope();
            mc.getGameController().setShouldAutoYield(key, true, abilityScope);
            return now(true, "auto-yield set: " + (abilityScope ? forge.player.AutoYieldStore.abilitySuffix(key) : key)
                    + " (abilityScope=" + abilityScope + ", perSave=" + forge.player.SaveScopedYields.isActive() + ")");
        }
        if ("peek".equals(what)) {
            if (!inDuel) return now(false, "no duel running");
            forge.game.spellability.StackItemView top = mc.getGameView().peekStack();
            if (top == null) return now(false, "the stack is empty");
            return now(true, "top: " + top.getKey() + " | shouldAutoYield="
                    + mc.getGameController().shouldAutoYield(top.getKey()));
        }
        if (!"list".equals(what)) return now(false, "do=list, do=stack or do=peek");
        List<String> entries = new ArrayList<>();
        if (inDuel) {
            for (String k : mc.getGameController().getYieldController().getAutoYields())
                entries.add("[Yield] " + k);
            for (Map.Entry<String, forge.player.AutoYieldStore.TriggerDecision> e
                    : mc.getGameController().getYieldController().getAutoTriggers())
                entries.add("[" + e.getValue() + "] " + e.getKey());
        } else {
            forge.player.AutoYieldStore s = forge.player.SaveScopedYields.store();
            for (String k : s.getYields(forge.player.AutoYieldStore.Tier.SESSION))
                entries.add("[Yield] " + k);
            for (Map.Entry<String, forge.player.AutoYieldStore.TriggerDecision> e
                    : s.getAutoTriggers(forge.player.AutoYieldStore.Tier.SESSION))
                entries.add("[" + e.getValue() + "] " + e.getKey());
        }
        return now(true, (inDuel ? "duel" : "save") + " list, perSave=" + forge.player.SaveScopedYields.isActive()
                + ", " + forge.player.SaveScopedYields.counts(forge.player.SaveScopedYields.store()) + ": " + entries);
    }

    // ------------------------------------------------------------------ movement

    private CompletableFuture<Map<String, Object>> gotoCmd(JsonValue a) {
        if (!needGame()) return now(false, "no game loaded");
        if (!(Forge.getCurrentScene() instanceof HudScene)) return now(false, "not on a map scene (" + Forge.getCurrentScene().getClass().getSimpleName() + ")");
        World world = Current.world();
        int ts = world.getTileSize();
        if (a.has("poi")) {
            String name = a.getString("poi");
            PointOfInterest poi = findPoi(name);
            if (poi == null) return now(false, "no discovered point of interest named '" + name + "'");
            if (MapStage.getInstance().isInMap()) return now(false, "inside a map - `leave` first");
            return walker.walkTo(WalkController.poiCenter(poi), poi.getDisplayName());
        }
        if (a.has("actor")) {
            if (!MapStage.getInstance().isInMap()) return now(false, "actors exist only inside a map");
            int id = a.getInt("actor");
            for (MapActor m : AgentStageAccess.mapActors())
                if (m.getObjectId() == id)
                    return walker.walkTo(m.getCenter(), "actor " + id);
            return now(false, "no actor with id " + id);
        }
        if (a.has("tile")) {
            JsonValue t = a.get("tile");
            float x = (t.getInt(0) + 0.5f) * ts, y = (t.getInt(1) + 0.5f) * ts;
            return walker.walkTo(new Vector2(x, y), "tile " + t.getInt(0) + "," + t.getInt(1));
        }
        if (a.has("x") && a.has("y"))
            return walker.walkTo(new Vector2(a.getFloat("x"), a.getFloat("y")), "point " + a.getFloat("x") + "," + a.getFloat("y"));
        return now(false, "goto needs poi, actor, tile or x/y");
    }

    /**
     * Round 402 (cheats only): stands the player just below a map actor, so a short `goto actor=N` reaches it. Inside a
     * map the walker follows the enemies' navigation graph, which knows nothing of exits - in the Capitol every long walk
     * from the gate crossed a side exit and left the map, so a test of its buildings never arrived.
     */
    private CompletableFuture<Map<String, Object>> warp(JsonValue a) {
        if (!bridge.cheatsAllowed()) return now(false, "warp needs cheats");
        if (!needGame() || !MapStage.getInstance().isInMap()) return now(false, "warp works inside a map");
        if (a.has("x") && a.has("y")) {   // a spot - the Inn and the Research Lab are actors without an object id
            MapStage.getInstance().getPlayerSprite().setPosition(a.getFloat("x"), a.getFloat("y"));
            return now(true, "warped to " + a.getFloat("x") + "," + a.getFloat("y"));
        }
        int id = a.getInt("actor", -1);
        for (MapActor m : AgentStageAccess.mapActors()) {
            if (m.getObjectId() != id)
                continue;
            forge.adventure.character.PlayerSprite p = MapStage.getInstance().getPlayerSprite();
            float x = m.getX() + m.getWidth() / 2f - p.getWidth() / 2f, y = m.getY() - p.getHeight() - 6f;
            p.setPosition(x, y);
            bridge.log("[TFR-Agent] warp: below actor " + id + " at (" + (int) x + "," + (int) y + ")");
            return now(true, "warped below actor " + id + " - `goto actor=" + id + "` to step in");
        }
        return now(false, "no actor with id " + id);
    }

    private CompletableFuture<Map<String, Object>> explore(JsonValue a) {
        if (!needGame() || MapStage.getInstance().isInMap()) return now(false, "explore works on the world map");
        String dir = a.getString("dir", "N").toUpperCase();
        int tiles = a.getInt("tiles", 8);
        int dx = dir.contains("E") ? 1 : dir.contains("W") ? -1 : 0;
        int dy = dir.contains("N") ? 1 : dir.contains("S") ? -1 : 0;
        World world = Current.world();
        int ts = world.getTileSize();
        Vector2 me = WalkController.playerCenter(WorldStage.getInstance());
        int tx = (int) (me.x / ts) + dx * tiles, ty = (int) (me.y / ts) + dy * tiles;
        tx = Math.max(0, Math.min(world.getWidthInTiles() - 1, tx));
        ty = Math.max(0, Math.min(world.getHeightInTiles() - 1, ty));
        // aim for the nearest passable tile along the way
        for (int back = 0; back <= tiles; back++) {
            int cx = tx - dx * back, cy = ty - dy * back;
            if (!world.isColliding(cx, cy))
                return walker.walkTo(new Vector2((cx + 0.5f) * ts, (cy + 0.5f) * ts), dir + " " + (tiles - back) + " tiles");
        }
        return now(false, "nothing passable that way");
    }

    private PointOfInterest findPoi(String name) {
        World world = Current.world();
        int ts = world.getTileSize();
        PointOfInterest best = null;
        for (PointOfInterest poi : world.getAllPointOfInterest()) {
            if (!poi.getActive() || poi.getDisplayName() == null) continue;
            Vector2 c = poi.getCenter();
            if (!bridge.cheatsAllowed() && !world.isExploredWorld((int) (c.x / ts), (int) (c.y / ts))) continue;
            if (poi.getDisplayName().equalsIgnoreCase(name)) return poi;
            if (best == null && poi.getDisplayName().toLowerCase().contains(name.toLowerCase())) best = poi;
        }
        return best;
    }

    private CompletableFuture<Map<String, Object>> fastTime(boolean on) {
        if (!needGame()) return now(false, "no game loaded");
        WorldStage.getInstance().setFastTimeEnabled(on);
        return now(true, "fast time " + (on ? "on" : "off"));
    }

    private CompletableFuture<Map<String, Object>> leave() {
        if (!needGame()) return now(false, "no game loaded");
        if (!MapStage.getInstance().isInMap()) return now(false, "not inside a map");
        // Round 448: the console's leave closed the game mid-duel; the bridge's own leave takes the same guard.
        if (Forge.getCurrentScene() instanceof DuelScene) return now(false, "not during a duel");
        // Round 982 (r127-test P3-1): the player's exit rules, so an agent test sees what a player gets - not while a
        // duel result is being booked (round 971), not while an enemy chases (round 724, held through a freeze).
        if (MapStage.getInstance().refusedForPendingResult("the bridge's leave"))
            return now(false, "not until the duel result is booked");
        forge.adventure.character.EnemySprite chasing = MapStage.getInstance().getChasingEnemy();
        if (chasing != null)
            return now(false, "not while " + chasing.getName() + " #" + chasing.getId() + " is chasing");
        walker.cancel("leaving");
        MapStage.getInstance().exitDungeon(false, false);
        return now(true, "leaving the map");
    }

    // ------------------------------------------------------------------ generic UI

    private CompletableFuture<Map<String, Object>> click(JsonValue a) {
        // Forge's own toolkit first (win/lose view, option panes, the match screen): ids "fN" from
        // the last state, or a text match against the buttons visible right now.
        forge.toolbox.FButton fb = null;
        if (a.has("id") && a.getString("id").startsWith("f"))
            fb = observer.forgeButton(a.getString("id"));
        if (fb == null && a.has("text")) {
            String want = a.getString("text").trim().toLowerCase();
            List<forge.toolbox.FButton> all = new ArrayList<>(AgentObserver.forgeButtons());
            all.addAll(AgentObserver.forgeScreenButtons());
            for (forge.toolbox.FButton b : all) {
                String t = Jsons.plain(String.valueOf(b.getText())).toLowerCase();
                if (t.equals(want) || t.contains(want)) { fb = b; break; }
            }
        }
        if (fb != null) {
            if (!fb.isEnabled() || !fb.isVisible())
                return now(false, "that button is not available");
            String label = Jsons.plain(String.valueOf(fb.getText()));
            fb.tap(fb.getWidth() / 2f, fb.getHeight() / 2f, 1);
            return now(true, "tapped '" + label + "'");
        }
        if (a.has("text")) { // round 1048: a match screen's menu tab (Game, Log...) or an open drop-down's item
            String menu = tapForgeMenu(a.getString("text").trim().toLowerCase());
            if (menu != null)
                return now(true, menu);
        }
        Actor target = null;
        if (a.has("id"))
            target = observer.actor(a.getString("id"));
        if (target == null && a.has("text")) {
            String want = a.getString("text").trim().toLowerCase();
            // refresh the table against the live UI first
            observer.snapshot(bridge.cheatsAllowed());
            for (Map.Entry<String, Actor> e : observer.lastActors().entrySet()) {
                if (e.getValue() instanceof Button && AgentObserver.buttonText((Button) e.getValue()).toLowerCase().equals(want)) { target = e.getValue(); break; }
            }
            if (target == null)
                for (Map.Entry<String, Actor> e : observer.lastActors().entrySet())
                    if (e.getValue() instanceof Button && AgentObserver.buttonText((Button) e.getValue()).toLowerCase().contains(want)) { target = e.getValue(); break; }
            if (target == null)
                for (Map.Entry<String, Actor> e : observer.lastActors().entrySet())
                    if (want.equals(e.getValue().getName())) { target = e.getValue(); break; }
        }
        if (target == null && a.has("text")) { // round 1053: an open drop-down's item, then any actor by its name
            Stage stage = AgentSceneAccess.stageOf(Forge.getCurrentScene());
            String want = a.getString("text").trim();
            if (stage != null) {
                String item = pressDropDownItem(stage, want);
                if (item != null)
                    return now(true, item);
                Actor named = stage.getRoot().findActor(want);
                if (named != null && AgentObserver.visible(named)) {
                    press(named);
                    return now(true, "pressed '" + want + "' at its center (the stage picks what is on top there)");
                }
            }
        }
        if (target == null)
            return now(false, "nothing to click - take a fresh /state and use its ids, or a button text");
        if (!AgentObserver.visible(target))
            return now(false, "that button is no longer visible - take a fresh /state");
        if (target instanceof Button && ((Button) target).isDisabled())
            return now(false, "that button is disabled");
        String label = target instanceof Button ? AgentObserver.buttonText((Button) target) : AgentObserver.labelText(target);
        press(target);
        return now(true, "clicked " + (label.isEmpty() ? String.valueOf(target.getName()) : "'" + label + "'"));
    }

    /**
     * Round 1048: Forge's menus are neither FButtons nor scene2d actors. An open drop-down's item first (tapped as the
     * menu tap does it: the item's own tap, then the drop-down hides), then a menu tab of the current screen (its own tap
     * opens or closes its drop-down; the tab's word is read even when the compact layout draws an icon). Null if none.
     */
    private static String tapForgeMenu(String want) {
        forge.screens.FScreen screen = Forge.getCurrentScreen();
        if (screen == null)
            return null;
        List<forge.toolbox.FDisplayObject> all = new ArrayList<>();
        collectForge(screen, all);
        for (forge.toolbox.FOverlay overlay : forge.toolbox.FOverlay.getOverlaysTopDown())
            if (overlay != null && overlay.isVisible())
                collectForge(overlay, all);
        for (forge.toolbox.FDisplayObject o : all) {
            if (!(o instanceof forge.menu.FDropDown) || !o.isVisible())
                continue;
            for (forge.toolbox.FDisplayObject c : ((forge.menu.FDropDown) o).getChildren()) {
                if (c instanceof forge.menu.FMenuItem && c.isVisible() && c.isEnabled()) {
                    String t = Jsons.plain(String.valueOf(((forge.menu.FMenuItem) c).getText())).toLowerCase();
                    if (t.equals(want) || t.contains(want)) {
                        c.tap(c.getWidth() / 2f, c.getHeight() / 2f, 1);
                        ((forge.menu.FDropDown) o).hide();
                        return "tapped menu item '" + ((forge.menu.FMenuItem) c).getText() + "'";
                    }
                }
            }
        }
        for (forge.toolbox.FDisplayObject o : all) {
            if (!(o instanceof forge.menu.FMenuTab) || !o.isVisible())
                continue;
            try {
                java.lang.reflect.Field f = forge.menu.FMenuTab.class.getDeclaredField("text");
                f.setAccessible(true);
                String t = String.valueOf(f.get(o)).toLowerCase();
                if (t.equals(want) || (!t.isEmpty() && t.startsWith(want))) {
                    o.tap(o.getWidth() / 2f, o.getHeight() / 2f, 1);
                    return "tapped menu tab '" + f.get(o) + "'";
                }
            } catch (ReflectiveOperationException ignored) {
                return null;
            }
        }
        return null;
    }

    private static void collectForge(forge.toolbox.FContainer container, List<forge.toolbox.FDisplayObject> out) {
        for (forge.toolbox.FDisplayObject child : container.getChildren()) {
            out.add(child);
            if (child instanceof forge.toolbox.FContainer && !(child instanceof forge.menu.FDropDown))
                collectForge((forge.toolbox.FContainer) child, out);
        }
    }

    /** A real touch on the actor's own stage: hit-testing, capture listeners and modality all apply. */
    /**
     * Round 1053: an open SelectBox list's item, pressed at its screen point through the stage, so whatever is drawn
     * on top there takes the touch (a list hidden behind a modal dialog loses it to the dialog, as a player's tap
     * would). Reports which item the list then shows selected and what took the touch. Null when no open list has it.
     */
    private static String pressDropDownItem(Stage stage, String want) {
        for (Actor actor : stage.getActors()) {
            if (!(actor instanceof com.badlogic.gdx.scenes.scene2d.ui.SelectBox.SelectBoxScrollPane))
                continue;
            com.badlogic.gdx.scenes.scene2d.ui.SelectBox.SelectBoxScrollPane<?> pane =
                    (com.badlogic.gdx.scenes.scene2d.ui.SelectBox.SelectBoxScrollPane<?>) actor;
            com.badlogic.gdx.scenes.scene2d.ui.List<?> list = pane.getList();
            float lo = -1, hi = -1;
            for (float y = 0; y < list.getHeight(); y += 1f) {
                Object at = list.getItemAt(y);
                if (at != null && String.valueOf(at).equalsIgnoreCase(want)) {
                    if (lo < 0) lo = y;
                    hi = y;
                }
            }
            if (lo < 0)
                continue;
            Vector2 v = list.localToStageCoordinates(new Vector2(list.getWidth() / 2f, (lo + hi) / 2f));
            Actor hit = stage.hit(v.x, v.y, true);
            stage.stageToScreenCoordinates(v);
            int sx = Math.round(v.x), sy = Math.round(v.y);
            stage.touchDown(sx, sy, 0, Input.Buttons.LEFT);
            stage.touchUp(sx, sy, 0, Input.Buttons.LEFT);
            return "pressed drop-down item '" + want + "' (touch landed on " + (hit == null ? "nothing"
                    : hit.isDescendantOf(pane) ? "the list" : hit.getClass().getName() + ", NOT the list")
                    + "); the box now shows '" + pane.getSelectBox().getSelected() + "'";
        }
        return null;
    }

    static void press(Actor target) {
        Stage stage = target.getStage();
        Vector2 v = target.localToStageCoordinates(new Vector2(target.getWidth() / 2f, target.getHeight() / 2f));
        stage.stageToScreenCoordinates(v);
        int sx = Math.round(v.x), sy = Math.round(v.y);
        stage.touchDown(sx, sy, 0, Input.Buttons.LEFT);
        stage.touchUp(sx, sy, 0, Input.Buttons.LEFT);
    }

    /** Click the open dialog itself: skips a still-typing MapDialog to its end so its options appear. */
    private CompletableFuture<Map<String, Object>> advance() {
        com.badlogic.gdx.scenes.scene2d.ui.Dialog d = observer.currentDialog(Forge.getCurrentScene());
        if (d == null) return now(false, "no dialog is open");
        press(d);
        return now(true, "advanced the dialog - read the state for its options");
    }

    private CompletableFuture<Map<String, Object>> back() {
        Scene scene = Forge.getCurrentScene();
        if (scene instanceof UIScene) {
            ((UIScene) scene).back();
            return now(true, "back");
        }
        // Round 276: NOT during a duel. A DuelScene is a ForgeScene, so this used to fall into the
        // Forge.back() branch below and back out of the match screen - with nothing behind it, that EXITS
        // THE GAME. It cost a soak run: the driver met a duel already in progress, pressed back, and the
        // session ended (and then the process would not die - see AgentBridge.start()). The duel belongs to
        // Forge's AI on the player's seat and finishes on its own; `settle` is what waits for it and taps
        // the win/lose view afterwards.
        if (scene instanceof DuelScene) {
            return now(false, "a duel is in progress - the AI is playing the player's seat. Use `settle` to "
                    + "wait it out and take the win/lose view; `back` here would exit the game");
        }
        // Round 214: a ForgeScene wraps a stock Forge FScreen (the deck editor, a match). It is
        // neither a UIScene nor a HudScene, and AgentObserver reports ui=[] / forgeUi=null for it,
        // so `click` has nothing to aim at either - opening the deck editor used to end the session,
        // with save-then-restart the only way out (2026-09-15 play session). Forge.back() is exactly
        // what the app's own back button calls for these screens.
        if (scene instanceof ForgeScene) {
            Forge.back();
            return now(true, "back (Forge screen)");
        }
        return now(false, "back applies to menu scenes; on a map use `leave` or click the HUD");
    }

    /** Round 915: Alt held for Gdx.input.isKeyPressed, by the input's own key table: the bridge has no OS key to hold, and
     *  a real key press would go to whatever window the user is in. Not a key event: only polling sees it. */
    private CompletableFuture<Map<String, Object>> holdAlt(boolean on) {
        try {
            java.lang.reflect.Field keys = com.badlogic.gdx.AbstractInput.class.getDeclaredField("pressedKeys");
            keys.setAccessible(true);
            ((boolean[]) keys.get(com.badlogic.gdx.Gdx.input))[Input.Keys.ALT_LEFT] = on;
            return now(true, "Alt " + (on ? "held" : "released"));
        } catch (ReflectiveOperationException e) {
            return now(false, "cannot hold Alt: " + e);
        }
    }

    /** Round 915: a left click on an enemy in sight, by name , down
     *  and up through the map scene's own touch handlers, as the mouse sends them. */
    private CompletableFuture<Map<String, Object>> clickEnemy(String name) {
        Scene scene = Forge.getCurrentScene();
        if (!(scene instanceof HudScene)) return now(false, "not on a map scene");
        com.badlogic.gdx.scenes.scene2d.Stage stage = MapStage.getInstance().isInMap() ? MapStage.getInstance()
                : forge.adventure.stage.WorldStage.getInstance();
        Actor target = null;
        Iterable<? extends Actor> actors = MapStage.getInstance().isInMap() ? AgentStageAccess.mapActors() : AgentStageAccess.worldEnemies();
        for (Actor actor : actors)
            if (actor instanceof forge.adventure.character.EnemySprite && name.equals(((forge.adventure.character.EnemySprite) actor).getName()))
                target = actor;
        if (target == null) return now(false, "no enemy named '" + name + "' here");
        Vector2 v = target.localToStageCoordinates(new Vector2(target.getWidth() / 2f, target.getHeight() / 2f));
        stage.stageToScreenCoordinates(v);
        int sx = Math.round(v.x), sy = Math.round(v.y);
        ((HudScene) scene).touchDown(sx, sy, 0, Input.Buttons.LEFT);
        if (Forge.getCurrentScene() == scene)
            ((HudScene) scene).touchUp(sx, sy, 0, Input.Buttons.LEFT);
        return now(true, "clicked " + name + " at " + sx + "," + sy + "; scene " + Forge.getCurrentScene().getClass().getSimpleName());
    }

    private CompletableFuture<Map<String, Object>> key(String name) {
        // Round 491: libGDX names keys "Escape", "Page Down" - valueOf(name.toUpperCase()) found only one-letter keys, so
        // `key key=ESCAPE` answered "unknown key". Any case, '_' for the space.
        int code = -1;
        String wanted = name.replace('_', ' ').trim();
        for (int i = 0; i <= Input.Keys.MAX_KEYCODE && code < 0; i++) {
            String known = Input.Keys.toString(i);
            if (known != null && known.equalsIgnoreCase(wanted))
                code = i;
        }
        if (code < 0) return now(false, "unknown key " + name);
        Scene scene = Forge.getCurrentScene();
        if (scene instanceof UIScene) {
            ((UIScene) scene).keyPressed(code);
            ((UIScene) scene).keyReleased(code);
        } else if (scene instanceof HudScene) {
            ((HudScene) scene).keyDown(code);
            ((HudScene) scene).keyUp(code);
        } else if (scene instanceof forge.adventure.scene.DuelScene) {
            // Round 491: Forge.back() below on a duel in progress walked off the board with the match still running -
            // its next stack update found no screen and the game died (NPE in FDropDown.updateSizeAndPosition).
            return now(false, "a duel is running - `settle` sits it out");
        } else if (scene instanceof ForgeScene && (code == Input.Keys.ESCAPE || code == Input.Keys.BACK)) {
            // Round 214: same escape hatch as back() - a ForgeScene has no key handling of its own
            // here, but ESCAPE/BACK on one means "close this screen", which is Forge.back().
            Forge.back();
            return now(true, "pressed " + name + " (Forge screen -> back)");
        } else {
            return now(false, "no key handling on " + scene.getClass().getSimpleName());
        }
        return now(true, "pressed " + name);
    }

    // ------------------------------------------------------------------ items

    private ItemData findItem(String name, Boolean equipped) {
        AdventurePlayer p = Current.player();
        ItemData loose = null;
        for (ItemData it : p.getItems()) {
            if (it.name == null || !it.name.equalsIgnoreCase(name)) continue;
            boolean worn = it.isEquipped && it.longID != null && p.getEquippedItems().contains(it.longID);
            if (equipped == null || equipped == worn) return it;
            if (loose == null) loose = it;
        }
        return null;
    }

    private CompletableFuture<Map<String, Object>> equip(String name, boolean on) {
        if (!needGame()) return now(false, "no game loaded");
        ItemData it = findItem(name, !on);
        if (it == null) return now(false, (on ? "no unequipped " : "no equipped ") + "item named '" + name + "'");
        if (it.equipmentSlot == null || it.equipmentSlot.isEmpty()) return now(false, it.name + " is not equipment");
        if (!Current.player().equip(it)) // round 493: the main-item limit
            return now(false, it.name + " refused - " + forge.adventure.util.Ascendance.refusalFor(Current.player(), it));
        return now(true, (on ? "equipped " : "unequipped ") + it.name + " (" + it.equipmentSlot + ")");
    }

    private CompletableFuture<Map<String, Object>> use(String name) {
        if (!needGame()) return now(false, "no game loaded");
        ItemData it = findItem(name, true);
        if (it == null) { // round 488: an item with no slot (a Map Fragment) is used straight from the bag, as the inventory does
            ItemData bagged = findItem(name, null);
            if (bagged != null && (bagged.equipmentSlot == null || bagged.equipmentSlot.isEmpty()))
                it = bagged;
        }
        if (it == null) return now(false, "no equipped item named '" + name + "' (abilities must be equipped to use, as in the HUD)");
        if (it.commandOnUse == null || it.commandOnUse.isEmpty()) return now(false, it.name + " has no use action");
        boolean inMap = MapStage.getInstance().isInMap();
        if (!(inMap ? it.usableInPoi : it.usableOnWorldMap)) return now(false, it.name + " cannot be used " + (inMap ? "inside a map" : "on the world map"));
        if (it.shardsNeeded > Current.player().getShards()) return now(false, "not enough shards (" + it.shardsNeeded + " needed)");
        if (Forge.advFreezePlayerControls) return now(false, "controls are frozen right now");
        Current.player().addShards(-it.shardsNeeded);
        String out = ConsoleCommandInterpreter.getInstance().useItem(it); // round 331: a no-op use refunds the shards
        AdventureQuestController.instance().updateItemUsed(it);
        return now(true, "used " + it.name + ": " + out);
    }

    private CompletableFuture<Map<String, Object>> sell(String name) {
        if (!needGame()) return now(false, "no game loaded");
        ItemData it = findItem(name, null);
        if (it == null) return now(false, "no item named '" + name + "'");
        if (it.questItem) return now(false, it.name + " is a quest item");
        int price = (int) (it.cost * 0.25f); // InventoryScene.sellPrice
        it.isEquipped = false;
        Current.player().giveGold(price);
        Current.player().removeItem(it);
        return now(true, "sold " + it.name + " for " + price + " gold");
    }

    // ------------------------------------------------------------------ decks

    private CompletableFuture<Map<String, Object>> deck(JsonValue a) {
        if (!needGame()) return now(false, "no game loaded");
        AdventurePlayer p = Current.player();
        String op = a.getString("op", "list");
        switch (op) {
            case "select": {
                int i = a.getInt("index", 0);
                if (i < 0 || i >= p.getDeckCount()) return now(false, "deck index out of range");
                p.setSelectedDeckSlot(i);
                return now(true, "selected deck " + i + " '" + p.getDeck(i).getName() + "'");
            }
            case "list": {
                Deck d = a.has("index") ? p.getDeck(a.getInt("index")) : p.getSelectedDeck();
                if (d == null) return now(false, "no such deck");
                Map<String, Object> m = WalkController.result(true, d.getName() + ": " + d.getMain().countAll() + " cards");
                List<String> cards = new ArrayList<>();
                for (Map.Entry<PaperCard, Integer> e : d.getMain())
                    cards.add(e.getValue() + "x " + e.getKey().getName());
                m.put("cards", cards);
                return CompletableFuture.completedFuture(m);
            }
            case "add":
            case "remove": {
                Deck d = a.has("index") ? p.getDeck(a.getInt("index")) : p.getSelectedDeck();
                if (d == null) return now(false, "no such deck");
                String card = a.getString("card", "");
                int n = a.getInt("count", 1);
                PaperCard pc = null;
                for (Map.Entry<PaperCard, Integer> e : p.getCards())
                    if (e.getKey().getName().equalsIgnoreCase(card)) { pc = e.getKey(); break; }
                if (pc == null) return now(false, "you do not own '" + card + "'");
                if (op.equals("add")) {
                    int owned = p.getCards().count(pc);
                    int used = p.getCopiesUsedInDecks(pc);
                    if (used + n > owned) return now(false, "only " + owned + " owned and " + used + " already listed in decks");
                    d.getMain().add(pc, n);
                    return now(true, "added " + n + "x " + pc.getName() + " to '" + d.getName() + "' (" + d.getMain().countAll() + " cards)");
                }
                int have = d.getMain().count(pc);
                if (have <= 0) return now(false, "'" + d.getName() + "' has no " + pc.getName());
                d.getMain().remove(pc, Math.min(n, have));
                return now(true, "removed " + Math.min(n, have) + "x " + pc.getName() + " (" + d.getMain().countAll() + " cards)");
            }
            case "collection": {
                Map<String, Object> m = WalkController.result(true, p.getCards().countAll() + " cards");
                List<String> cards = new ArrayList<>();
                for (Map.Entry<PaperCard, Integer> e : p.getCards())
                    cards.add(e.getValue() + "x " + e.getKey().getName());
                cards.sort(String::compareTo);
                m.put("cards", cards);
                return CompletableFuture.completedFuture(m);
            }
            default:
                return now(false, "deck op must be select, list, add, remove or collection");
        }
    }

    // ------------------------------------------------------------------ shops

    private CompletableFuture<Map<String, Object>> buy(int index) {
        Scene scene = Forge.getCurrentScene();
        if (!(scene instanceof RewardScene)) return now(false, "no shop open");
        List<Button> buttons = new ArrayList<>();
        Stage st = AgentObserver.stageFor(scene);
        if (st != null) AgentObserver.collectButtons(st.getRoot(), buttons);
        List<Button> buys = new ArrayList<>();
        for (Button b : buttons)
            if (b.getClass().getSimpleName().equals("BuyButton"))
                buys.add(b);
        if (index < 0 || index >= buys.size()) return now(false, "buy index out of range (0-" + (buys.size() - 1) + ")");
        Button b = buys.get(index);
        if (b.isDisabled()) return now(false, "that item cannot be bought right now");
        press(b);
        return now(true, "pressed buy on item " + index + " (" + AgentObserver.buttonText(b) + ")");
    }

    // ------------------------------------------------------------------ saves

    private CompletableFuture<Map<String, Object>> save(int slot, String name) {
        if (!needGame()) return now(false, "no game loaded");
        if (forge.adventure.util.Ironman.refused("the agent bridge's save (slot " + slot + ")")) // round 1113
            return now(false, forge.adventure.util.Ironman.REFUSAL);
        // Round 364: on the world map the player's saved position is only written by storePos() (a scene leave, or
        // the F5 quicksave, which calls it first) - a bridge save used to record wherever the player last LEFT from.
        if (!forge.adventure.scene.TileMapScene.instance().currentMap().isInMap())
            forge.adventure.stage.WorldStage.getInstance().getPlayerSprite().storePos();
        boolean ok = WorldSave.getCurrentSave().save(name, slot);
        return now(ok, ok ? "saved to slot " + slot : "save failed");
    }

    private CompletableFuture<Map<String, Object>> load(int slot) {
        walker.cancel("loading a save");
        // Round 383: the Load screen drops the map view's bookmarks before it loads - they hold the old world's POIs.
        forge.adventure.scene.MapViewScene.instance().clearBookMarks();
        String from = Forge.getCurrentScene() == null ? "none" : Forge.getCurrentScene().getClass().getSimpleName();
        CompletableFuture<Map<String, Object>> f = new CompletableFuture<>();
        Forge.setTransitionScreen(new TransitionScreen(() -> {
            boolean ok = WorldSave.load(slot);
            if (ok) {
                // Round 364: a load run from the world map switches GameScene -> GameScene, so the leave() in between
                // is WorldStage's, and it stores the player sprite's position - but the load's clearCache() dropped
                // that sprite, so a fresh one at (0,0) was stored over the saved spot. Put the saved spot on the new
                // sprite first; the menu paths (SaveLoadScene, StartScene) leave a different scene and never hit it.
                forge.adventure.stage.WorldStage.getInstance().getPlayerSprite().LoadPos();
                float savedX = AdventurePlayer.current().getWorldPosX(), savedY = AdventurePlayer.current().getWorldPosY();
                forge.sound.SoundSystem.instance.changeBackgroundTrack();
                Forge.switchScene(GameScene.instance());
                // Round 383: the ocean bug's check - the sprite must stand on the saved spot after the switch, not (0,0).
                Actor me = WorldStage.getInstance().getPlayerSprite();
                bridge.log(String.format("[TFR-Agent] load slot %d from %s: saved (%.0f,%.0f), player now (%.0f,%.0f)%s",
                        slot, from, savedX, savedY, me.getX(), me.getY(),
                        me.getX() == savedX && me.getY() == savedY ? "" : " - MOVED OFF THE SAVED SPOT"));
            }
            f.complete(WalkController.result(ok, ok ? "loaded slot " + slot : "load failed: " + slot));
        }, null, false, true, "Loading"));
        return f;
    }
}
