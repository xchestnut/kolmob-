package net.sourceforge.kolmafia;

import com.alibaba.fastjson2.JSON;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.List;
import java.util.Locale;
import java.util.regex.Pattern;
import net.sourceforge.kolmafia.preferences.Preferences;

/** Curated community projects. Install the runnable distribution rather than a TypeScript source branch. */
public final class KolScriptCatalog {
  private KolScriptCatalog() {}

  public record Entry(String id, String title, String repo, String branch, String path, String description) {
    public String checkout() {
      return "https://github.com/" + repo + (branch.isEmpty() ? "" : " " + branch);
    }
  }

  private static final Entry APRON = new Entry("c2t_apron", "Autoscend apron helper",
      "C2Talon/c2t_apron", "master", "c2t_apron.ash", "Required Autoscend library.");
  private static final Entry MEGG = new Entry("c2t_megg", "Autoscend mimic egg helper",
      "C2Talon/c2t_megg", "master", "c2t_megg.ash", "Required Autoscend library.");
  private static final Entry ASCEND = new Entry("autoscend", "Ascension — Autoscend",
      "loathers/autoscend", "", "autoscend.ash", "Full ascension automation; configure before running.");
  private static final Entry AUTOKOL = new Entry("autokol", "AutoKol (Sea dependency)",
      "grimwiz/autokol", "", "autokol/autokol_upgrade.ash", "Shared Sea automation library.");
  private static final Entry SEA = new Entry("autosea", "The Sea — AutoSea",
      "grimwiz/autosea", "", "autosea.ash", "Sea Monkees, seahorse, Deepcity routes and pearl farming; level 11+.");
  private static final Entry GAIN = new Entry("gain", "Buffs — Gain", "Ezandora/Gain", "", "gain.ash",
      "Find efficient ways to obtain effects; review the price before buying.");
  private static final Entry PIRATE = new Entry("piraterealm", "PirateRealm — sailing and FunPoints",
      "Ezandora/PirateRealm", "", "PirateRealm.ash", "Automate a voyage, Key Key or requested islands. Unlock access and islands first.");
  private static final List<Entry> ENTRIES = List.of(
      ASCEND,
      new Entry("bountiful", "Bounties — Bountiful", "loathers/bountiful", "", "bountiful.ash",
          "Hunt easy, hard, special or all bounties for Filthy Lucre."),
      SEA,
      new Entry("delve", "Fernswarthy's Basement — Delve", "loathers/delve", "release", "delve.js",
          "Automate to floor 500 for a telescope upgrade. Level 30 recommended; costly buffs."),
      new Entry("garbo", "Meat farming — Garbo", "loathers/garbage-collector", "release",
          "garbage-collector/garbo.js", "Barf Mountain and free fights. Requires aftercore and setup."),
      PIRATE,
      GAIN,
      new Entry("combo", "Beach combing — COMBO", "loathers/combo", "release", "combo/combo.js",
          "Comb known rare tiles; requires a Beach Comb. Extra combs cost adventures."),
      new Entry("freecandy", "Halloween — FreeCandy", "loathers/freecandydotexe", "release",
          "freecandydotexe/freecandy.js", "Automated trick-or-treating during Halloween; choose an outfit first."),
      new Entry("seedfinder", "Ascension puzzles — Seedfinder", "VeeArrKoL/seedfinder", "",
          "seedfinder/seedfinder.ash", "Identify bang potions, Daily Dungeon rooms, seahorse and dreadscroll clues. About 90 MB.")
  );

  public static List<Entry> entries() { return ENTRIES; }

  public static Entry find(String id) {
    return ENTRIES.stream().filter(e -> e.id().equals(id)).findFirst().orElse(null);
  }

  static List<Entry> installOrder(Entry e) {
    // AutoKol imports autoscend but does not declare it in dependencies.txt. Install in dependency order.
    return switch (e.id()) {
      case "autosea" -> List.of(APRON, MEGG, ASCEND, AUTOKOL, SEA);
      case "autoscend" -> List.of(APRON, MEGG, ASCEND);
      case "piraterealm" -> List.of(GAIN, PIRATE);
      default -> List.of(e);
    };
  }

  private static Path scripts() { return KoLConstants.SCRIPT_LOCATION.toPath(); }
  private static String read(Path p) throws IOException {
    return new String(Files.readAllBytes(p), StandardCharsets.UTF_8);
  }
  private static void write(Path p, String text) throws IOException {
    Files.write(p, text.getBytes(StandardCharsets.UTF_8));
  }

