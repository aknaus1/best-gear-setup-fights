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
use `PanelParts` and call the local `SetupActions` adapter. Fights supplies its own monster catalog and
sidebar-specific controls. Each plan prepares a batch of target evaluations, preserving the order of
each route while scaling only cache misses. `TargetSearch` runs the same per-style search as the host. Check the manifest for the full set of generated files.

`data/` and `calc/` and the data files they read are copied from Best Gear Setup by

```bash
python tools/sync_engine.py <path-to-a-best-gear-setup-checkout>
```

which rewrites the package names, records the source commit in `ENGINE_VERSION` and every copied file's hash in
`tools/engine-manifest.txt`. `EngineMirrorTest` fails if a mirrored file differs from that manifest, so fix engine
bugs in Best Gear Setup and sync again. The tool's `UNUSED` list names host-only classes; they are
left out to save size, so take a class off the list if new code needs it. Anything the planner needs that the engine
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
- Mind the size: the Plugin Hub reviews plugins under 200k tokens of comment-free `src/main/java`. The engine
  mirror takes most of that, so keep this plugin's own code compact (under about 50k tokens).
  `python .github/scripts/check_source_size.py` prints an estimate, and CI fails over the cap.
- If you change `LICENSE` or `THIRD_PARTY_NOTICES.md`, copy it to `src/main/resources/META-INF/` as well;
  `DistributionNoticesTest` checks they match.
