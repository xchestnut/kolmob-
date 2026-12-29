package net.sourceforge.kolmafia;

import static org.junit.jupiter.api.Assertions.*;
import java.util.Locale;
import net.sourceforge.kolmafia.equipment.Slot;
import net.sourceforge.kolmafia.maximizer.Evaluator;
import net.sourceforge.kolmafia.maximizer.Maximizer;
import net.sourceforge.kolmafia.maximizer.MaximizerSpeculation;
import net.sourceforge.kolmafia.objectpool.ItemPool;
import net.sourceforge.kolmafia.persistence.ItemDatabase;
import net.sourceforge.kolmafia.modifiers.BooleanModifier;
import net.sourceforge.kolmafia.modifiers.DoubleModifier;
import net.sourceforge.kolmafia.persistence.AdventureDatabase;
import net.sourceforge.kolmafia.persistence.ModifierDatabase;
import net.sourceforge.kolmafia.preferences.Preferences;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** Run all of our new expressions through the real pinned maximizer parser. */
public class KolmobGearGoalsTest {
  @BeforeEach
  void reset() {
    KoLCharacter.reset("GearGoalsTest");
    KoLmafia.forceContinue();
  }

  @Test
  void presetsParseForEachClass() {
    for (int prime = 0; prime < 3; prime++) {
      for (String key : new String[]{"combat", "melee", "spell", "ranged", "survival",
          "sea-combat", "sea-melee", "sea-spell", "sea-ranged", "sea-survival", "sea-quest",
          "sea-item", "sea-meat", "sea-farm", "sea-more-combats", "sea-fewer-combats",
          "sea-gladiator", "sea-scholar"}) {
        KoLmafia.forceContinue();
        String expr = KolGearGoals.expression("kolmob:" + key, prime);
        new Evaluator(expr);
        assertTrue(KoLmafia.permitsContinue(), key + ": " + expr + ": " + KoLmafia.getLastMessage());
      }
    }
  }

  @Test
  void elementalPresetsScoreOnlyTheSelectedElementAndDamageKind() {
    var types = new DoubleModifier[]{DoubleModifier.HOT_DAMAGE, DoubleModifier.COLD_DAMAGE,
        DoubleModifier.SPOOKY_DAMAGE, DoubleModifier.STENCH_DAMAGE, DoubleModifier.SLEAZE_DAMAGE,
        DoubleModifier.HOT_SPELL_DAMAGE, DoubleModifier.COLD_SPELL_DAMAGE,
        DoubleModifier.SPOOKY_SPELL_DAMAGE, DoubleModifier.STENCH_SPELL_DAMAGE, DoubleModifier.SLEAZE_SPELL_DAMAGE};
    for (var type : types) {
      var key = type.name().toLowerCase(Locale.ROOT).replace('_', '-');
      String goal = "kolmob:" + key;
      for (int prime = 0; prime < 3; prime++) {
        KoLmafia.forceContinue();
        String expr = KolGearGoals.expression(goal, prime);
        assertFalse(KolGearGoals.seaScoring(goal, expr));
        assertTrue(expr.contains("-equip \"sea mantle\""));
        var evaluator = new Evaluator(expr);
        assertTrue(KoLmafia.permitsContinue(), key + ": " + KoLmafia.getLastMessage());
        var mods = new Modifiers();
        double initial = evaluator.getScore(mods);
        for (var other : types) {
          if (other != type) mods.setDouble(other, 250);
        }
        mods.setDouble(DoubleModifier.WEAPON_DAMAGE, 250);
        mods.setDouble(DoubleModifier.SPELL_DAMAGE, 250);
        mods.setDouble(DoubleModifier.HOT_RESISTANCE, 10);
        assertEquals(initial, evaluator.getScore(mods), 0.00001, key + " must ignore other bonuses");
        mods.setDouble(type, 25);
        assertEquals(initial + 25, evaluator.getScore(mods), 0.00001, key + " must score the selected damage");
      }
    }
  }

  @Test
  void seaRequiresBothBreathingModifiers() {
    var evaluator = new Evaluator(KolGearGoals.expression("kolmob:sea-combat", 0));
    Modifiers mods = new Modifiers();
    evaluator.getScore(mods);
    assertTrue(evaluator.failed);
    mods.setBoolean(BooleanModifier.ADVENTURE_UNDERWATER, true);
    evaluator.getScore(mods);
    assertTrue(evaluator.failed);
    mods.setBoolean(BooleanModifier.UNDERWATER_FAMILIAR, true);
    evaluator.getScore(mods);
    assertFalse(evaluator.failed);
  }

