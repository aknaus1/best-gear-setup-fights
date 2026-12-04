# Best Gear Setup: Fights

Plan your gear for a whole boss fight in RuneLite: what to wear going in, and what to switch to for each phase,
within the inventory space you want to give to switches. It works with your own items, a budget or best in
slot, and uses the same combat engine as the [Best Gear Setup](https://github.com/aknaus1/best-gear-setup) plugin.

## Getting started

1. Install **Best Gear Setup: Fights** from the Plugin Hub.
2. Log in and open your bank once so the plugin can see what you own.
3. Open the **Best Gear Setup: Fights** side panel, pick a fight and click **Plan the fight**.

The first plan of a fight searches each of its phases, which takes a few seconds per phase. After that, changing
a style, Max switches or Switch slots plans again straight away from the searches already made.

## What a plan shows

- **Wear going in:** the gear to wear, in the game's equipment layout. Hover an item for its name.
- **Carry:** the switch items and any special attack weapon to bring.
- **One row per phase:** its attack style, the seconds it takes per kill, and the items to switch to, or "As worn".
- **The total** time per kill, the switch slots used, the special attacks planned and notes about the fight.

## Settings

- **Fight** and its **Max switches**: the boss and how many items its phases may switch, overriding the default.
- **Mode:** *Owned items only*, *Inventory + equipped only*, *Owned + budget* with a **Budget** such as `50m`,
  or *Best in slot*.
- **Max switches** (default 4): how many items a phase's gear may differ from the gear worn going in. 0 means
  that phase is fought in the worn gear. A two-handed weapon replacing a weapon and shield counts as one. A special
  attack weapon switch counts too: it is only planned in phases that allow as many items as it changes.
- **Switch slots** (default 8): the inventory slots the whole fight's switch gear may take.
- **Party size**, for fights whose health or share of the work depends on it (The Nightmare).
- **Per phase:** a **Style** (Auto, or a combat style the phase can be attacked with) and its own **Max
  switches**. These are remembered for each fight.

Mode, Budget, Max switches, Switch slots and Party size are also in RuneLite's configuration panel.

## With Best Gear Setup

If you also run Best Gear Setup, this plugin's button leaves the sidebar and **Fights** appears inside Best Gear
Setup's panel instead. Plans then use Best Gear Setup's owned items (including the other storage it tracks), its
mode, budget, item locks and excluded items, so they match its own searches. Turn Best Gear Setup off and the
button comes back.

## Good to know

- A plan is made before the fight from the bundled data. Nothing reads the fight itself, and nothing tells you
  when to switch.
- Times are expected values, like Best Gear Setup's: switch timing, overkill and movement aren't modelled. Phase
  shares come from each boss's Wiki page and are listed in the fight's note.
- Offensive prayers are the strongest your levels allow, assumed unlocked. Potions are the best you own (any
  potion in Budget and Best in slot). Logged out, the items and levels of the account last loaded stay in use
  until another account logs in; with none loaded since the plugin started, 99s are assumed and no items are known.
- Special attacks come only from the spec weapons some phase's own search turned up.
- Raids aren't planned yet.

## Data and licence

The plugin is released under the BSD 2-Clause licence (see [LICENSE](LICENSE)). The bundled monster and item data
comes from the [Old School RuneScape Wiki](https://oldschool.runescape.wiki/) under CC BY-NC-SA 3.0; see
[THIRD_PARTY_NOTICES.md](THIRD_PARTY_NOTICES.md) for what is bundled and where it comes from.
