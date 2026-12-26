package net.sourceforge.kolmafia;

import java.util.Locale;
import net.sourceforge.kolmafia.FamiliarData;

/** App-specific weighted combat goals, translated to native KoLmafia maximizer syntax. */
public final class KolGearGoals {
  private KolGearGoals() {}

  // HP/stats are usually much larger than direct damage or initiative bonuses.
  // Small HP/MP weights and a DA cap keep them from swamping offensive stats.
  private static final String DEFENSE =
      "0.18 hp, 0.08 mp, 0.45 init, 1.4 dr, 0.10 da 1000 max, 2 all res, 1.5 hp regen, 3 mp regen";
  private static final String MELEE =
      "0.8 muscle, 1.4 weapon damage, 0.7 elemental damage, 1 crit, -1 fumble";
  private static final String SPELL =
      "0.8 mysticality, 1.4 spell damage, 0.6 cold spell damage, 0.6 hot spell damage, "
          + "0.6 sleaze spell damage, 0.6 spooky spell damage, 0.6 stench spell damage, 1 spell crit, -2 mana cost";
  private static final String RANGED =
      "0.8 moxie, 1.4 ranged damage, 0.7 elemental damage, 1 crit, -1 fumble";

  /** Pure translation, also exercised against the pinned upstream parser in regression tests. */
  public static String expression(String goal, int primeIndex) {
    if (goal == null || !goal.startsWith("kolmob:")) return goal;
    String key = goal.substring(7).toLowerCase(Locale.ROOT);
    boolean sea = key.startsWith("sea-");
    if (sea) key = key.substring(4);
    if (key.endsWith(":keep")) key = key.substring(0, key.length() - 5);
    String style = switch (primeIndex) {
      case 1 -> SPELL;
      case 2 -> RANGED;
      default -> MELEE;
    };
    String expr = switch (key) {
      case "combat" -> DEFENSE + ", " + style;
      case "melee" -> DEFENSE + ", " + MELEE + ", melee";
      case "spell" -> DEFENSE + ", " + SPELL;
      case "ranged" -> DEFENSE + ", " + RANGED + ", -melee";
      case "survival" -> "0.4 hp, 0.3 moxie, 2 dr, 0.18 da 1000 max, 5 all res, 3 hp regen, 2 mp regen, 0.35 init";
      case "item" -> "item";
      case "meat" -> "meat";
      case "farm" -> "2 meat, 1 item";
      case "quest" -> DEFENSE + ", " + style + ", 0.9 item";
      case "more-combats" -> "combat rate, underwater combat rate";
      case "fewer-combats" -> "-combat rate, -underwater combat rate";
      case "gladiator" -> DEFENSE + ", " + MELEE + ", outfit \"Mer-kin Gladiatorial Gear\"";
      case "scholar" -> DEFENSE + ", " + SPELL + ", outfit \"Mer-kin Scholar's Vestments\"";
      default -> throw new IllegalArgumentException("Unknown KoLmob gear goal: " + goal);
    };
    return sea ? expr + ", sea" : expr;
  }

  public static boolean isSea(String goal) {
    return goal != null && goal.startsWith("kolmob:sea-");
  }

  public static String resolve(String goal) {
    String expr = expression(goal, KoLCharacter.getPrimeIndex());
    if (!isSea(goal) || goal.endsWith(":keep")) return expr;
    // The current familiar is always considered by the native maximizer.
    // Add only usable natural swimmers; don't scan hundreds of land familiars.
    StringBuilder out = new StringBuilder(expr);
    for (FamiliarData f : KoLCharacter.usableFamiliars()) {
      if (f.equals(KoLCharacter.getFamiliar()) || !f.canEquip() || !f.waterBreathing()) continue;
      String race = f.getRace();
      if (!race.isBlank() && !race.contains("\"")) out.append(", switch \"").append(race).append('"');
    }
    return out.toString();
  }
}