  private static String normalizeRepo(String url) {
    if (url == null) return "";
    return url.toLowerCase(Locale.ROOT).replaceFirst("^https?://(?:www\\.)?github\\.com/", "")
        .replaceFirst("/$", "").replaceFirst("\\.git$", "");
  }

  private static boolean fail(String message) {
    KoLmafia.updateDisplay(KoLConstants.MafiaState.ERROR, message);
    return false;
  }

  private static boolean installOne(Entry e, boolean repair) throws IOException {
    var found = new java.util.ArrayList<KolProjects.Project>();
    for (var p : KolProjects.list()) {
      if (!p.kind.equals("git")) continue;
      Path meta = p.path.resolve(".kolmob-git.json");
      if (!Files.isRegularFile(meta)) continue;
      var json = JSON.parseObject(read(meta));
      if (normalizeRepo(json.getString("url")).equalsIgnoreCase(e.repo())) found.add(p);
    }
    if (found.size() > 1) return fail("Multiple copies of " + e.title() + " are installed. Resolve them in Projects first.");
    if (!found.isEmpty()) {
      var p = found.get(0);
      if (!p.scope.equals("global") && !KolProjects.norm(p.owner).equals(KolProjects.norm(KoLCharacter.getUserName()))) {
        return fail(e.title() + " belongs to another account. Use Projects to change its scope first.");
      }
      var json = JSON.parseObject(read(p.path.resolve(".kolmob-git.json")));
      if (!e.branch().isEmpty() && !e.branch().equals(json.getString("branch"))) {
        return fail(e.title() + " needs the " + e.branch() + " branch. Use Projects > Change branch first.");
      }
      if (repair || !Files.isRegularFile(scripts().resolve(e.path()))) {
        RequestLogger.printLine("Updating " + e.title() + "...");
        if (!KolEngine.execute("git update " + p.name)) return false;
        // A damaged synced copy can be missing even when the commit has not changed.
        if (!Files.isRegularFile(scripts().resolve(e.path()))) {
          if (!net.sourceforge.kolmafia.scripts.git.GitManager.sync(p.path)) return false;
        }
      }
    } else if (Files.isRegularFile(scripts().resolve(e.path()))) {
      RequestLogger.printLine("Using existing local " + e.path() + "; no files overwritten. To manage it as a Git project, back it up and install the project.");
    } else {
      RequestLogger.printLine("Installing " + e.title() + "...");
      KolEngine.installProject(e.checkout(), "global");
      if (!KoLmafia.permitsContinue()) return false;
    }
    if (!Files.isRegularFile(scripts().resolve(e.path()))) {
      return fail("Installation did not provide " + e.path() + ". Check the preceding log.");
    }
    return true;
  }

  /** Does not run any downloaded script. A failed install must not report success. */
  public static boolean install(String id, boolean repair) {
    Entry e = find(id);
    if (e == null) return fail("Unknown community script: " + id);
    boolean dependencies = Preferences.getBoolean("gitInstallDependencies");
    try {
      Preferences.setBoolean("gitInstallDependencies", true);
      for (Entry p : installOrder(e)) if (!installOne(p, repair)) return false;
      if (e.id().equals("autosea")) {
        if (!prepareSea()) return false;
        Path entry = scripts().resolve(e.path());
        String diagnostics = KolEngine.checkAsh(entry.toAbsolutePath().toString(), read(entry));
        if (diagnostics.contains("\tERROR\t")) {
          RequestLogger.printLine(diagnostics);
          return fail("AutoSea imports did not validate. Review the log before running.");
        }
      }
      if (e.id().equals("piraterealm")) {
        Path entry = scripts().resolve(e.path());
        String diagnostics = KolEngine.checkAsh(entry.toAbsolutePath().toString(), read(entry));
        if (diagnostics.contains("\tERROR\t")) {
          RequestLogger.printLine(diagnostics);
          return fail("PirateRealm did not validate. Review the log before running.");
        }
      }
      RequestLogger.printLine(e.title() + " entry point is available. Review settings before running.");
      return true;
    } catch (IOException | RuntimeException ex) {
      return fail("Script installation failed: " + ex.getMessage());
    } finally {
      Preferences.setBoolean("gitInstallDependencies", dependencies);
    }
  }

