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
Static-only helpers use Lombok's UtilityClass.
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
        "interface ExtraStyle {", "\t\t\t((ExtraStyle) kind).apply(true);",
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


# The only result view in Fights is FightResult. It prices the whole plan,
# selects the first setup on a tab and supplies its own planned time. There
# is no hold-to-compare view or Field Guide connection in the adapter.
def plan_view(name, text):
    if name == "ui/Controls.java":
        return replace_once(name, text, "\t\telse if(child && kind instanceof ExtraStyle)\n", "")
    if name == "ui/Theme.java":
        text = replace_once(name, text, 'if(key.equals("_comment")) return null;',
                            'if(key.equals("_comment")) return null;\n\tif(EDITOR.getAsJsonObject("labels").has(key)) return "Host label";')
        return replace_once(name, text, '" must be one of "+String.join(", ",strings(allowed))', '" is invalid"')
    # Fights has one local adapter and no single-target bank or Field Guide actions.
    if name in ("ui/SetupView.java", "ui/EquipmentGrid.java", "ui/ItemMenus.java"):
        text = re.sub(r"\bSetupActions\b", "BestGearSetupPlugin", text)
    if name == "ui/EquipmentGrid.java":
        return replace_once(name, text, "add(cell==2 ? corner : clearPanel(null));", "add(clearPanel(null));")
    if name != "ui/SetupView.java":
        return text
    show = "void show(Setup setup){display(setup,potionsFor(setup));}"
    changes = (
        (show, """abstract void addKillTime(JPanel box,Dps d);

void open(Type type){select(type,best(type));}

void refreshSupplies(){if(selected!=null)show(selected);}"""),
        ("private List<Supply> display(Setup setup,List<Potion> potions){", "void show(Setup setup){\n\tvar potions=potionsFor(setup);"),
        ("\treturn supplies;\n", ""),
        ('" DPS"+tabDetail(this,found)', '" DPS with "+itemName(found.getLoadout().getWeapon())'),
        ("plugin!=null && plugin.isSunfireRunes()", "plugin.isSunfireRunes()"),
        ("if(plugin!=null)\n\t\taddTripLines", "addTripLines"),
        ("boolean trip=target()==null || Scaling.raid(target())", "boolean trip=Scaling.raid(target())"),
        ("(original==null ? selected : original)", "selected"),
        ("if(original==null) fillSwaps();", "fillSwaps();"),
        ("if(original==null && selected!=searched)", "if(selected!=searched)"),
        ("original==null ? expanded : null", "expanded"),
        ("ItemMenus.withFieldGuide(ItemMenus.of", "ItemMenus.of"),
        ("plugin.setExcluded(id,true)),id,plugin));", "plugin.setExcluded(id,true)));"),
        ("boolean plan=planGear!=null;\n\t", ""),
        ("plan ? planGear : pricedItems(l,special)", "planGear"),
        ("if(plan) continue;", "continue;"),
        ("plan ? units-ownedUnits : held ? 0 : 1", "units-ownedUnits"),
        (" && (plan || other.isEmpty())", ""),
        ('+(plan ? "" : elsewhere))+unknown+(plan ? elsewhere : "")', ')+unknown+elsewhere'),
        ('(plan ? "The fight\'s gear, worn and carried. " : "")', '"The fight\'s gear, worn and carried. "'),
        ("planGear==null && r==best(selectedType) ? -1 : weaponId(r)", "weaponId(r)"),
    )
    for old, new in changes:
        text = replace_once(name, text, old, new)
    return (text.replace(", or null to cost only the selected setup", "")
            .replace("/** Shows the setup, found or with a what-if tried on (the bank keeps the found one). */\n", "")
            .replace("Reuse the same potion choice for trip supplies, boost icons and the bank.", "Show the setup and its trip supplies and boosts.")
            .replace(" and gives it to the bank", "")
            .replace("\t\t// A held comparison hides the swaps, but they still belong to the setup we return to.\n", ""))


