package net.sourceforge.kolmafia;

import static org.junit.jupiter.api.Assertions.*;
import net.sourceforge.kolmafia.maximizer.Evaluator;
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
  void nativeSeaDirectiveIsNotConfusedWithAnItemName() {
    assertTrue(KolGearGoals.seaScoring("item, sea", "item, sea"));
    assertTrue(KolGearGoals.seaScoring("1 item, +sea", "1 item, +sea"));
    assertFalse(KolGearGoals.seaScoring("weapon damage, equip sea mantle", "weapon damage, equip sea mantle"));
    assertFalse(KolGearGoals.seaScoring("item, equip \"foo, sea, bar\"", "item, equip \"foo, sea, bar\""));
  }

}
