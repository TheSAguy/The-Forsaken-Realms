package forge.adventure.util;

import com.badlogic.gdx.utils.Array;
import com.badlogic.gdx.utils.Json;
import forge.adventure.data.DialogData;
import org.testng.AssertJUnit;
import org.testng.annotations.Test;
import org.w3c.dom.Document;
import org.w3c.dom.Element;
import org.w3c.dom.NodeList;

import javax.xml.parsers.DocumentBuilderFactory;
import java.io.File;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;

/**
 * TFR round 1101 (follow-up 2; the user: "Fix the first-visit clear bonus too"). Svyelunite Temple read "every enemy
 * is down" on its first visit and paid its clear bonuses at the door: every one of its fighters carries a defeatDialog,
 * and an enemy with one never held a clear outside a Gauntlet. These tests read the shipped maps and apply
 * {@link ClearRule} to their enemies as the game loads them.
 */
public class ClearHoldTest {
    private static final String MAPS = "../forge-gui/res/adventure/The Forsaken Realms/maps/map/";

    /** One enemy as MapStage loads it: its map properties, and the inactive state the dialogs change. */
    private static final class Foe {
        final int id;
        final String name;
        final Array<DialogData> defeat;
        final boolean optional;
        boolean inactive;

        Foe(int id, String name, Array<DialogData> defeat, boolean optional, boolean inactive) {
            this.id = id;
            this.name = name;
            this.defeat = defeat;
            this.optional = optional;
            this.inactive = inactive;
        }

        boolean holds() {
            return ClearRule.holdsTheClear(defeat != null, ClearRule.removesSelf(defeat), optional, inactive);
        }
    }

    @SuppressWarnings("unchecked")
    private static Array<DialogData> dialog(String json) {
        if (json == null || json.isEmpty()) return null;
        Json parser = new Json();
        parser.setIgnoreUnknownFields(true);
        return parser.fromJson(Array.class, DialogData.class, json);
    }

    private static Map<String, String> props(Element object) {
        Map<String, String> out = new LinkedHashMap<>();
        NodeList list = object.getElementsByTagName("property");
        for (int i = 0; i < list.getLength(); i++) {
            Element p = (Element) list.item(i);
            out.put(p.getAttribute("name"), p.hasAttribute("value") ? p.getAttribute("value") : p.getTextContent());
        }
        return out;
    }

    private static List<Element> objects(String map) throws Exception {
        Document doc = DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(new File(MAPS + map));
        NodeList list = doc.getElementsByTagName("object");
        List<Element> out = new ArrayList<>();
        for (int i = 0; i < list.getLength(); i++)
            out.add((Element) list.item(i));
        return out;
    }

    private static Map<Integer, Foe> enemies(String map) throws Exception {
        Map<Integer, Foe> out = new LinkedHashMap<>();
        for (Element o : objects(map)) {
            Map<String, String> p = props(o);
            if (!p.containsKey("enemy")) continue;
            int id = Integer.parseInt(o.getAttribute("id"));
            out.put(id, new Foe(id, p.get("enemy"), dialog(p.get("defeatDialog")),
                    Boolean.parseBoolean(p.get("optionalForClear")), Boolean.parseBoolean(p.get("inactive"))));
        }
        return out;
    }

    private static Array<DialogData> dialogOf(String map, int objectId) throws Exception {
        for (Element o : objects(map))
            if (o.getAttribute("id").equals(String.valueOf(objectId)))
                return dialog(props(o).get("dialog"));
        throw new AssertionError("no object " + objectId + " in " + map);
    }

    /** Runs a dialog option's actions the way MapDialog does for these two: delete removes, activate wakes. */
    private static void apply(DialogData option, Map<Integer, Foe> foes) {
        for (DialogData.ActionData a : option.action) {
            if (a.deleteMapObject > 0) foes.remove(a.deleteMapObject);
            if (a.activateMapObject > 0 && foes.containsKey(a.activateMapObject)) foes.get(a.activateMapObject).inactive = false;
        }
    }

    private static Set<Integer> holders(Map<Integer, Foe> foes) {
        Set<Integer> out = new TreeSet<>();
        for (Foe f : foes.values())
            if (f.holds()) out.add(f.id);
        return out;
    }

