package net.sourceforge.kolmafia.maximizer;

import static net.sourceforge.kolmafia.modifiers.DoubleModifier.*;
import java.util.Map;
import java.util.HashMap;
import java.util.Locale;
import java.util.regex.Pattern;
import net.sourceforge.kolmafia.AdventureResult;
import net.sourceforge.kolmafia.Modifiers;
import net.sourceforge.kolmafia.equipment.Slot;
import net.sourceforge.kolmafia.modifiers.BooleanModifier;
import net.sourceforge.kolmafia.modifiers.DoubleModifier;
import net.sourceforge.kolmafia.persistence.AdventureDatabase;

/** Cross-item effects absent from native modifiers. All values are goal points, not guaranteed damage. */
public final class KolmobSpecial {
  public static String notes(int id) { return KolmobNotes.get(id); }
  private final MaximizerExpression goal;
  private final boolean convert, swords;
  private final Map<Slot, CheckedItem> partners = new java.util.EnumMap<>(Slot.class);
  private final Map<Slot, Double> potentials = new java.util.EnumMap<>(Slot.class);
  private static final DoubleModifier[] COLORS = {HOT_DAMAGE, COLD_DAMAGE, SPOOKY_DAMAGE, STENCH_DAMAGE, SLEAZE_DAMAGE};
  private static boolean owned(int id) {
    return net.sourceforge.kolmafia.session.InventoryManager.hasItem(id)
        || net.sourceforge.kolmafia.KoLCharacter.hasEquipped(net.sourceforge.kolmafia.objectpool.ItemPool.get(id,1));
  }

  boolean partner(Slot slot, CheckedItem item, Modifiers mods) {
    if (!convert && !swords) return false;
    double potential = 0;
    if (convert) for (var color : COLORS) potential += mods.getDouble(color);
    if (swords && (slot == Slot.WEAPON || slot == Evaluator.WEAPON_1H) && net.sourceforge.kolmafia.persistence.EquipmentDatabase.isSword(item.getItemId()))
      potential += 0.15 * net.sourceforge.kolmafia.persistence.EquipmentDatabase.getPower(item.getItemId())
          + mods.getDouble(WEAPON_DAMAGE);
    if (potential <= potentials.getOrDefault(slot, 0.0)) return false;
    potentials.put(slot, potential);
    partners.put(slot, item);
    return true;
  }

  void promotePartners() {
    for (var item : partners.values()) {
      item.automaticFlag = true;
      item.conditionalFlag = true;
    }
    partners.clear();
    potentials.clear();
  }
  private final boolean combat;
  private final double defense, physical, experience, items, attackWeight;
  private final Map<DoubleModifier, Double> targets = new HashMap<>();
  private final Map<Integer, Rule> rules = new HashMap<>();
  private static final Pattern CRIT = Pattern.compile("On Critical: Deals (\\d+)-(\\d+) (Hot|Cold|Stench|Spooky|Sleaze|additional) [dD]amage");
  private static final Pattern BLOCK = Pattern.compile("(\\d+)% Chance to avoid an enemy attack|Deflects (\\d+)% of enemy attacks|Reduce all damage taken from monster attacks by (\\d+)%");
  private static final Slot[] WORN = {Slot.HAT, Slot.CONTAINER, Slot.SHIRT, Slot.PANTS, Slot.WEAPON,
      Slot.OFFHAND, Slot.ACCESSORY1, Slot.ACCESSORY2, Slot.ACCESSORY3};
  private record Rule(double fixed, double onCrit, double block) {}
  private static final Rule NONE = new Rule(0,0,0);
  private double w(DoubleModifier d) {
    return Double.isFinite(goal.max.getOrDefault(d, Double.POSITIVE_INFINITY)) ? 0 :
        Math.max(0, goal.weight.getOrDefault(d, 0.0));
  }

  KolmobSpecial(MaximizerExpression goal, boolean combat) {
    this.goal = goal;
    this.combat = combat;
    swords = w(WEAPON_DAMAGE) > 0 && owned(5884);
    boolean found = false;
    for (int i=0; i<COLORS.length; i++)
      if (w(COLORS[i]) > 0 && owned(9670+i)) found = true;
    convert = found;
    defense = combat ? w(DAMAGE_REDUCTION) : 0;
    physical = Math.max(w(WEAPON_DAMAGE), w(RANGED_DAMAGE));
    attackWeight = Math.max(physical, w(SPELL_DAMAGE));
    experience = w(EXPERIENCE);
    items = w(ITEMDROP);
    if (!combat && items == 0) return;
    var zone = Modifiers.currentLocation;
    var area = zone == null || zone.isBlank() ? null : AdventureDatabase.getAreaCombatData(zone);
    if (area == null || area.getMonsters().isEmpty()) return;
    double share = 1.0 / area.getMonsters().size();
    for (var monster : area.getMonsters()) {
      var type = switch (monster.getPhylum()) {
        case MER_KIN -> MERKIN_DAMAGE;
        case UNDEAD -> UNDEAD_DAMAGE;
        case ORC -> ORC_DAMAGE;
        default -> null;
      };
      if (type != null) targets.merge(type, share, Double::sum);
      var name = monster.getName().toLowerCase(Locale.ROOT);
      if (name.contains("bugbear")) targets.merge(BUGBEAR_DAMAGE, share, Double::sum);
      if (name.contains("skeleton")) targets.merge(SKELETON_DAMAGE, share, Double::sum);
      if (name.contains("zombie")) targets.merge(ZOMBIE_DAMAGE, share, Double::sum);
      if (name.contains("vampire")) targets.merge(VAMPIRE_DAMAGE, share, Double::sum);
      if (name.contains("werewolf")) targets.merge(WEREWOLF_DAMAGE, share, Double::sum);
      if (name.contains("ghost")) targets.merge(GHOST_DAMAGE, share, Double::sum);
      if (name.matches(".*\\bseal\\b.*") && !name.contains("seal clubber"))
        targets.merge(SEAL_DAMAGE, share, Double::sum);
    }
  }

