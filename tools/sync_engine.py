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
along with display blocks unused by Fights (HOST_DISPLAY).
Pure static helpers use Lombok's UtilityClass. The generated production Java uses compact whitespace.
The sync stops if formatting changes a token.
"""

import hashlib
import pathlib
import re
import subprocess
import sys

PACKAGES = ("data", "calc")
# Host-only classes. Fights provides its own MonsterCatalog for the shared Game snapshot.
UNUSED = ("calc/WildernessTargets.java", "calc/SearchNotes.java", "data/EquipmentRequirements.java",
    "data/GameDataLoader.java", "data/MonsterGroup.java", "data/MonsterCatalog.java")
# The look: self-contained but for Sidebar's small helpers, which ui/ here has its own of.
UI_FILES = ("ui/Theme.java", "ui/Controls.java", "ui/SidebarCard.java", "ui/SpriteCache.java")
# The result view binds directly to Fights' account/settings adapter in plan_view.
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
    "calc/Optimizer.java": ("keepingTies", "scoreWithBestOption"),
    "calc/SlayerEquipment.java": ("notes",),
    "calc/SpecialPlan.java": ("isSwitch",),
    "calc/SpellFilter.java": ("isEmpty",),
    "data/Budget.java": ("floorShown",),
    "data/Game.java": ("findPotion", "searchItems"),
    "data/Gear.java": ("decorations",),
    "data/Summary.java": ("asMonster",),
    "supplies/RuneUse.java": ("isEmpty",),
    "ui/Controls.java": ("builtFont", "label", "themed(JComponent c,ExtraStyle"),
    "ui/EquipmentGrid.java": ("setCorner",),
    "ui/ItemMenus.java": ("withFieldGuide",),
    "ui/SetupView.java": ("refreshComparison", "loadPeek", "updatePeek", "addKillTime", "refreshSupplies", "open"),
    "ui/SidebarCard.java": ("setToolTip",),
    "ui/Theme.java": ("current", "text"),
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
    "ui/Controls.java": (
        "private static final String LABEL=", "\t\tif(child && c instanceof AbstractButton){", "interface ExtraStyle {",
    ),
    "ui/ItemMenus.java": ("import javax.swing.event.*;", "\t\twithFieldGuide(menu,id,plugin);"),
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
    return "".join(lines).replace("a God Wars trip's god items the setup doesn't wear ({@link GodWarsProtection}), ", "")


# FightResult is the only SetupView subclass. It has no hold-to-compare, always
# prices the entire plan, and provides its own phase timer. The bank follows
# the whole plan rather than the selected setup. The host's custom labels, extra
# painters and Field Guide lookup callback aren't installed in Fights.
VIEW_EDITS = {
    "ui/SetupView.java": (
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
    if tail == "}" or tail.startswith(("}else", "}catch")):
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
    for name in (*UNUSED, *HOST_ONLY, *HOST_DISPLAY, *VIEW_EDITS, *(u + ".java" for u in UTILITIES)):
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
