package forge.ai.tfr;

import java.util.Map;
import java.util.Set;

import forge.game.GameEntity;
import forge.game.ability.ApiType;
import forge.game.card.Card;
import forge.game.player.Player;
import forge.game.spellability.SpellAbility;
import forge.game.spellability.TargetRestrictions;
import forge.game.zone.ZoneType;

/**
 * TFR round 1070, rule {@value #ID}: an ability whose only legal target is an opponent the rest of it just reads
 * (Tithe: "if target opponent controls more lands than you") targets that opponent.
 *
 * <p>Upstream #12858 (in the 11.18 merge, round 1049) moved 187 scripts from {@code Pump} to the new {@code TargetOnly}
 * API with a new {@code TargetOnlyAi}. Its general choice ({@code generic}) aims a non-hostile choice at the AI's own
 * things and keeps opponents as "forced" picks for a mandatory ability only. Tithe's choice is "target opponent", and
 * what follows (search for Plains) does not hurt that player, so every candidate is an opponent, nothing is preferred,
 * and the AI answers TargetingFailed: Tithe was never cast (0 casts on 52 castable turns in round 1064's scan; v1.29's
 * {@code PumpAi} targeted the opponent via {@code canOnlyTgtOpponent}).</p>
 *
 * <p>The review, only after the stock choice failed: every legal target is an opponent (a player), the ability has no
 * AILogic of its own, and nothing that follows acts on the chosen player except in a way that hurts them (Discard,
 * LoseLife, Mill ...). A follow-up that gives the player something (The Beamtown Bullies: a creature under their
 * control), lets them choose (GenericChoice, ChooseNumber), or branches where this review can't see, keeps the stock
 * refusal. The opponent with the most permanents and cards in hand is chosen (the counts these cards read).</p>
 *
 * <p>Hook: one line in {@code TargetOnlyAi.generic} (in {@code CORE_ENGINE_CHANGES.md}). Puzzles: P29 (Tithe is cast),
 * P29b (The Beamtown Bullies gives no creature away).</p>
 */
final class TargetOnlyReference {
    static final String ID = "target-only-reference";

    /** Follow-ups that hurt the player they act on: aiming them at the opponent is right. */
    private static final Set<ApiType> HURTS = Set.of(ApiType.Discard, ApiType.LoseLife, ApiType.Mill,
            ApiType.DealDamage, ApiType.Sacrifice, ApiType.Destroy, ApiType.DestroyAll, ApiType.Tap, ApiType.TapAll,
            ApiType.Debuff, ApiType.RemoveCounter, ApiType.Poison);

    /** Follow-ups whose result this review can't predict: never review past them. */
    private static final Set<ApiType> OPAQUE = Set.of(ApiType.Branch, ApiType.GenericChoice, ApiType.Charm,
            ApiType.ChooseNumber, ApiType.Vote, ApiType.TwoPiles, ApiType.ChooseCard, ApiType.ChoosePlayer);

    /** Parameters that describe, not act. */
    private static final Set<String> TEXT = Set.of("StackDescription", "SpellDescription", "TgtPrompt", "AILogic",
            "ValidTgts", "TargetType", "TargetMin", "TargetMax");

    private TargetOnlyReference() {
    }

    /** True when the rule chose an opponent as the target (set on {@code sa}). Called only after the stock choice failed. */
    static boolean choose(final Player ai, final SpellAbility sa) {
        if (!sa.usesTargeting() || sa.hasParam("AILogic") || !TfrAiRules.isOn(ID, ai)) {
            return false;
        }
        final TargetRestrictions tr = sa.getTargetRestrictions();
        Player pick = null;
        int pickCount = -1;
        int candidates = 0;
        for (final GameEntity e : tr.getAllCandidates(sa)) {
            if (!sa.canTarget(e)) {
                continue;
            }
            if (!(e instanceof Player p) || !ai.isOpponentOf(p)) {
                return false; // a card or a friendly player is a candidate: the stock choice had its say
            }
            candidates++;
            final int count = p.getCardsIn(ZoneType.Battlefield).size() + p.getCardsIn(ZoneType.Hand).size();
            if (count > pickCount) {
                pick = p;
                pickCount = count;
            }
        }
        if (pick == null || candidates == 0 || !readsOnly(sa)) {
            return false;
        }
        sa.resetTargets();
        sa.getTargets().add(pick);
        if (!sa.isMinTargetChosen()) {
            sa.resetTargets();
            return false;
        }
        final Card host = sa.getHostCard();
        TfrAiRules.firedOnce(ID, ai, ID + ":" + (host == null ? sa.getId() : host.getId()),
                (host == null ? "ability" : host.getName()) + " (only an opponent to choose; the stock choice failed)",
                "targets " + pick.getName());
        return true;
    }

    /**
     * Whether nothing in the ability acts on the chosen player except to hurt them: the root keeps no reference to the
     * target (RememberObjects, Imprint ...), and each follow-up that names the target is one that hurts.
     */
    static boolean readsOnly(final SpellAbility sa) {
        if (namesTarget(sa.getMapParams())) {
            return false;
        }
        for (SpellAbility s = sa.getSubAbility(); s != null; s = s.getSubAbility()) {
            final ApiType api = s.getApi();
            if (api == null || OPAQUE.contains(api) || s.usesTargeting() && api == ApiType.TargetOnly) {
                return false;
            }
            if (namesTarget(s.getMapParams()) && !HURTS.contains(api)) {
                return false;
            }
        }
        return true;
    }

    private static boolean namesTarget(final Map<String, String> params) {
        for (final Map.Entry<String, String> p : params.entrySet()) {
            if (TEXT.contains(p.getKey()) || p.getKey().startsWith("SubAbility")) {
                continue;
            }
            final String v = p.getValue();
            if (v != null && (v.contains("Targeted") || v.contains("ParentTarget"))) {
                return true;
            }
        }
        return false;
    }
}
