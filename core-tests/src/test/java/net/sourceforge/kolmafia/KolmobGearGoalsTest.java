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
        assertTrue(KolGearGoals.landCombatGoal(goal));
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
      // A normal back item remains eligible. Custom/raw maximizer expressions and noncombat
      // presets are not modified; players can still choose the Sea gear manually.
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
      assertTrue(KolGearGoals.landCombatGoal("kolmob:combat:keep"));
      assertEquals("item", KolGearGoals.expression("kolmob:item", 0));
      assertEquals("weapon damage, equip sea mantle",
          KolGearGoals.expression("weapon damage, equip sea mantle", 0));
    } finally {
      Maximizer.eval = oldEval;
      Modifiers.setLocation(null);
      KoLCharacter.recalculateAdjustments();
    }
  }

  @Test
  void nativeSeaDirectiveIsNotConfusedWithAnItemName() {
    assertTrue(KolGearGoals.seaScoring("item, sea", "item, sea"));
    assertTrue(KolGearGoals.seaScoring("1 item, +sea", "1 item, +sea"));
    assertFalse(KolGearGoals.seaScoring("weapon damage, equip sea mantle", "weapon damage, equip sea mantle"));
    assertFalse(KolGearGoals.seaScoring("item, equip \"foo, sea, bar\"", "item, equip \"foo, sea, bar\""));
  }

}
