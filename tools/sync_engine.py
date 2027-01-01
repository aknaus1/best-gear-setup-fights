#!/usr/bin/env python3
"""Mirror Best Gear Setup's engine (the data and calc packages and the resources they load), its look (the theme and
the styled controls) and its result view (VIEW_FILES: the view, its equipment grid and the supplies it shows) into
this repo.

Usage: python tools/sync_engine.py <path-to-best-gear-setup-checkout>

Copies src/main/java/com/bestgearsetup/{data,calc}, the classes in UI_FILES and VIEW_FILES, the bundled resources those
classes name (a path ending in / is a folder, copied whole), and a few test helpers, rewriting the package
com.bestgearsetup -> com.bestgearsetupfights and the resource path /com/bestgearsetup/ ->
/com/bestgearsetupfights/. Writes the source commit to ENGINE_VERSION and every mirrored
file's SHA-256 to tools/engine-manifest.txt, which EngineMirrorTest checks so nobody edits the mirror by hand.
Files the tool did not write (EngineAccess.java, boss-fights.json, ...) are left alone; files a previous run
wrote that the source no longer has are deleted. Host-only classes (UNUSED) and methods (HOST_ONLY) are left out,
along with display blocks unused by Fights (HOST_DISPLAY). The plan_view and planner_settings
projections keep only supported result controls and equipment settings.
Pure static helpers use Lombok's UtilityClass.
The generated production Java uses compact whitespace. The sync stops if formatting changes a token.
"""

import hashlib
import pathlib
import re
import subprocess
import sys

PACKAGES = ("data", "calc")
# Host-only classes. Fights provides its own MonsterCatalog for the shared Game snapshot.
UNUSED = ("calc/DefenceFocus.java", "calc/FillMode.java", "calc/WildernessTargets.java", "calc/SearchNotes.java", "data/EquipmentRequirements.java",
    "data/GameDataLoader.java", "data/MonsterGroup.java", "data/MonsterCatalog.java")
# The look: self-contained but for Sidebar's small helpers, which ui/ here has its own of.
UI_FILES = ("ui/Theme.java", "ui/Controls.java", "ui/SidebarCard.java", "ui/SpriteCache.java")
# The shared result controls use the planner adapter directly after plan_view.
VIEW_FILES = ("ui/PanelParts.java", "SearchResults.java", "account/BoostAccess.java", "supplies/RuneUse.java",
    "supplies/Runes.java", "supplies/Supplies.java", "ui/SetupView.java", "ui/EquipmentGrid.java", "ui/ItemMenus.java",
    "ui/PrayerBook.java")
TEST_HELPERS = ("calc/TestData.java", "calc/TestFactories.java", "calc/Optimizers.java")
SOURCE_PACKAGE = re.compile(r"\bcom\.bestgearsetup\b")
SOURCE_PATH = "/com/bestgearsetup/"
TARGET_PATH = "/com/bestgearsetupfights/"
RESOURCE_REF = re.compile(r'"/com/bestgearsetup/([^"]+)"')
IMPORT = re.compile(r"^import (?:static )?com\.bestgearsetup\.(\w+)", re.MULTILINE)
TEXT_SUFFIXES = (".java", ".json", ".md", ".txt")

ROOT = pathlib.Path(__file__).resolve().parent.parent
MANIFEST = ROOT / "tools" / "engine-manifest.txt"
VERSION = ROOT / "ENGINE_VERSION"


def git(source, *args):
    return subprocess.run(["git", "-C", str(source), *args], check=True, capture_output=True, text=True).stdout.strip()


def rewrite(text):
    return SOURCE_PACKAGE.sub("com.bestgearsetupfights", text.replace(SOURCE_PATH, TARGET_PATH))


