# Changelog

Notable changes to Best Gear Setup: Fights. Version numbers match `version=` in `runelite-plugin.properties`,
which is what the Plugin Hub shows. Changes are listed under Unreleased until they join a version.

## Unreleased

- First version: plans the gear to wear going in and the switches for each phase of 13 boss fights, with Max
  switches (default, per boss and per phase, special attack switches included), Switch slots, a style per phase,
  and the Owned items, Inventory + equipped, Owned + budget and Best in slot modes.
- Special attacks are planned with any spec weapon the mode allows in a style a phase can be attacked with, such as a
  drain weapon no phase's own search picks, within locks, exclusions, budget, Max switches and Switch slots.
- Tracks the bank, inventory, worn equipment and looting bag per RuneScape profile; logged out, the last account's
  items and levels stay in use, and another account's login drops the plans shown.
- Shows inside Best Gear Setup's panel, in its theme, when that plugin runs, using its owned items, mode, budget,
  locks and excluded items, and plans a planned fight again when they change.
- The combat engine is mirrored from Best Gear Setup by `tools/sync_engine.py`; `EngineMirrorTest` keeps the
  mirror unedited.