# Check Java 11 literals, comments, names and operators before and after formatting.
# Leave a future source revision untouched on disk if two operators would fuse.
QUOTED = r'"(?:\\.|[^"\\])*"|\'(?:\\.|[^\'\\])*\'|//[^\n]*|/\*.*?\*/'
TOKEN = re.compile(QUOTED + r'|[\w$]+|>>>=|>>>|>>=|<<=|\.\.\.|::|->|\+\+|--|&&|\|\||<<|>>|[!<>=+*/%&|^-]=|\S', re.S)
SPACES = re.compile(QUOTED + r"| +(?=[:?(){}=!+-]|&&|\|\|)|(?<=[:?(){}=!;+-]) +", re.S)


# Each has a private, empty constructor and only static members. Keep the expected
# declaration counts to flag host changes. No named static imports of these classes
# (javac resolves those before Lombok runs). Leave nested declarations' bodies alone.
UTILITY = {
    "data/Immunities.java": 9, "data/ItemCosts.java": 10, "data/Names.java": 12,
    "data/OwnershipRules.java": 14, "calc/AttackReach.java": 16, "calc/Calc.java": 29,
    "calc/Dragonfire.java": 15, "calc/Effects.java": 24, "calc/Mitigation.java": 40,
    "calc/Rules.java": 29, "calc/Scaling.java": 19, "calc/SlayerEquipment.java": 10,
    "calc/SpellRules.java": 12, "calc/StatusEffects.java": 13, "calc/Weapons.java": 22,
    "ui/Controls.java": 46, "ui/PanelParts.java": 16, "account/BoostAccess.java": 14,
    "supplies/Runes.java": 21, "supplies/Supplies.java": 30,
}


def utility_class(name, text):
    if name not in UTILITY:
        return text
    cls = pathlib.Path(name).stem
    header = rf"(?m)^(public )?final class {cls} \{{$"
    constructor = rf"(?m)^private {cls}\(\)\{{\}}\n"
    member = r"(?m)^((?:public |private )?)static (?=[\w<])((?:final )?class )?"
    # Check the first line of each outer declaration, including new members.
    # The host indents continuations and nested bodies. Enums and interfaces
    # are implicitly static. Keep static initializers and nested type modifiers.
    allowed = re.compile(rf"^(?:(?:public |private )?(?:static |enum |interface )|private {cls}\(\)|@|\}})")
    code = re.sub(QUOTED, lambda m: "" if m[0].startswith("/") else '""', text, flags=re.S)
    depth = 0
    start = True
    for line in code.splitlines():
        if not line.strip():
            continue
        if depth == 1 and start and not allowed.match(line):
            sys.exit(f"{name}: review static helper declaration {line!r} before syncing")
        depth += line.count("{") - line.count("}")
        start = line.startswith("@") or line.rstrip().endswith((";", "}"))
    text, headers = re.subn(header, rf"@lombok.experimental.UtilityClass\n\1class {cls} {{", text)
    text, ctors = re.subn(constructor, "", text)
    # Static imports of nested types must resolve before annotation processing.
    text, members = re.subn(member, lambda m: m[0] if m[2] else m[1], text)
    if depth or headers != 1 or ctors != 1 or members != UTILITY[name]:
        sys.exit(f"{name}: review static helper declarations before syncing")
    return text


def compact_imports(name, text):
    """Import repeated names directly. Qualify one-off types at their sole use."""
    if name == "ui/Controls.java":
        text = re.sub(QUOTED + r"|\bTheme\.color\(", lambda m: "color(" if m[0] == "Theme.color(" else m[0], text, flags=re.S)
        text = text.replace("import java.awt.*;", "import java.awt.*;\nimport static com.bestgearsetup.ui.Theme.color;")
    if name == "calc/Limits.java":
        text = re.sub(r"(?m)^@Builder\.Default$", "@Default", text)
        text = text.replace("import lombok.*;", "import lombok.*;\nimport lombok.Builder.Default;")
    # Also count comments: keep imports needed for Javadoc references. Match only
    # top-level types, never static or nested imports or already qualified uses.
    for declaration in re.findall(r"(?m)^import (?:[a-z]\w*\.)+[A-Z]\w*;\n", text):
        qualified = declaration[7:-2]
        simple = qualified.rsplit(".", 1)[1]
        if len(re.findall(rf"\b{simple}\b", text)) != 2:
            continue
        pattern = re.compile(QUOTED + rf"|(?<![.\w$]){simple}(?![\w$])", re.S)
        replaced = pattern.sub(lambda m: qualified if m[0] == simple else m[0], text)
        if replaced != text:
            text = replaced.replace(declaration, "")
    return text


