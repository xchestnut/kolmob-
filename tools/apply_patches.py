#!/usr/bin/env python3
"""Small source patches applied to the synced upstream core (fails loudly if upstream changed)."""
import os, sys
ROOT = os.path.join(os.path.dirname(os.path.dirname(os.path.abspath(__file__))), 'kolmafia-core/src/main/java')
PATCHES = [
    ('net/sourceforge/kolmafia/maximizer/Evaluator.java', '        double delta = this.getScore(mods, Map.of(Slot.NONE, item), Map.of()) - nullScore;', '        // Preserve the strongest alternate partner in each slot, without promoting every sword\n        // or off-element source into the combinatorial search.\n        if (special != null && item.initial > 0 && special.partner(slot, item, mods)) break gotItem;\n        double delta = this.getScore(mods, Map.of(Slot.NONE, item), Map.of()) - nullScore;'),
    ('net/sourceforge/kolmafia/maximizer/Evaluator.java', '    // Get best Familiars for Crown of Thrones and Buddy Bjorn', '    if (special != null) special.promotePartners();\n    // Get best Familiars for Crown of Thrones and Buddy Bjorn'),

    ('net/sourceforge/kolmafia/maximizer/Evaluator.java', '  private Evaluator() {}', '  private KolmobDamage damage;\n  private KolmobSpecial special;\n  private Evaluator() {}\n\n  public void describeRepeats(Modifiers mods, Map<Slot, AdventureResult> gear, Map<String, Double> out) {\n    if (damage != null) damage.points(mods, gear, expression, out);\n    if (special != null) special.score(mods, gear, out);\n  }'),
    ('net/sourceforge/kolmafia/maximizer/Evaluator.java', '    this.expression.parse(expr);', '    this.damage = KolmobDamage.active();\n    this.expression.parse(expr);\n    if (damage != null) special = new KolmobSpecial(expression, damage.combat);'),
    ('net/sourceforge/kolmafia/maximizer/Evaluator.java', 'val += mods.getDouble(DoubleModifier.WEAPON_DAMAGE_PCT);', 'val += damage == null ? mods.getDouble(DoubleModifier.WEAPON_DAMAGE_PCT) : damage.percent(mods, equipment, false, mods.getDouble(DoubleModifier.WEAPON_DAMAGE_PCT));'),
    ('net/sourceforge/kolmafia/maximizer/Evaluator.java', 'val += mods.getDouble(DoubleModifier.RANGED_DAMAGE_PCT);', 'val += damage == null ? mods.getDouble(DoubleModifier.RANGED_DAMAGE_PCT) : damage.percent(mods, equipment, true, mods.getDouble(DoubleModifier.RANGED_DAMAGE_PCT));'),
    ('net/sourceforge/kolmafia/maximizer/Evaluator.java', '    // Add fudge factor for Rollover Effect', '    if (damage != null) score += damage.points(mods, equipment, expression, null);\n    if (special != null) score += special.score(mods, equipment, null);\n    // Add fudge factor for Rollover Effect'),
    ('net/sourceforge/kolmafia/maximizer/Evaluator.java', '        if ((hoboPowerUseful &&', '        // Retain repeaters even when their isolated modifier score is zero.\n        if (damage != null && (damage.candidate(id, expression) || special.needsPartners(id))) {\n          item.automaticFlag = true;\n          item.conditionalFlag = true;\n          break gotItem;\n        }\n        if ((hoboPowerUseful &&'),
    ('net/sourceforge/kolmafia/maximizer/Evaluator.java', '        !this.expression.booleanMask.isEmpty());', '        // Native bounds cannot see conditional repeats or rescaled percentages.\n        !this.expression.booleanMask.isEmpty() && (damage == null || !special.affectsBounds()));'),

    # Android ignores System.setProperty("user.dir"), so let the app choose the data root explicitly.
    ('net/java/dev/spellcast/utilities/UtilityConstants.java',
     '\tpublic static final File ROOT_LOCATION =\n\t\tBoolean.getBoolean( "useCWDasROOT" ) ?',
     '\tpublic static final File ROOT_LOCATION =\n\t\tSystem.getProperty( "kolmob.root" ) != null ?\n\t\tnew File( System.getProperty( "kolmob.root" ) ).getAbsoluteFile() :\n\t\tBoolean.getBoolean( "useCWDasROOT" ) ?'),
    # Android 13 has no java.lang.Runtime.version(), and newer Android reports its own Java level, so the "update to
    # Java 25" warning at login is wrong on a phone.
    ('net/sourceforge/kolmafia/KoLmafia.java',
     'if (Runtime.version().feature() >= UPCOMING_MINIMUM_JAVA_VERSION) return List.of();',
     'if (true) return List.of(); // Android: no Runtime.version()'),
    # Headless, KoLmafia asks every question on the console. Kolmob is headless but shows questions as dialogs, so let
    # the user interface take them; upstream's default user interface still asks on the console.
    ('net/sourceforge/kolmafia/session/UserPrompt.java',
     '''    if (StaticEntity.isHeadless()) {
      return UserPromptConsole.ask(request);
    }

''',
     '''    // Kolmob: the user interface takes every question, headless or not

'''),
    # Kolmob: pause button. The script thread waits here, just before its next request, while paused (see KolPause).
    ('net/sourceforge/kolmafia/request/GenericRequest.java',
     '''  @Override
  public void run() {
    if (GenericRequest.sessionId == null
        && !(this instanceof LoginRequest)''',
     '''  @Override
  public void run() {
    net.sourceforge.kolmafia.KolPause.awaitResume();
    if (GenericRequest.sessionId == null
        && !(this instanceof LoginRequest)'''),
    # Kolmob: the pause button must not hold up the login that renews a timed-out session.
    ('net/sourceforge/kolmafia/request/LoginRequest.java',
     '''  public static final boolean isInstanceRunning() {''',
     '''  /** Kolmob: true while this thread is logging in again after KoL timed the session out. */
  public static boolean kolmobTimingIn() {
    return Thread.holdsLock(LoginRequest.TIME_IN_LOCK) || LoginRequest.isTimingIn;
  }

  public static final boolean isInstanceRunning() {'''),
]
# Keep the equipment notes that the native numeric modifier parser skips.
# Generate from the same pinned data as the running game engine, without web requests.
import re, json, html
from pathlib import Path
def equipment_notes():
    data = Path(ROOT).parent / 'resources' / 'data'
    names = {}
    for line in (data / 'items.txt').read_text(encoding='utf8').splitlines():
        fields = line.split('\t')
        if len(fields) >= 5 and fields[0].isdigit():
            names[fields[1]] = int(fields[0])
    notes = {}
    gear = (data / 'modifiers.txt').read_text(encoding='utf8').split('# Hats section')[1].split('# Minstrel section')[0]
    for line in gear.splitlines():
        if not line.startswith('# ') or ': ' not in line: continue
        name, detail = line[2:].split(': ',1)
        if name not in names: continue
        clean = html.unescape(re.sub('<[^>]*>', '', detail.replace('<br/>', ' ').replace('<p>', ' ')))
        notes.setdefault(names[name], []).append(' '.join(clean.split()))
    out = Path(ROOT) / 'net/sourceforge/kolmafia/maximizer/KolmobNotes.java'
    rows = ['package net.sourceforge.kolmafia.maximizer;', 'final class KolmobNotes {',
            '  static String get(int id) { return switch (id) {']
    for id, lines in notes.items():
        rows.append('    case %d -> %s;' % (id,json.dumps(' • '.join(lines),ensure_ascii=False)))
    rows += ['    default -> "";', '  }; }', '}']
    out.write_text('\n'.join(rows),encoding='utf8')
    print('Indexed', len(notes), 'equipment descriptions')
equipment_notes()

bad = 0
for rel, old, new in PATCHES:
    p = os.path.join(ROOT, rel)
    s = open(p, encoding='utf-8').read()
    if new in s:
        continue
    if old not in s:
        print('PATCH FAILED (upstream changed?):', rel); bad += 1; continue
    open(p, 'w', encoding='utf-8').write(s.replace(old, new, 1))
    print('patched', rel)
sys.exit(1 if bad else 0)
