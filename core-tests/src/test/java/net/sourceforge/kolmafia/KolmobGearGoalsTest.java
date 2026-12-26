package net.sourceforge.kolmafia;

import static org.junit.jupiter.api.Assertions.*;
import net.sourceforge.kolmafia.maximizer.Evaluator;
import net.sourceforge.kolmafia.modifiers.BooleanModifier;
import net.sourceforge.kolmafia.modifiers.DoubleModifier;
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
}