  @Test
  void overallCombatRewardsOffenseAndDefense() {
    var evaluator = new Evaluator(KolGearGoals.expression("kolmob:combat", 0));
    Modifiers mods = new Modifiers();
    double base = evaluator.getScore(mods);
    mods.setDouble(DoubleModifier.WEAPON_DAMAGE, 25);
    double offense = evaluator.getScore(mods);
    assertTrue(offense > base);
    mods.setDouble(DoubleModifier.DAMAGE_REDUCTION, 10);
    assertTrue(evaluator.getScore(mods) > offense);
    assertTrue(KolGearGoals.expression("kolmob:combat", 1).contains("spell damage"));
    assertTrue(KolGearGoals.expression("kolmob:combat", 2).contains("ranged damage"));
  }
  @Test
  void landCombatIgnoresUnderwaterMantleEvenAfterSeaAdventure() {
    var briny = AdventureDatabase.getAdventure("The Briny Deeps");
    assertNotNull(briny);
    Modifiers.setLocation(briny);
    String previousZone = Modifiers.currentZone;
    double previousML = Modifiers.currentML;
    String nextAdventure = Preferences.getString("nextAdventure");
    try {
      // Load the item in the underwater context FIRST, to catch stale/cached modifiers.
      assertEquals(150.0, ModifierDatabase.getModifiers(ModifierType.ITEM, "sea mantle")
          .getDouble(DoubleModifier.WEAPON_DAMAGE_PCT));
      String goal = "kolmob:combat";
      String expression = KolGearGoals.expression(goal, 0);
      try (var scoring = KolGearGoals.scoringContext(goal, expression, "")) {
        assertFalse(scoring.sea());
        assertFalse(AdventureDatabase.isUnderwater(Modifiers.currentLocation));
        assertTrue(scoring.label().contains("land"));
        var mantle = ModifierDatabase.getModifiers(ModifierType.ITEM, "sea mantle");
        assertEquals(0.0, mantle.getDouble(DoubleModifier.WEAPON_DAMAGE_PCT));
        assertEquals(10.0, mantle.getDouble(DoubleModifier.MUS_PCT)); // unconditional
        assertEquals(50.0, mantle.getDouble(DoubleModifier.MP)); // unconditional
        var cape = ModifierDatabase.getModifiers(ModifierType.ITEM, "sea cape");
        assertEquals(0.0, cape.getDouble(DoubleModifier.INITIATIVE));
        assertEquals(0.0, cape.getDouble(DoubleModifier.CRITICAL_PCT));
        var standardCape = ModifierDatabase.getModifiers(ModifierType.ITEM, "little deuce cape");
        var evaluator = new Evaluator(expression);
        assertTrue(evaluator.getScore(standardCape) > evaluator.getScore(mantle),
            "An actual land-combat cape should beat the conditional mantle in this fixture");
      }
      assertEquals("The Briny Deeps", Modifiers.currentLocation);
      assertEquals(previousZone, Modifiers.currentZone);
      assertEquals(previousML, Modifiers.currentML);
      assertEquals(nextAdventure, Preferences.getString("nextAdventure"));
      assertEquals(150.0, ModifierDatabase.getModifiers(ModifierType.ITEM, "sea mantle")
          .getDouble(DoubleModifier.WEAPON_DAMAGE_PCT));
    } finally {
      Modifiers.setLocation(null);
      KoLCharacter.recalculateAdjustments();
    }
  }

  @Test
  void seaGoalsStillScoreUnderwaterAndRestoreTheLandLocation() {
    Modifiers.setLocation(null);
    String goal = "kolmob:sea-combat";
    try (var scoring = KolGearGoals.scoringContext(goal, KolGearGoals.expression(goal, 0), "The Briny Deeps")) {
      assertTrue(scoring.sea());
      assertEquals("The Briny Deeps", scoring.label());
      assertEquals(150.0, ModifierDatabase.getModifiers(ModifierType.ITEM, "sea mantle")
          .getDouble(DoubleModifier.WEAPON_DAMAGE_PCT));
      var cape = ModifierDatabase.getModifiers(ModifierType.ITEM, "sea cape");
      assertEquals(50.0, cape.getDouble(DoubleModifier.INITIATIVE));
      assertEquals(15.0, cape.getDouble(DoubleModifier.CRITICAL_PCT));
    }
    assertEquals("", Modifiers.currentLocation);
    assertEquals(0.0, ModifierDatabase.getModifiers(ModifierType.ITEM, "sea mantle")
        .getDouble(DoubleModifier.WEAPON_DAMAGE_PCT));
    assertThrows(IllegalArgumentException.class,
        () -> KolGearGoals.scoringContext(goal, KolGearGoals.expression(goal, 0), "not a real location"));
    assertEquals("", Modifiers.currentLocation);
  }