def infer_loop_types(text):
    """Use Java 11's inferred type for enhanced loops over reference types.

    Never change a primitive declaration: it may be unboxing or widening.
    """
    # Restrict inference to the reviewed element types. A new loop over
    # Number or Integer, for example, could rely on conversion or overloading.
    pattern = (QUOTED + r"|\bfor\((?:Attribute|Bound|Combat|Component|Entry|Exact|Found|Gear|"
               r"Option|Outfit|Partial|Potion|Prayer|Rule|Setup|Shape|Slot|Spell|String|Type) (?=\w+ *:)")
    return re.sub(pattern, lambda m: "for(var " if m[0].startswith("for(") else m[0], text, flags=re.S)


# Only plain Lombok reads on final fields. @Value keeps the fields final and
# still generates getters for callers outside the projection. The four @Getter
# classes already declare these fields final. Do not expose mutable data beans.
READ_FIELDS = {
    "calc/Dps.java": "dps primaryDps accuracy maxHit averageHit expectedSpeedTicks attackSpeedTicks maxHitDetail targetsHit",
    "calc/Levels.java": "attack strength defence ranged magic",
    "calc/Limits.java": ("mode shopStock budget ammoCount locks maxTotalRisk maxExpensiveItems "
                         "expensiveItemThreshold targetDistance spellbooks killSpecials drainSpecs "
                         "calcMode specEnergy preventManualCast weaponHands tradeableOnly wildernessRiskLimited antifire"),
    "calc/Lock.java": "kind itemId",
    "calc/Setup.java": "dps loadout buyCost unpricedItems special filledSlots supportSpells combatClass",
    "calc/SpecialPlan.java": "special unpricedItems extraCost offhand spec ordinary ammo",
    "calc/Style.java": "type stance",
    "SearchResults.java": "monster levels locks antifire prayers potions recalculators markOfDarkness",
    "calc/CombatModifiers.java": "specialAttack kandarinDiary markOfDarkness charge",
    "calc/Context.java": "monster levels onTask attack strength ranged magic aoeTargets targetDistance modifiers healthStates",
    "calc/SpecialAttack.java": "kind defence energy hits drain",
    "calc/Antifire.java": "itemId extendedId",
    "supplies/RuneUse.java": "attack support",
}


def expose_fields(name, text):
    """Only project reviewed declarations, never a custom accessor or a writable field."""
    if name not in READ_FIELDS:
        return text
    wanted = set(READ_FIELDS[name].split())
    cls = pathlib.Path(name).stem
    code = re.sub(QUOTED, "", text, flags=re.S)
    header = re.search(rf"(?m)^@(Value|Getter)\b[^{{}};]*?public (?:final )?(?:class|enum) {cls} \{{$", code)
    if not header or "@NonFinal" in code:
        sys.exit(f"{name}: review Lombok field generation")
    value = header[1] == "Value"
    prefix = "" if value else "private final "
    pattern = rf"(?m)^{prefix}([\w.]+(?:<[\w.,<> ]+>)? ((?:\w+, *)*\w+)(?:=.*)?;)$"

    def expose(match):
        names = {word.strip() for word in match[2].split(",")}
        if not names & wanted:
            return match[0]
        wanted.difference_update(names)
        return ("public " if value else "public final ") + match[1]

    result = re.sub(pattern, expose, text)
    if wanted:
        sys.exit(f"{name}: review final fields {sorted(wanted)} before syncing")
    return result


BOOLEAN_FIELDS = set("tradeableOnly wildernessRiskLimited killSpecials preventManualCast onTask "
                     "specialAttack kandarinDiary markOfDarkness charge".split())
GETTERS = {("is" if field in BOOLEAN_FIELDS else "get") + field[0].upper() + field[1:]: field
           for fields in READ_FIELDS.values() for field in fields.split()}
