package net.sourceforge.kolmafia.maximizer;

import static net.sourceforge.kolmafia.modifiers.DoubleModifier.*;
import java.util.Map;
import net.sourceforge.kolmafia.AdventureResult;
import net.sourceforge.kolmafia.Modifiers;
import net.sourceforge.kolmafia.equipment.Slot;
import net.sourceforge.kolmafia.modifiers.DoubleModifier;
import net.sourceforge.kolmafia.modifiers.DerivedModifier;
import net.sourceforge.kolmafia.persistence.AdventureDatabase;
import net.sourceforge.kolmafia.persistence.EquipmentDatabase;
import net.sourceforge.kolmafia.KoLCharacter;

/** Only app searches opt in. Each evaluator snapshots its assumptions once. */
public final class KolmobDamage implements AutoCloseable {
  private static final ThreadLocal<KolmobDamage> ACTIVE = new ThreadLocal<>();
  private final KolmobDamage previous;
  private final int defense;

  final boolean combat;
  public KolmobDamage(boolean combat) {
    this.combat = combat;
    previous = ACTIVE.get();
    var area = AdventureDatabase.getAreaCombatData(Modifiers.currentLocation == null ? "" : Modifiers.currentLocation);
    int[] defenses = area == null ? new int[0] : area.getMonsters().stream()
        .mapToInt(m -> m.getDefense()).filter(d -> d > 0).sorted().toArray();
    defense = defenses.length == 0 ? 0 : defenses[defenses.length / 2];
    ACTIVE.set(this);
  }

  public void close() {
    if (previous == null) ACTIVE.remove();
    else ACTIVE.set(previous);
  }

  static KolmobDamage active() { return ACTIVE.get(); }

  // Estimate an ordinary hit, not a specific skill, crit or post-resistance result.
  // With no location, model an evenly matched opponent. Keep that reference fixed
  // across the search so a stat improvement can still change the hit estimate.
  private final int meleeReference = KoLCharacter.getAdjustedMuscle();
  private final int rangedReference = KoLCharacter.getAdjustedMoxie();

  private double hit(Modifiers mods, Map<Slot, AdventureResult> gear, boolean ranged) {
    var weapon = gear.get(Slot.WEAPON);
    // Isolated modifier/slot comparisons have no weapon context. Keep the native
    // reference hit here. Full speculation supplies a weapon or UNEQUIP.
    if (weapon == null) return 100;
    int power = weapon == null || weapon.getItemId() <= 0 ? 0 : EquipmentDatabase.getPower(weapon.getItemId());
    int stat = mods.predict().get(ranged ? DerivedModifier.BUFFED_MOX : DerivedModifier.BUFFED_MUS);
    int target = defense > 0 ? defense : ranged ? rangedReference : meleeReference;
    return Math.max(1, power * 0.15) + Math.max(0, stat - target);
  }

  double percent(Modifiers mods, Map<Slot, AdventureResult> gear, boolean ranged, double pct) {
    return pct == 0 ? 0 : hit(mods, gear, ranged) * pct / 100.0;
  }


  // Stable KoL item IDs, independent of displayed names. Count one modeled repeat,
  // never convert resistance, unrelated elements or a similar name into damage.
  private record Channel(int id, DoubleModifier hit, DoubleModifier spell) {}
  private static final Channel[] CHANNELS = {
    new Channel(12494, WEAPON_DAMAGE, RANGED_DAMAGE),
    new Channel(12495, HOT_DAMAGE, HOT_SPELL_DAMAGE),
    new Channel(12496, COLD_DAMAGE, COLD_SPELL_DAMAGE),
    new Channel(12497, STENCH_DAMAGE, STENCH_SPELL_DAMAGE),
    new Channel(12498, SPOOKY_DAMAGE, SPOOKY_SPELL_DAMAGE),
    new Channel(12499, SLEAZE_DAMAGE, SLEAZE_SPELL_DAMAGE)
  };
  // One insignia converts the whole weapon-element pool. Multiple competing
  // conversions have no assumed precedence. Never convert spell bonuses.
  private static final DoubleModifier[] ELEMENTS = {
      HOT_DAMAGE, COLD_DAMAGE, SPOOKY_DAMAGE, STENCH_DAMAGE, SLEAZE_DAMAGE
  };
  private static final Slot[] SLOTS = {Slot.ACCESSORY1, Slot.ACCESSORY2, Slot.ACCESSORY3};
  private static Channel channel(int id) {
    int index = id - 12494;
    return index >= 0 && index < CHANNELS.length ? CHANNELS[index] : null;
  }

