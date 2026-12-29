package net.sourceforge.kolmafia.maximizer;

import java.util.LinkedHashMap;
import java.util.Map;
import net.sourceforge.kolmafia.Modifiers;
import net.sourceforge.kolmafia.modifiers.BooleanModifier;
import net.sourceforge.kolmafia.modifiers.DerivedModifier;
import net.sourceforge.kolmafia.modifiers.DoubleModifier;

/** Read the actual best full speculation, not a sum of independent slot deltas. */
public final class KolmobMaximizerSummary {
  private KolmobMaximizerSummary() {}

  public record Outfit(double score, boolean failed, boolean playerUnderwater,
      boolean familiarUnderwater, String familiar, Map<String, Double> stats) {}

  public static Outfit current() {
    return describe(new MaximizerSpeculation());
  }

  public static Outfit best() {
    return describe(Maximizer.best);
  }

  private static Outfit describe(MaximizerSpeculation spec) {
    double score = spec.getScore();
    Modifiers mods = spec.calculate();
    var predicted = mods.predict();
    Map<String, Double> stats = new LinkedHashMap<>();
    Maximizer.eval.describeRepeats(mods, spec.equipment, stats);
    stats.put("Muscle", (double) predicted.get(DerivedModifier.BUFFED_MUS));
    stats.put("Mysticality", (double) predicted.get(DerivedModifier.BUFFED_MYS));
    stats.put("Moxie", (double) predicted.get(DerivedModifier.BUFFED_MOX));
    stats.put("HP", (double) predicted.get(DerivedModifier.BUFFED_HP));
    stats.put("MP", (double) predicted.get(DerivedModifier.BUFFED_MP));
    stats.put("Initiative %", mods.getDouble(DoubleModifier.INITIATIVE)
        + Math.min(0, mods.getDouble(DoubleModifier.INITIATIVE_PENALTY)));
    stats.put("Weapon damage", mods.getDouble(DoubleModifier.WEAPON_DAMAGE));
    stats.put("Weapon damage %", mods.getDouble(DoubleModifier.WEAPON_DAMAGE_PCT));
    stats.put("Ranged damage", mods.getDouble(DoubleModifier.RANGED_DAMAGE));
    stats.put("Spell damage", mods.getDouble(DoubleModifier.SPELL_DAMAGE));
    stats.put("Spell damage %", mods.getDouble(DoubleModifier.SPELL_DAMAGE_PCT));
    stats.put("Hot weapon damage", mods.getDouble(DoubleModifier.HOT_DAMAGE));
    stats.put("Hot spell damage", mods.getDouble(DoubleModifier.HOT_SPELL_DAMAGE));
    stats.put("Cold weapon damage", mods.getDouble(DoubleModifier.COLD_DAMAGE));
    stats.put("Cold spell damage", mods.getDouble(DoubleModifier.COLD_SPELL_DAMAGE));
    stats.put("Spooky weapon damage", mods.getDouble(DoubleModifier.SPOOKY_DAMAGE));
    stats.put("Spooky spell damage", mods.getDouble(DoubleModifier.SPOOKY_SPELL_DAMAGE));
    stats.put("Stench weapon damage", mods.getDouble(DoubleModifier.STENCH_DAMAGE));
    stats.put("Stench spell damage", mods.getDouble(DoubleModifier.STENCH_SPELL_DAMAGE));
    stats.put("Sleaze weapon damage", mods.getDouble(DoubleModifier.SLEAZE_DAMAGE));
    stats.put("Sleaze spell damage", mods.getDouble(DoubleModifier.SLEAZE_SPELL_DAMAGE));
    stats.put("Damage absorption", mods.getDouble(DoubleModifier.DAMAGE_ABSORPTION));
    stats.put("Damage reduction", mods.getDouble(DoubleModifier.DAMAGE_REDUCTION));
    stats.put("HP regen", (mods.getDouble(DoubleModifier.HP_REGEN_MIN) + mods.getDouble(DoubleModifier.HP_REGEN_MAX)) / 2);
    stats.put("MP regen", (mods.getDouble(DoubleModifier.MP_REGEN_MIN) + mods.getDouble(DoubleModifier.MP_REGEN_MAX)) / 2);
    stats.put("Item drop %", mods.getDouble(DoubleModifier.ITEMDROP) + Math.min(0, mods.getDouble(DoubleModifier.ITEMDROP_PENALTY)));
    stats.put("Meat drop %", mods.getDouble(DoubleModifier.MEATDROP) + Math.min(0, mods.getDouble(DoubleModifier.MEATDROP_PENALTY)));
    stats.put("Underwater combat rate", mods.getDouble(DoubleModifier.UNDERWATER_COMBAT_RATE));
    return new Outfit(score, spec.failed, mods.getBoolean(BooleanModifier.ADVENTURE_UNDERWATER),
        mods.getBoolean(BooleanModifier.UNDERWATER_FAMILIAR), spec.getFamiliar().getRace(), stats);
  }
}
