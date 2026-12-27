package net.sourceforge.kolmafia;

import static internal.helpers.Player.withAdventuresLeft;
import static internal.helpers.Player.withCocktailKit;
import static internal.helpers.Player.withInebriety;
import static internal.helpers.Player.withItem;
import static internal.helpers.Player.withLevel;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.assertFalse;

import com.alibaba.fastjson2.JSON;
import com.alibaba.fastjson2.JSONObject;
import internal.helpers.Cleanups;
import net.sourceforge.kolmafia.persistence.ConcoctionDatabase;
import net.sourceforge.kolmafia.persistence.ItemDatabase;
import net.sourceforge.kolmafia.persistence.ConsumablesDatabase;
import net.sourceforge.kolmafia.preferences.Preferences;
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
      for (int j = 0; j < cs.size(); j++) {
        String actual = cs.getString(j);
        if (actual.startsWith("kolmob-diet-drink ") || actual.startsWith("kolmob-diet-nightcap ")) {
          actual = "drink 1 " + ItemDatabase.getItemName(Integer.parseInt(actual.substring(actual.lastIndexOf(' ') + 1)));
        }
        if (command.equals(actual)) count++;
      }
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
  @Test
  void fillToLimitCannotOverdrinkEvenWithUnusedShotglass() {
    int grogtini = ItemDatabase.getItemId("grogtini");
    int size = ConsumablesDatabase.getInebriety(grogtini);
    assertTrue(size > 0);
    try (var cleanup = new Cleanups(withLevel(15), withItem("mime army shotglass"),
        withInebriety(KoLCharacter.getLiverCapacity() - size))) {
      assertTrue(KolDiet.drinkFits(grogtini, false));
      assertFalse(KolDiet.drinkFits(grogtini, true));
    }
    try (var cleanup = new Cleanups(withLevel(15), withItem("mime army shotglass"),
        withInebriety(KoLCharacter.getLiverCapacity() - size + 1))) {
      assertFalse(KolDiet.drinkFits(grogtini, false));
      assertTrue(KolDiet.drinkFits(grogtini, true));
      KoLmafia.forceContinue();
      assertFalse(KolDiet.executeDrink("kolmob-diet-check " + grogtini));
      KoLmafia.forceContinue();
    }
    try (var cleanup = new Cleanups(withLevel(15), withInebriety(KoLCharacter.getLiverCapacity() + 1))) {
      assertFalse(KolDiet.drinkFits(grogtini, false));
      assertFalse(KolDiet.drinkFits(grogtini, true));
    }
  }

  @Test
  void boozeOnlyPlanActuallyRunsTheDualOrganCleanerBeforeDrink() {
    try (var cleanup = new Cleanups(withLevel(15), withAdventuresLeft(30),
        withInebriety(KoLCharacter.getLiverCapacity() - 3), withItem("spice melange"),
        withItem("grogtini", 2))) {
      Preferences.setBoolean("spiceMelangeUsed", false);
      JSONObject result = plan("mpa=1000;owned=1;food=1;booze=1;spleen=0;cleaners=1;expanders=0;night=0");
      var steps = result.getJSONArray("steps");
      var booze = new java.util.ArrayList<String>();
      for (int i = 0; i < steps.size(); i++) {
        var step = steps.getJSONObject(i);
        if (!step.getString("group").equals("booze")) continue;
        var commands = step.getJSONArray("commands");
        for (int j = 0; j < commands.size(); j++) booze.add(commands.getString(j));
      }
      int cleaner = booze.indexOf("use 1 spice melange");
      int drink = booze.indexOf("kolmob-diet-drink " + ItemDatabase.getItemId("grogtini"));
      assertTrue(cleaner >= 0 && drink > cleaner, result.toJSONString());
      assertTrue(booze.indexOf("kolmob-diet-check " + ItemDatabase.getItemId("grogtini")) > cleaner);
      assertFalse(booze.stream().anyMatch(c -> c.startsWith("kolmob-diet-nightcap ")));
    }
  }

}