# Omit the host's monster picker, comparison and explanation methods. Include the first
# parameter type for overloaded methods. These top-level members start in column 1.
HOST_ONLY = {
    "SearchResults.java": ("isEmpty",),
    "account/BoostAccess.java": ("allowed", "owns"),
    "calc/Access.java": ("lostOnDeath(Outfit", "lostOnDeath(Setup"),
    "calc/Antifire.java": ("of",),
    "calc/AttackReach.java": ("restrictionNote",),
    "calc/EncounterPhases.java": ("applies",),
    "calc/Mitigation.java": ("encounterNote",),
    "calc/Optimizer.java": ("fillMetric", "keepingTies", "scoreWithBestOption"),
    "calc/SlayerEquipment.java": ("notes", "inKaruulm(Monster monster,Limits settings"),
    "calc/SpecialPlan.java": ("isSwitch",),
    "calc/SpellFilter.java": ("isEmpty",),
    "data/Budget.java": ("floorShown",),
    "data/Game.java": ("findPotion", "searchItems"),
    "data/Gear.java": ("decorations",),
    "data/Summary.java": ("asMonster", "getAttributes", "getDisplayName"),
    "data/WikiData.java": ("date",),
    "supplies/RuneUse.java": ("isEmpty",),
    "ui/Controls.java": ("builtFont", "label", "themed(JComponent c,ExtraStyle"),
    "ui/EquipmentGrid.java": ("setCorner",),
    "ui/SetupView.java": ("tabDetail", "refreshComparison", "loadPeek", "updatePeek", "addKillTime", "refreshSupplies", "open"),
    "ui/ItemMenus.java": ("withFieldGuide",),
    "ui/SidebarCard.java": ("setToolTip",),
    "ui/Theme.java": ("current", "text", "strings"),
}


def without_host_methods(name, text):
    for member in HOST_ONLY.get(name, ()):
        prefix = member if "(" in member else member + "("
        # Refuse an ambiguous or reformatted declaration instead of guessing where to cut.
        pattern = (r"(?m)^(?:/\*\*(?:(?!\*/)[\s\S])*\*/\n)?"
                   r"[a-zA-Z][\w <>.,]* " + re.escape(prefix) +
                   r"[^;{\n]*\)\{(?:[^\n{}]*\}|\n(?:[\t ][^\n]*\n|\n)*\})\n\n?")
        text, count = re.subn(pattern, "", text)
        if count != 1:
            sys.exit(f"{name}: review the host-only method {member} before syncing")
    if name == "data/Summary.java":
        text = text.replace("import java.util.stream.Collectors;\n", "")
    return text


# The host can display God Wars and death risk inputs which Fights supplied as an empty list
# and null respectively. Omit those blocks and the host-only result fields. Keep Wilderness limits.
HOST_DISPLAY = {
    # No hosted or standalone setting selects a Karuulm assignment, a diary
    # exemption or a Forinthry Surge. Keep the ordinary dungeon requirements.
    "calc/Limits.java": ("boolean kourendEliteDiary;", "boolean karuulmDungeon;"),
    "calc/CombatModifiers.java": ("boolean forinthrySurge;",),
    "calc/Optimizer.java": ("static boolean pruneSpells=true;", "\tboolean anyStyle=false;", "\t\tanyStyle=true;"),
    "calc/WeaponPoison.java": ("private final String displayName;", "@Override public String toString()"),
    # Fight resolution retains encounter names and all matching NPC IDs. Full
    # attributes are on the monster, so don't build a second list per variant.
    "data/Summary.java": ("private int combatLevel;", "private boolean boss;",
                          "private List<String> attributes;", "@Override public String toString()"),
    "data/Monsters.java": (
        "\t\t\tsummary.setCombatLevel(", "\t\t\tsummary.setBoss(", "\t\t\tvar attributes=",
        "\t\t\tif(monster.getAttributes()", "\t\t\tsummary.setAttributes(",
        "@Getter private final String retrieved;", "\tprivate String retrievedUtc;",
    ),
    "data/WikiData.java": ("@Getter private final String retrieved;", "\tprivate String retrievedUtc;"),
    "ui/EquipmentGrid.java": ("private final JPanel corner=clearPanel(new GridBagLayout());",),
    "ui/Controls.java": (
        'private static final String LABEL=', "\t\tif(child && c instanceof AbstractButton){",
        "interface ExtraStyle {",
    ),
    "ui/Theme.java": (
        "private static final JsonObject ROOM=", "static final List<String> LABELS=", "\tif(LABELS.contains(key)){",
    ),
    "ui/ItemMenus.java": ("\t\twithFieldGuide(menu,id,plugin);", "import javax.swing.event."),

    "SearchResults.java": (
        "import com.bestgearsetup.supplies.GodWarsProtection;", "List<String> notes;", "boolean assumedLevels;",
        "boolean rememberedLevels;", "List<String> warnings;", "String raidScaling;", "int baseDefence;",
        "List<GodWarsProtection.Need> godItems;", "ToLongFunction<Setup> deathRisk;",
    ),
    "ui/SetupView.java": (
        "private final Map<Type,Integer> weapons;", "Setup original;", "\toriginal=null;",
        "\tif(original==null) loadPeek();", "\tif(original!=null) return;", "\tupdatePeek();",
        "\tint percent=-1;", "\t\tif(percent>=0 && percent<100){",
        "\tvar needs=results.getGodItems();",
        "\tif(needs!=null) for(var need : needs){", "\tif(results.getDeathRisk()!=null){",
    ),
    "supplies/Supplies.java": ("\tvar godItems=new ArrayList<Gear>();", "\tfor(var need : results.getGodItems()){"),
}


