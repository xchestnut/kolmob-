package net.sourceforge.kolmafia;

import static internal.helpers.Player.withAdventuresLeft;
import static internal.helpers.Player.withCocktailKit;
import static internal.helpers.Player.withInebriety;
import static internal.helpers.Player.withItem;
import static internal.helpers.Player.withLevel;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.alibaba.fastjson2.JSON;
import com.alibaba.fastjson2.JSONObject;
import internal.helpers.Cleanups;
import net.sourceforge.kolmafia.persistence.ConcoctionDatabase;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** Regression coverage for the sword's reusable nature and shared ingredients. */
public class KolmobSwordDietTest {
  private static final String SPEC =
      "mpa=1000;reserve=20;owned=1;craft=1;food=0;booze=1;spleen=0;cleaners=0;expanders=0;night=1";

  @BeforeEach
  public void reset() {
    KoLCharacter.reset("SwordDietTest");
    KoLConstants.inventory.clear();
  }

  private static JSONObject plan(String spec) {
    ConcoctionDatabase.refreshConcoctions();
    return JSON.parseObject(KolDiet.plan(spec));
  }

  private static long commands(JSONObject plan, String command) {
    long count = 0;
    var steps = plan.getJSONArray("steps");
    for (int i = 0; i < steps.size(); i++) {
      var cs = steps.getJSONObject(i).getJSONArray("commands");
      for (int j = 0; j < cs.size(); j++) if (command.equals(cs.getString(j))) count++;
    }
    return count;
  }

  @Test
  public void reusesOneSwordForMultipleCocktailsAndNightcap() {
    try (var cleanup = new Cleanups(withLevel(15), withAdventuresLeft(30), withCocktailKit(),
        withItem("tiny plastic sword"), withItem("lime", 6), withItem("bottle of rum", 3))) {
      var result = plan(SPEC);
      assertTrue(commands(result, "create 1 grogtini") >= 2, result.toJSONString());
      assertEquals(commands(result, "create 1 grogtini"), commands(result, "drink 1 grogtini"));
      assertEquals("grogtini", result.getJSONObject("nightcap").getString("name"));
      assertEquals("sword", result.getJSONObject("nightcap").getString("source"));
      assertEquals(0, commands(result, "buy 1 tiny plastic sword"));
    }
  }

  @Test
  public void twoRecipesCannotSpendSameLimes() {
    try (var cleanup = new Cleanups(withLevel(15), withAdventuresLeft(30), withCocktailKit(),
        withItem("tiny plastic sword"), withItem("lime", 2),
        withItem("bottle of rum"), withItem("bottle of tequila"))) {
      var result = plan(SPEC);
      assertEquals(1, commands(result, "create 1 skewered lime"), result.toJSONString());
    }
  }

  @Test
  public void makesNightcapAtFullLiverFromOwnedBase() {
    try (var cleanup = new Cleanups(withLevel(15), withAdventuresLeft(30), withCocktailKit(),
        withInebriety(KoLCharacter.getLiverCapacity()), withItem("tiny plastic sword"),
        withItem("grog"), withItem("lime"))) {
      var result = plan(SPEC);
      assertEquals("grogtini", result.getJSONObject("nightcap").getString("name"));
      assertEquals(1, commands(result, "create 1 grogtini"));
      assertEquals(1, commands(result, "drink 1 grogtini"));
    }
  }

  @Test
  public void respectsSwordBlacklistAndCraftToggle() {
    try (var cleanup = new Cleanups(withLevel(15), withAdventuresLeft(30), withCocktailKit(),
        withItem("tiny plastic sword"), withItem("lime", 4), withItem("bottle of rum", 2))) {
      assertEquals(0, commands(plan(SPEC + ";black=tiny plastic sword"), "create 1 grogtini"));
      assertEquals(0, commands(plan(SPEC + ";craft=0"), "create 1 grogtini"));
    }
  }
}