    @Test
    public void theTempleIsNotClearOnEntryAndItsOpposingFightersHoldIt() throws Exception {
        String map = "fallen_empires/svyelunite_temple.tmx";
        Map<Integer, Foe> foes = enemies(map);
        Set<Integer> fighters = new TreeSet<>(), talkers = new TreeSet<>();
        for (Foe f : foes.values())
            (ClearRule.removesSelf(f.defeat) ? fighters : talkers).add(f.id);
        AssertJUnit.assertEquals(35, fighters.size());
        AssertJUnit.assertEquals(35, talkers.size());
        // Before a side is chosen nothing has been beaten: the temple must not read as cleared.
        AssertJUnit.assertEquals("the temple read as cleared before a single fight", fighters, holders(foes));

        // The first entry on the quest's side 1 (object 19101, "You enter Svyelunite Temple..."): the own side's fighters
        // leave, the opposing side's wake. Exactly those hold the clear; no talker ever does.
        DialogData entry = null;
        for (DialogData node : dialogOf(map, 19101))
            if (node.text != null && node.text.startsWith("You enter")) { entry = node; break; }
        AssertJUnit.assertNotNull(entry);
        apply(entry.options[0], foes);
        Set<Integer> woken = new TreeSet<>();
        for (DialogData.ActionData a : entry.options[0].action)
            if (a.activateMapObject > 0 && fighters.contains(a.activateMapObject)) woken.add(a.activateMapObject);
        AssertJUnit.assertTrue(woken.size() >= 17);
        AssertJUnit.assertEquals(woken, holders(foes));
        for (int t : talkers)
            if (foes.containsKey(t)) AssertJUnit.assertFalse(foes.get(t).name + " (a talker) held the clear", foes.get(t).holds());
    }

    @Test
    public void mazeOnesSleepingWarcallerIsOptionalUntilWoken() throws Exception {
        String map = "maze/maze_2.tmx";
        Map<Integer, Foe> foes = enemies(map);
        Foe warcaller = foes.get(57);
        AssertJUnit.assertEquals("Minotaur Warcaller", warcaller.name);
        AssertJUnit.assertTrue(warcaller.inactive);
        AssertJUnit.assertTrue("maze_2.tmx lost its optionalForClear mark", warcaller.optional);
        AssertJUnit.assertFalse("a statue the player never woke held the maze's clear", warcaller.holds());
        AssertJUnit.assertTrue("a plain Minotaur stopped holding the clear", foes.get(76).holds());
        apply(dialogOf(map, 58).get(0).options[0], foes); // walking into its trigger wakes it
        AssertJUnit.assertFalse(warcaller.inactive);
        AssertJUnit.assertTrue("the woken Warcaller does not hold the clear", warcaller.holds());
    }

    @Test
    public void aNoRotateVenueHoldsItsClearUntilItsDuelistsAreBeaten() throws Exception {
        Map<Integer, Foe> foes = enemies("evilgrove/Court_of_Paliano.tmx");
        int duelists = 0;
        for (Foe f : foes.values())
            if (f.defeat != null) {
                duelists++;
                AssertJUnit.assertTrue(f.name + " left the Court cleared while still standing", f.holds());
            }
        AssertJUnit.assertEquals(5, duelists);
    }

    @Test
    public void theRuleItself() {
        AssertJUnit.assertTrue("a plain enemy", ClearRule.holdsTheClear(false, false, false, false));
        AssertJUnit.assertTrue("a sleeping plain enemy, as before", ClearRule.holdsTheClear(false, false, false, true));
        AssertJUnit.assertTrue("an enemy whose defeat removes it", ClearRule.holdsTheClear(true, true, false, false));
        AssertJUnit.assertFalse("a defeatDialog that leaves it standing", ClearRule.holdsTheClear(true, false, false, false));
        AssertJUnit.assertFalse("optional and asleep", ClearRule.holdsTheClear(true, true, true, true));
        AssertJUnit.assertTrue("optional but awake", ClearRule.holdsTheClear(true, true, true, false));
    }
}