READ = re.compile(QUOTED + r"|\b(" + "|".join(GETTERS) + r")\s*\(\s*\)", re.S)


def direct_reads(name, text):
    """Keep Thrall's computed DPS. A new hand-written getter must stop the projection."""
    count = 0

    def read(match):
        nonlocal count
        if not match[1]:
            return match[0]
        before = match.string[max(0, match.start() - len("getThrall().")):match.start()]
        if match[1] == "getDps" and (name == "calc/Thrall.java" or before.endswith(("thrall.", "getThrall()."))):
            return match[0]
        # These names also occur on non-Dps types, and on Thrall.Type.
        if match[1] == "getAccuracy" and before.endswith("bolts."):
            return match[0]
        if match[1] == "getMaxHit" and not re.search(r"\b(?:r|d|spec)\.$", before):
            return match[0]
        if match[1] == "getCombatClass" and name == "calc/Thrall.java":
            return match[0]
        if not before.endswith("."):
            sys.exit(f"{name}: review custom accessor {match[0]} before syncing")
        count += 1
        return GETTERS[match[1]]

    return READ.sub(read, expose_fields(name, text)), count


def joins(before, tail):
    """Fold expression continuations and block boundaries without joining separate statements."""
    if not before or not tail or len(before) + len(tail) > 285:
        return False
    if any(marker in before + tail for marker in ("//", "/*", "*/")):
        return False
    if tail.startswith("*") or before.lstrip().startswith("*"):
        return False
    if re.fullmatch(r"}+[);]*", tail):
        return True
    if before.endswith(";"):
        return False
    if before.endswith("{"):
        return len(before) + len(tail) <= 220 and not re.search(r"\b(class|interface|enum) ", before)
    return (tail.startswith(("+", "?", ":", "||", "&&", ".")) or
            before.endswith(("(", ",", "=", "||", "&&", "+", "?", ":")) or
            before.endswith(")") and tail.endswith(";"))


LOCAL_NAMES = {
    "calc/EncounterImmunities.java": {"monster": "enemy"},
    "calc/Dragonfire.java": {"monster": "enemy"},
    "calc/Mitigation.java": {"monster": "enemy"},
    "calc/AttackReach.java": {"monster": "enemy"},
    "calc/Bolts.java": {"zaryte": "zcb", "effectHit": "hit", "effectMiss": "miss", "effectMax": "peak"},
    "calc/Calc.java": {"attack": "atk", "defence": "def", "accuracy": "chance", "weapon": "main", "scythe": "sweep"},
    "calc/HitChance.java": {"maxAttackRoll": "attack", "maxDefenceRoll": "defence"},
    "calc/Optimizer.java": {"weapon": "main"},
    "calc/Scaling.java": {"COX_CM_PERCENT": "CM", "offence": "attack"},
    "calc/SpecialDamage.java": {"shown": "display", "average": "expected"},
    "calc/SpecialRotation.java": {"drains": "status"},
    "calc/StatusEffects.java": {"poisonCumulative": "totals", "BURN_HITS": "BURNS", "POISON_INTERVAL": "PERIOD"},
    "data/Game.java": {"itemsBySlotAndId": "indexed", "itemsBySlot": "slots"},
}


def local_names(name, text):
    """Short names for reviewed internal variables. Leave qualified members and calls alone."""
    names = LOCAL_NAMES.get(name)
    if not names:
        return text
    code = re.sub(QUOTED, "", text, flags=re.S)
    for old, new in names.items():
        if re.search(r"\b" + new + r"\b", code):
            sys.exit(f"{name}: name {new} already used")
    pattern = re.compile(QUOTED + r"|(?<![.:\w])(" + "|".join(names) + r")\b(?!\s*\()", re.S)
    return pattern.sub(lambda m: names[m[1]] if m[1] else m[0], text)


