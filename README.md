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

A plan is one card of pages, stepped through with the arrows beside the page's name, or picked from its list. The
card keeps one height whichever page shows. In Best Gear Setup the list shows each page's monster, and its monster
search each raid's final boss.

Every page is Best Gear Setup's own result view: the style tabs, the equipment, the attack style, potions and
prayers, the DPS box (click it for max hit, accuracy and the rest), the cost of the fight's gear, worn and carried,
the other setups found, and a folded **Search details**.

- **Going in**, the first page: the fight's **Max switches** and **Switch slots**, the gear to wear, and under
  **Carried** the switch items and any special attack weapon to bring. Search details has the time per kill and the
  switch slots used. **Pre pot** shows boosts to use before entry. **Bring in** shows which potions to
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

On **Going in**, set **Downtime (sec)** to the total extra time you expect per kill or raid for movement,
phase changes, puzzles or other delays. This is saved separately for each encounter in your RuneLite profile.
[Kalphite Queen's transformation](https://oldschool.runescape.wiki/w/Kalphite_Queen) defaults to 12 seconds.
Other encounters start at zero (combat only). A complete plan with downtime shows both combat and total time.
Downtime does not affect gear, Auto layout choices or special attack energy.

### Ammunition and switch space

The plan wears ammunition on entry when the slot is free. Dizana's quiver can hold another stack of
arrows or bolts when the weapon cannot fire the worn stack. If a weapon can fire both, it uses the
worn ammunition first. **Carried** counts only gear you bring in your inventory, including special
attack weapons. A two-handed weapon uses one switch slot even when you start with a shield.

For Vorkath, the plan prefers **Crumble Undead** for the spawn. A hit kills it in one cast.
Allow the Standard spellbook and Magic. If manual casting is disabled, a compatible staff must fit.

## Raids

The Chambers of Xeric, Tombs of Amascut, Theatre of Blood and The Fractured Archive are at the end of the fight list, below a line. You can't fetch
gear between rooms, so a raid plan is one inventory for the whole raid:

- **Going in:** the gear to wear and one **Carried** list shared by every room, within **Raid switch slots**
  (the page's **Switch slots** box). The gear worn is the first room's, as far as the slots allow.
  Prayer restores cover planned combat up to the last ghost before Wardens in ToA, the first chest after
  Bloat in ToB, or the quartermaster after room three in The Fractured Archive. The estimate assumes full
  prayer on entry and no earlier refills. It excludes time between targets. Going in warns when the planned
  restores need more inventory slots than the gear and spell items leave free.
- **A page per target** in the raid's order, named by room, and by target where a room has several (Nylocas,
  Melee waves). A page shows the whole setup worn against that target, made only of worn and carried items, with
  the items that differ from the going-in gear outlined.
- The special attacks planned (up to two weapons you supply, plus Dawnbringer in Theatre of Blood).

Each page of a room has the room's own **Max switches**, above the target's Max switches, and in a raid whose rooms
are always the same a tick to include it. A Chambers of Xeric room also has an **Overloads** tick and a Tombs of
Amascut room a **Smelling salts** tick: untick it to plan that room with the potions you bring instead of the
raid's own. In Chambers, the planner assumes overloads after the first included Tekton, Vanguards,
Vespula, Vasa or Muttadiles room and assumes you can prepare one before Olm. Untick **Overloads** if
your share runs out. The page stays where you left it when a setting changes the plan.
Changing into a room's setup isn't limited by Max switches; switching within the room is.

#### Chambers of Xeric

Choose the rooms in scout order, then use **Raid plan** below them on **Layout**.

For a [scaled raid](https://oldschool.runescape.wiki/w/Update:Chambers_of_Xeric_Changes) such as **3+4**,
set Party size to 3 and Extra players to 4. Seven players determine difficulty, enemy counts and hand
phases. Three split damage, drink overloads and contribute special attacks. Total scale caps at 100.
**Challenge Mode** uses the [fixed combat order](https://oldschool.runescape.wiki/w/Chambers_of_Xeric/Challenge_Mode).
Turn it off to get the normal scout back. Changes to gear and supply preferences apply to both modes.

**Apply preset** changes several editable options at once. Learner sets two switches, extra supplies,
flame cover, controlled Vanguards and learning cycles. Balanced sets four switches, standard supplies,
controlled Vanguards and standard cycles. Speed uses eight switches, light supplies, full damage and
standard cycles. Room and target overrides still apply.

**Compare** runs extra searches on request. See estimated combat seconds and carried gear slots on
**Going in**. A positive difference means a slower trip. Incomplete kits have no comparable time.

- **Kits** compares speed, easier and supply-heavy alternatives using the same solo proficiency.
  Speed allows eight switches with light supplies and full damage. Easier limits switches to two and
  favours controlled Vanguard damage. Extra supplies keeps your switches and increases the brew reserve.
- **Extra potion** prices one inventory slot. A brew, restore or stamina potion each costs that same
  slot. Choose one under **Extra potion** to carry it and compare with leaving it behind.
- **Scouts** compares the current route with **Save Scout A** and **Save Scout B**. Each button
  replaces that slot. Only the room list and order are saved. Each comparison uses your current
  account, settings and gear restrictions. Try Owned mode to compare with your bank.
- **Ice demon** replans the whole route for Fire Surge on Standard and for ranged. Spellbook
  conflicts, rune slots and giving up thralls can affect the result. A forced Ancient raid can
  make the Fire Surge option incomplete.

In Budget mode, up to three recommended purchases for carried switches are ranked by combat seconds
saved per million GP. Each estimate removes only that item from the current kit. This excludes worn
gear and switches without a priced, measurable alternative.

#### Chambers room and supply assumptions

- **Controlled** discounts attacks in gear selection when two potential max hits could exceed
  the [Vanguard healing threshold](https://oldschool.runescape.wiki/w/Vanguard) of 40% for up to
  four players or one third for larger scales. The times assume no reset. Gear cannot guarantee this.
- **Tightrope** can omit guard combat and reserve a Phoenix necklace. The estimate compares ranged
  defence without the neck slot among outfits already selected. It assumes Protect from Magic.
  Crossing time and incoming damage are outside the estimate.
- **Flame wall** uses a water or ice spell in the kit or reserves a filled watering can for
  [Olm](https://oldschool.runescape.wiki/w/Great_Olm). Dedicated head switches allow eight changes
  on the head unless it has an explicit target cap. Going in lists gear to store and supplies to take.
- The overload forecast starts after a scouted drop or at Olm with prep. It counts five-minute doses
  per player, credits guaranteed room drops after each fight, and flags shortages before later drops.
  It assumes equal timers, excludes random drops and leaves brewing to the team.


- **Preparation** and **Supplies** reserve three Saradomin brews with prep or six without. Light subtracts two
  and Extra adds two. Each three brews (rounded up) get a super restore. Solo players and runners bring
  one stamina potion, two without prep. No prep only assumes overloads at Olm after a drop on the route.
- **Vespula** defaults to Redemption with one extra restore. For [Muttadiles](https://oldschool.runescape.wiki/w/Muttadile),
  use the room's bronze axe, reserve a Zamorak godsword and 50% energy, or pack Ice Barrage runes
  (94 base Magic and Ancient Magicks). Barrage sets the raid spellbook. An unavailable freeze choice
  gives a warning. [Meat tree](https://oldschool.runescape.wiki/w/Meat_tree) time assumes equal
  Woodcutting levels (80 at zero), four-tick chops and an interpolated success chance. Freeze
  percentages are per attempt in planned gear. Neither estimate reduces combat time.
- **Solo Olm** uses [running cycles](https://oldschool.runescape.wiki/w/Chambers_of_Xeric/Strategies).
  Four-tick weapons retain their 4:1 melee and 3:0 magic rates. Five-tick melee averages three swings per
  16 ticks and five-tick magic two casts per 12 ticks. Advanced Shadow assumes full magic uptime.
  Continuous DPS removes both adjustments. Learning adds one tick per player attack, including the
  head. Thralls attack independently.
- **Team role** applies to parties of two or more. Balanced splits both hands evenly. Mage hand and Melee
  hand weight the chosen hand at 150% of that share and the other at 50%. Runner assumes 125% mage and
  75% melee. Both hands stay in the kit. These weights estimate your share of the work.
- **Team drains** defaults to matching your opening attempts. With Set teammate hits and expected drains,
  enter teammates' landed elder mauls, dragon warhammers and BGS hits at Tekton and each Olm melee hand.
  These hits apply even with your own specials off. Counts are capped in that order at one per teammate, assuming 30 damage per BGS hit. They lower Defence
  without subtracting teammate damage from your share. Elsewhere this option plans only your own drains.

On **Going in**, hover over a carried switch or open **Search details** for estimated seconds saved
across the scout. For example, a Salve amulet (ei) at Mystics competes with switches at Olm. Each estimate
removes one item from the current kit, replacing it from remaining gear and dropping specials that relied
on it. Other specials stay fixed. Items needed to damage a target with the selected styles are marked for
coverage. The estimates overlap and should not be added together.

Supply counts are starting targets independent of bank quantities and combat duration. The planner reduces
the gear limit and tries again when gear, supplies, outside boosts, cures and spell items exceed 28 slots.
Room drops, prayer flicking, travel, healing and any extra food from Fill food are outside this estimate.

#### Theatre of Blood

On **Going in**, choose **Normal**, **Entry** or **Hard**. The planner uses the selected
mode's monster stats and party scaling. [Hard Mode](https://oldschool.runescape.wiki/w/Theatre_of_Blood/Hard_Mode)
includes ten Maiden crabs per wave and three Prinkipas, split equally across styles.
[Entry Mode](https://oldschool.runescape.wiki/w/Theatre_of_Blood/Entry_Mode) allows for prayer refills after each room.
Switching modes keeps your room settings.

**Supplies** sets a starting estimate of three brews in Normal, two in Entry or five in Hard.
Light subtracts two (minimum one) and Extra adds two. Allow a super restore per three brews,
more if prayer demand before Bloat's chest requires it, and a stamina potion outside Light or Entry.
Off keeps the existing prayer and food settings. Gear competes for the slots left after supplies,
runes, later boosts and space for gear removal or a temporary Dawnbringer. The plan suggests
where to restock at the [chests](https://oldschool.runescape.wiki/w/Chest_%28Theatre_of_Blood%29)
after Bloat and Sotetseg. It cannot predict deaths, points or damage taken.

Choose **Team role** on **Going in**. Balanced keeps an equal share of each wave colour.
In groups, **Melee DPS** and **North freeze** focus on melee waves, **Range DPS** on ranged
waves and **South freeze** on magic waves. The planner gives the main colour half your wave
work and each other colour a quarter. These are estimates for comparing kits. Solo keeps every wave.
Changing roles resets the Maiden crab style and freeze choice. You can edit them afterwards.

**Range DPS** selects ranged for the crabs, so chinchompas compete with your other ranged weapons.
Both Range DPS and North freeze plan for three [crab stacks](https://oldschool.runescape.wiki/w/Theatre_of_Blood/Strategies),
each with two crabs per player less three isolated crabs, falling back to individual crabs in small parties.
The estimates credit area damage on each stack and leave the isolated crabs to others.
A single-target weapon still has to clear the assigned stack one crab at a time.
Other roles time an individual share. Both freeze roles enable Ancient Magicks.
Use **Maiden duty** on the Nylocas page in Maiden to override that assignment. Chinner favours
chinchompas and can fall back to single hits. Solo freeze covers the full wave, Shared freeze
takes half, and Single target removes splash credit. You can still choose a weapon manually.

On Maiden, Bloat, Sotetseg or Xarpus, select **Team specials** to replace the default assumption
that teammates copy your draining specials. Enter their combined landed Elder maul and dragon
warhammer hits, Bandos godsword damage for the drain, and any extra damage above ordinary attacks.
Leave all four at zero to plan your own opener alone. Only the Expected drain setting applies their
stat losses. These estimates apply to group plans and never add to observed drains in the raid.

- [Sotetseg](https://oldschool.runescape.wiki/w/Sotetseg) starts each third at full Defence.
  The planner spreads team totals evenly, putting remainders first, and compares your own specials
  across all three thirds on one energy bar. P1, P2 and P3 identify the thirds.
- [Bloat](https://oldschool.runescape.wiki/w/Theatre_of_Blood/Strategies) assumes an on-time down
  with five scythe or six whip attacks. Each down allows one slow finisher such as a crystal halberd.
  Combat time uses 24 active ticks per down, prorated by damage, and excludes walking.
- Hover over carried gear on **Going in** to see the estimated combat time saved by that switch.
  This compares dropping one item from the kit and reassigns specials among the remaining planned weapons. It flags missing
  coverage. Lower **Switch slots** to replan the whole inventory with more room for supplies.

Select **Maiden · Nylocas** and tick **Freeze Nylocas** to plan with Ancient
Magicks. The planner first aims for the [guaranteed freeze threshold](https://oldschool.runescape.wiki/w/Nylocas_Matomenos#Freezing_Nylocas_Matomenos)
with your boosts and prayer, then uses the remaining switches for damage. **Target max** counts changes
from the setup used against Maiden. The planner favours Ice Barrage or Ice Burst for
[grouped Nylocas](https://oldschool.runescape.wiki/w/The_Maiden_of_Sugadinti#Mechanics). If your only
option is Ice Blitz or Ice Rush, the page flags that it freezes one crab. Check the displayed Magic
attack bonus before relying on a freeze.

In **Nylocas**, untick a wave style on its page to leave those enemies to teammates. The page stays
available to turn it back on. **Include room** controls the entire room, including Vasilias.
For waves, the planner favours attacks of three ticks or faster, then four ticks. It weighs accuracy and
damage against each small Nylocas's health. Within **Max switches**, it drops the least useful swaps
first if they cost at most one extra attack in total across your share of that colour.
[Vasilias changes colour every ten ticks](https://oldschool.runescape.wiki/w/Nylocas_Vasilias).
Use **Switch delay** on Vasilias melee to lose zero, one or two ticks per colour.
The estimate averages available attack starts over the possible weapon cooldowns.
The planner keeps each form's weapon and trims other switches if dropping them together adds at most
one tick (0.6 seconds) across your share of that form, before specials.

On [Xarpus](https://oldschool.runescape.wiki/w/Xarpus), Standard assumes three five-tick melee
swings in 16 ticks. Once he screeches at about a quarter health, two eight-tick turns allow
eight blowpipe hits, four whip hits or three five-tick hits including a twisted bow. Advanced assumes
full speed. Ranged keeps melee damage specials available. On Verzik P2, Standard allows a five-tick
melee weapon one hit every eight ticks and Advanced allows three in 16. Four-tick melee keeps its speed.
These are estimates for comparing equipment, with no live movement prompts.

Set **Dawnbringer** on Verzik P1 to your position in the rotation. Auto assumes first.
The planner allows two specials each on the first pass and one per return, with no extra delay
for passing the staff. It accounts for 35% per special, your own energy and time spent waiting. Skip leaves
the staff to teammates.

On P2, assign [purple Nylocas](https://oldschool.runescape.wiki/w/Nylocas_Athanatos) to **Mine**
to include an owned poison or venom option when one fits. Auto warns if the kit lacks one.
Choose one or two **Red crabs** waves to plan your share of the damage before P3.
This assumes one crab solo and two in a team. Entry omits this estimate because its bundled crab
has no fixed HP.

With specials enabled, every raid compares the full gear plan against plans that reserve one or two
inventory slots for special attacks. Each boss can use a stat drain followed by damage specials when
the combination saves time and fits the available energy.

A raid with rooms to choose opens on a **Layout** page before the others, each room a tile with its icon:

- **Chambers of Xeric**: click **Clear rooms**, then click rooms in scout order. Each button shows the room's
  position. Click it again or use the row's cross to remove it. Drag rows to adjust the order. Great Olm stays last.
  **Reset layout** restores all rooms in the usual order. Tick **Challenge Mode** for its scaling and fixed route.
- **Tombs of Amascut**: Auto compares up to 24 path orders. Tick **Require salts** on a path's page to place
  it after the first two included paths. Baboons and Ba-Ba share one choice. With all four paths included,
  you can reserve two. Unticking **Smelling salts** releases that path's reservation. Manual order takes
  precedence over reservations. All paths start at **ToA path level**. Enable **Walk the Path** for level ranges
  and average HP over the six possible sequences of random level increases. The Wardens stay last.
- **The Fractured Archive**: Auto compares all eight combinations of one boss from each pair.
  By default the planner compares pairs of Moia's binders and groups of three Dreadnoth
  jellies. It estimates three jellies per player for each of six slams, plus the seven half-health
  jellies at the end. Spreading the adds out reduces the value of multi-target weapons and spells.
  On **Layout**, tick **Dagon'hai caster** for all four elemental spells and +75 Magic attack
  on the Standard spellbook without thralls, or **Xarth freezer** for a guaranteed corpse freeze.
  Auto favours routes where the selected duty fits
  after checking target coverage. Select both to compare duties. Manual layouts use the selected
  boss's duty only. **Going in** lists the spells, gear changes and required accuracy.
  **Ocellus void bombs** adds one Rift, Siphon and Augmenter per team to the estimate.
  **Assign team specials** sets teammate counts for Tonalztics of ralos, Elder maul and Bandos godsword.
  With specials enabled and Expected drains, each teammate attempts one opener per eligible boss
  health bar, using your levels and their weapon alone. Assignments use at most party size minus one,
  in the order shown. Only their drains count. Leave this off to assume the team uses your drain.
  The estimate splits Bork's health equally between maximum armour and the early cannon stun.
  Auto favours sustained ranged attacks on the Blade while allowing melee specials. Pick a
  style to override that preference. For Ocellus, the planner splits the final quarter of the last health bar evenly between
  airborne and grounded setups. Each excludes the style he deflects.
  The two setups share the new Defence level of 166, which can be drained to 150. The split is an
  estimate. Both stances use the same NPC as phase three, so select their pages manually.
  In-raid estimates for these two pages use the reset Defence without tracked drains.

Both default to **Auto**, including for layouts saved before Auto was available. Plan the raid to see the fastest estimated combat
time for your gear and settings. A plan with fewer targets you cannot damage takes priority. Travel and puzzle
time are outside the estimate. Drag a path or choose a boss to switch to manual, or untick **Auto** to keep
the suggested layout. Tick it again to compare layouts on each plan.

The result's pages follow the layout, and a room that isn't in it has no page and nothing carried for it.
**Reset layout** brings back every room in the usual order.

### The Fractured Archive

Choose a **Gear plan** under **Layout**. Efficient uses your usual switch limits. Learner caps
carried gear at six slots and defaults to at most two item changes per target. It leaves room for
supplies and respects lower limits. Your raid, room and target overrides still take precedence
over the default number of changes. Neither plan changes your saved general settings.

- **Time lost per attack** adds zero, one or two ticks per ordinary attack on the flying and
  grounded Guardian, early Moia, the Blade and airborne P4. Learner assumes at least one.
  The planner applies this delay when comparing candidate setups from the initial search.
  Faster weapons lose more of their damage rate. Thralls keep their own speed.
- **Inert guardians used** discounts the first shield by 40% per guardian, down to zero.
  The estimate assumes others clear them. **Going in** shows how many 34-tick grounded
  windows the team needs to reach 33% HP at your damage rate. Each additional window costs
  another shield. The last third uses your flying setup. Beam damage and later stat changes are omitted.
- **Ezekiel swords** plans wind spells on Standard. The estimate shares two full charges
  across the team and credits 120 damage to Ezekiel per completed sword. Both must connect
  and stun him. The planner checks the 14-tick charge window and assumes no extra attacks
  during the stun. Set **Ezekiel dodges** for 5% special energy each, available for later damage.
- **Moia binder group** and **Dreadnoth jelly group** set how many adds an area attack can
  reach. Choose Single if the team spreads them out.
- **Xarth corpse damage** compares ranged attacks and water spells against three estimated
  waves of corpses. Each wave has one corpse solo, two for 2-4 players, three for 5-6 and four
  for 7-8. The Venator bow estimate assumes a bounce to an adjacent Xarth and back using
  corpse defences. Chinchompas and fire spells are excluded. Freezing is a separate duty.
- **Ocellus** credits half the planned Blade damage toward the first 10% of his following
  health bar, then a quarter of any excess. The optional **P3 censer** assumes you and your
  teammates start in the same quadrant. Each player's first matching melee or ranged attack
  within ten ticks lands a maximum hit at four-tick speed. This includes teammate openers.
  The **Ancient censer** restores up to 50% special energy on entering P3.
- On any boss page, **Room specials** overrides the raid's team plan for that room only.
  Enable specials and Expected drains. Set Ralos, elder maul, dragon warhammer and BGS counts. Set all four to zero for no
  teammate drains. Warnings flag excess teammates and potentially redundant drains, assuming
  earlier hits land and BGS hits 30. The time estimate still uses expected hits.

**Switch savings** adds an estimate to each carried item's tooltip and Search details.
Items used for a spell duty are marked with that duty. **Route comparison** lists all eight
routes in Auto selection order on Going in. Enabling swords or corpse damage makes that
target count toward coverage. If your kit cannot damage it, Auto favours routes with fewer
unavailable targets before comparing times. **Spellbook comparison** tries each permitted
book separately for each layout and reports the chosen layout's results, including thralls
when available. Duties requiring Standard restrict the comparison. Gear and spell slots
exclude potions and food. Missing targets are flagged because partial times would be misleading.
These comparisons can take longer, especially with Best in slot.

Mechanics references include the [Wiki strategy guide](https://oldschool.runescape.wiki/w/The_Fractured_Archive/Strategies),
[animated swords](https://oldschool.runescape.wiki/w/Animated_Sword)
and [room mechanics, Blade conversion and censer effects](https://tonsofxp.com/blog/osrs-fractured-archive-raids-4-guide).

### Tombs of Amascut

Choose your [invocations and tactics](https://oldschool.runescape.wiki/w/Tombs_of_Amascut/Strategies)
on **Layout**. Set your total raid level separately. These options are off by default.

- **Prioritize completion** frees up to three more inventory slots for supplies and limits default
  switches to two. Your explicit fight, room and target limits still take precedence.
- **Compare Lightbearer** tries the ring for individual rooms and the whole raid. It keeps your
  ordinary setup on a tie and respects ring locks, budget and switch space.
- **Rank upgrades** needs Budget mode and a known bank. It compares the owned kit with one purchase
  at a time from the suggested gear on the same route. **Going in** shows up to five purchases by
  combat time saved, with seconds saved per million GP. Each purchase needs a separate search, so ranking can take longer. Combinations can have different results.
- **Allow missed ticks** adds one tick per attack, including specials and exposed core swings.
- **Assign team specials** lets you set how many teammates open with Tonalztics, an elder maul
  or a Bandos godsword on eligible health bars. Zero leaves the opener to you. The estimates use
  your levels for teammates and give each one at most one opener per bar.
- **More Overlords** adds a soldier and a spitting scarab. **Medic!** estimates eight extra
  swarms and includes swarm duty unless you select **Teammate on swarms** in a group.
- **Need Some Help?**, **Need Less Help?** and **No Help Needed** are mutually exclusive.
  **Going in** suggests Life, Power or Chaos at each [Helpful Spirit](https://oldschool.runescape.wiki/w/Helpful_Spirit)
  based on your packed food, restores and expected salt use. It allows eight minutes of combat
  per dose and assumes four doses from Power, two with reduced supplies. Check the offered bundle,
  especially for Chaos. The estimate excludes puzzle time.
- Check the **Going in** notes for puzzle items and [Path of Het](https://oldschool.runescape.wiki/w/Het%27s_Seal)
  Mining thresholds. The bank can suggest a pickaxe but cannot tell which one you stored.
- **Try Death Charge** compares an Arceuus route with [Death Charge](https://oldschool.runescape.wiki/w/Death_Charge)
  against the ordinary plan. It assumes one 15% return at the first core retraction and budgets
  one death, blood and soul rune if that route wins. Check spell access if quest progress is unknown.

- **Overly Draining** makes specials cost 100% energy. **Adrenaline at core** assumes one dose of
  [liquid adrenaline](https://oldschool.runescape.wiki/w/Liquid_adrenaline) at the first ejection.
  Specials cost half for 150 seconds, including eligible P3 openers.
- **On a Diet** removes solid food and **Dehydration** removes healing potions. Together they leave
  spare food slots empty. **Reserve sun keris heal** packs the [yellow keris](https://oldschool.runescape.wiki/w/Keris_partisan_of_the_sun)
  and budgets 50 Prayer and special energy for one heal at Wardens. **Second keris heal** also
  reserves a heal at Akkha, for 100 Prayer in total. Check warnings for missing gear or slots.
- **Plan Ba-Ba boulders** checks your ranged max against [cracked boulder HP](https://oldschool.runescape.wiki/w/Boulder_(Tombs_of_Amascut))
  at your team size and highest possible path level. **Clear Kephri swarms** compares fast ranged setups.
  The estimates use four boulders and sixteen swarms shared across the team. They exclude movement, grouping,
  shield recovery and boulder skips.
- **Butterfly Akkha** assumes you maintain the opening melee prayer phase until Last stand.
  Choose ranged or magic on **Praying melee** to compare your weapons. Both strategies count four
  shadows before Last stand. The timing assumes no unplanned prayer changes.
- **Show switch savings** estimates the extra combat time if you drop each carried item separately.
  Hover over a carried item on **Going in** or open **Search details**. The planner uses replacements
  from the winning layout and reconsiders remaining specials. Estimates overlap and cannot be added together.

The planner compares spending specials in the monkey puzzle with saving the full bar for Ba-Ba.
It also checks saving specials for Akkha's Last stand and [Warden enrage](https://oldschool.runescape.wiki/w/Tumeken%27s_Warden).
P3 covers the first 95% of the bar. P4 uses the remaining 5% plus the 20% heal and resets Defence
to 180. Select P4 manually. The panel keeps your choice across the four shared Warden forms. It ignores drains tracked before the reset.

**Going in** estimates [core exposures](https://oldschool.runescape.wiki/w/Core) and attacks per exposure.
It assumes equal damage shares and 21, 29 or 37 ticks according to remaining HP. Specials come first.
A stronger final swing can use another regular melee weapon in the kit within your switch limit.
The initial gear comparison allows 20 seconds per extra shield break. The final estimate uses the average
of the planned shield times. An in-raid core page starts with an open window and allows 20 seconds
for later shield breaks. These are estimates based on the gear and settings you selected.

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
- **ToA raid level** (default 300) and **ToA path level** (default 0, before Walk the Path), and **CoX Challenge Mode**, which scale those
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
  These are remembered for each fight, as are a raid's layout, room ticks (potions included) and room Max switches. All of them stay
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
- **One set of settings.** Max switches, Switch slots and Raid switch slots are a **Fight plan** card in Best Gear
  Setup's **Assumptions**. The mode, budget, item locks and excluded items are Best Gear Setup's, and so are a
  raid's party size, ToA raid and path levels and CoX Challenge Mode (its **Raid scaling** card). The plan's first
  page has the switch slots too, and the Chambers of Xeric's Layout page a Challenge Mode tick that sets Best Gear
  Setup's. A fight that
  scales with the party but isn't a raid, such as The Nightmare, has its Party size in the section.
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
  the current page open. Theatre of Blood variants use the corresponding normal-mode pages. The bank layout keeps the whole kit.
- Combat times use expected damage. The planner tracks landed and missed specials separately, uses mean damage
  on a hit and reserves energy for all planned attempts. It generally ignores overkill, movement and switch timing.
  Phase shares come from each boss's Wiki page and are listed in the fight's note.
- For [ToA baboons](https://oldschool.runescape.wiki/w/Tombs_of_Amascut/Strategies#Path_of_Apmeken), guaranteed
  max hits count as whole attacks per enemy. A faster weapon can win even with lower DPS. The plan uses the smaller
  brawlers, throwers and mages as representatives. For melee specials on the exposed Warden core, the planner also tries the core's gear
  within the same switch limits.
- Offensive prayers are the strongest your levels and the **Unlocked prayers** setting allow. Potions are the best you own (any
  potion in Budget and Best in slot). Logged out, the items and levels of the account last loaded stay in use
  until another account logs in; with none loaded since the plugin started, 99s are assumed and no items are known.
- Raids are planned as the party sharing each room's work (your time is the room's hitpoints over the party size), from
  each target's Wiki stats and scaling. Approximated or left out: Bloat walking time; Vasa with two
  crystals; Olm's hand phases, mystics and shamans by party size; Akkha as an even third of his health per prayer by default and
  four shadows, his last stand restoring a fifth; one ranged and one magic Warden shield break, the core and a fifth
  healed in P3; Maiden's crab stacks and Nylocas wave duties estimated by role.
  CoX scavengers and puzzles other than tightrope, Vespula herself, Verzik's nylocas, ToB Entry and Hard
  Mode, and ToA invocations outside the options above aren't planned.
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
  **Travel** optionally allows 15 or 30 seconds between fights and 60 seconds to prep before Olm
  for regeneration and overload duration. These gaps do not add combat time. **Tekton repairs**
  adds an estimated ten seconds and 5% health per visit in the enraged phase. Defence drains persist.
  Other raids start each room at 100%
  except Ba-Ba, who starts with what remains after Baboons.
  The host's **Spec energy** setting applies only to non-raid fights.
- By default, each player attempts the same opening drains. Except for Tekton's guaranteed hit, attempts roll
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
