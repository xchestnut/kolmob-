package net.sourceforge.kolmafia;

import static org.junit.jupiter.api.Assertions.*;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashSet;
import org.junit.jupiter.api.Test;

public class KolmobScriptCatalogTest {
  @Test
  void pathsAndInstallOrder() {
    var ids = new HashSet<String>();
    for (var entry : KolScriptCatalog.entries()) {
      assertTrue(ids.add(entry.id()));
      assertFalse(entry.path().startsWith("/"));
      assertFalse(entry.path().contains(".."));
    }
    assertEquals("release", KolScriptCatalog.find("delve").branch());
    assertEquals("delve.js", KolScriptCatalog.find("delve").path());
    assertEquals("garbage-collector/garbo.js", KolScriptCatalog.find("garbo").path());
    assertEquals("release", KolScriptCatalog.find("garbo").branch());
    assertEquals(java.util.List.of("c2t_apron", "c2t_megg", "autoscend", "autokol", "autosea"),
        KolScriptCatalog.installOrder(KolScriptCatalog.find("autosea")).stream().map(KolScriptCatalog.Entry::id).toList());
    assertEquals("PirateRealm.ash", KolScriptCatalog.find("piraterealm").path());
    assertEquals(java.util.List.of("gain", "piraterealm"),
        KolScriptCatalog.installOrder(KolScriptCatalog.find("piraterealm")).stream().map(KolScriptCatalog.Entry::id).toList());
    assertTrue(KolScriptCatalog.seaInvocation("call autosea.ash farm 20"));
    assertTrue(KolScriptCatalog.seaInvocation("autosea status"));
    assertFalse(KolScriptCatalog.seaInvocation("set autosea_deepcityPath = gladiator"));
  }

  @Test
  void repairsOfficialAutoscendMismatchWithoutChangingForkOrOtherCode() {
    String source = "void foo() { int limit = auto_getConsumablePriceLimit(); print(limit); }";
    String patched = KolScriptCatalog.compatibleUpgrade(source, "// official autoscend");
    assertFalse(patched.contains("auto_getConsumablePriceLimit()"));
    assertTrue(patched.contains("autoBuyPriceLimit"));
    assertTrue(patched.contains("auto_consumablePriceLimit"));
    assertTrue(patched.contains("print(limit)"));
    assertEquals(patched, KolScriptCatalog.compatibleUpgrade(patched, ""));
    assertEquals(source, KolScriptCatalog.compatibleUpgrade(source, "int auto_getConsumablePriceLimit() { return 1; }"));
    assertEquals("other script", KolScriptCatalog.compatibleUpgrade("other script", ""));
    String errors = KolEngine.checkAsh("kolmob_compat_test.ash", patched);
    assertFalse(errors.contains("\tERROR\t"), errors);
  }

  @Test
  void dailyDungeonWrapperParses() {
    String errors = KolEngine.checkAsh("kolmob_daily_dungeon_test.ash", KolScriptCatalog.DUNGEON_ASH);
    assertFalse(errors.contains("\tERROR\t"), errors);
  }

  @Test
  void partyWrapperParses() {
    String errors = KolEngine.checkAsh("kolmob_party_test.ash", KolScriptCatalog.PARTY_ASH);
    assertFalse(errors.contains("\tERROR\t"), errors);
  }

  @Test
  void installedPirateRealmParses() throws Exception {
    if (!"true".equals(System.getenv("KOLMOB_TEST_SEA"))) return;
    Path root = KoLConstants.SCRIPT_LOCATION.toPath();
    assertTrue(Files.isRegularFile(root.resolve("gain.ash")));
    Path main = root.resolve("PirateRealm.ash");
    assertTrue(Files.isRegularFile(main));
    String errors = KolEngine.checkAsh(main.toAbsolutePath().toString(), Files.readString(main));
    assertFalse(errors.contains("\tERROR\t"), errors);
  }

  /** CI copies the exact tested upstream script snapshots to the test root, never executes them. */
  @Test
  void installedSeaImportsParse() throws Exception {
    if (!"true".equals(System.getenv("KOLMOB_TEST_SEA"))) return;
    Path root = KoLConstants.SCRIPT_LOCATION.toPath();
    Path upgrade = root.resolve("autokol/autokol_upgrade.ash");
    Path consume = root.resolve("autoscend/auto_consume.ash");
    assertTrue(Files.isRegularFile(upgrade));
    assertTrue(Files.isRegularFile(consume));
    String orig = Files.readString(upgrade);
    String patched = KolScriptCatalog.compatibleUpgrade(orig, Files.readString(consume));
    try {
      Files.writeString(upgrade, patched);
      Path main = root.resolve("autosea.ash");
      String errors = KolEngine.checkAsh(main.toAbsolutePath().toString(), Files.readString(main));
      assertFalse(errors.contains("\tERROR\t"), errors);
    } finally {
      Files.writeString(upgrade, orig);
    }
  }
}
