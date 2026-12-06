# Changelog

Notable changes to Best Gear Setup: Fights. Version numbers match `version=` in `runelite-plugin.properties`,
which is what the Plugin Hub shows. Changes are listed under Unreleased until they join a version.

## Unreleased

- The phases of a fight, or the targets of a raid, are pages of one card with arrows to step through them, in place
  of a card each. The first page, Going in, has the gear to wear and carry; each other page shows the whole setup
  worn there. The card keeps one height whichever page shows, and the page stays when a setting changes the plan.
- Every page is Best Gear Setup's own result view: its style tabs, equipment, attack style, potions, DPS box, the
  cost of the fight's gear, the other setups found and Search details. Picking a style tab plans that phase with
  the style, in place of the Style picker.
- A phase is no longer switched to a bow or crossbow without ammunition it can fire.
- **On a Slayer task** and **Wilderness items risked** are on the plan's Going in page, for the fights they apply
  to; the plan's mode and assumptions are among that page's Search details, and an unread bank is warned of over
  the plan.
- With Best Gear Setup, a fight is the first entry of its Version picker for the boss searched ("Full fight" or
  "Full raid"), picked by default. While it is picked the plan shows in place of that plugin's result, a raid
  starting at the room of the boss searched, and its bank layout shows the gear worn going in and everything carried.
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
- Only gear and boosting potions count as the account's items: food, coins, ammunition counts and loot neither start
  a search again nor rewrite the saved items, standalone or inside Best Gear Setup.
- New settings: **On a Slayer task** (Alchemical Hydra, Araxxor and the Abyssal Sire always plan on task),
  **Ancient Magicks** and **Arceuus spells**, **Unlocked prayers**, and **Wilderness items risked** for Vet'ion and
  Calvar'ion.
- A boss fight's style and Max switches picks are saved by phase name, like a raid's, so they stay with their phase
  when a fight's phases change; picks saved by position are kept and saved by name at the next change.
- A raid keeps a target's style pick that fits your limits but not one of the planner's own tries (such as another
  room's spellbook); a pick the finished raid can't use is planned on Auto with a note saying why.
- A budget that isn't an amount fails the plan with a message instead of planning with 0; prices are read at most
  every few minutes; a plan that crashes says so instead of staying on "Searching...".
- A setting changed in RuneLite's configuration panel plans the shown fight again, and another fight planned before
  the change is planned again when it is picked rather than shown out of date.
- A plan says which mode it used and what it assumed (Slayer task, prayers, potions), says to open the bank when it
  has never been read, and says when nothing damages the fight, when some targets are left out of the total, or when
  every room of a raid is unticked, instead of a 0.0s total.
- The panel has an **On a Slayer task** tick for bosses not only fought on task and **Wilderness items risked** for
  Wilderness bosses; Party size stays within a raid's limit (Theatre of Blood 5, Tombs of Amascut 8).
- The status line shows only the shown fight's progress and errors.
- CI estimates the comment-free source size against the Plugin Hub's cap.
- The combat engine is mirrored from Best Gear Setup by `tools/sync_engine.py`; `EngineMirrorTest` keeps the
  mirror unedited.
- With Best Gear Setup, there is no Fights page any more: the fight plan is a section under Best Gear Setup's result
  for the boss or raid boss searched there, planned with that search and hidden for other targets, and Max switches,
  Switch slots and Raid switch slots are a card in its Assumptions. A raid's party size, ToA levels and CoX Challenge
  Mode are then Best Gear Setup's raid settings.
- The plan is laid out with Best Gear Setup's own controls (mirrored with the engine): a card per phase or raid room
  with its Style and Max switches next to its gear, raid rooms closed until opened, the time and switch slots in a
  box, and the carried items as a strip of icons. This plugin's own panel, shown without Best Gear Setup, uses the
  same section under its fight picker, mode, budget and a Fight settings card.
- `ENGINE_VERSION` names the Best Gear Setup commit with the section and settings card hosting (its
  `inline-extension` branch) until that is merged there.