def without_host_display(name, text):
    """Remove named declarations and whole blocks using the host's tab indentation. Fail on drift."""
    if name not in HOST_DISPLAY:
        return text
    lines = text.splitlines(keepends=True)
    for prefix in HOST_DISPLAY[name]:
        found = [i for i, line in enumerate(lines) if line.startswith(prefix)]
        if len(found) != 1:
            sys.exit(f"{name}: expected one host-only declaration starting with {prefix!r}, found {len(found)}")
        start = end = found[0]
        first = lines[start].rstrip()
        if first.endswith("{"):
            indent = first[:len(first) - len(first.lstrip())]
            end += 1
            while end < len(lines) and (not lines[end].strip() or lines[end].startswith(indent + "\t")):
                end += 1
            if end >= len(lines) or lines[end].rstrip() != indent + "}":
                sys.exit(f"{name}: expected a closing brace for {prefix!r}")
        elif not first.endswith((";", "}")):
            sys.exit(f"{name}: check host-only declaration {prefix!r}")
        if start and lines[start - 1].rstrip().endswith("*/"):
            start -= 1
            while start and lines[start].startswith(" *"):
                start -= 1
            if not lines[start].startswith("/**"):
                sys.exit(f"{name}: check the comment on {prefix!r}")
        elif start and lines[start - 1].lstrip().startswith("//"):
            start -= 1
        if end + 1 < len(lines) and not lines[end + 1].strip():
            end += 1
        del lines[start:end + 1]
    if name == "data/Monsters.java":
        return replace_once(name, "".join(lines), ",WikiData.date(root.retrievedUtc)", "")
    if name == "data/WikiData.java":
        return replace_once(name, "".join(lines), ",\n\t\tdate(root.retrievedUtc)", "")
    return "".join(lines).replace("a God Wars trip's god items the setup doesn't wear ({@link GodWarsProtection}), ", "")


def replace_once(name, text, old, new):
    if text.count(old) != 1:
        sys.exit(f"{name}: review the host expression {old!r}")
    return text.replace(old, new)


# These settings only travel by enum name; Fights has no selector for them.
# Check the complete shape of the declaration before dropping the host's UI labels.
LABELS = ("calc/CalcMode.java", "calc/DrainSpecs.java", "calc/SpecEnergy.java",
          "calc/WeaponHands.java", "data/Phase.java")


