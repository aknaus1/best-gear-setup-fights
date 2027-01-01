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
    # The selected plan can pay different costs for different uses of a single
    # weapon. Ordinary optimizer results still display the weapon's base cost.
    "calc/SpecialPlan.java": (("int unpricedItems;", "int unpricedItems;\npublic String energy;"),),
    "calc/Optimizer.java": (("extra,unpriced),", "extra,unpriced,null),"),),
    "ui/SetupView.java": (
        ('" spec ("+special.getEnergy()', '"<br>Spec ("+(plan.energy==null ? special.getEnergy() : plan.energy)'),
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
    return text


# Check Java 11 literals, comments, names and operators before and after formatting.
# Leave a future source revision untouched on disk if two operators would fuse.
QUOTED = r'"(?:\\.|[^"\\])*"|\'(?:\\.|[^\'\\])*\'|//[^\n]*|/\*.*?\*/'
TOKEN = re.compile(QUOTED + r'|[\w$]+|>>>=|>>>|>>=|<<=|\.\.\.|::|->|\+\+|--|&&|\|\||<<|>>|[!<>=+*/%&|^-]=|\S', re.S)
SPACES = re.compile(QUOTED + r"| +(?=[:?(){}=!+-]|&&|\|\|)|(?<=[:?(){}=!;+-]) +", re.S)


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


# Only plain @Value or final @Getter fields. Lombok still supplies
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
    "calc/Style.java": ("s style getStyle()", "name type stance"),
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
        "monster startingHitpoints byType prayers potions locks thrall baseMagic boostedMagic levels antifire recalculators markOfDarkness",
    ),
    "calc/CombatModifiers.java": (
        "mods getModifiers()", "specialAttack wilderness charge markOfDarkness sunfireRunes kandarinDiary soulreaperStacks weaponPoison miningLevel",
    ),
    "calc/Context.java": (
        "ctx", "monster levels onTask attack strength ranged magic aoeTargets targetDistance modifiers healthStates",
    ),
    "calc/SpecialAttack.java": ("spec s special", "kind defence energy name hits accuracyNumerator accuracyDenominator guaranteed drain extraTicks"),
    "calc/Antifire.java": ("potion antifire REGULAR", "itemId extendedId"),
    "supplies/RuneUse.java": ("runes", "attack support"),
    "calc/LockStatus.java": ("lock", "slot lock item problem effect"),
    "data/Slot.java": ("slot open", "apiKey displayName"),
    "data/OffensivePrayer.java": ("prayer", "name accuracyPercent damagePercent"),
    "calc/Scaling.java": (
        "s", "partySize toaRaidLevel toaPathLevel coxChallengeMode partyMaxCombat partyMaxHitpoints partyAverageMining",
    ),
    "calc/Overheads.java": ("advice", "prayer switches note excluded"),
    "calc/Bolts.java": ("bolts", "average maximum accuracy detail"),
    "calc/SpecialRotation.java": ("blend", "result specsPerKill"),
}

NESTED_VALUES = {
    "calc/Scaling.java": "Settings", "calc/Overheads.java": "Advice",
    "calc/Bolts.java": "Result", "calc/SpecialRotation.java": "Blend",
}


def value_declarations(name, text):
    if name not in VALUE_READS:
        return text
    cls = NESTED_VALUES.get(name, pathlib.Path(name).stem)
    code = re.sub(QUOTED, lambda m: " " * len(m[0]), text, flags=re.S)
    modifiers = r"(?:public )?static " if name in NESTED_VALUES else r"public (?:final )?"
    header = re.search(rf"(?m)^@(Value|Getter)\b[^{{}};]*?{modifiers}(?:class|enum) {cls} \{{$", code)
    if not header or re.search(r"@(?:[\w.]+\.)?NonFinal\b", code):
        sys.exit(f"{name}: expected a Lombok value or getter class")
    prefix = "" if header[1] == "Value" else "private final "
    offset = 0
    if name in NESTED_VALUES:
        offset = header.end()
        end = code.find("\n}", offset)
        if end < 0:
            sys.exit(f"{name}: review the end of {cls}")
        code = code[offset:end]
    fields = set(VALUE_READS[name][1].split())
    declarations = []
    indent = "\t" if name in NESTED_VALUES else ""
    pattern = rf"(?m)^{indent}{prefix}[\w.]+(?:<[\w<>,. ]+>)? (\w+(?:, \w+)*)(?:=[^\n;]+)?;$"
    for match in re.finditer(pattern, code):
        names = set(match[1].split(", "))
        if not fields.intersection(names):
            continue
        if not names <= fields:
            sys.exit(f"{name}: review grouped fields {match[1]}")
        fields -= names
        declarations.append(offset + match.start() + len(indent))
    if fields:
        sys.exit(f"{name}: review missing value fields {sorted(fields)}")
    for field in VALUE_READS[name][1].split():
        getter = r"\b(?:get|is)" + field[0].upper() + field[1:]
        if re.search(getter + r"\s*\(\s*\)\s*(?:throws [\w., ]+)?\s*\{", code):
            sys.exit(f"{name}: review custom accessor for {field}")
    for at in reversed(declarations):
        text = text[:at] + "public " + text[at + (len("private ") if prefix else 0):]
    return text


READS = {(owner, field[0].upper() + field[1:]): field
         for receivers, fields in VALUE_READS.values() for field in fields.split() for owner in receivers.split()}
RECEIVER = re.compile(r"(?<![\w$])\w+(?:\(\))?\Z")
MAX_RECEIVER = max(len(owner) for owner, _ in READS)


