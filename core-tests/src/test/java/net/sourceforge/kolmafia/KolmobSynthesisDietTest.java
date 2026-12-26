package net.sourceforge.kolmafia;

import static internal.helpers.Player.*;
import static org.junit.jupiter.api.Assertions.*;
import com.alibaba.fastjson2.JSON;
import com.alibaba.fastjson2.JSONObject;
import internal.helpers.Cleanups;
import java.util.List;
import net.sourceforge.kolmafia.objectpool.EffectPool;
import net.sourceforge.kolmafia.persistence.ItemDatabase;
import net.sourceforge.kolmafia.persistence.ConcoctionDatabase;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

public class KolmobSynthesisDietTest {
  private static final String SPEC =
      "mpa=1000;owned=1;mall=0;npc=0;craft=0;food=0;booze=0;spleen=1;cleaners=0;expanders=0;night=0";
  private static final int MILK_STUDS = 6833, DWEEBS = 6834, PEEZ = 6836;

  @BeforeEach
  void reset() {
    KoLCharacter.reset("SynthesisDietTest");
    KoLConstants.inventory.clear();
  }

  private JSONObject plan(String suffix) {
    ConcoctionDatabase.refreshConcoctions();
    return JSON.parseObject(KolDiet.plan(SPEC + suffix));
  }

  @Test
  void identicalCandyRequiresTwoAndNeverOverusesInventory() {
    ItemDatabase.getItemName(MILK_STUDS); // initialize the candy registry
    var one = new KolSynthesisDiet.Candy(MILK_STUDS, "Milk Studs", 1, -1, "owned");
    var two = new KolSynthesisDiet.Candy(MILK_STUDS, "Milk Studs", 2, -1, "owned");
    assertTrue(KolSynthesisDiet.choose(List.of(one), EffectPool.SYNTHESIS_COLLECTION, 3, 5000, 0).isEmpty());
    assertEquals(1, KolSynthesisDiet.choose(List.of(two), EffectPool.SYNTHESIS_COLLECTION, 3, 5000, 0).size());
  }

  @Test
  void picksOwnedFirstThenRespectsTotalPairPriceAndFunds() {
    ItemDatabase.getItemName(DWEEBS);
    var a = new KolSynthesisDiet.Candy(DWEEBS, "box of Dweebs", 1, 100, "mall");
    var b = new KolSynthesisDiet.Candy(PEEZ, "PEEZ dispenser", 1, 200, "mall");
    var plan = KolSynthesisDiet.choose(List.of(a, b), EffectPool.SYNTHESIS_GREED, 3, 300, 300);
    assertEquals(2, plan.size());
    assertEquals(0, plan.get(0).cost());
    assertEquals(300, plan.get(1).cost());
    assertTrue(plan.get(1).command().contains("mall"));
    assertEquals(1, KolSynthesisDiet.choose(List.of(a, b), EffectPool.SYNTHESIS_GREED, 3, 299, 1000).size());
  }

  @Test
  void activeBuffAndAdventureSpleenAreProtected() {
    assertEquals(0, KolSynthesisDiet.castsNeeded(90, 100, 15, 0, false));
    assertEquals(0, KolSynthesisDiet.castsNeeded(90, 0, 4, 4, false));
    assertEquals(2, KolSynthesisDiet.castsNeeded(90, 0, 6, 4, false));
    assertEquals(3, KolSynthesisDiet.castsNeeded(90, 0, 6, 4, true));
  }

  @Test
  void offByDefaultAndNoPurchaseOrAdventureReplacementWithoutOptIn() {
    try (var cleanup = new Cleanups(withLevel(15), withAdventuresLeft(60), withSkill("Sweet Synthesis"),
        withItem("agua de vida"), withItem(DWEEBS, 3), withItem(PEEZ, 3),
        withSpleenUse(KoLCharacter.getSpleenLimit() - 4))) {
      JSONObject base = plan("");
      assertEquals(0, base.getIntValue("synthesisCasts"));
      assertTrue(base.getDoubleValue("totalAdventures") > 0);
      JSONObject preserve = plan(";synthesis=greed;synthesisTurns=30");
      assertEquals(0, preserve.getIntValue("synthesisCasts"));
      assertEquals(base.getDoubleValue("totalAdventures"), preserve.getDoubleValue("totalAdventures"));
      JSONObject replace = plan(";synthesis=greed;synthesisTurns=30;synthesisReplace=1");
      assertEquals(1, replace.getIntValue("synthesisCasts"));
      assertTrue(replace.getDoubleValue("synthesisLostAdv") > 0);
      assertEquals(0, replace.getLongValue("synthesisCost"));
    }
  }
}