  // AutoKol calls the consumable ceiling helper in the grimwiz fork of Autoscend.
  // The official Autoscend distribution used by many users doesn't define that helper.
  // Replace ONLY the specific assignment using the equivalent pair of preference ceilings.
  private static final Pattern HELPER = Pattern.compile("(?m)^\\s*int\\s+auto_getConsumablePriceLimit\\s*\\(");
  private static final String OLD_LIMIT = "int limit = auto_getConsumablePriceLimit();";
  private static final String LOCAL_LIMIT =
      "int limit = get_property(\"autoBuyPriceLimit\").to_int();\n"
      + "\tint kolmobAutoLimit = get_property(\"auto_consumablePriceLimit\").to_int();\n"
      + "\tif (kolmobAutoLimit > 0) limit = min(limit, kolmobAutoLimit);";

  static String compatibleUpgrade(String upgrade, String consume) {
    if (HELPER.matcher(consume).find() || HELPER.matcher(upgrade).find()) return upgrade;
    return upgrade.replace(OLD_LIMIT, LOCAL_LIMIT);
  }

  /** Safe to repeat after an upstream update; leave official Autoscend untouched and back up local AutoKol. */
  public static boolean prepareSea() {
    Path upgrade = scripts().resolve(AUTOKOL.path());
    Path consume = scripts().resolve("autoscend/auto_consume.ash");
    if (!Files.isRegularFile(upgrade) || !Files.isRegularFile(consume)
        || !Files.isRegularFile(scripts().resolve(APRON.path()))
        || !Files.isRegularFile(scripts().resolve(MEGG.path()))) {
      return fail("AutoSea needs AutoKol and Autoscend. Open Scripts > The Sea > Install / repair.");
    }
    try {
      String original = read(upgrade);
      String patched = compatibleUpgrade(original, read(consume));
      if (patched.equals(original)) return true;
      Path backups = KoLConstants.ROOT_LOCATION.toPath().resolve("kolmob/script-backups");
      Files.createDirectories(backups);
      Path backup = Files.createTempFile(backups, "autokol_upgrade-", ".ash");
      write(backup, original);
      Path tmp = Files.createTempFile(upgrade.getParent(), ".kolmob-autokol-", ".tmp");
      try {
        write(tmp, patched);
        Files.move(tmp, upgrade, StandardCopyOption.REPLACE_EXISTING);
      } finally { Files.deleteIfExists(tmp); }
      RequestLogger.printLine("Applied AutoSea consumable-price compatibility fix; original saved in kolmob/script-backups.");
      return true;
    } catch (IOException ex) {
      return fail("Cannot prepare AutoSea: " + ex.getMessage());
    }
  }

  public static boolean seaInvocation(String command) {
    return command.trim().matches("(?i)^(?:call\\s+)?(?:autosea|autokol)(?:\\.ash)?(?:\\s.*)?$");
  }

  // The supplied Delve combat script is installed only on explicit user request.
  static final String DELVE_CCS = """
      [ default ]
      item gas balloon
      while !pastround 5
          if hascombatitem divine noise
              item divine noisemaker,divine noisemaker
          endif
          if hascombatitem divine can
              item divine can of silly string,divine can of silly string
          endif
          if hascombatitem divine blow
              item divine blowout,divine blowout
          endif
      endwhile

      [ ghost of fernswarthy's ]
      skill saucegeyser
      """;

  public static boolean setupDelve() {
    try {
      Path dir = KoLConstants.ROOT_LOCATION.toPath().resolve("ccs");
      Files.createDirectories(dir);
      Path ccs = dir.resolve("kolmob-delve.ccs");
      if (Files.exists(ccs) && !read(ccs).equals(DELVE_CCS)) {
        return fail("kolmob-delve.ccs has custom changes; not overwritten. Choose it manually or rename it first.");
      }
      if (!Files.exists(ccs)) write(ccs, DELVE_CCS);
      RequestLogger.printLine("Selecting kolmob-delve.ccs. Previous CCS: " + Preferences.getString("customCombatScript"));
      return KolEngine.execute("ccs kolmob-delve");
    } catch (IOException ex) { return fail("Cannot set up Delve: " + ex.getMessage()); }
  }