def direct_reads(name, text):
    text = value_declarations(name, text)
    count = 0
    # Match the receiver before the dot separately so chained calls can both be projected.
    def read(match):
        nonlocal count
        if not match[1]:
            return match[0]
        owner = RECEIVER.search(text, max(0, match.start() - MAX_RECEIVER), match.start())
        field = owner and READS.get((owner[0], match[1]))
        if not field:
            return match[0]
        count += 1
        return "." + field
    return re.sub(QUOTED + r"|\.(?:get|is)([A-Z]\w*)\(\)", read, text, flags=re.S), count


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


def utility(name, text):
    """Let Lombok supply the existing modifiers. Inspect outer declarations, skipping nested bodies and literals."""
    if name not in UTILITY:
        return text
    cls = pathlib.Path(name).stem
    header = re.compile(r"^(public )?final class " + cls + r" ?\{$", re.M)
    constructor = "\nprivate " + cls + "(){}\n"
    if len(header.findall(text)) != 1 or text.count(constructor) != 1:
        sys.exit(f"{name}: expected a final utility with an empty private constructor")
    text = text.replace(constructor, "\n")
    depth = 0
    declaration, remove = [], []
    members = 0
    for token in TOKEN.finditer(text, header.search(text).end()):
        word = token[0]
        if word.startswith(("//", "/*")):
            continue
        if depth == 0 and word in (";", "{"):
            # An array initializer or lambda body may leave a trailing semicolon.
            words = [t[0] for t in declaration]
            if words or word == "{":
                if "static" not in words and "enum" not in words:
                    sys.exit(f"{name}: review non-static member or initializer {words[:8]}")
                if "static" in words and words != ["static"]:
                    members += 1
                if words != ["static"] and "class" not in words and "enum" not in words and "interface" not in words:
                    at = declaration[words.index("static")].start()
                    if not text.startswith("static ", at):
                        sys.exit(f"{name}: expected space after static")
                    remove.append(at)
            declaration.clear()
        elif depth == 0 and word != "}":
            declaration.append(token)
        depth += (word == "{") - (word == "}")
    if members != UTILITY[name]:
        sys.exit(f"{name}: review {members} static helper declarations")
    if depth != -1:
        sys.exit(f"{name}: unbalanced utility declaration")
    for at in reversed(remove):
        text = text[:at] + text[at + len("static "):]
    return header.sub(r"@lombok.experimental.UtilityClass\n\1class " + cls + "{", text)


def check_imports(text):
    """Lombok UtilityClass requires wildcard rather than named static imports under javac."""
    for owner in re.findall(r"(?m)^import static com\.bestgearsetupfights\.(\w+\.\w+)\.\w+;", text):
        if owner.replace(".", "/") + ".java" in UTILITY:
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


LOCAL_NAMES = {
    "calc/Weapons.java": {"weapon": "main"},
    "supplies/Supplies.java": {"antifire": "resist", "setup": "set"},
    "calc/EncounterImmunities.java": {"monster": "enemy"},
    "calc/Dragonfire.java": {"monster": "enemy"},
    "calc/Mitigation.java": {"monster": "enemy"},
    "calc/AttackReach.java": {"monster": "enemy"},
    "calc/Bolts.java": {"zaryte": "zcb", "effectHit": "hit", "effectMiss": "miss", "effectMax": "peak"},
    "calc/Calc.java": {"attack": "atk", "defence": "def", "accuracy": "p", "peak": "d", "weapon": "main", "scythe": "sweep"},
    "calc/HitChance.java": {"maxAttackRoll": "attack", "maxDefenceRoll": "defence"},
    "calc/Optimizer.java": {"weapon": "main", "kept": "selected"},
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
                        r"JPanel|JLabel|Overheads\.Advice|Bonuses|Supply|Overhead|Rule|Levels|int\[\]) "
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


def compact(text, *, project=False):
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
    result = "\n".join(out) + "\n"
    if TOKEN.findall(result) != TOKEN.findall(text):
        sys.exit("Compacting the mirror would change Java tokens. Review the formatting rules before syncing.")
    return result if project else indent(result)


def indent(text):
    """Align the method body with its declaration. Indent each nested level one space."""
    return re.sub(QUOTED + r"|^\t+", lambda m: " " * (len(m[0]) - 1) if m[0].startswith("\t") else m[0], text,
                  flags=re.M | re.S)


def mirrored(source):
    """Each mirrored file as (path in this repo, bytes), after the rewrite; stops on a dependency outside the engine."""
    java = source / "src/main/java/com/bestgearsetup"
    files = {}
    resources = set()
    field_reads = 0
    inferred = 0
    for name in (*UNUSED, *HOST_ONLY, *HOST_DISPLAY, *LABELS, *VALUE_READS, *VIEW_EDITS, *UTILITY):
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
        projected, count = direct_reads(name, text)
        field_reads += count
        projected = infer_loop_types(compact_imports(name, utility(name, projected)))
        if re.findall(QUOTED, text, re.S) != re.findall(QUOTED, projected, re.S):
            sys.exit(f"{name}: compact declarations would change a comment or literal")
        text = projected
        resources.update(RESOURCE_REF.findall(text))
        result, count = inferred_locals(compact(local_names(name, text), project=True))
        inferred += count
        if re.findall(QUOTED, text, re.S) != re.findall(QUOTED, result, re.S):
            sys.exit(f"{name}: local projection would change a comment or literal")
        files[f"src/main/java/com/bestgearsetupfights/{name}"] = rewrite(indent(aligned(result))).encode("utf-8")
    if inferred != 150:
        sys.exit(f"Review the initializer types of the {inferred} inferred locals before syncing")
    if field_reads != 518:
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