def planner_settings(name, text):
    if name in LABELS:
        key = name.split("/")[1][:-5]
        code = re.sub(QUOTED, lambda m: " " if m[0].startswith("/") else m[0], text, flags=re.S)
        bare = re.sub(r'\("[^"\n]*"\)', "", code)
        declaration = re.fullmatch(
            r"(package [\w.]+;)\s+import lombok\.(?:RequiredArgsConstructor|\*);\s+"
            r"(?:@Getter )?@RequiredArgsConstructor\s+public enum " + key +
            r"\s*\{\s*([A-Z_0-9,\s]+);\s*private final String (displayName|label);\s*"
            r"@Override public String toString\(\)\{return \3;\}\s*\}\s*", bare)
        if not declaration:
            sys.exit(f"{name}: review host option labels")
        constants = ",".join(token.strip() for token in declaration[2].split(","))
        return f"{declaration[1]}\n\npublic enum {key} {{\n{constants}\n}}\n"
    if name == "calc/WeaponPoison.java":
        # The host transmits enum names. Retain each option's real severity.
        text, count = re.subn(r'([A-Z_]+)\("[^"\n]+",(\d+)\)', r'\1(\2)', text)
        if count != 4:
            sys.exit(f"{name}: review poison options")
    if name == "calc/SlayerEquipment.java":
        text = replace_once(name, text, ', WYRMS=Names.list("wyrms")', '')
        text = replace_once(name, text, '(settings.isKourendEliteDiary() || !inKaruulm(monster,settings))',
                            '!inKaruulm(monster)')
    if name == "calc/Calc.java":
        text = replace_once(name, text, "mods.isForinthrySurge() ? 35 : 20", "20")
        text = replace_once(name, text, "(ctx.getModifiers().isForinthrySurge() ? 27 : 24)", "24")
    if name == "calc/Limits.java":
        return replace_once(name, text, """@Builder.Default
FillMode fillMode=FillMode.NONE;
@Builder.Default
DefenceFocus defenceFocus=DefenceFocus.TARGET;
/** How much DPS (percent) may be given up to fit fill items. */
double fillMarginPercent;
""", "")
    if name == "calc/Optimizer.java":
        text = replace_once(name, text, "import static com.bestgearsetup.calc.Effects.*;",
                            "import static com.bestgearsetup.calc.Effects.*;\nimport static com.bestgearsetup.calc.Dragonfire.*;")
        text = re.sub(QUOTED + r"|\bDragonfire\.(?=\w+\()", lambda m: "" if m[0] == "Dragonfire." else m[0],
                      text, flags=re.S)
        # Fights always leaves spare slots empty. Keep explicit FILL locks and
        # the target's defence and prayer tie-breaks as in the host's NONE mode.
        # Every Fights optimizer starts on normal attacks. Spec switches
        # still get a dedicated context, and still use hasSpecialAttack.
        for old, new in (
            ("private final boolean budgeted, onlySpecs;", "private final boolean budgeted;"),
            ("\tonlySpecs=this.ctx.getModifiers().isSpecialAttack();\n", ""),
            ("settings.isKillSpecials() && !onlySpecs", "settings.isKillSpecials()"),
            ("!onlySpecs && !effectApplies", "!effectApplies"),
            ("!onlySpecs && !settings.isPreventManualCast()", "!settings.isPreventManualCast()"),
            ("\t\tif(onlySpecs && !hasSpecialAttack(w,cls)) continue;\n", ""),
            ("\t\tif(onlySpecs && !hasSpecialAttack(weapon,cls)) continue;\n", ""),
            ('return anyStyle ? "it has no damaging special attack (Only special attacks is on)"\n\t\t: ', 'return '),
            ("!pruneSpells || spells.stream().noneMatch(", "spells.stream().noneMatch("),
            ("\t\tvar mode=settings.getFillMode();\n", ""),
            ("var prayer=fillMetric(FillMode.PRAYER);", "ToDoubleFunction<Gear> prayer=Gear::getPrayerBonus;"),
            ("var defence=fillMetric(FillMode.DEFENCE);", "var defence=targetDefenceMetric();"),
            ("mode==FillMode.DEFENCE || mode==FillMode.NONE && hardHitter()", "hardHitter()"),
            ("\tboolean tiesOnly=settings.getFillMode()==FillMode.NONE;\n", ""),
            ("*(1-(tiesOnly ? 0 : max(0,settings.getFillMarginPercent()))/100)", ""),
            ("tie=tiesOnly && !forced", "tie=!forced"),
            ("\tToDoubleFunction<Gear> fillBonus=settings.getFillMode()==FillMode.NONE ? null : fillMetric(settings.getFillMode());\n", ""),
            (" || (fillBonus!=null && fillBonus.applyAsDouble(item)>0)", ""),
        ):
            text = replace_once(name, text, old, new)
    return text