# The reviewed initializers already have precisely the declaration's type.
# Only local reference variables, never a field, unboxing, multiple declarators or a null initializer.
LOCAL_TYPE = re.compile(QUOTED + r"|(?<=[\t;{])(Gear|Outfit|Combat|Slot|Spell|Monster|Dps|Setup|Style|"
                        r"JPanel|JLabel|Overheads\.Advice|Bonuses|Exact|Supply|Overhead|Rule|Levels|int\[\]) "
                        r"(?=\w+=(?!null;|\{)(?![^;\n]*,\s*\w+\s*=)[^;\n]+;)", re.S)


def inferred_locals(text):
    count = 0

    def infer(match):
        nonlocal count
        if not match[1]:
            return match[0]
        count += 1
        return "var "

    return LOCAL_TYPE.sub(infer, text), count


def aligned(text):
    """Nested types use the same member indent as top-level types; retain method indentation."""
    depth = 0
    types = []
    lines = []
    plain = re.sub(QUOTED, lambda m: '""' + '\n' * m[0].count('\n'), text, flags=re.S)
    protected = set()
    for match in re.finditer(QUOTED, text, re.S):
        if '\n' in match[0]:
            start = text.count('\n', 0, match.start())
            protected.update(range(start + 1, start + 1 + match[0].count('\n')))
    for index, (line, code) in enumerate(zip(text.split('\n'), plain.split('\n'))):
        while types and types[-1] > depth:
            types.pop()
        shift = 0 if index in protected else max(0, len(types) - 1)
        lines.append(line[shift:] if line.startswith('\t' * shift) else line)
        if re.search(r'\b(?:class|enum|interface) \w+[^{}]*\{ *$', code):
            types.append(depth + 1)
        depth += code.count('{') - code.count('}')
    return '\n'.join(lines)


def compact(text):
    """Keep indentation and one statement per line. Never rewrite comments or literals."""
    plain = SPACES.sub(lambda m: "" if m[0].startswith(" ") else m[0], text)
    out = []
    for line in plain.splitlines():
        tail = line.lstrip()
        # Annotations and their declaration belong together. Comments, literal
        # arguments with delimiters and annotation bodies keep their own lines.
        if (out and tail and len(out[-1]) + len(tail) < 220
                and re.fullmatch(r'(?:@\w+(?:\.\w+)*(?:\([\w.=, ]*\))? ?)+', out[-1].lstrip())
                and not tail.startswith(("*", "/")) and not any(m in tail for m in ("//", "/*", "*/"))):
            out[-1] += " " + tail
        elif out and joins(out[-1], tail):
            out[-1] += tail
        else:
            out.append(line)
    result = "\n".join(out) + "\n"
    if TOKEN.findall(result) != TOKEN.findall(text):
        sys.exit("Compacting the mirror would change Java tokens. Review the formatting rules before syncing.")
    return result


def mirrored(source):
    """Each mirrored file as (path in this repo, bytes), after the rewrite; stops on a dependency outside the engine."""
    java = source / "src/main/java/com/bestgearsetup"
    files = {}
    resources = set()
    field_reads = 0
    inferred = 0
    for name in (*UNUSED, *HOST_ONLY, *HOST_DISPLAY, *LABELS, *UTILITY, *READ_FIELDS):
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
        text = plan_view(name, without_host_display(name, text))
        text = planner_settings(name, text)
        projected, count = direct_reads(name, text)
        field_reads += count
        projected = infer_loop_types(compact_imports(name, utility_class(name, projected)))
        if re.findall(QUOTED, text, re.S) != re.findall(QUOTED, projected, re.S):
            sys.exit(f"{name}: compact declarations would change a comment or literal")
        text = projected
        resources.update(RESOURCE_REF.findall(text))
        result, count = inferred_locals(aligned(compact(local_names(name, text))))
        inferred += count
        if re.findall(QUOTED, text, re.S) != re.findall(QUOTED, result, re.S):
            sys.exit(f"{name}: local projection would change a comment or literal")
        files[f"src/main/java/com/bestgearsetupfights/{name}"] = rewrite(result).encode("utf-8")
    if inferred != 152:
        sys.exit(f"Review the initializer types of the {inferred} inferred locals before syncing")
    if field_reads != 403:
        sys.exit(f"Review the owners of the {field_reads} direct field reads before syncing")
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
