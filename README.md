# Best Gear Setup: Fights

Plan your gear for a whole boss fight or raid in RuneLite: what to wear going in, what to carry, and what to switch to
for each phase or room, within the inventory space you want to give to switches. It works with your own items, a budget or best in
slot, and uses the same combat engine as the [Best Gear Setup](https://github.com/aknaus1/best-gear-setup) plugin.

## Getting started

1. Enable **Best Gear Setup: Fights** in RuneLite. Enable **Best Gear Setup** too for the shared panel.
2. Log in and open your bank once so the plugin can see what you own.
3. With Best Gear Setup: search a boss there and **Full fight** is picked in its Version picker, or search a raid
   by its name (such as Chambers of Xeric), with the plan in place of its result (see [With Best Gear Setup](#with-best-gear-setup)). Without it: open the **Best Gear Setup: Fights** side panel, pick
   a fight or raid and click **Plan fight** (or **Plan raid**).

The first plan of a fight searches each of its phases, which takes a few seconds per phase. After that, changing
a style, Max switches or Switch slots reuses those searches. The hosted bank layout updates when your food
or prayer restores change without rerunning the gear search.

## What a plan shows

Use the arrows to step through the plan or pick a page from the dropdown. New plans open on **Settings**.
The result pages keep the same height as you move between targets. Each shows equipment, attack style,
potions, prayers, gear cost and alternative setups. Click the DPS box for max hit and accuracy.

- **Settings** shows the shared **Fight plan** defaults, **Raid scaling** for raids, and the choices for this fight or raid.
- **Layout** shows the room order for raids. Theatre of Blood has a fixed route.
- **Going in** shows what to wear and lists switches and special attack weapons under **Carried**.
  Search details shows combat time and the switch slots used. **Pre pot** shows boosts to use before entry. **Bring in** shows which potions to
  carry. A boost can appear in both rows. For raids, Bring in includes prayer restores and outside boosts
  used in later rooms. The raid bank layout packs the outside boosts and restores that fit.
- **A page per phase:** the whole setup worn in that phase and its figures, with the phase's **Max switches** above
  it. The selected style tab is the style planned; pick another tab to plan the phase with that style, and **Auto**
  to hand the choice back. The plan's setup is first in the list of setups, above the others the search found.
  Search details names the items switched. The seconds the phase takes are beside the page number.

### Reading the timers

The page heading and expanded DPS details show planned combat time. **Going in** covers the whole plan.
Each target page covers only its share of the fight, including repeated enemies and party scaling.
Previewing an item changes its DPS preview while the timer stays with the plan. **Partial** means the time
only covers targets you can damage. **No damage** means there is no timed combat.

For a boss fight, set **Downtime (sec)** on **Settings** to allow for movement or phase changes.
[Kalphite Queen's transformation](https://oldschool.runescape.wiki/w/Kalphite_Queen) defaults to 12 seconds.
Other bosses start at zero. RuneLite saves this per encounter. A complete plan shows combat and total
time when you add downtime. It does not affect gear or special attack energy. Raids show combat time only.

### Ammunition and switch space

The plan wears ammunition on entry when the slot is free. Dizana's quiver can hold another stack of
arrows or bolts when the weapon cannot fire the worn stack. If a weapon can fire both, it uses the
worn ammunition first. **Carried** counts only gear you bring in your inventory, including special
attack weapons. A two-handed weapon uses one switch slot even when you start with a shield.

For Vorkath, the plan prefers **Crumble Undead** for the spawn. A hit kills it in one cast.
Allow the Standard spellbook and Magic. If manual casting is disabled, a compatible staff must fit.

## Raids

Choose a raid at the end of the fight list. Set **Party size**, **Max switches** and **Raid switch slots**
on **Settings** or in the [shared settings](#settings). The planner builds one inventory for the entire route. Each raid has
five choices on its own **Settings** page. Tombs invocations have a separate section on that page.

| Raid | Choices |
| --- | --- |
| [Chambers of Xeric](#chambers-of-xeric) | Challenge Mode, Approach, Extra players, Preparation, Olm role |
| [Theatre of Blood](#theatre-of-blood) | Mode, Supplies, Dawnbringer, Purple crab, Team role |
| [The Fractured Archive](#the-fractured-archive) | Auto route, Gear plan, Dagon'hai caster, Xarth freezer, Ocellus void bombs |
| [Tombs of Amascut](#tombs-of-amascut) | Auto route, Prioritize completion, Adrenaline at core, Butterfly Akkha, Sun keris heals |

Use **Layout** to review or change the route. In Tombs and the Archive, **Auto route** favours routes where your gear can damage
more targets, then compares duties and combat time. Drag a path or pick a boss to switch to manual.
Turn Auto route off to keep the suggested route or back on to compare routes again.

**Going in** shows what to wear first, followed by carried gear and supplies. Open **Plan details**
below the kit for party size, supply estimates, strategy notes and upgrade comparisons. Hover over a
carried switch or open **Plan details** to see the estimated time lost if you leave it behind. These
savings overlap, so do not add them together.

If a partial plan flags a locked weapon, try unlocking the weapon slot so the planner can switch weapons.
Expand the warning to see the affected targets.
With specials enabled, the planner weighs ordinary gear against reserving slots for up to two special
weapons, plus Dawnbringer in the Theatre. It can combine a Defence drain and damage specials on one boss.

**Room and target pages** outline changes from your entry gear. Pick a style or weapon there, or adjust
**Room max** and **Target max** for switches within the room. Switching into the room's initial setup
doesn't count against these limits. **Prevent melee** rules out melee on targets that allow this choice.
Leaving out a room removes its gear requirements.

With the matching raid selected, entering opens the first included target in your route. Clearing a room
opens the first included target of the next planned room. You can still browse pages between clears.
Fights uses the game's completion messages and, in Chambers, the opening of a room's exit barrier.
Keep the Chambers layout in scout order and the Tombs paths in the order you plan to run them.

Fights keeps your last complete raid plan in memory. When you leave Tombs, it restores the original plan
if the gear, levels and settings still match. Live boosts and completed paths stay in the raid.
The bank layout uses your latest supplies. Changing profiles clears the saved plan.

Prayer estimates assume full prayer on entry and exclude gaps between targets. Check **Plan details** for
shortages before the first Theatre chest, the Archive quartermaster after room three or the last Helpful
Spirit before Wardens. The planner estimates supplies and teammate drains. It can't predict incoming
damage.

If you're updating from an older version, the planner ignores retired tactics, manual team hits and
per-raid switch limits. Your route, room and target limits, and gear picks still apply.

### Chambers of Xeric

Click **Clear rooms**, then add rooms in scout order. Drag rows to reorder them or use the cross to
remove a room. Great Olm stays last. **Reset layout** restores all rooms.

- **Challenge Mode** uses the [fixed combat order](https://oldschool.runescape.wiki/w/Chambers_of_Xeric/Challenge_Mode).
  Turn it off to restore your normal scout.
- **Extra players** increases difficulty without adding teammates. For a [3+4 raid](https://oldschool.runescape.wiki/w/Update:Chambers_of_Xeric_Changes),
  set Party size to 3 and Extra players to 4. Seven determine enemy counts and hand phases. Three share
  damage, overloads and specials. Total scale caps at 100.
- **Preparation** reserves three brews with prep or six without. Each three brews, rounded up, get a
  super restore. Solo players and runners bring one stamina potion, two without prep.
- **Approach** defaults to Balanced, with standard supplies and controlled damage to reduce the risk
  of a [Vanguard reset](https://oldschool.runescape.wiki/w/Vanguard). Learner adds two brews, limits
  default switches to two, allows a tick per attack at solo Olm and assumes one Tekton repair. Speed
  removes two brews and uses full Vanguard damage. Lower general switch limits still apply.
- **Olm role** weights your share of each hand in a team. Balanced splits work evenly. Mage hand and
  Melee hand favour the selected hand, while Runner favours magic. Both hands stay in the kit.

The planner counts five-minute overload doses after a drop at Tekton, Vanguards, Vespula, Vasa or
Muttadiles. With prep it also assumes you can brew before Olm. Check the forecast for shortages.
It assumes Redemption at Vespula with an extra restore, clearing Tightrope and using the room's bronze
axe at [Muttadiles](https://oldschool.runescape.wiki/w/Muttadile). The
[meat tree](https://oldschool.runescape.wiki/w/Meat_tree) estimate assumes four-tick chops.

Solo [Olm](https://oldschool.runescape.wiki/w/Great_Olm) uses [running cycles](https://oldschool.runescape.wiki/w/Chambers_of_Xeric/Strategies).
Four-tick weapons keep 4:1 melee and 3:0 magic rates. Five-tick weapons get three melee swings per
16 ticks or two casts per 12 ticks. Solo and Learner plans cover flame walls with a water or ice spell
or a filled watering can. **Plan details** lists gear to store and supplies to take.

In Budget mode, up to three carried switches are ranked by seconds saved per million GP. The comparison
excludes worn gear and switches without a priced, measurable alternative.

### Theatre of Blood

- **Mode** sets monster stats and party scaling. [Entry](https://oldschool.runescape.wiki/w/Theatre_of_Blood/Entry_Mode)
  allows for prayer refills after each room. [Hard](https://oldschool.runescape.wiki/w/Theatre_of_Blood/Hard_Mode)
  includes ten Maiden crabs per wave and three Prinkipas.
- **Supplies** starts with two brews in Entry, three in Normal or five in Hard. Light subtracts two
  (minimum one), Extra adds two and Off keeps your usual food and prayer settings. The plan reserves
  space for gear changes and suggests when to restock at the [chests](https://oldschool.runescape.wiki/w/Chest_%28Theatre_of_Blood%29)
  after Bloat and Sotetseg.
- **Team role** sets Maiden duties and selects your Nylocas waves. Melee DPS covers melee, Range DPS
  covers ranged and South freeze covers magic. North freeze covers magic in five-player teams and melee
  in smaller teams. Balanced and solo cover all three colours. For a team role, the planner splits your share of 252
  small Nylocas equivalents evenly across your selected colours. Edit the wave checkboxes to override
  the selection until you change roles.
- **Wave max** covers small Nylocas and Hard Mode Prinkipas. **Boss max** covers Vasilias.
  Each limits changes from the room outfit and defaults to the raid limit. **Target max** overrides
  that limit for one form. All forms draw from the same raid inventory.
- **Dawnbringer** sets your position in Verzik's rotation. Auto assumes first. Skip leaves the staff
  to teammates. Each special costs 35% energy. The estimate allows two on the first pass and one per return.
- **Purple crab** assigns [poison duty](https://oldschool.runescape.wiki/w/Nylocas_Athanatos).
  Mine packs an owned poison or venom option if one fits. Auto warns when one is missing.

Range DPS and North freeze get area damage credit for [Maiden crab stacks](https://oldschool.runescape.wiki/w/Theatre_of_Blood/Strategies).
Solo covers isolated crabs too. Freeze roles aim for the [guaranteed freeze threshold](https://oldschool.runescape.wiki/w/Nylocas_Matomenos#Freezing_Nylocas_Matomenos)
with Ancient Magicks and favour Ice Barrage or Burst for [groups](https://oldschool.runescape.wiki/w/The_Maiden_of_Sugadinti#Mechanics).
Check the displayed Magic attack bonus and single-target warnings.

The planner allows a slow finisher per [Bloat down](https://oldschool.runescape.wiki/w/Theatre_of_Blood/Strategies),
favours fast attacks in Nylocas waves and drops small armour gains on [Vasilias](https://oldschool.runescape.wiki/w/Nylocas_Vasilias).
[Sotetseg](https://oldschool.runescape.wiki/w/Sotetseg) resets Defence twice but shares one energy bar.
Standard movement limits five-tick melee attacks to three per 16 ticks at
[Xarpus](https://oldschool.runescape.wiki/w/Xarpus) before the screech and one per eight ticks at Verzik P2.
Normal and Hard include one red crab wave. Entry has no fixed crab HP to estimate.

### The Fractured Archive

**Auto route** compares all eight combinations of one boss from each pair. If you select both spell duties,
Auto checks which fits. A manual route uses only the duty for the selected boss.

- **Gear plan** uses your usual limits in Efficient. Learner allows up to six carried gear slots,
  defaults to at most two changes per target and includes movement delays on selected attacks.
- **Dagon'hai caster** checks for all four Standard elements and +75 Magic attack without thralls.
- **Xarth freezer** checks for a guaranteed corpse freeze and includes damage against three estimated
  corpse waves. **Plan details** shows the gear, spells and accuracy needed for spell duties.
- **Ocellus void bombs** adds one Rift, Siphon and Augmenter per team.

The planner counts repeated Guardian shields, pairs of Moia's binders and groups of three Dreadnoth
jellies. It splits Bork's health between full armour and the early cannon stun. It assumes no help
from inert guardians, [animated swords](https://oldschool.runescape.wiki/w/Animated_Sword), dodge
energy or censers. See the [Wiki strategy guide](https://oldschool.runescape.wiki/w/The_Fractured_Archive/Strategies)
and [room mechanics](https://tonsofxp.com/blog/osrs-fractured-archive-raids-4-guide).

The Blade favours sustained ranged attacks and allows melee specials. Half its damage carries over
toward the first 10% of Ocellus's next health bar, then a quarter of the excess. The last quadrant
splits time equally between airborne and grounded setups and excludes deflected styles. Select these
pages manually because both share the previous phase's NPC. Both start at the reset Defence of 166
and ignore drains tracked before the reset.

### Tombs of Amascut

**Auto route** compares up to 24 path orders, with Baboons and Ba-Ba together and Wardens last. The planner
assumes smelling salts after the first two included paths. With **Auto route** on, tick **Require salts**
on a room page to put its whole path after those two. Baboons and Ba-Ba share one checkbox setting.
Once only two unreserved paths remain, clear a checked path before choosing another.
Set your total raid level separately.

Once the plugin sees a puzzle or boss clear in Tombs, **Layout** locks that path in the order you played it.
A puzzle clear takes you to its boss. Auto compares only the remaining paths and skips bosses you've beaten.
You can still open a completed room manually. The locks clear when you leave the raid.

- **Prioritize completion** frees up to three more slots for supplies and limits default switches to two.
- **Adrenaline at core** assumes a dose of [liquid adrenaline](https://oldschool.runescape.wiki/w/Liquid_adrenaline)
  at the first ejection. Specials cost half for 150 seconds, including eligible P3 openers.
- **Sun keris heals** reserves the [yellow keris](https://oldschool.runescape.wiki/w/Keris_partisan_of_the_sun),
  50 Prayer and special energy per heal. Choose None, Wardens or Akkha+Wardens.
- **Butterfly Akkha** assumes the opening melee prayer phase lasts until Last stand. Both strategies
  count four shadows before Last stand.

Expand **Invocations** to match your [raid settings](https://oldschool.runescape.wiki/w/Tombs_of_Amascut/Strategies).

- Under **Invocations**, choose **Pathseeker** (level 1), **Pathfinder** (level 2) or **Pathmaster** (level 3).
  Clear the selection to start all paths at level 0. The plan ignores the path level used for single monsters.
- **Walk the Path** can be combined with any starting level. It averages HP over six possible level rolls for later paths.
- **Overly Draining** sets special costs to 100% before adrenaline.
- **More Overlords** adds a soldier and a spitting scarab. **Medic!** adds eight swarms.
- **On a Diet** excludes solid food and **Dehydration** excludes healing potions.
- Choose at most one of **Need Some Help?**, **Need Less Help?** and **No Help Needed**. **Plan details**
  recommends Life, Power or Chaos at each [Helpful Spirit](https://oldschool.runescape.wiki/w/Helpful_Spirit)
  using packed supplies and eight minutes of combat per salt dose. Check what the spirit offers.

The planner checks [Ba-Ba boulders](https://oldschool.runescape.wiki/w/Boulder_(Tombs_of_Amascut))
at the highest possible path level and compares fast ranged attacks for Kephri swarms. **Plan details**
lists puzzle items and [Path of Het](https://oldschool.runescape.wiki/w/Het%27s_Seal) Mining thresholds.
The planner tries Lightbearer where usable and assumes no energy return from
[Death Charge](https://oldschool.runescape.wiki/w/Death_Charge). In Budget mode with a known bank,
it compares individual purchases on the same route and shows up to five upgrades by time saved, with seconds per million GP.
The gear plan appears first. Each purchase needs another search in the background.

The planner weighs saving specials for Ba-Ba, Akkha's Last stand and [Warden enrage](https://oldschool.runescape.wiki/w/Tumeken%27s_Warden).
It estimates [core exposures](https://oldschool.runescape.wiki/w/Core) over 21, 29 or 37 ticks,
assuming equal damage shares. A stronger final swing can use another melee weapon in your kit.
Select P4 manually for the last 5% plus the 20% heal. The estimate resets Defence to 180 and ignores
earlier tracked drains.

## Settings

- **Fight** and its **Max switches**: the boss and how many items its phases may switch, overriding the default.
- **Mode:** *Owned items only*, *Inventory + equipped only*, *Owned + budget* with a **Budget** such as `50m`,
  or *Best in slot*.
- **Max switches** (default 4): how many items a phase's gear may differ from the gear worn going in. 0 means
  that phase is fought in the worn gear. A two-handed weapon replacing a weapon and shield counts as one. A special
  attack weapon switch counts too: it is only planned in phases that allow as many items as it changes.
- **Switch slots** (default 8): the inventory slots the whole fight's switch gear may take.
- **Raid switch slots** (default 20): the inventory slots a raid's carried items may take, for every room together.
- **Party size**, for fights whose health or share of the work depends on it (The Nightmare and the raids).
- **ToA raid level** (default 300) and **CoX Challenge Mode**, which scale those
  raids' targets as Best Gear Setup does.
- **On a Slayer task** (default off, on the plan's first page): plan a boss fight with the slayer helmet's task bonus; raids never use it. Alchemical Hydra, Araxxor and the
  Abyssal Sire can only be fought on task, so they are always planned with it. In Best Gear Setup's panel there is
  no such tick: its own **Slayer task** setting (Auto, On or Off) decides.
- **Ancient Magicks** and **Arceuus spells** (default on): the spellbooks a plan may cast from, besides the standard one.
- **Unlocked prayers** (default on): plans may use the prayers that need unlocking (Chivalry, Piety, Rigour, Augury,
  Deadeye, Mystic Vigour, Zeal). Standalone checks your account while logged in and uses saved unlocks
  while logged out. Until known it assumes all are unlocked. Off, only prayers every account has are used.
- **Wilderness items risked** (default 0, no limit, on the plan's first page): the most items worth 1m or more, or without a price, a Vet'ion or
  Calvar'ion plan may take.
- **Per phase:** a style, picked with the page's style tabs (those the phase can be attacked with: Stab,
  Slash, Crush, Ranged, Magic or Atlatl), and its own **Max switches**. A picked style is kept through the plan's
  switches, or noted and planned on Auto when nothing fits; a picked melee type or Atlatl gets a search of its own.
  These are remembered for each fight, as are a raid's layout, room selections and switch limits. All of them stay
  with their phase, room or target by name. Each account keeps its own, whichever RuneLite profile is active;
  logged out, they are those of the account last loaded.

Every setting but the per-fight ones is also in RuneLite's configuration panel; the spellbook and prayer settings
are only there.

## With Best Gear Setup

If you also run Best Gear Setup, the two work as one plugin and this plugin's own side panel button goes away:

- **Search as usual.** When the target you search in Best Gear Setup is a boss this plugin knows, its **Version**
  picker gets a first entry, **Full fight**, picked by default. While it is picked the plan shows in place of Best
  Gear Setup's result. Pick another version there for Best Gear Setup's own single-target result. Any other target
  is unchanged. There is no second fight picker and no plan button.
- **Raids are search items of their own.** Chambers of Xeric, Theatre of Blood, Tombs of Amascut and The
  Fractured Archive are in Best Gear Setup's search list, above the monsters, and their initials find them too
  (cox, tob, toa, tfa). Pick one and the raid's plan shows. A raid's bosses, such as
  Sotetseg or the Great Olm, are searched as before and give Best Gear Setup's single-target result only.
- **Bank layout.** While Full fight is picked or a raid is searched, Best Gear Setup's bank layout shows the whole plan:
  the gear worn going in, and beside it the inventory as you'd pack it. Each combat style's switch is one block
  you click through in order (down a pair of rows: slots 1, 5, 2, 6, 3, 7, 4, 8; down a pair of columns when a
  switch is too large for that), weapon first and shield last. Special attack weapons and rarely used pieces
  follow their style's block. With the updated bank layout, up to three runes and the pre-pots shown on
  **Going in** sit below the worn gear. Darts to load before entry appear beside the pre-pots, including darts for a carried blowpipe.
  The pouch, any loose runes, Book of the dead, carried boosts,
  restores and food fill the free inventory slots. Older hosts show the runes in inventory.
- **One set of settings.** On **Settings**, **Fight plan** shows Max switches and the slot limit for the plan.
  Bosses use **Switch slots** and raids use **Raid switch slots**. Both defaults are in Best Gear
  Setup's **Assumptions**. Use **Max for this fight** to override the default
  for one boss. For bosses such as The Nightmare, Party size stays separate from raid party size.
  **Raid scaling** shows the settings for the selected raid. Change party size for any raid, raid level
  for Tombs, Challenge Mode for Chambers, and Mining for Chambers or Tombs. These changes also update
  **Assumptions**. With an older host, edit the dimmed values there. Best Gear Setup also supplies the mode,
  budget, item locks and excluded items.
- **Yama.** For **Full fight**, set **Assumptions > Pre-fight preparation > Elder maul hits** to **1** to
  assume one successful special before combat. Both Yama phases use the reduced Defence. The Judge and
  void flares are unaffected. This assumption costs no special attack energy in the plan.
- **Search restrictions.** Plans respect Best Gear Setup's attack styles, XP filters, weapon hands, item availability,
  ammo recovery, manual casting and special attack settings. Weapon poison, Charge and sunfire runes also affect
  the damage calculation. Plans still compare routes by combat time.
- **Purchase limits.** The plan prices the missing amount of each ammunition stack once across the fight.
  With **No GE** active, Field Guide supplies shop stock and prices. Wilderness risk still uses GE values.
  With an older host that has No GE checked but cannot send stock, the plan assumes no shops are available.
- **One look.** The section and card use Best Gear Setup's controls and follow its theme.
- Plans use the items Best Gear Setup tracks (including its other storage), and are made again when they or a
  setting change.

Turn Best Gear Setup off and this plugin's side panel comes back, with the fight picker, mode, budget and all the
settings above the same plan.

Best Gear Setup's **Slayer task** setting, its **Wilderness limit** (expensive items allowed, the price an item is
expensive from and the max total risk) and the prayer unlocks it read from your account are the plan's there, in
place of this plugin's On a Slayer task, Wilderness items risked and Unlocked prayers. Excluded spellbooks and
individual spell restrictions come from Best Gear Setup while hosted.

In a boss fight, the setups of one combat style share one kit: every melee phase wears the same armour, as do every
ranged and every magic phase, the gear worn going in included, and they differ only in the weapon, shield and
ammunition. Raids are planned as before.

## Good to know

- Plans use bundled data. Use the page picker or arrows to see a phase or room. While hosted, **Best setup** and
  **Active encounter** can select a matching page in the current plan. Raid adds without a planned setup keep
  the current page open. The bank layout keeps the whole kit.
- Combat times use expected damage. The planner tracks landed and missed specials separately, uses mean damage
  on a hit and reserves energy for all planned attempts. It generally ignores overkill, movement and switch timing.
  Phase shares come from each boss's Wiki page and are listed in the fight's note.
- For [ToA baboons](https://oldschool.runescape.wiki/w/Tombs_of_Amascut/Strategies#Path_of_Apmeken), guaranteed
  max hits count as whole attacks per enemy. A faster weapon can win even with lower DPS. The plan uses the smaller
  brawlers, throwers and mages as representatives. For melee specials on the exposed Warden core, the planner also tries the core's gear
  within the same switch limits.
- Inside a raid, the phase you open uses your equipped and carried gear, current spellbook and live
  Attack, Strength, Ranged and Magic. It updates as boosts wear off or stats drain. Pre-pots count
  even if you left the bottle in the bank. Planned salts only affect this view once you take them.
  **Going in** and the bank layout keep the original plan.
- Offensive prayers are the strongest your levels and the **Unlocked prayers** setting allow. Before entry the plan assumes the best potions you own (any
  potion in Budget and Best in slot). Logged out, the items and levels of the account last loaded stay in use
  until another account logs in; with none loaded since the plugin started, 99s are assumed and no items are known.
- Raid estimates share work across the party using each target's Wiki stats and scaling. They approximate
  individual duties, enemy grouping and repeated phases. CoX scavengers, most puzzles, Vespula herself
  and ToA invocations outside the options above are omitted.
- Verzik's first phase uses the room's Dawnbringer only for special attacks. It takes no space in the starting inventory.
- Tekton is planned in melee only (he is immune to ranged and takes a fifth of magic damage), and Vespula's portal
  in ranged or magic, as melee can't reach it. At [Guardians](https://oldschool.runescape.wiki/w/Guardian_%28Chambers_of_Xeric%29)
  the planner compares a carried pickaxe with the room's free iron pickaxe. Inventory-only searches
  require a held pickaxe. Your Mining level estimates the team average and your damage bonus.
  The hosted Mining override takes priority. Unknown levels default to 99.
- [Vasa](https://oldschool.runescape.wiki/w/Vasa_Nistirio) has a shared 40-second active crystal timer.
  The gear search counts time beyond that window twice for its two assumed crystals. Reported times use
  ordinary damage and flag likely overruns. They exclude healing and movement.
- At [Tekton](https://oldschool.runescape.wiki/w/Tekton), one elder maul or dragon warhammer hit is
  guaranteed across the team. Later misses reduce Defence by 5%, and a missed BGS reduces it by 10.
  At Olm each pair of hands starts with fresh Defence. Specials are spread across pairs with remaining
  uses assigned to later pairs. The head can have its own drain. In-raid recalculation uses the current
  target's tracked stats for the entire displayed row, even when that row represents multiple hands.
- Chambers starts at 100% special energy and carries remaining energy through rooms in scout order.
  The planner compares spending now, reserving half a bar and saving all available energy.
  A Learner plan allows ten seconds and 5% health for a Tekton repair. Defence drains persist.
  Other raids start each room at 100% except Ba-Ba, who starts with what remains after Baboons.
  The host's **Spec energy** setting applies only to non-raid fights.
- The planner assumes each player attempts the same opening drains. Except for Tekton's guaranteed hit, attempts roll
  independently against the starting defence. Successful drains stack according to the weapon and the target's
  defence floor. Each landed throw of charged Tonalztics of Ralos drains Defence. A successful first
  throw improves the second roll when it lowers Defence. The phase page lists your attacks in order
  when the plan combines two special weapons.
  Damage specials can spend energy recovered during combat if the attack fits before the phase ends.
- The first plan of a raid searches each of its targets.

## Data and licence

The plugin is released under the BSD 2-Clause licence (see [LICENSE](LICENSE)). The bundled monster and item data
comes from the [Old School RuneScape Wiki](https://oldschool.runescape.wiki/) under CC BY-NC-SA 3.0; see
[THIRD_PARTY_NOTICES.md](THIRD_PARTY_NOTICES.md) for what is bundled and where it comes from.
