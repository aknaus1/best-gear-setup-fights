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
- A search the panel waits on is shown as "Searching 7 of 31...", then "Planning the raid from its searches...",
  and targets with the same stats share one search.
- Raid room and target choices are remembered by name, so they stay with their room when rooms are added or
  reordered; raid choices saved by position before are reset.
- Raid plans drop a carried weapon and its ammunition together, keep dropping carried items when no single drop frees
  a slot, and switch targets only to items worn or carried (loaded ammunition included) from one spellbook.
- Verzik's P1 isn't planned, as only the room's Dawnbringer gets past its damage caps; Tekton is planned in melee
  only, mystics in any style, and the raid notes say where Akkha, the Wardens and the Guardians are approximated.
- A phase's or raid target's Style picks one of Best Gear Setup's result tabs (Stab, Slash, Crush, Ranged, Magic or
  Atlatl) in place of Melee, Ranged or Magic; a Melee pick saved before is planned on Auto.
- The fight picker lists the raids below a line, by name, with the full name in its tooltip; the switch slots line
  shows the limit the plan was made with.
- Searched targets keep a fresh optimizer rather than the one that searched, so a raid's searches stay small in memory.
- The combat engine is mirrored from Best Gear Setup by `tools/sync_engine.py`; `EngineMirrorTest` keeps the
  mirror unedited.