  // Own small bounded wrapper for KoLmafia's existing Daily Dungeon engine. No mall purchases,
  // no overriding user's combat script, and no consuming an entire day's turns.
  static final String DUNGEON_ASH = """
      void main() {
        if (get_property("dailyDungeonDone").to_boolean()) {
          print("Daily Dungeon already completed today.");
          return;
        }
        if (item_amount($item[eleven-foot pole]) == 0 || item_amount($item[Pick-O-Matic lockpicks]) == 0) {
          abort("Put an eleven-foot pole and Pick-O-Matic lockpicks in inventory first. No purchases made.");
        }
        string[string] old;
        string[int] choices = { "choiceAdventure689", "choiceAdventure690", "choiceAdventure691",
          "choiceAdventure692", "choiceAdventure693", "choiceAdventureScript" };
        foreach i, p in choices old[p] = get_property(p);
        item ring = $item[ring of Detect Boring Doors];
        item prior = equipped_item($slot[acc3]);
        boolean swapped = false;
        try {
          if (!have_equipped(ring) && item_amount(ring) > 0) swapped = equip($slot[acc3], ring);
          set_property("choiceAdventureScript", "");
          set_property("choiceAdventure689", "1");
          set_property("choiceAdventure690", have_equipped(ring) ? "2" : "3");
          set_property("choiceAdventure691", have_equipped(ring) ? "2" : "3");
          set_property("choiceAdventure692", "3");
          set_property("choiceAdventure693", "2");
          int start = my_turncount();
          for i from 1 to 15 {
            if (get_property("dailyDungeonDone").to_boolean() || my_adventures() == 0 || my_turncount() - start >= 15) break;
            if (!adventure(1, $location[The Daily Dungeon])) break;
          }
          if (get_property("dailyDungeonDone").to_boolean()) print("Daily Dungeon completed!");
          else print("Daily Dungeon stopped before completion. Review combat/recovery or the current choice.", "red");
        } finally {
          foreach p, v in old set_property(p, v);
          if (swapped && !equip($slot[acc3], prior)) print("Restore your previous accessory manually.", "red");
        }
      }
      """;

