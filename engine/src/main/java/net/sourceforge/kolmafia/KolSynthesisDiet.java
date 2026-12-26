package net.sourceforge.kolmafia;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.sourceforge.kolmafia.persistence.CandyDatabase;
import net.sourceforge.kolmafia.persistence.NPCStoreDatabase;
import net.sourceforge.kolmafia.objectpool.ItemPool;
import net.sourceforge.kolmafia.objectpool.EffectPool;
import net.sourceforge.kolmafia.request.PurchaseRequest;
import net.sourceforge.kolmafia.request.SweetSynthesisRequest;
import net.sourceforge.kolmafia.session.InventoryManager;
import net.sourceforge.kolmafia.session.MallPriceManager;

/** Plans exact two-candy casts, using only the diet planner's allowed sources and per-cast budget. */
final class KolSynthesisDiet {
  private KolSynthesisDiet() {}

  record Candy(int id, String name, int owned, long price, String source) {}
  record Cast(Candy first, Candy second, long firstCost, long secondCost) {
    long cost() { return firstCost + secondCost; }

    String label() { return first.name() + " + " + second.name(); }

    /** Internal engine command with exact ids, source and ceiling; no implicit candy retrieval. */
    String command() {
      return "kolmob-synthesis " + first.id() + " " + second.id() + " "
          + firstCost + " " + secondCost + " " + first.source() + " " + second.source();
    }
  }

  /** Called by KolEngine on its normal command thread, solely after the player starts the plan. */
  static boolean execute(String command) {
    try {
      String[] args = command.trim().split("\\s+");
      if (args.length != 7) return fail("Invalid Sweet Synthesis plan; replan.");
      int a = Integer.parseInt(args[1]), b = Integer.parseInt(args[2]);
      long costA = Long.parseLong(args[3]), costB = Long.parseLong(args[4]);
      String sourceA = args[5], sourceB = args[6];
      int effectId = CandyDatabase.synthesisResult(a, b);
      if (effectId != EffectPool.SYNTHESIS_GREED && effectId != EffectPool.SYNTHESIS_COLLECTION)
        return fail("The planned candy pair is invalid; replan.");
      if (!KoLCharacter.hasSkill("Sweet Synthesis") || KoLCharacter.getSpleenUse() >= KoLCharacter.getSpleenLimit())
        return fail("Sweet Synthesis is unavailable or spleen is full.");
      if (costA < 0 || costB < 0 || costA > Integer.MAX_VALUE || costB > Integer.MAX_VALUE
          || costA + costB > KoLCharacter.getAvailableMeat())
        return fail("Candy budget is no longer available.");
      int needA = costA == 0 ? 1 : 0, needB = costB == 0 ? 1 : 0;
      if (a == b ? InventoryManager.getCount(a) < needA + needB :
          InventoryManager.getCount(a) < needA || InventoryManager.getCount(b) < needB)
        return fail("A planned owned candy is no longer in inventory; replan.");
      if (costA > 0 && !purchase(a, costA, sourceA)) return false;
      if (costB > 0 && !purchase(b, costB, sourceB)) return false;
      if (a == b ? InventoryManager.getCount(a) < 2 :
          InventoryManager.getCount(a) < 1 || InventoryManager.getCount(b) < 1)
        return fail("Both planned candies must be in inventory before casting.");
      int before = KoLCharacter.getSpleenUse();
      RequestThread.postRequest(new SweetSynthesisRequest(a, b));
      return KoLmafia.permitsContinue() && (KoLCharacter.getSpleenUse() > before || fail("Sweet Synthesis did not finish."));
    } catch (RuntimeException e) {
      return fail("Sweet Synthesis stopped: " + e.getMessage());
    }
  }

  private static boolean purchase(int id, long ceiling, String source) {
    List<PurchaseRequest> results;
    if (source.equals("npc")) {
      results = new ArrayList<>(NPCStoreDatabase.getAvailablePurchaseRequests(id));
    } else if (source.equals("mall") && KoLCharacter.canInteract()) {
      results = MallPriceManager.searchOnlyMall(ItemPool.get(id, 1));
    } else {
      return fail("Candy purchase source is no longer available.");
    }
    if (results.isEmpty()) return fail("Candy is no longer available from the selected source.");
    int before = InventoryManager.getCount(id);
    KoLmafia.makePurchases(results, results.toArray(new PurchaseRequest[0]), 1, false, ceiling);
    return KoLmafia.permitsContinue() && (InventoryManager.getCount(id) > before
        || fail("Candy price or stock changed; replan."));
  }

  private static boolean fail(String message) {
    KoLmafia.updateDisplay(KoLConstants.MafiaState.ERROR, message);
    return false;
  }

  private record Pair(Candy a, Candy b) {}

  /** 30 turns per cast, and never reserve more than the initial available spleen. */
  static int castsNeeded(int targetTurns, int existingTurns, int initialSpace, int plannedSpleen,
      boolean replace) {
    long remaining = Math.max(0L, (long) targetTurns - Math.max(0, existingTurns));
    int room = Math.max(0, initialSpace - (replace ? 0 : Math.max(0, plannedSpleen)));
    return (int) Math.min(room, (remaining + 29) / 30);
  }

  static List<Cast> choose(List<Candy> supplies, int effectId, int count, long pairLimit, long funds) {
    List<Candy> candies = supplies.stream().sorted(Comparator.comparingInt(Candy::id)).toList();
    Map<Integer, Integer> owned = new HashMap<>();
    List<Pair> pairs = new ArrayList<>();
    for (int i = 0; i < candies.size(); i++) {
      Candy a = candies.get(i);
      owned.put(a.id(), Math.max(0, a.owned()));
      for (int j = i; j < candies.size(); j++) {
        Candy b = candies.get(j);
        if (CandyDatabase.synthesisResult(a.id(), b.id()) == effectId) pairs.add(new Pair(a, b));
      }
    }
    List<Cast> result = new ArrayList<>();
    while (result.size() < count) {
      Cast best = null;
      for (Pair pair : pairs) {
        Candy a = pair.a(), b = pair.b();
        int aOwned = owned.getOrDefault(a.id(), 0);
        int bOwned = owned.getOrDefault(b.id(), 0) - (a.id() == b.id() && aOwned > 0 ? 1 : 0);
        long costA = aOwned > 0 ? 0 : a.price();
        long costB = bOwned > 0 ? 0 : b.price();
        if (costA < 0 || costB < 0 || costA > pairLimit || costB > pairLimit) continue;
        long cost = costA + costB;
        if (cost > pairLimit || cost > funds) continue;
        if (best == null || cost < best.cost()) best = new Cast(a, b, costA, costB);
      }
      if (best == null) break;
      if (best.firstCost() == 0) owned.compute(best.first().id(), (id, n) -> n - 1);
      if (best.secondCost() == 0) owned.compute(best.second().id(), (id, n) -> n - 1);
      funds -= best.cost();
      result.add(best);
    }
    return result;
  }
}
