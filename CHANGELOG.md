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
- Plans the Chambers of Xeric, Tombs of Amascut and Theatre of Blood: one setup worn going in and one carried set for
  the whole raid, within **Raid switch slots** (default 20), with each room's base setup made of those items and each
  target's switches from it within Max switches (default, per raid, per room and per target). Rooms can be left out,
  and the party size, ToA raid and path levels and CoX Challenge Mode scale the targets.
- A search the panel waits on is shown as "Searching 7 of 31...", and targets with the same stats share one search.
- Searched targets keep a fresh optimizer rather than the one that searched, so a raid's searches stay small in memory.
- The combat engine is mirrored from Best Gear Setup by `tools/sync_engine.py`; `EngineMirrorTest` keeps the
  mirror unedited.