  private Rule parse(int id) {
    String note = KolmobNotes.get(id);
    if (note.isEmpty()) return NONE;
    var critical = CRIT.matcher(note);
    if (critical.find()) {
      double weight = critical.group(3).equals("additional") ? physical :
          w(DoubleModifier.valueOf(critical.group(3).toUpperCase(Locale.ROOT) + "_DAMAGE"));
      return new Rule(0, weight * (Integer.parseInt(critical.group(1)) + Integer.parseInt(critical.group(2))) / 2, 0);
    }
    if (note.contains("Deals 1,000 extra damage on Critical Hit")) return new Rule(0, 1000 * physical, 0);
    if (note.contains("+1-3 Stat(s) per Fight")) return new Rule(2 * experience, 0, 0);
    if (note.contains("+200% Item Drops from Seals"))
      return new Rule(200 * items * targets.getOrDefault(SEAL_DAMAGE, 0.0), 0, 0);
    if (!combat) return NONE;
    var block = BLOCK.matcher(note);
    if (block.find()) return new Rule(0,0, Double.parseDouble(block.group().replaceAll("[^0-9]", "")) / 100);
    if (note.contains("staggers your enemies at the start of combat")) return new Rule(12 * defense,0,0);
    if (note.contains("Successful melee hit restores 5-10 HP") && w(WEAPON_DAMAGE)>0)
      return new Rule(7.5 * (w(HP_REGEN_MIN) + w(HP_REGEN_MAX)), 0, 0);
    if (note.contains("3-24 HP on Critical Hit")) return new Rule(0,13.5 * (w(HP_REGEN_MIN) + w(HP_REGEN_MAX)),0);
    if (note.contains("3-24 MP on Critical Hit")) return new Rule(0,13.5 * (w(MP_REGEN_MIN) + w(MP_REGEN_MAX)),0);
    return NONE;
  }

  private Rule rule(int id) {
    if (id <= 0) return NONE;
    Rule r = rules.get(id);
    if (r == null) { r = parse(id); rules.put(id, r); }
    return r;
  }

  boolean needsPartners(int id) { return affectsBounds() && rule(id).onCrit > 0; }

  private static double add(Map<String,Double> out, String key, double value) {
    if (out != null && value != 0) out.merge("Special · " + key, value, Double::sum);
    return value;
  }

  private double points(Modifiers m, Map<Slot, AdventureResult> gear, Map<String, Double> out) {
    if (gear.isEmpty() && !combat) return 0;
    double score = 0;
    if (combat) {
      // Utility weights for effects without a damage unit. Cap opening defense so
      // a 401-point first-hit shield does not outweigh the rest of an outfit.
      double utility = Math.min(30, m.getDouble(FIRST_HIT_DAMAGE_REDUCTION)) * 0.5
          + 12 * Math.min(2, m.getDouble(AVOID_ATTACK))
          + (m.getBoolean(BooleanModifier.NEGATIVE_STATUS_RESIST) ? 4 : 0);
      score += add(out, "Opening defense and status protection", defense * utility);
      if (physical > 0) {
        double accuracy = (m.getBoolean(BooleanModifier.ATTACKS_CANT_MISS) ? 6 : 0)
            + (m.getBoolean(BooleanModifier.NEVER_FUMBLE) ? 1 : 0)
            + (m.getBoolean(BooleanModifier.WEAKENS) ? 3 : 0)
            + (m.getBoolean(BooleanModifier.HIT_CAUSES_BLEEDING) ? 2 : 0)
            + (m.getBoolean(BooleanModifier.WEAKENS_MONSTER_ON_CRITICAL_HIT) ? 3 * chance(m) : 0);
        score += add(out, "Accuracy and on-hit effects", accuracy * physical);
      }
      for (var entry : targets.entrySet()) {
        double value = m.getDouble(entry.getKey()) * entry.getValue() * attackWeight;
        if (value != 0) score += add(out, entry.getKey().getName(), value);
      }
    }
    double unblocked = 1;
    boolean isolated = gear.containsKey(Slot.NONE) && gear.size()==1;
    for (int i=0; i < (isolated ? 1 : WORN.length); i++) {
      var item = gear.get(isolated ? Slot.NONE : WORN[i]);
      if (item == null) continue;
      Rule r = rule(item.getItemId());
      if (r == NONE) continue;
      double bonus = r.fixed + r.onCrit * chance(m) + 30 * defense * unblocked * r.block;
      unblocked *= 1 - r.block;
      if (bonus != 0) score += add(out, out == null ? "" : item.getName(), bonus);
    }
    return score;
  }

  private static double chance(Modifiers m) {
    return Math.max(0, Math.min(1, m.getDouble(CRITICAL_PCT) / 100));
  }

  boolean affectsBounds() {
    return combat || experience > 0 || physical > 0 || (items > 0 && targets.containsKey(SEAL_DAMAGE))
        || w(HOT_DAMAGE) + w(COLD_DAMAGE) + w(STENCH_DAMAGE) + w(SPOOKY_DAMAGE) + w(SLEAZE_DAMAGE) > 0;
  }

  double score(Modifiers m, Map<Slot, AdventureResult> gear, Map<String, Double> details) {
    if (!affectsBounds()) return 0;
    return points(m,gear,details);
  }
}