  @Test
  void landCombatOutfitCannotSelectOrKeepSeaBacks() {
    var oldEval = Maximizer.eval;
    Modifiers.setLocation(AdventureDatabase.getAdventure("The Briny Deeps"));
    try {
      for (String key : new String[]{"combat", "melee", "spell", "ranged", "survival", "quest"}) {
        String goal = "kolmob:" + key;
        for (int prime = 0; prime < 3; prime++) {
          String expr = KolGearGoals.expression(goal, prime);
          try (var scoring = KolGearGoals.scoringContext(goal, expr, "")) {
            KoLmafia.forceContinue();
            Maximizer.eval = new Evaluator(expr);
            assertTrue(KoLmafia.permitsContinue(), expr);
            for (String name : new String[]{"sea mantle", "sea cape", "sea shawl"}) {
              var candidate = new MaximizerSpeculation();
              candidate.equip(Slot.CONTAINER, ItemPool.get(ItemDatabase.getItemId(name), 1));
              candidate.getScore();
              assertTrue(candidate.failed, "Native outfit constraints must forbid " + name + " for " + key);
            }
          }
        }
      }
      // A normal back item remains eligible in combat.
      String goal = "kolmob:combat";
      String expr = KolGearGoals.expression(goal, 0);
      try (var scoring = KolGearGoals.scoringContext(goal, expr, "")) {
        Maximizer.eval = new Evaluator(expr);
        var landOutfit = new MaximizerSpeculation();
        landOutfit.equip(Slot.CONTAINER, ItemPool.get(ItemDatabase.getItemId("little deuce cape"), 1));
        landOutfit.getScore();
        assertFalse(landOutfit.failed);
      }
      assertFalse(KolGearGoals.expression("kolmob:sea-combat", 0).contains("-equip"));
      assertFalse(KolGearGoals.expression("kolmob:sea-spell", 1).contains("-equip"));
      assertFalse(KolGearGoals.seaScoring("kolmob:combat:keep", KolGearGoals.expression("kolmob:combat:keep", 0)));
    } finally {
      Maximizer.eval = oldEval;
      Modifiers.setLocation(null);
      KoLCharacter.recalculateAdjustments();
    }
  }

  @Test
  void allLandPresetsIncludingNativeMeatAndItemDropRejectSeaBacks() {
    var oldEval = Maximizer.eval;
    // These are the real native strings from GearGoals.list, plus common imported/history
    // aliases and weighted farming expressions. Previously they bypassed combat-only policy.
    String[] goals = {"meat drop", "item drop", "meat", "item", "2.0 meat, 1.0 item",
        "adv", "mainstat", "mainstat exp", "muscle", "mysticality", "moxie", "combat rate",
        "-combat", "init", "hp", "mp", "ml", "-ml", "weapon damage", "spell damage",
        "damage absorption", "familiar weight", "hp regen", "mp regen", "all res",
        "kolmob:item", "kolmob:meat", "kolmob:farm", "kolmob:more-combats", "kolmob:fewer-combats"};
    Modifiers.setLocation(AdventureDatabase.getAdventure("The Briny Deeps"));
    try {
      for (String goal : goals) {
        KoLmafia.forceContinue();
        String expr = KolGearGoals.resolve(goal);
        assertEquals(3, KolGearGoals.excludedSeaBacks(goal, expr).size(), goal);
        try (var scoring = KolGearGoals.scoringContext(goal, expr, "")) {
          assertFalse(scoring.sea(), goal);
          assertFalse(AdventureDatabase.isUnderwater(Modifiers.currentLocation));
          Maximizer.eval = new Evaluator(expr);
          assertTrue(KoLmafia.permitsContinue(), goal + ": " + KoLmafia.getLastMessage());
          for (String back : new String[]{"sea mantle", "sea cape", "sea shawl"}) {
            var oldOutfit = new MaximizerSpeculation();
            oldOutfit.equip(Slot.CONTAINER, ItemPool.get(ItemDatabase.getItemId(back), 1));
            oldOutfit.getScore();
            assertTrue(oldOutfit.failed, goal + " must not keep or select " + back);
          }
          var landOutfit = new MaximizerSpeculation();
          landOutfit.equip(Slot.CONTAINER, ItemPool.get(ItemDatabase.getItemId("little deuce cape"), 1));
          landOutfit.getScore();
          assertFalse(landOutfit.failed, goal + " must allow normal land gear");
        }
      }
    } finally {
      Maximizer.eval = oldEval;
      Modifiers.setLocation(null);
      KoLCharacter.recalculateAdjustments();
    }
  }