# FightResult is the only SetupView subclass. It has no hold-to-compare, always
# prices the entire plan, and provides its own phase timer. The bank follows
# the whole plan rather than the selected setup. The host's custom labels, extra
# painters and Field Guide lookup callback aren't installed in Fights.
VIEW_EDITS = {
    "ui/SetupView.java": (
        ('" DPS"+tabDetail(this,found)', '" DPS with "+itemName(found.getLoadout().getWeapon())'),
        ("plugin!=null && plugin.isSunfireRunes()", "plugin.isSunfireRunes()"),
        ("if(plugin!=null)\n\t\taddTripLines", "addTripLines"),
        ("boolean trip=target()==null || Scaling.raid(target())", "boolean trip=Scaling.raid(target())"),
        ("final SetupActions plugin;", "final BestGearSetupPlugin plugin;"),
        ("(original==null ? selected : original)", "selected"),
        ("\t\t\tif(original==null) fillSwaps();", "\t\t\tfillSwaps();"),
        ("\t\t// A held comparison hides the swaps, but they still belong to the setup we return to.\n", ""),
        ("if(original==null && selected!=searched)", "if(selected!=searched)"),
        ("Slot open=original==null ? expanded : null;", "Slot open=expanded;"),
        ("/** Shows the setup, found or with a what-if tried on (the bank keeps the found one). */\n"
         "void show(Setup setup){display(setup,potionsFor(setup));}\n\n"
         "/** Reuse the same potion choice for trip supplies, boost icons and the bank. */\n"
         "private List<Supply> display(Setup setup,List<Potion> potions){",
         "abstract void addKillTime(JPanel box,Dps d);\n\n"
         "private void open(Type type){select(type,best(type));}\n\n"
         "void refreshSupplies(){if(selected!=null)show(selected);}\n\n"
         "/** Shows the setup, found or with a what-if tried on (the bank keeps the whole plan). */\n"
         "void show(Setup setup){\n\tvar potions=potionsFor(setup);"),
        ("\treturn supplies;\n", ""),
        (", or null to cost only the selected setup", ""),
        (" and gives it to the bank", ""),
        ("boolean plan=planGear!=null;\n\tfor(Gear item : plan ? planGear : pricedItems(l,special)){",
         "for(Gear item : planGear){"),
        ("if(plan) continue;", "continue;"),
        ("plan ? units-ownedUnits : held ? 0 : 1;", "units-ownedUnits;"),
        (" && (plan || other.isEmpty()) ?", " ?"),
        ('+(plan ? "" : elsewhere))+unknown+(plan ? elsewhere : "")', ')+unknown+elsewhere'),
        ('(plan ? "The fight\'s gear, worn and carried. " : "")', '"The fight\'s gear, worn and carried. "'),
        ('planGear==null && r==best(selectedType) ? -1 : weaponId(r)', 'weaponId(r)'),
        ("\t\t\t// Here the best setup is no pick: -1 matches no weapon, so the style opens on its best again.\n", ""),
        (", with its percentage of Best in slot\n * DPS in the corner (like a stack size) when under 100.", "."),
        (" and can look it up in Field Guide.", "."),
        ('ItemMenus.withFieldGuide(ItemMenus.of("Exclude "+name,\n\t\t() -> plugin.setExcluded(id,true)),id,plugin)',
         'ItemMenus.of("Exclude "+name,() -> plugin.setExcluded(id,true))'),
    ),
    "ui/Controls.java": (
        ("\t\telse if(child && kind instanceof ExtraStyle)\n\t\t\t((ExtraStyle) kind).apply(true);\n", ""),
        ("import static java.awt.Color.*;", "import static java.awt.Color.*;\nimport static com.bestgearsetup.ui.Theme.*;"),
    ),
}


def plan_view(name, text):
    if name == "ui/Theme.java":
        text = replace_once(name, text, 'if(key.equals("_comment")) return null;',
                            'if(key.equals("_comment")) return null;\n\tif(EDITOR.getAsJsonObject("labels").has(key)) return "Host label";')
        return replace_once(name, text, '" must be one of "+String.join(", ",strings(allowed))', '" is invalid"')
    if name == "ui/EquipmentGrid.java":
        text = replace_once(name, text, "add(cell==2 ? corner : clearPanel(null));", "add(clearPanel(null));")
    for old, new in VIEW_EDITS.get(name, ()):
        if text.count(old) != 1:
            sys.exit(f"{name}: review the host display expression {old!r}")
        text = text.replace(old, new)
    if name in ("ui/ItemMenus.java", "ui/EquipmentGrid.java"):
        text = re.sub(QUOTED + r"|\bSetupActions\b", lambda m: "BestGearSetupPlugin" if m[0] == "SetupActions" else m[0],
                      text, flags=re.S)
    if name == "ui/Controls.java":
        text = re.sub(QUOTED + r"|\bTheme\.(?=(?:color|style)\()", lambda m: "" if m[0] == "Theme." else m[0], text,
                      flags=re.S)
    return text


# Check Java 11 literals, comments, names and operators before and after formatting.
# Leave a future source revision untouched on disk if two operators would fuse.
QUOTED = r'"(?:\\.|[^"\\])*"|\'(?:\\.|[^\'\\])*\'|//[^\n]*|/\*.*?\*/'
TOKEN = re.compile(QUOTED + r'|[\w$]+|>>>=|>>>|>>=|<<=|\.\.\.|::|->|\+\+|--|&&|\|\||<<|>>|[!<>=+*/%&|^-]=|\S', re.S)
SPACES = re.compile(QUOTED + r"| +(?=[:?(){}=!+&|-])|(?<=[:?(){}=!;+-]) +", re.S)


