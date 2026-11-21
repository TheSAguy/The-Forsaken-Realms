package forge.ai.tfr;

import forge.ai.ComputerUtilCard;
import forge.game.ability.AbilityUtils;
import forge.game.card.Card;
import forge.game.card.CardCollection;
import forge.game.card.CardCollectionView;
import forge.game.card.CardLists;
import forge.game.keyword.Keyword;
import forge.game.player.Player;
import forge.game.spellability.SpellAbility;
import forge.game.zone.ZoneType;

/**
 * TFR round 1070, rule {@value #ID}: a "destroy all" follow-up that destroys what the spell's target names (Maelstrom
 * Pulse: "and all other permanents with the same name"; Turn to Slag: "all Equipment attached to that creature") is
 * judged on what it really destroys.
 *
 * <p>{@code DestroyAllAi.chkDrawback} builds its lists with {@code CardLists.getValidCards}, which cannot read a
 * {@code ValidCards$} that starts with {@code Targeted} / {@code TargetedCard} (only the effect's
 * {@code AbilityUtils.filterListByType} swaps it for the parent's target). So it sees no victim and answers
 * CantPlayAi, and the whole spell is never cast: Maelstrom Pulse, Turn to Slag, Eaten by Spiders, Echoing Ruin,
 * Wake of Destruction and the other scripts of this shape. Older than the 11.18 merge: v1.29 never cast Pulse either
 * (puzzle probes, round 1070).</p>
 *
 * <p>The review, only after the stock check refused: such a {@code ValidCards$} on a follow-up. It reads the victims the
 * way the effect does. None (Turn to Slag on a creature with no Equipment): the follow-up changes nothing, and the
 * spell's own AI already chose. Otherwise it drops what stock {@code DestroyAi} would not spend removal on
 * (indestructible cards, harmless creatures) and allows the spell when the opponents lose more (each card one plus its
 * mana value, so tokens count) than the AI and its allies; a Pulse that would also take the AI's own copies of the card
 * stays held.</p>
 *
 * <p>Hook: one line in {@code DestroyAllAi.chkDrawback} (in {@code CORE_ENGINE_CHANGES.md}). Puzzles: P30 (Maelstrom
 * Pulse kills a Serra Angel), P30b (Turn to Slag with no Equipment), P30c (Eaten by Spiders), P30e (Pulse on three
 * Saproling tokens), P30d (a Pulse that would
 * take two of the AI's own Angels stays held).</p>
 */
final class TargetedDestroyAll {
    static final String ID = "targeted-destroy-all";

    private TargetedDestroyAll() {
    }

    /** True when the rule lifts the stock refusal of this follow-up {@code sa} (a DestroyAll sub-ability). */
    static boolean allow(final Player ai, final SpellAbility sa) {
        final String valid = sa.getParam("ValidCards");
        if (valid == null || !valid.startsWith("Targeted") || sa.getParent() == null || !TfrAiRules.isOn(ID, ai)) {
            return false;
        }
        final CardCollectionView victims = AbilityUtils.filterListByType(ai.getGame().getCardsIn(ZoneType.Battlefield), valid, sa);
        final CardCollection theirs = new CardCollection();
        final CardCollection ours = new CardCollection();
        for (final Card c : victims) {
            (ai.isOpponentOf(c.getController()) ? theirs : ours).add(c);
        }
        final Card host = sa.getHostCard();
        final String name = host == null ? "ability" : host.getName();
        final String key = ID + ":" + (host == null ? sa.getId() : host.getId());
        if (victims.isEmpty()) {
            TfrAiRules.firedOnce(ID, ai, key, name + " (its destroy-all part hits nothing; stock read no victim)", "allowed");
            return true;
        }
        // what stock DestroyAi would not spend removal on: indestructible cards, creatures that can do nothing
        final CardCollection worth = ComputerUtilCard.withoutHarmlessCreatures(ai,
                CardLists.getNotKeyword(theirs, Keyword.INDESTRUCTIBLE));
        final int theirValue = value(worth);
        final int ourValue = value(CardLists.getNotKeyword(ours, Keyword.INDESTRUCTIBLE));
        if (worth.isEmpty() || ourValue >= theirValue) {
            return false;
        }
        TfrAiRules.firedOnce(ID, ai, key, name + " destroys " + theirs + (ours.isEmpty() ? "" : " and the AI's " + ours)
                + " (value " + theirValue + " vs " + ourValue + "; stock read no victim)", "allowed");
        return true;
    }

    /**
     * Each card counts one plus its mana value. Not {@code ComputerUtilCard.evaluatePermanentList} (mana value only):
     * there a token is worth 0, and a Pulse on three Saproling tokens would lose to nothing (P30e).
     */
    static int value(final CardCollectionView cards) {
        int v = 0;
        for (final Card c : cards) {
            v += 1 + c.getCMC();
        }
        return v;
    }
}