  @Test
  void landPolicyIsIdempotentAndExplicitSeaOrEquipmentRequestsStillWork() {
    String land = KolGearGoals.resolve("meat drop");
    assertEquals(land, KolGearGoals.resolve(land), "history must not add duplicate exclusions");
    String partial = KolGearGoals.resolve("meat drop, -equip \"sea mantle\"");
    assertEquals(land, partial);
    assertEquals("meat drop, sea", KolGearGoals.resolve("meat drop, sea"));
    assertTrue(KolGearGoals.excludedSeaBacks("meat drop, sea", "meat drop, sea").isEmpty());
    for (String goal : new String[]{"kolmob:sea-meat:keep", "kolmob:sea-item:keep", "kolmob:sea-combat:keep"}) {
      String expr = KolGearGoals.resolve(goal);
      assertFalse(expr.contains("-equip"), goal);
      assertTrue(KolGearGoals.excludedSeaBacks(goal, expr).isEmpty(), goal);
    }
    String requested = KolGearGoals.resolve("meat drop, +equip \"sea mantle\"");
    assertFalse(requested.contains("-equip \"sea mantle\""));
    assertEquals(java.util.List.of("sea cape", "sea shawl"),
        KolGearGoals.excludedSeaBacks("meat drop, +equip \"sea mantle\"", requested));
    var oldEval = Maximizer.eval;
    try {
      Maximizer.eval = new Evaluator(requested);
      assertTrue(KoLmafia.permitsContinue(), requested);
      var explicit = new MaximizerSpeculation();
      explicit.equip(Slot.CONTAINER, ItemPool.get(ItemDatabase.getItemId("sea mantle"), 1));
      explicit.getScore();
      assertFalse(explicit.failed, "An explicit custom equip request is allowed");
    } finally {
      Maximizer.eval = oldEval;
    }
  }

  @Test
  void nativeSeaDirectiveIsNotConfusedWithAnItemName() {
    assertTrue(KolGearGoals.seaScoring("item, sea", "item, sea"));
    assertTrue(KolGearGoals.seaScoring("1 item, +sea", "1 item, +sea"));
    assertFalse(KolGearGoals.seaScoring("weapon damage, equip sea mantle", "weapon damage, equip sea mantle"));
    assertFalse(KolGearGoals.seaScoring("item, equip \"foo, sea, bar\"", "item, equip \"foo, sea, bar\""));
  }


  @Test
  void bucklePointsFollowMatchingOutfitDamageOnly() {
    String[] elements = {"hot", "cold", "stench", "spooky", "sleaze"};
    String[] names = {"Hellflame", "Hellfrost", "Hellbarf", "Hellscream", "Hellsmut"};
    for (int i = 0; i < elements.length; i++) {
      var buckle = ItemPool.get(ItemDatabase.getItemId(names[i] + " belt buckle"), 1);
      assertEquals(12495 + i, buckle.getItemId());
      java.util.Map<Slot, AdventureResult> gear = java.util.Map.of(Slot.ACCESSORY2, buckle);
      for (String suffix : new String[]{"-damage", "-spell-damage"}) {
        String key = elements[i] + suffix;
        var type = DoubleModifier.valueOf(key.toUpperCase(Locale.ROOT).replace('-', '_'));
        for (String prefix : new String[]{"kolmob:", "kolmob:sea-"}) {
          String goal = prefix + key;
          String expr = KolGearGoals.expression(goal, 0);
          try (var ctx = KolGearGoals.scoringContext(goal, expr, "")) {
            var eval = new Evaluator(expr);
            var mods = new Modifiers();
            mods.setDouble(DoubleModifier.COLD_RESISTANCE, 90);
            assertEquals(0, eval.getScore(mods, gear, java.util.Map.of()) - eval.getScore(mods), 0.001);
            for (int flat : new int[]{7, 41}) {
              mods.setDouble(type, flat);
              assertEquals(flat, eval.getScore(mods, gear, java.util.Map.of()) - eval.getScore(mods), 0.001);
            }
            var farm = new Evaluator("meat drop");
            assertEquals(farm.getScore(mods), farm.getScore(mods, gear, java.util.Map.of()), 0.001);
          }
        }
      }
    }
  }