# Only plain @Value fields. Lombok still supplies final fields, a final class and all
# the original getters. Match both the receiver and field, never an arbitrary getX:
# thrall.getDps(), for example, calculates a rate rather than reading a stored value.
VALUE_READS = {
    "calc/Dps.java": (
        "a b r spec d dps opening start at ordinary base boosted result getDps() getOrdinary() getSpec()",
        "dps maxHit accuracy attackSpeedTicks averageHit maxHitDetail primaryDps targetsHit expectedSpeedTicks",
    ),
    "calc/Setup.java": (
        "a b r setup kept found searched selected result swap",
        "combatClass loadout dps buyCost unpricedItems filledSlots supportSpells special thrall",
    ),
    "calc/Style.java": ("s style getStyle()", "type stance"),
    "calc/Levels.java": ("levels", "attack strength defence ranged magic prayer hitpoints slayer"),
    "calc/Limits.java": (
        "settings",
        "mode budget shopStock tradeableOnly wildernessRiskLimited maxExpensiveItems expensiveItemThreshold "
        "maxTotalRisk spellbooks spellFilter resultsPerClass styles weaponHands calcMode attackXp strengthXp "
        "defenceXp membersItems dmmItems betaItems bountyHunterItems requireAtlatlAmmoRecovery preventManualCast "
        "killSpecials specEnergy drainSpecs ammoCount targetDistance antifire protectMagic locks excluded",
    ),
    "calc/SpecialPlan.java": (
        "plan spec special",
        "weapon offhand ammo style spell loadedAmmo special spec ordinary specsPerKill extraCost unpricedItems",
    ),
    "calc/Lock.java": ("lock shieldLock getLock()", "kind itemId"),
    "SearchResults.java": (
        "results",
        "monster startingHitpoints byType prayers potions locks thrall baseMagic boostedMagic levels antifire recalculators",
    ),
}


def value_declarations(name, text):
    if name not in VALUE_READS:
        return text
    cls = pathlib.Path(name).stem
    code = re.sub(QUOTED, lambda m: " " * len(m[0]), text, flags=re.S)
    if (not re.search(r"(?m)^@Value\n(?:@\w+[^\n]*\n)*public class " + cls + r" \{$", code)
            or re.search(r"@(?:[\w.]+\.)?NonFinal\b", code)):
        sys.exit(f"{name}: expected a Lombok value class")
    fields = set(VALUE_READS[name][1].split())
    declarations = []
    for match in re.finditer(r"(?m)^\w+(?:<[\w<>,. ]+>)? (\w+(?:, \w+)*)(?:=[^\n;]+)?;$", code):
        names = set(match[1].split(", "))
        if not fields.intersection(names):
            continue
        if not names <= fields:
            sys.exit(f"{name}: review grouped fields {match[1]}")
        fields -= names
        declarations.append(match.start())
    if fields:
        sys.exit(f"{name}: review missing value fields {sorted(fields)}")
    for field in VALUE_READS[name][1].split():
        getter = r"\b(?:get|is)" + field[0].upper() + field[1:]
        if re.search(getter + r"\s*\(\s*\)\s*(?:throws [\w., ]+)?\s*\{", code):
            sys.exit(f"{name}: cannot bypass a custom getter for {field}")
    for at in reversed(declarations):
        text = text[:at] + "public " + text[at:]
    return text


READS = {(owner, field[0].upper() + field[1:]): field
         for receivers, fields in VALUE_READS.values() for field in fields.split() for owner in receivers.split()}
RECEIVER = re.compile(r"(?<![\w$])\w+(?:\(\))?\Z")
MAX_RECEIVER = max(len(owner) for owner, _ in READS)


def value_reads(text):
    # Match the receiver before the dot separately so chained calls can both be projected.
    def read(match):
        if not match[1]:
            return match[0]
        owner = RECEIVER.search(text, max(0, match.start() - MAX_RECEIVER), match.start())
        field = owner and READS.get((owner[0], match[1]))
        return "." + field if field else match[0]
    return re.sub(QUOTED + r"|\.(?:get|is)([A-Z]\w*)\(\)", read, text, flags=re.S)


