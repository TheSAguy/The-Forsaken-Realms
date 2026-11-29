package forge.player;

import org.testng.annotations.Test;

import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** TFR round 1105: the per-save duel auto-yield list (save text, load, new run, Remove All). */
public class SaveScopedYieldsTest {
    private static final String SOUL_WARDEN = "Whenever another creature enters, you gain 1 life.";
    private static final String ODD_KEY = "Böse: pay {2}\nor sacrifice 50% = \"it\"";

    private static List<String> yields(AutoYieldStore s, AutoYieldStore.Tier t) {
        List<String> out = new ArrayList<>();
        for (String k : s.getYields(t)) out.add(k);
        return out;
    }

    private static AutoYieldStore filled() {
        AutoYieldStore s = new AutoYieldStore();
        s.setYield(AutoYieldStore.Tier.SESSION, SOUL_WARDEN, true);
        s.setYield(AutoYieldStore.Tier.SESSION, ODD_KEY, true);
        s.setTriggerDecision(AutoYieldStore.Tier.SESSION, "Draw a card.", AutoYieldStore.TriggerDecision.ACCEPT);
        s.setTriggerDecision(AutoYieldStore.Tier.SESSION, "You may sacrifice a land.", AutoYieldStore.TriggerDecision.DECLINE);
        return s;
    }

    @Test
    public void saveThenLoadGivesTheSameList() {
        AutoYieldStore saved = filled();
        saved.setTriggerDecisionsDisabled(true);
        String text = SaveScopedYields.encode(saved);

        AutoYieldStore loaded = new AutoYieldStore();
        SaveScopedYields.decode(loaded, text);

        assertThat(yields(loaded, AutoYieldStore.Tier.SESSION)).containsExactlyInAnyOrder(SOUL_WARDEN, ODD_KEY);
        assertThat(loaded.getTriggerDecision(AutoYieldStore.Tier.SESSION, "Draw a card."))
                .isEqualTo(AutoYieldStore.TriggerDecision.ACCEPT);
        assertThat(loaded.getTriggerDecision(AutoYieldStore.Tier.SESSION, "You may sacrifice a land."))
                .isEqualTo(AutoYieldStore.TriggerDecision.DECLINE);
        assertThat(loaded.isDisabled()).isFalse();
        assertThat(loaded.isTriggerDecisionsDisabled()).isTrue();
        assertThat(SaveScopedYields.counts(loaded).toString())
                .isEqualTo("yields=2 alwaysYes=1 alwaysNo=1 triggersDisabled");
        // the same list always saves the same text, whatever the set's order
        assertThat(SaveScopedYields.encode(loaded)).isEqualTo(text);
    }

    @Test
    public void anEmptyListSavesNothingAndASaveWithoutTheKeyLoadsEmpty() {
        assertThat(SaveScopedYields.encode(new AutoYieldStore())).isEmpty();

        AutoYieldStore s = filled();
        s.setDisabled(true);
        SaveScopedYields.decode(s, null); // an old save, or one whose list was empty
        assertThat(yields(s, AutoYieldStore.Tier.SESSION)).isEmpty();
        assertThat(s.getAutoTriggers(AutoYieldStore.Tier.SESSION)).isEmpty();
        assertThat(s.isDisabled()).isFalse();
    }

    @Test
    public void loadingAnotherSaveReplacesTheListAndLeavesTheDuelTiersAlone() {
        AutoYieldStore s = filled();
        s.setYield(AutoYieldStore.Tier.GAME, "Card (id=7): " + SOUL_WARDEN, true);
        s.setYield(AutoYieldStore.Tier.MATCH, SOUL_WARDEN, true);

        AutoYieldStore other = new AutoYieldStore();
        other.setYield(AutoYieldStore.Tier.SESSION, "Flying", true);
        SaveScopedYields.decode(s, SaveScopedYields.encode(other));

        assertThat(yields(s, AutoYieldStore.Tier.SESSION)).containsExactly("Flying");
        assertThat(s.getAutoTriggers(AutoYieldStore.Tier.SESSION)).isEmpty();
        assertThat(yields(s, AutoYieldStore.Tier.GAME)).hasSize(1);
        assertThat(yields(s, AutoYieldStore.Tier.MATCH)).hasSize(1);
    }

    @Test
    public void aNewRunEmptiesEverythingAndRemoveAllKeepsTheDisableBoxes() {
        AutoYieldStore newRun = filled();
        newRun.setDisabled(true);
        SaveScopedYields.clearSession(newRun, true);
        assertThat(SaveScopedYields.encode(newRun)).isEmpty();
        assertThat(newRun.isDisabled()).isFalse();

        AutoYieldStore reset = filled();
        reset.setDisabled(true);
        SaveScopedYields.clearSession(reset, false);
        assertThat(yields(reset, AutoYieldStore.Tier.SESSION)).isEmpty();
        assertThat(reset.getAutoTriggers(AutoYieldStore.Tier.SESSION)).isEmpty();
        assertThat(reset.isDisabled()).isTrue();
        assertThat(SaveScopedYields.encode(reset)).isEqualTo("!yields-off");
    }

    @Test
    public void unreadableLinesAreSkipped() {
        AutoYieldStore s = new AutoYieldStore();
        SaveScopedYields.decode(s, "garbage\nY:\nQ:x\nY:%zz\nY:Lifelink\n\nA:Scry+1.");
        assertThat(yields(s, AutoYieldStore.Tier.SESSION)).containsExactly("Lifelink");
        assertThat(s.getTriggerDecision(AutoYieldStore.Tier.SESSION, "Scry 1."))
                .isEqualTo(AutoYieldStore.TriggerDecision.ACCEPT);
    }
}
