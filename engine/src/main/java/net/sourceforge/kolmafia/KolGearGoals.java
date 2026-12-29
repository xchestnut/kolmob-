package net.sourceforge.kolmafia;

import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Pattern;
import net.sourceforge.kolmafia.persistence.AdventureDatabase;
import net.sourceforge.kolmafia.persistence.ItemFinder;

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

  // The Sea's class-specific backs have incidental land stats, but their signature combat
  // benefits are underwater-only. All automatic land outfits reserve these for Sea builds.
  // This is intentionally not a ban on all items with an incidental underwater bonus.
  private static final List<String> SEA_COMBAT_BACKS = List.of("sea mantle", "sea cape", "sea shawl");

  private static final Set<String> ELEMENTAL_DAMAGE_GOALS = Set.of(
      "hot-damage", "cold-damage", "spooky-damage", "stench-damage", "sleaze-damage",
      "hot-spell-damage", "cold-spell-damage", "spooky-spell-damage", "stench-spell-damage", "sleaze-spell-damage");

  private static final Pattern EQUIP_TERM =
      Pattern.compile("(?i)^([+-]?\\s*[0-9.]*)\\s*equip\\s+(.+)$");

  private record SeaBackConstraints(Set<String> required, Set<String> forbidden) {}

  private static String[] terms(String expr) {
    return expr.split(",(?=(?:[^\"]*\"[^\"]*\")*[^\"]*$)");
  }

  /** Respect native explicit equip/unequip terms, including quoted names and item IDs. */
  private static SeaBackConstraints seaBackConstraints(String expr) {
    Set<String> required = new HashSet<>();
    Set<String> forbidden = new HashSet<>();
    for (String term : terms(expr)) {
      String directive = term.trim();
      if (directive.startsWith("\"") && directive.endsWith("\""))
        directive = directive.substring(1, directive.length() - 1).trim();
      var matcher = EQUIP_TERM.matcher(directive);
      if (!matcher.matches()) continue;
      String weight = matcher.group(1).trim();
      boolean positive;
      try {
        positive = weight.isEmpty() || weight.equals("+")
            || (!weight.equals("-") && Double.parseDouble(weight) > 0);
      } catch (NumberFormatException ignored) {
        continue; // Native parser will give the actual syntax error.
      }
      String operand = matcher.group(2).trim();
      if (operand.startsWith("\"") && operand.endsWith("\""))
        operand = operand.substring(1, operand.length() - 1);
      // Use the same item resolution as Mafia's equip directive, not substring
      // matching on the whole goal (which could confuse item names with Sea mode).
      var match = ItemFinder.getFirstMatchingItemWithMode(operand, ItemFinder.Match.EQUIP);
      if (match == null) continue;
      String name = match.item().getName().toLowerCase(Locale.ROOT);
      if (SEA_COMBAT_BACKS.contains(name))
        (positive ? required : forbidden).add(name);
    }
    return new SeaBackConstraints(required, forbidden);
  }

  /** The postcondition checked when the user equips a complete proposed outfit. */
  public static List<String> excludedSeaBacks(String goal, String resolved) {
    if (resolved == null || resolved.isBlank() || seaScoring(goal, resolved)) return List.of();
    var constraints = seaBackConstraints(resolved);
    return SEA_COMBAT_BACKS.stream().filter(name -> !constraints.required().contains(name)).toList();
  }

  /**
   * One policy for ALL land maximizer expressions, including raw meat/item drop presets,
   * custom weighted farming goals, rollover and previously saved expressions. A native
   * -equip constraint removes the piece from both the search and an already-worn outfit.
   * Explicitly requested Sea gear and explicit Sea goals are intentional overrides.
   */
  private static String guardLandExpression(String goal, String expr) {
    if (expr == null || expr.isBlank() || seaScoring(goal, expr)) return expr;
    var constraints = seaBackConstraints(expr);
    for (String back : SEA_COMBAT_BACKS) {
      if (!constraints.required().contains(back) && !constraints.forbidden().contains(back))
        expr += ", -equip \"" + back + "\"";
    }
    return expr;
  }

  /** Translate app goals, then enforce the shared land policy before the native search. */
  public static String expression(String goal, int primeIndex) {
    if (goal == null || !goal.startsWith("kolmob:")) {
      // Older app versions called this "mainstat exp", which the native parser
      // does not recognize. Its experience evaluator already scores prime-stat XP.
      String expr = goal != null && goal.trim().equalsIgnoreCase("mainstat exp") ? "exp" : goal;
      return guardLandExpression(goal, expr);
    }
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
      case "more-combats" -> sea ? "combat rate, underwater combat rate" : "combat rate";
      case "fewer-combats" -> sea ? "-combat rate, -underwater combat rate" : "-combat rate";
      case "gladiator" -> DEFENSE + ", " + MELEE + ", outfit \"Mer-kin Gladiatorial Gear\"";
      case "scholar" -> DEFENSE + ", " + SPELL + ", outfit \"Mer-kin Scholar's Vestments\"";
      default -> {
        if (ELEMENTAL_DAMAGE_GOALS.contains(key)) yield key.replace('-', ' ');
        throw new IllegalArgumentException("Unknown KoLmob gear goal: " + goal);
      }
    };
    if (expr.startsWith(DEFENSE) || key.equals("survival")) {
      expr += ", 3 damage aura, 1.5 thorns";
      if (expr.contains("weapon damage") || expr.contains("ranged damage"))
        expr += ", 0.6 reduce enemy defense, 0.05 poison chance";
      if (expr.contains("spell damage")) expr += ", -2 combat mana cost";
    }
    return sea ? expr + ", sea" : guardLandExpression(goal, expr);
  }

  public static boolean isSea(String goal) {
    return goal != null && goal.startsWith("kolmob:sea-");
  }

  /** Recognize the native sea directive, not item names such as "sea mantle". */
  public static boolean seaScoring(String goal, String resolved) {
    if (isSea(goal)) return true;
    if (resolved == null) return false;
    // Split only on commas outside quoted operands. Match the entire native sea term.
    for (String term : terms(resolved)) {
      if (term.trim().matches("(?i)[+-]?\\s*(?:[0-9]*\\.?[0-9]+)?\\s*(?:sea|\"sea\")")) return true;
    }
    return false;
  }

  /**
   * Scoped location for the app's maximizer. Generic goals must never inherit a Sea location.
   * Keep a known land location (for valid land-specific equipment); otherwise use Mafia's
   * neutral environment. Explicit Sea goals use real underwater adventure data.
   */
  public static final class ScoringContext implements AutoCloseable {
    private final String oldLocation = Modifiers.currentLocation;
    private final String oldZone = Modifiers.currentZone;
    private final double oldML = Modifiers.currentML;
    private final boolean sea;
    private final String label;
    private final net.sourceforge.kolmafia.maximizer.KolmobDamage damage;

    private ScoringContext(String goal, String resolved, String seaLocation) {
      this.sea = seaScoring(goal, resolved);
      if (sea) {
        String zone = seaLocation == null ? "" : seaLocation.trim();
        if (zone.isBlank()) {
          zone = goal != null && goal.contains("gladiator") ? "Mer-kin Colosseum"
              : goal != null && goal.contains("scholar") ? "Mer-kin Library"
              : AdventureDatabase.isUnderwater(oldLocation) ? oldLocation : "The Briny Deeps";
        }
        var location = AdventureDatabase.getAdventure(zone);
        if (location == null || !AdventureDatabase.isUnderwater(location.getAdventureName()))
          throw new IllegalArgumentException("Choose a valid underwater location.");
        Modifiers.setLocation(location);
        label = location.getAdventureName();
      } else if (oldLocation == null || oldLocation.isBlank() || AdventureDatabase.isUnderwater(oldLocation)) {
        // In particular, this zeros expressions such as [150*env(underwater)] in sea mantle.
        Modifiers.setLocation(null);
        label = "General land (no underwater bonuses)";
      } else {
        label = oldLocation;
      }
      damage = new net.sourceforge.kolmafia.maximizer.KolmobDamage(
          resolved != null && (resolved.startsWith(DEFENSE) || resolved.startsWith("0.4 hp, 0.3 moxie, 2 dr")));
    }

    public boolean sea() { return sea; }
    public String label() { return label; }

    @Override public void close() {
      // Do not change nextAdventure, selectedLocation, or where the character adventures.
      damage.close();
      Modifiers.currentLocation = oldLocation;
      Modifiers.currentZone = oldZone;
      Modifiers.currentML = oldML;
      KoLCharacter.recalculateAdjustments();
    }
  }

  public static ScoringContext scoringContext(String goal, String resolved, String seaLocation) {
    return new ScoringContext(goal, resolved, seaLocation);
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