  @Test
  void physicalRepeatAndPercentageUseTheSameHitAndStayScoped() {
    var mods = new Modifiers();
    mods.setDouble(DoubleModifier.WEAPON_DAMAGE_PCT, 50);
    java.util.Map<Slot, AdventureResult> gear = java.util.Map.of(Slot.ACCESSORY1, ItemPool.get(12494, 1), Slot.WEAPON, ItemPool.get(ItemDatabase.getItemId("seal-clubbing club"), 1));
    try (var ctx = KolGearGoals.scoringContext("weapon damage", "weapon damage", "")) {
      var eval = new Evaluator("weapon damage");
      var details = new java.util.HashMap<String, Double>();
      eval.describeRepeats(mods, gear, details);
      double hit = details.get("Estimated base hit");
      assertTrue(hit > 0);
      assertEquals(hit * 0.5, eval.getScore(mods, java.util.Map.of(Slot.WEAPON, gear.get(Slot.WEAPON)), java.util.Map.of()), 0.001);
      assertEquals(hit * 2, eval.getScore(mods, gear, java.util.Map.of()), 0.001);
    }
    assertEquals(50, new Evaluator("weapon damage").getScore(mods, gear, java.util.Map.of()), 0.001);
  }

  @Test
  void ownedSearchFindsBuckleSynergyAndDropsTheSeaBack() {
    try (var hat = internal.helpers.Player.withEquippableItem("plain paper hat");
         var cold = internal.helpers.Player.withEquippableItem("Hellfrost belt buckle");
         var hot = internal.helpers.Player.withEquippableItem("Hellflame belt buckle");
         var back = internal.helpers.Player.withEquipped(Slot.CONTAINER, "sea mantle")) {
      var plan = com.alibaba.fastjson2.JSON.parseObject(
          KolEngine.maximizer("kolmob:cold-damage", 0, 0, 0, "equip"));
      assertTrue(plan.getBooleanValue("gearReady"), plan::toString);
      var stats = plan.getJSONObject("bestOutfit").getJSONObject("stats");
      assertEquals(20, stats.getDoubleValue("Cold weapon damage"), 0.001);
      assertEquals(20, stats.getDoubleValue("Repeat · Hellfrost belt buckle"), 0.001);
      assertEquals(40, plan.getDoubleValue("score"), 0.001);
      var effects = plan.getJSONObject("bestOutfit").getString("effects");
      assertTrue(effects.contains("plain paper hat  +40.00"), effects);
      assertTrue(effects.contains("Hellfrost belt buckle  +20.00"), effects);
      assertFalse(plan.getBooleanValue("seaGoal"));
    }
  }

  @Test
  void descriptionsAndCriticalEffectsUseTheWholeOutfit() {
    var bindle = ItemPool.get(ItemDatabase.getItemId("freezin' bindle"), 1);
    java.util.Map<Slot, AdventureResult> gear = java.util.Map.of(Slot.WEAPON, bindle);
    var mods = new Modifiers();
    String goal = "kolmob:cold-damage";
    String expr = KolGearGoals.expression(goal, 0);
    try (var context = KolGearGoals.scoringContext(goal, expr, "")) {
      var evaluator = new Evaluator(expr);
      for (int rate : new int[]{0, 20, 100, 125}) {
        mods.setDouble(DoubleModifier.CRITICAL_PCT, rate);
        assertEquals(85 * Math.min(1, rate / 100.0), evaluator.getScore(mods, gear, java.util.Map.of())
            - evaluator.getScore(mods), 0.001);
      }
      assertEquals(0.0, new Evaluator("hot damage").getScore(mods, gear, java.util.Map.of()), 0.001);
    }
  }

