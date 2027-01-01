# Contributing

Bug reports and pull requests are welcome. For bigger changes, please open an
[issue](https://github.com/aknaus1/best-gear-setup-fights/issues) first so we can agree on the approach.

## Running the plugin from source

You'll need JDK 11 (the Plugin Hub recommends Eclipse Temurin 11).

1. Open this folder as a Gradle project in IntelliJ IDEA or another IDE with Gradle support.
2. Run `./gradlew run` (`gradlew.bat run` on Windows). This starts a RuneLite client in developer mode with the
   plugin loaded; it runs the `main` method of `src/test/java/com/bestgearsetupfights/FightsPluginTest.java`.

## Code layout

```
com.bestgearsetupfights
  data/, calc/        the combat engine, mirrored from Best Gear Setup (never edited here)
  data/MonsterCatalog this plugin's own catalog for the shared Game, without the single-target picker
  calc/EngineAccess   this plugin's own: the engine calls the planner needs, made public
  plan/               the fights (boss-fights.json), FightPlan and FightPlanner, FightSearch, FightChoices
  account/            owned items and the account snapshot a plan reads
  ui/                 the panel
  FightsPlugin, FightsConfig, BgsBridge (the messages shared with Best Gear Setup)
```

## The engine mirror

The shared setup renderer and settings card live in `ui/SetupView` and `ui/SidebarCard`. The shared controls
use `PanelParts` and call Fights' local `BestGearSetupPlugin` adapter directly. Fights supplies its own monster catalog and
sidebar-specific controls. Each plan prepares a batch of target evaluations, preserving the order of
each route while scaling only cache misses. `TargetSearch` runs the same per-style search as the host. Check the manifest for the full set of generated files.

`data/` and `calc/` and the data files they read are copied from Best Gear Setup by

```bash
python tools/sync_engine.py <path-to-a-best-gear-setup-checkout>
```

which rewrites the package names, records the source commit in `ENGINE_VERSION` and every copied file's hash in
`tools/engine-manifest.txt`. `EngineMirrorTest` fails if a mirrored file differs from that manifest, so fix engine
bugs in Best Gear Setup and sync again. The tool's `UNUSED` list names host-only classes; they are
left out to save size, so take a class off the list if new code needs it. `HOST_ONLY` omits unused methods.
`HOST_DISPLAY` omits host-only fields and display blocks. Fights supplies neither the God Wars nor death-risk
display inputs. Its Wilderness risk limits still apply. `plan_view` binds the shared views to the local adapter
in place of the host's `SetupActions` interface. The plan always supplies its own gear list, bank layout and
phase time. The host's held comparison, custom button labels and item lookup callback aren't part of the fight
view. What-if equipment swaps and shop prices remain available.
The projected special attack panel accepts the costs paid by the chosen raid rotation. Without a planned
cost, it uses the weapon's ordinary energy requirement.

The monster summary keeps names and variant IDs.
The full monster record still supplies combat attributes. The sync also drops unused snapshot dates and button labels.
`planner_settings` keeps enum names in order without labels for host-only selectors. Fights always uses the host's
default fill mode and defence focus. The projection retains target defence and prayer tie-breaks and explicit
Fill locks. Searches start with normal attacks and compare special attacks separately. Fights has no
Forinthry Surge, Kourend Elite diary or optional Karuulm location setting. If any of these or the fill
settings are added, restore those options in the sync first. The bundled `host-raid-keys.json` lists
the host settings that invalidate a hosted plan, alongside the style settings handled by prefix.

Sync stops if an expected declaration or view edit is missing, ambiguous or no longer fits the host's
formatting. Review the host change before updating an omission and run the Java tests after syncing.
For the Lombok `@Value` and `@Getter` types in `VALUE_READS`, the generator exposes selected fields as public final
and keeps their getters. It shortens direct reads only for the listed receiver and field combinations.
Review these pairs when updating the engine. Computed getters such as `Thrall.getDps()` must remain calls.
For the static helpers listed in `UTILITY`, Lombok's `@UtilityClass` supplies the final class,
private constructor and static member modifiers. Sync rejects instance members, instance initializer blocks and named
static imports of those classes. Use a qualified call or a wildcard static import for those helpers so
javac can resolve them with Lombok. Keep nested class declarations explicitly static.
The generator qualifies single-use imports and infers the types of reviewed reference variables in enhanced loops.
It preserves static initializers and checks the counts of helper declarations and field reads on each sync.
Generated Java aligns method bodies with their declarations and uses one space per nested level. Sync checks that formatting preserves
the sequence of Java tokens. Keep edits to shared code in the source plugin. Anything the planner needs that the engine
keeps package-private goes in `calc/EngineAccess.java`, which the tool leaves alone.

## Before you open a pull request

- `./gradlew build` compiles the plugin and runs the tests.
- `./gradlew test --tests '*PanelRenderTest' -Dbgsf.shots=build/shots` draws the panel to PNGs for a look at
  layout changes (it plans two fights in Best in slot, so it takes a little while).
- Add a line for each change under `## Unreleased` in [CHANGELOG.md](CHANGELOG.md).
- Don't add dependencies: the Plugin Hub builds with `build=standard`, which only provides the RuneLite client,
  Lombok and JetBrains annotations.
- Keep within the Plugin Hub's rules: no reflection, no file access, no `new Gson()`, no combat aids. Plans are
  made before the fight; nothing may read the live fight to say when to switch.
- Check the [source size](#source-size) after changing production Java or syncing the engine.
- If you change `LICENSE` or `THIRD_PARTY_NOTICES.md`, copy it to `src/main/resources/META-INF/` as well;
  `DistributionNoticesTest` checks they match.

## Source size

CI requires fewer than **170,000 tokens** to leave room under the Plugin Hub's 200,000-token
automatic review threshold. The Hub does not publish its exact counting method. We estimate the size with
`tiktoken` and check both `o200k_base` and `cl100k_base`. Each total counts files under
`src/main/java` separately, preserving indentation and excluding comments and blank lines.
The totals include the engine mirror. The checker also shows each part separately.

Run these commands with Python 3.12. The dependency is only for development and CI. The first
size check downloads the encoding tables and caches them locally.

```bash
python -m pip install -r .github/scripts/requirements.txt
python -B -m unittest discover -s .github/scripts -p "test_*.py"
python .github/scripts/check_source_size.py
```