# Already final with an empty private constructor, no instance members and no initializer blocks.
# Keep explicit static on nested types so javac resolves them before annotation processing.
UTILITIES = {
    "data/ItemCosts", "data/Names", "data/OwnershipRules", "calc/AttackReach", "calc/Calc", "calc/Dragonfire",
    "calc/Effects", "calc/Mitigation", "calc/Rules", "calc/Scaling", "calc/SlayerEquipment", "calc/StatusEffects",
    "calc/Weapons", "ui/Controls", "ui/PanelParts", "account/BoostAccess", "supplies/Runes", "supplies/Supplies",
}


def utility(name, text):
    """Let Lombok supply the existing modifiers. Inspect outer declarations, skipping nested bodies and literals."""
    if name.removesuffix(".java") not in UTILITIES:
        return text
    cls = pathlib.Path(name).stem
    header = re.compile(r"^(public )?final class " + cls + r" ?\{$", re.M)
    constructor = "\nprivate " + cls + "(){}\n"
    if len(header.findall(text)) != 1 or text.count(constructor) != 1:
        sys.exit(f"{name}: expected a final utility with an empty private constructor")
    text = text.replace(constructor, "\n")
    depth = 0
    declaration, remove = [], []
    for token in TOKEN.finditer(text, header.search(text).end()):
        word = token[0]
        if word.startswith(("//", "/*")):
            continue
        if depth == 0 and word in (";", "{"):
            # An array initializer or lambda body may leave a trailing semicolon.
            words = [t[0] for t in declaration]
            if words or word == "{":
                if ("static" not in words and "enum" not in words) or words == ["static"]:
                    sys.exit(f"{name}: review non-static member or initializer {words[:8]}")
                if "class" not in words and "enum" not in words and "interface" not in words:
                    at = declaration[words.index("static")].start()
                    if not text.startswith("static ", at):
                        sys.exit(f"{name}: expected space after static")
                    remove.append(at)
            declaration.clear()
        elif depth == 0 and word != "}":
            declaration.append(token)
        depth += (word == "{") - (word == "}")
    if depth != -1:
        sys.exit(f"{name}: unbalanced utility declaration")
    for at in reversed(remove):
        text = text[:at] + text[at + len("static "):]
    return header.sub(r"@lombok.experimental.UtilityClass\n\1class " + cls + "{", text)


def check_imports(text):
    """Lombok UtilityClass requires wildcard rather than named static imports under javac."""
    for owner in re.findall(r"(?m)^import static com\.bestgearsetupfights\.(\w+\.\w+)\.\w+;", text):
        if owner.replace(".", "/") in UTILITIES:
            sys.exit(f"Use a wildcard static import for utility {owner}")


def joins(before, tail):
    """Fold expression continuations and block boundaries without joining separate statements."""
    if not before or not tail or len(before) + len(tail) > 300:
        return False
    if any(marker in before + tail for marker in ("//", "/*", "*/")):
        return False
    if tail.startswith("*") or before.lstrip().startswith("*"):
        return False
    if re.fullmatch(r"}+[);]*", tail) or tail.startswith(("}else", "}catch")):
        return True
    if before.endswith(";"):
        return False
    if before.endswith("{"):
        return not re.search(r"\b(class|interface|enum) ", before)
    return (tail.startswith(("+", "?", ":", "||", "&&", ".")) or
            before.endswith(("(", ",", "=", "||", "&&", "+", "?", ":")) or
            before.endswith(")") and tail.endswith(";"))


def compact(text):
    """Keep indentation and one statement per line. Never rewrite comments or literals."""
    plain = SPACES.sub(lambda m: "" if m[0].startswith(" ") else m[0], text)
    out = []
    for line in plain.splitlines():
        tail = line.lstrip()
        if out and re.fullmatch(r"\s*(?:@[\w.]+(?:\([^()]*\))? *)+", out[-1]) and re.match(r"[a-zA-Z@]", tail):
            out[-1] += " " + tail
        elif out and joins(out[-1], tail):
            out[-1] += tail
        else:
            out.append(line)
    result = indent("\n".join(out) + "\n")
    if TOKEN.findall(result) != TOKEN.findall(text):
        sys.exit("Compacting the mirror would change Java tokens. Review the formatting rules before syncing.")
    return result


def indent(text):
    """One space per source level in generated code. Preserve embedded tabs in literals and block comments."""
    return re.sub(QUOTED + r"|^\t+", lambda m: " " * len(m[0]) if m[0].startswith("\t") else m[0], text,
                  flags=re.M | re.S)