  @Test
  void defensiveAndPassiveSpecialsStayOutOfFarming() {
    var halo = ItemPool.get(ItemDatabase.getItemId("angelbone halo"), 1);
    java.util.Map<Slot, AdventureResult> gear = java.util.Map.of(Slot.HAT, halo);
    var mods = new Modifiers();
    String expr = KolGearGoals.expression("kolmob:survival", 0);
    try (var context = KolGearGoals.scoringContext("kolmob:survival", expr, "")) {
      var evaluator = new Evaluator(expr);
      double start = evaluator.getScore(mods);
      assertEquals(9, evaluator.getScore(mods, gear, java.util.Map.of()) - start, 0.001);
      mods.setDouble(DoubleModifier.DAMAGE_AURA, 1);
      mods.setDouble(DoubleModifier.THORNS, 1);
      assertEquals(4.5, evaluator.getScore(mods) - start, 0.001);
      mods.setDouble(DoubleModifier.FIRST_HIT_DAMAGE_REDUCTION, 401);
      assertEquals(43.5, evaluator.getScore(mods, gear, java.util.Map.of()) - start, 0.001);
    }
    try (var context = KolGearGoals.scoringContext("meat", "meat", "")) {
      var farm = new Evaluator("meat");
      assertEquals(farm.getScore(mods), farm.getScore(mods, gear, java.util.Map.of()), 0.001);
    }
  }

  @Test
  void conversionsFeedTheMatchingBuckleOnlyAndNeverMutateTheInput() {
    var mods = new Modifiers();
    mods.setDouble(DoubleModifier.COLD_DAMAGE, 7);
    mods.setDouble(DoubleModifier.HOT_DAMAGE, 12);
    mods.setDouble(DoubleModifier.SPOOKY_DAMAGE, 4);
    mods.setDouble(DoubleModifier.HOT_SPELL_DAMAGE, 80);
    java.util.Map<Slot, AdventureResult> gear = java.util.Map.of(
        Slot.ACCESSORY1, ItemPool.get(9671, 1), Slot.ACCESSORY2, ItemPool.get(12496, 1));
    try (var context = KolGearGoals.scoringContext("cold damage", "cold damage", "")) {
      assertEquals(46, new Evaluator("cold damage").getScore(mods, gear, java.util.Map.of()), 0.001);
      assertEquals(0, new Evaluator("hot damage").getScore(mods, gear, java.util.Map.of()), 0.001);
      assertEquals(80, new Evaluator("hot spell damage").getScore(mods, gear, java.util.Map.of()), 0.001);
      assertEquals(7, mods.getDouble(DoubleModifier.COLD_DAMAGE), 0.001);
    }
  }

  @Test
  void scabbardRequiresSword() {
    var mods = new Modifiers();
    mods.setDouble(DoubleModifier.WEAPON_DAMAGE, 10);
    try (var context = KolGearGoals.scoringContext("weapon damage", "weapon damage", "")) {
      var evaluator = new Evaluator("weapon damage");
      var gear = new java.util.EnumMap<Slot,AdventureResult>(Slot.class);
      gear.put(Slot.ACCESSORY1, ItemPool.get(5884,1));
      assertEquals(10, evaluator.getScore(mods, gear, java.util.Map.of()), 0.001);
      gear.put(Slot.WEAPON, ItemPool.get(12255,1));
      assertTrue(evaluator.getScore(mods, gear, java.util.Map.of()) > 20);
    }
  }

  @Test
  void searchKeepsOffElementGearWhenAConverterIsOwned() {
    try (var hat = internal.helpers.Player.withEquippableItem("plain paper hat");
         var convert = internal.helpers.Player.withEquippableItem("mime army insignia (pyrotechnics)");
         var hot = internal.helpers.Player.withEquippableItem("Hellflame belt buckle")) {
      var plan = com.alibaba.fastjson2.JSON.parseObject(
          KolEngine.maximizer("kolmob:hot-damage", 0, 0, 0, "equip"));
      assertTrue(plan.getBooleanValue("gearReady"), plan::toString);
      assertEquals(40, plan.getDoubleValue("score"), 0.001, plan::toString);
      assertEquals(20, plan.getJSONObject("bestOutfit").getJSONObject("stats")
          .getDoubleValue("Converted · Hot weapon damage"), 0.001);
    }
  }

  @Test
  void ownedOneHandedSwordCanEnableAScabbard() {
    try (var sword = internal.helpers.Player.withEquippableItem("wooden sword");
         var sheath = internal.helpers.Player.withEquippableItem("skeletal scabbard")) {
      var plan = com.alibaba.fastjson2.JSON.parseObject(
          KolEngine.maximizer("weapon damage", 0, 0, 0, "equip"));
      assertTrue(plan.getBooleanValue("gearReady"), plan::toString);
      assertTrue(plan.getDoubleValue("score") >= 12, plan::toString);
    }
  }
}