  public static boolean dailyDungeon() {
    try {
      Path file = scripts().resolve("kolmob/daily-dungeon.ash");
      Files.createDirectories(file.getParent());
      if (!Files.exists(file)) write(file, DUNGEON_ASH);
      else if (!read(file).equals(DUNGEON_ASH)) {
        return fail("kolmob/daily-dungeon.ash has custom changes. Run it directly or rename it to restore the built-in wrapper.");
      }
      return KolEngine.execute("call kolmob/daily-dungeon.ash");
    } catch (IOException ex) { return fail("Cannot open Daily Dungeon script: " + ex.getMessage()); }
  }
  // The Party Fair helper deliberately does not buy a pass, buy quest items, change equipment,
  // reject a quest, or override the player's combat/recovery settings. Only explicit quest mode
  // may intentionally consume paid adventures. All choice preferences are restored.
  static final String PARTY_ASH = """
      void party_status() {
        print("Neverending Party free encounters remaining: " + max(0, 10 - get_property("_neverendingPartyFreeTurns").to_int()));
        print("Party Fair: " + get_property("_questPartyFair") + " | " + get_property("_questPartyFairQuest")
          + " | progress: " + get_property("_questPartyFairProgress"));
      }

      boolean party_choices(boolean quest_mode) {
        set_property("choiceAdventure1324", "5");
        if (!quest_mode) return true;
        string state = get_property("_questPartyFair");
        string task = get_property("_questPartyFairQuest");
        string progress = get_property("_questPartyFairProgress");
        if (state == "unstarted") return true;
        if (state == "finished" || state == "" || task == "") return false;
        if (task == "food" || task == "booze") {
          string room = task == "food" ? "2" : "3";
          string choice = task == "food" ? "choiceAdventure1326" : "choiceAdventure1327";
          if (state == "started" && progress == "") {
            set_property("choiceAdventure1324", room);
            set_property(choice, "3");
          } else {
            string[int] need = split_string(progress, " ");
            if (count(need) != 2 || need[0].to_int() <= 0 || need[1].to_int() <= 0) {
              print("Cannot identify Party Fair requirements. Check your quest log before retrying.", "red");
              return false;
            }
            int qty = need[0].to_int();
            item requested = to_item(need[1].to_int());
            if (requested == $item[none] || item_amount(requested) < qty) {
              print("Bring " + qty + " " + requested + " in inventory and resume. No quest items bought.", "red");
              return false;
            }
            set_property("choiceAdventure1324", room);
            set_property(choice, "4");
          }
        } else if (state != "step2") {
          if (task == "partiers" && progress.to_int() >= 4 && item_amount($item[jam band bootleg]) > 0) {
            set_property("choiceAdventure1324", "1");
            set_property("choiceAdventure1325", "3");
          } else if (task == "partiers" && progress.to_int() >= 5 && item_amount($item[Purple Beast energy drink]) > 0) {
            set_property("choiceAdventure1324", "3");
            set_property("choiceAdventure1327", "5");
          } else if (task == "woots" && item_amount($item[very small red dress]) > 0) {
            set_property("choiceAdventure1324", "1");
            set_property("choiceAdventure1325", "5");
          } else if (task == "woots" && item_amount($item[electronics kit]) > 0) {
            set_property("choiceAdventure1324", "4");
            set_property("choiceAdventure1328", "4");
          } else if (task == "dj" && my_buffedstat($stat[moxie]) >= 300) {
            set_property("choiceAdventure1324", "1");
            set_property("choiceAdventure1325", "4");
          } else if (task != "partiers" && task != "woots" && task != "dj" && task != "trash") {
            print("Unknown Party Fair quest. Check the quest log.", "red");
            return false;
          }
        }
        return true;
      }

      void main(string mode) {
        if (mode != "status" && mode != "free" && mode != "questfree" && mode != "quest")
          abort("Use status, free, questfree, or quest.");
        if (mode == "status") { party_status(); return; }
        if (handling_choice() || current_round() > 0)
          abort("Finish your current choice or combat before running the Party.");
        // Read the actual zone listing; Mafia recognizes when today's free turns are used.
        visit_url("town_wrong.php");
        if (!can_adventure($location[The Neverending Party]))
          abort("Neverending Party is not accessible. Unlock it or activate today's guest pass manually.");
        boolean quest_mode = mode != "free";
        int paid_limit = mode == "quest" ? 20 : 0;
        int start = my_turncount();
        string[int] choices = { "choiceAdventure1322", "choiceAdventure1323", "choiceAdventure1324",
          "choiceAdventure1325", "choiceAdventure1326", "choiceAdventure1327", "choiceAdventure1328",
          "choiceAdventureScript" };
        string[string] old;
        foreach i, p in choices old[p] = get_property(p);
        try {
          set_property("choiceAdventureScript", "");
          set_property("choiceAdventure1322", "1");
          set_property("choiceAdventure1323", "1");
          for i from 1 to 45 {
            if (quest_mode && get_property("_questPartyFair") == "finished") break;
            if (my_adventures() <= 0 || handling_choice() || current_round() > 0) break;
            if (paid_limit == 0 && get_property("_neverendingPartyFreeTurns").to_int() >= 10) break;
            if (paid_limit > 0 && my_turncount() - start >= paid_limit) break;
            if (!party_choices(quest_mode)) break;
            int before = my_turncount();
            boolean ok = adv1($location[The Neverending Party], -1, "");
            if (paid_limit == 0 && my_turncount() > before) {
              print("A paid turn was unexpectedly spent; stopping free-only mode.", "red");
              break;
            }
            if (!ok) break;
          }
          party_status();
          print("Paid turns used: " + (my_turncount() - start));
          if (quest_mode && get_property("_questPartyFair") != "finished")
            print("Party Fair not complete. Review requirements, turn budget or combat log before resuming.", "blue");
        } finally {
          foreach p, v in old set_property(p, v);
        }
      }
      """;

  public static boolean neverendingParty(String mode) {
    if (!List.of("status", "free", "questfree", "quest").contains(mode))
      return fail("Usage: kolmob-party status|free|questfree|quest");
    try {
      Path file = scripts().resolve("kolmob/neverending-party.ash");
      Files.createDirectories(file.getParent());
      if (!Files.exists(file)) write(file, PARTY_ASH);
      else if (!read(file).equals(PARTY_ASH)) {
        return fail("kolmob/neverending-party.ash has custom changes. Run it directly or rename it to restore the built-in wrapper.");
      }
      return KolEngine.execute("call kolmob/neverending-party.ash " + mode);
    } catch (IOException ex) { return fail("Cannot open Neverending Party script: " + ex.getMessage()); }
  }

}