def mirrored(source):
    """Each mirrored file as (path in this repo, bytes), after the rewrite; stops on a dependency outside the engine."""
    java = source / "src/main/java/com/bestgearsetup"
    files = {}
    resources = set()
    for name in (*UNUSED, *HOST_ONLY, *HOST_DISPLAY, *LABELS, *VALUE_READS, *VIEW_EDITS, *(u + ".java" for u in UTILITIES)):
        if not (java / name).is_file():
            sys.exit(f"Missing source {name}: review sync omissions before syncing")
    sources = [path for package in PACKAGES for path in sorted((java / package).glob("*.java"))]
    for path in sources + [java / name for name in UI_FILES + VIEW_FILES]:
        name = path.relative_to(java).as_posix()
        if name in UNUSED:
            continue
        text = path.read_text(encoding="utf-8").replace("\r\n", "\n")
        outside = sorted(set(IMPORT.findall(text)) - set(PACKAGES))
        if outside and name not in VIEW_FILES:
            sys.exit(f"{name} imports com.bestgearsetup.{outside[0]}: mirrored classes must depend on "
                "nothing outside data and calc. Fix it in Best Gear Setup first.")
        text = without_host_methods(name, text)
        text = without_host_display(name, text)
        text = plan_view(name, text)
        text = planner_settings(name, text)
        text = value_reads(value_declarations(name, text))
        text = utility(name, text)
        resources.update(RESOURCE_REF.findall(text))
        files[f"src/main/java/com/bestgearsetupfights/{name}"] = rewrite(compact(text)).encode("utf-8")
    bundled = source / "src/main/resources/com/bestgearsetup"
    for folder in sorted(name for name in resources if name.endswith("/")):
        resources.remove(folder)
        resources.update(folder + path.name for path in (bundled / folder).iterdir() if path.is_file())
    for name in sorted(resources):
        path = bundled / name
        if not path.is_file():
            sys.exit(f"A mirrored class loads {name}, which the checkout doesn't have")
        data = path.read_bytes()
        if name.endswith(TEXT_SUFFIXES):
            data = data.replace(b"\r\n", b"\n")
        files[f"src/main/resources/com/bestgearsetupfights/{name}"] = data
    for helper in TEST_HELPERS:
        text = (source / "src/test/java/com/bestgearsetup" / helper).read_text(encoding="utf-8").replace("\r\n", "\n")
        files[f"src/test/java/com/bestgearsetupfights/{helper}"] = rewrite(text).encode("utf-8")
    for path, data in files.items():
        if path.endswith(".java"):
            check_imports(data.decode("utf-8"))
    for path in (ROOT / "src").rglob("*.java"):
        if path.relative_to(ROOT).as_posix() not in files:
            check_imports(path.read_text(encoding="utf-8"))
    return files


def main():
    if len(sys.argv) != 2:
        sys.exit(__doc__)
    source = pathlib.Path(sys.argv[1]).resolve()
    dirty = git(source, "status", "--porcelain", "--", "src/main/java/com/bestgearsetup/data",
        "src/main/java/com/bestgearsetup/calc", "src/main/resources/com/bestgearsetup", *(
            "src/main/java/com/bestgearsetup/" + name for name in UI_FILES + VIEW_FILES), *(
            "src/test/java/com/bestgearsetup/" + helper for helper in TEST_HELPERS))
    if dirty:
        sys.exit("The checkout has uncommitted changes to mirrored files, so ENGINE_VERSION would be wrong:\n" + dirty)
    commit = git(source, "rev-parse", "HEAD")
    files = mirrored(source)

    previous = []
    if MANIFEST.is_file():
        previous = [line.split("  ", 1)[1] for line in MANIFEST.read_text(encoding="utf-8").splitlines()
            if line and not line.startswith("#")]
    for stale in sorted(set(previous) - set(files)):
        (ROOT / stale).unlink(missing_ok=True)
        print("removed", stale)
    lines = ["# SHA-256 of each file tools/sync_engine.py mirrored from Best Gear Setup; EngineMirrorTest checks them."]
    for path, data in sorted(files.items()):
        target = ROOT / path
        target.parent.mkdir(parents=True, exist_ok=True)
        if not target.is_file() or target.read_bytes() != data:
            target.write_bytes(data)
        lines.append(f"{hashlib.sha256(data).hexdigest()}  {path}")
    MANIFEST.write_text("\n".join(lines) + "\n", encoding="utf-8", newline="\n")
    VERSION.write_text(commit + "\n", encoding="utf-8", newline="\n")
    print(f"mirrored {len(files)} files from {commit[:8]}")


if __name__ == "__main__":
    main()