  private static double weight(MaximizerExpression goal, DoubleModifier mod) {
    // Preserve native caps and stat requirements. A repeat isn't a flat modifier.
    if (Double.isFinite(goal.max.get(mod))) return 0;
    return Math.max(0, goal.weight.getOrDefault(mod, 0.0));
  }

  boolean candidate(int id, MaximizerExpression goal) {
    if (id == 5884) return weight(goal, WEAPON_DAMAGE) > 0;
    if (id >= 9670 && id <= 9674) {
      double target = weight(goal, ELEMENTS[id - 9670]);
      if (target == 0) return false;
      for (var element : ELEMENTS) if (weight(goal, element) < target) return true;
      int buckle = switch (id) { case 9672 -> 12498; case 9673 -> 12497; default -> 12495 + id - 9670; };
      return net.sourceforge.kolmafia.session.InventoryManager.hasItem(buckle);
    }
    Channel c = channel(id);
    return c != null && (weight(goal, c.hit) > 0 || weight(goal, c.spell) > 0);
  }

  private double value(Modifiers mods, Map<Slot, AdventureResult> gear, DoubleModifier mod, MaximizerExpression goal) {
    double w = weight(goal, mod);
    if (w == 0) return 0;
    double amount = mods.getDouble(mod);
    if (mod == WEAPON_DAMAGE || mod == RANGED_DAMAGE) {
      amount += hit(mods, gear, mod == RANGED_DAMAGE) * (1 + mods.getDouble(
          mod == WEAPON_DAMAGE ? WEAPON_DAMAGE_PCT : RANGED_DAMAGE_PCT) / 100.0);
    }
    return w * Math.max(0, amount);
  }

  double points(Modifiers mods, Map<Slot, AdventureResult> gear, MaximizerExpression goal,
      Map<String, Double> details) {
    if (gear.isEmpty()) return 0;
    if (details != null && (weight(goal, WEAPON_DAMAGE) > 0 || weight(goal, RANGED_DAMAGE) > 0)) {
      details.put("Estimated base hit", hit(mods, gear, weight(goal, RANGED_DAMAGE) > weight(goal, WEAPON_DAMAGE)));
      details.put("Area defense", (double) defense);
    }
    double total = 0;
    int conversion = -1;
    boolean swordBonus = false;
    for (Slot slot : SLOTS) {
      var item = gear.get(slot);
      if (item == null) continue;
      int id = item.getItemId();
      if (id >= 9670 && id <= 9674) conversion = conversion == -1 ? id - 9670 : -2;
      if (id == 5884) {
        var weapon = gear.get(Slot.WEAPON);
        swordBonus = weapon != null && weapon.getItemId() > 0
            && EquipmentDatabase.isSword(weapon.getItemId());
      }
    }
    if (swordBonus && weight(goal, WEAPON_DAMAGE) > 0) {
      double bonus = value(mods, gear, WEAPON_DAMAGE, goal);
      total += bonus;
      if (details != null) details.put("Special · Skeletal scabbard", bonus);
    }
    if (conversion >= 0 && (weight(goal, HOT_DAMAGE) + weight(goal, COLD_DAMAGE) + weight(goal, SPOOKY_DAMAGE) + weight(goal, STENCH_DAMAGE) + weight(goal, SLEAZE_DAMAGE) > 0)) {
      double pool = 0, before = 0;
      for (var element : ELEMENTS) {
        pool += mods.getDouble(element);
        before += weight(goal, element) * mods.getDouble(element);
      }
      double delta = pool * weight(goal, ELEMENTS[conversion]) - before;
      total += delta;
      if (details != null) {
        details.put("Special · Converted to " + ELEMENTS[conversion].getName(), delta);
        for (var element : ELEMENTS) {
          String label = element.getName().replace(" Damage", " weapon damage");
          details.put("Converted · " + label, element == ELEMENTS[conversion] ? pool : 0.0);
        }
      }
      // Use a local copy for repeats, leaving the native speculation untouched.
      mods = new Modifiers(mods);
      for (var element : ELEMENTS) mods.setDouble(element, element == ELEMENTS[conversion] ? pool : 0);
    }
    int used = 0;
    for (Slot slot : SLOTS) {
      var item = gear.get(slot);
      if (item == null) continue;
      Channel c = channel(item.getItemId());
      if (c == null) continue;
      int bit = 1 << (c.id - 12494);
      if ((used & bit) != 0) continue;
      used |= bit;
      double score = Math.max(value(mods, gear, c.hit, goal), value(mods, gear, c.spell, goal));
      if (swordBonus && c.id == 12494) score = Math.max(score, 2 * value(mods, gear, WEAPON_DAMAGE, goal));
      total += score;
      if (details != null) details.put("Repeat · " + item.getName(), score);
    }
    return total;
  }
}
