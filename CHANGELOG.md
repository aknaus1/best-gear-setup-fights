# Changelog

Notable changes to Best Gear Setup: Fights. Version numbers match `version=` in `runelite-plugin.properties`,
which is what the Plugin Hub shows. Changes are listed under Unreleased until they join a version.

## Unreleased

- Reuse the last complete raid plan when gear, levels and planning settings still match. Live boosts and room progress stay separate.

- Lock Tombs of Amascut paths in play order so Auto never sends you back to a defeated boss.

- Use current Attack, Strength, Ranged and Magic for in-raid recalculations, including pre-pots, salts and stat drains.

- Select Nylocas waves by team role and party size. Set separate wave and Vasilias switch limits and show changes from room gear.
- Count one scythe hit on the one-tile exposed Warden core in Tombs of Amascut.
- Match the Tombs of Amascut **Invocations** heading to **Raid options** and keep its count and expand arrow.
- Put the Sun keris heal choice beside its label in Tombs raid options.
- Tell the bank layout when a fight or raid recommends prayer or a restore, even if no bottle is packed.
- Choose Pathseeker, Pathfinder or Pathmaster under **Invocations**. Tombs plans now start at level 0 unless you select one, independent of the old path level settings.
- Restore **Require salts** on Tombs of Amascut room pages. Auto route keeps selected paths after the first two included paths.
- Open the first included target on raid entry and advance to the next planned room when the current room is cleared. Keep your place through temporary spectating, connection loss and unplanned room clears.
- Remove unused reports for retired scout and route comparisons. Test the candidate plans directly.
- Include cooked Hunter meats when filling fight and raid inventories with food.
- Remember trip food in standalone plans without changing gear searches. Simplify container tracking and the settings adapter.

- Apply the Elder maul hits set in Best Gear Setup's Assumptions to Yama's full fight.

- Remove unused raid ammunition when the last weapon that needs it drops out of the plan.

- Keep the switch and scaling controls in place while holding a spinner arrow or refreshing a plan.
- Edit Max switches, the applicable switch slot limit and raid scaling on Settings, shared with Assumptions when hosted.
- Open plans on Settings, followed by Layout for raids, Going in and the individual targets.
- Show raid gear first on Going in. Fold supply estimates, strategy and upgrades into Plan details.
- Flag locked weapons on partial raid plans and shorten each target warning.

- Sync the shared encounter ID table and equipped weight checks for Shellbane gryphon. Update the mirror checks for the shared helpers.

- Limit each raid plan to five choices. Keep Tombs invocations in a separate collapsible list.
- Use the route, role, gear settings and account to calculate raid supplies, switch savings and tactics. Ignore retired overrides in saved plans.
- Show the Tombs gear plan before comparing Budget upgrades, and let gear swaps run between comparisons.

- Sync secondary Salve and chinchompa damage rules, equipment messages and shared controls.
- Update the mirror checks for the task bonus helper and shared theme imports.

- Run tests in batches to keep raid and panel fixtures within the test worker's heap.
- Match the shared engine's compact indentation in the affected planner, account and panel code.
- Fall back to a bronze axe at Muttadiles when the chosen freeze cannot be used with the kit and settings.
- Keep Archive shield breaks, sword and blade damage, censer hits and Tekton repairs in in-raid estimates.
- Wait for a confirmed bank snapshot before ranking Tombs upgrades in hosted and standalone plans.
- Count all ten crabs per Maiden wave for default solo Hard Mode assignments.
- Keep Verzik red crab and Prinkipas defence drains from carrying over to separate enemies.
- Show the planned Tombs special attack costs with Overly Draining and liquid adrenaline.

- Add Entry and Hard Mode Theatre plans with mode-specific targets, health and supplies.
- Compare attack cycles at Xarpus and Verzik, Vasilias switch delays and Dawnbringer rotations.
- Use the corrected 35% energy cost for Dawnbringer in planning and on the gear panel.
- Plan Maiden duties, Verzik red crabs and a poison switch for the assigned purple crab.
- Reserve inventory for Theatre supplies, equipment changes and room pickups, with both chest stops.
- Compact local declarations and nested class indentation when generating the engine mirror.
- Share raid controls and supply calculations and simplify access to final plan fields to stay within the source limit.
- Compare Tombs of Amascut gear for Wardens enrage, core windows, missed ticks and saved special energy.
- Add optional Lightbearer and Death Charge comparisons, completion settings and individual upgrade estimates.
- Plan Kephri duties, team openers, one or two sun keris heals, reduced supplies and puzzle equipment.
- Calculate Tombs switch savings only for the winning layout. Compact the standalone engine projection and planner to stay within the source limit.
- Keep hosted Challenge Mode in sync with raid scaling when no host override is saved. Flag a missing full watering can and clarify the extra potion and Fire Surge comparisons.
- Plan scaled Chambers with a separate real party size, save two scouts and switch to the fixed Challenge Mode route without losing the normal scout.
- Compare kits, extra potions and Ice demon strategies on the same account. Rank priced Budget switches by seconds saved per million GP.
- Add Learner, Balanced and Speed settings, Vanguard damage control, Tightrope skips, meat tree estimates and dedicated Olm head switches.
- Estimate overload doses and Olm storage, allow for travel and Tekton repairs, and reserve special energy for later rooms.
- Share raid help text and streamline immutable value access and generated engine helpers to stay within the source limit.
- Compare all eight Archive routes, permitted spellbooks and the value of carried switches on Going in.
- Offer a learner kit, adjustable movement delays and add grouping, plus room-specific teammate drains including dragon warhammers.
- Estimate Guardian downs and inert damage, Ezekiel wind charges and dodge energy, Xarth corpse clears, Blade damage transfer and Ocellus censers.
- Share layout controls, compact source formatting and omit unused host settings and view code from the standalone engine copy.
- Plan Sotetseg specials across both maze Defence resets, sharing one energy bar.
- Compare Bloat gear by attacks per down and allow slow finishers such as the crystal halberd.
- Add Melee DPS, Range DPS, North freeze and South freeze presets to Going in.
- Credit chinchompas and area spells for stacked Maiden crabs on the assigned roles.
- Accept mixed teammate drain hits and damage on Maiden, Bloat, Sotetseg and Xarpus.
- Weight Nylocas wave colours by the selected role while keeping manual exclusions.
- Show estimated time saved by each carried Theatre switch and flag items without a fallback.
- Keep the shared result view focused on whole plans and move raid tooltips into bundled help.
- Omit unused host methods and displays during engine sync, simplify inventory packing and settings, and move sidebar help into bundled data.
- Plan Chambers supplies and switches for prep or no prep, Vespula and Muttadiles. Show the estimated cost of dropping each switch.
- Compare solo Olm attack cycles and team roles, favour timely Vasa crystal breaks, and compare a carried pickaxe with the Guardians' iron pickaxe at your Mining level.
- Carry special energy through Chambers, plan later Olm hands and account for teammate drains and partial reductions at Tekton.

- Compact planner source to stay within the review limit.
- Add optional Dagon'hai caster, Xarth freezer, void bomb setups and team defence specials to the Archive layout. Auto considers assignments and the kit available. The raid note explains the spellbook and optional targets.
- Compare armoured and stunned Bork, reaching weapons on the flying Guardian and ranged uptime against the Blade. Update Archive combat rules from the shared engine.
- Reconsider useful raid switches when the final kit has spare space.

- Plan Tombs of Amascut with optional Walk the Path, Overly Draining, On a Diet, Dehydration, liquid adrenaline and a sun keris heal. Without Walk the Path all paths use the starting level.
- Estimate Warden core downs and last hits with the packed kit. Carry special energy from Baboons into Ba-Ba and count Akkha's shadows before Last stand.
- Add optional boulder and swarm setups, Akkha butterfly planning and estimated time savings for each carried switch.

- Omit unused host methods from the standalone engine copy and compact its formatting during sync, checking that formatting preserves Java tokens.

- Plan ToA baboon switches by attacks needed per target. On the exposed Warden core only, compare melee specials in its gear as well as the room's starting gear.
- Simplify raid inventory fitting and result handling and align the engine adapter's indentation with the planner to stay within the source size limit.
- Prefer Ice Barrage or Ice Burst for Maiden's grouped Nylocas and flag single-target freezes.
- Skip low-value armour switches for each Vasilias form within a combined one-tick allowance per form.
- Flag Theatre of Blood plans without a poison or venom option for Verzik's purple Nylocas.
- Plan separate airborne and grounded setups for Ocellus's final quadrant, with the Defence reset and each stance's deflected style excluded. The final pages omit tracked drains from the previous phase.
- Compare area damage on Moia's binders and Dreadnoth's jellies, including the waves during the fight.
- Include the third Archive boss in prayer supplies before the quartermaster.
- Compare regular gear with room for special weapons in every raid, considering both opening drains and damage specials for each boss.
- Plan Chambers overloads by scout order, count one guaranteed dragon warhammer or elder maul opener against Tekton, and value Defence reduction on the first Olm melee hand.
- Count both hits of charged Tonalztics of Ralos when forecasting Defence drains, including teammates' throws.
- Reuse the same target and outfit damage estimates across layouts and inventory choices in a single search.
- Show each Fractured Archive boss's portrait on the Layout page, including rooms selected from a dropdown.
- Keep raid suggestions on one spellbook. In the raid, use the active spellbook and flag any difference from the plan.
- Recalculate the current raid page in the background from equipment and inventory, including tracked stat drains when available. Keep the original raid plan and bank layout.
- Compact planner source formatting to stay within the project size limit.
- Keep the selected raid open through boss transformations, larger Nylocas waves and raid adds so Active encounter can follow the next room.
- Count teammates' opening drains on shared targets and show damage specials that follow them. Full-bar plans can spend recovered energy during a phase.
- Start each raid room with 100% special attack energy and share it across the room's phases.
- Reserve Dawnbringer for special attacks in Verzik's first phase, leaving both player-supplied spec choices available.
- Prefer attacks of three ticks or faster for Nylocas waves, then four ticks. Keep slower weapons when needed and skip switches that save little time.
- Compare Theatre of Blood setups that leave room for spec weapons against those that fill the bag with regular gear.
- Keep worn ammunition and the quiver stack available when a raid room leaves its ammo slot empty.
- Include the chosen antifire in Vorkath's gear search, Bring in list and bank layout. Respect potion and prayer exclusions.
- Retry Crumble Undead when an unavailable Ranged weapon for Vorkath's spawn falls back to Auto.

- Wear ammunition on entry and load a compatible second stack into Dizana's quiver, even when only a special attack needs it. A third stack counts as a switch.
- Count only carried gear against the switch slot limit.
- Prefer Crumble Undead for Vorkath’s spawn when available. A successful cast kills it in one hit. Timers account for misses even after a weapon pick falls back to Auto.
- Add an optional Maiden freeze setup and separate controls for melee, ranged and magic Nylocas waves.
- Standalone plans check which prayers your account has unlocked and keep saved unlocks until levels load.

- Apply hosted attack style, XP, equipment, spell, special attack and damage settings to fight and raid searches.
- Refresh supplies and bank packing immediately when stock changes, even when new gear starts another search.
- Give long raid options such as Require salts room at the hosted panel width. Clarify the empty plan and companion plugin instructions.
- Correct the raid guide and Verzik phase one note to match the supplied Dawnbringer and bank packing.
- Sync the Best Gear Setup 1.1.7 engine and catalog, including decorated gear requirements and prayer and magic rounding. Update the bundled data notices.
- Include loaded darts in the bank's preparation rows and the whole plan's price, including carried and special attack blowpipes.

- Sync the updated optimizer, combat calculations and shared equipment controls.
- Sync the shared search, combat formulas and setup display from Best Gear Setup.
- Count production Java with indentation and keep both tokenizer estimates below 170,000 in CI.
- Refresh the shared engine with the more compact Java layout from Best Gear Setup.
- Look up gear supplied by the fight once per catalog instead of scanning equipment slots during each ownership check.
- Prepare raid targets once per uncached evaluation and keep each route's spellbook alternatives together.
- Share the setup display controls, style searches, prayer ranking and potion selection with Best Gear Setup.
- Reuse the plan's packing decisions in Going in and the bank layout.

- Keep earned upgrade bases such as the bonecrusher in ownership checks even when they cannot be equipped.
- Share setup rows and prices without rebuilding them from label text. Keep a smaller catalog and settings card.
- Use the saved fight choices directly when planning and reuse the item strips on plan pages.
- Sync the engine and monster catalog, apply Tradeable only to hosted searches and account for both Archive Guardian forms poisoning.
- Read Best Gear Setup's Tradeable only for hosted plans and plan again when it changes. Plans leave out untradeable gear from the next engine sync.

- Follow Best Gear Setup's latest account snapshot whichever thread it comes on, ignore replies to an offer handed back, and plan once when a reply comes late.

- Consider Zorya's tome and its empowered follow-up attacks when planning fight specials.

- Pick a setup to plan that phase with its weapon and style. Auto clears both choices.

- Follow Akkha and both Wardens by NPC form, including the ejected cores, and plan melee for Last stand.

- Pack a cure for raid poison, the venom pools on the Ba-Ba path and poison from Kalphite Queen guards.

- Test that Active encounter keeps one hosted raid plan from the baboon path through Ba-Ba and her summon.
- Keep the Tombs of Amascut plan open for all Ba-Ba path baboons and follow both levels of each combat style.
- Highlight only the displayed outfit in Best Gear Setup inventory gear highlights.

- Show spell and thrall icons on Going in, with names on hover and exclusions on right-click.
- Pack Bring in boosts alongside raid prayer restores in the bank layout.
- Fill remaining raid inventory slots when Fill inventory with food is on.
- Split Going in potions into Pre pot and Bring in rows.
- Follow Active encounter within the current boss fight or raid without replacing the plan.
- Calculate combat time separately for landed and missed special attacks, including defence drains, target damage caps and independent thrall damage.
- Show the plan's combat time in the DPS details and mark incomplete plans as partial or unable to deal damage.
- Allow separate downtime per boss or raid on Going in. Kalphite Queen starts with 12 seconds for her transformation.
- Show prayer restores through the planned resupply in ToA, ToB and The Fractured Archive on Going in and in the bank layout.
- Warn when raid restores do not fit and keep ordinary trip supplies out of raid plans.
- Send Going in pre-pots and up to three pouch runes separately and document their new bank rows.
- Tell Best Gear Setup which carried items are only for special attacks across the whole fight or raid.
- Apply Best Gear Setup's No GE shop stock and purchase prices to hosted plans while keeping GE values for risk.
- Budget for missing ammunition across the whole plan and replan when the requested or held amount changes.
- Send worn slots to Best Gear Setup so a thrown weapon keeps its place beside a blessing.
- Sync the shared engine to reuse gear scores, budget bounds and damage calculations during planning.
- Keep the themed equipment grid and pending swaps in place during comparisons and reuse item variant names.
- Sync the shared sidebar with Best Gear Setup's searchable Settings.
- Enlarge the previous and next arrows and their click areas on fight and raid pages.
- Chambers of Xeric puts Clear rooms and Reset layout in a separate action row above the room picker.
- Inventory + Equipped shows one gear hint instead of a warning for each target when there is no usable setup.
- Show search progress beside the page number on every fight and raid page so controls stay in place. Hidden gear pages wait until you leave the editor.
- Chambers of Xeric: clear the optional rooms and click rooms in scout order. Numbered buttons show each room's place, with Great Olm always last.
- Compare Arceuus thralls only when the mode and exclusions allow the Book of the dead. Going in shows the summon and packs its runes and book.
- Keep other spellbooks' Magic tabs available when a thrall plan wins, and respect the chosen style when replanning.
- Skipped Tombs of Amascut paths no longer raise later bosses' path levels.
- Going in spell menus can exclude all combat spellbooks in one action.
- Right-click a spell in Going in to exclude it or its spellbook from future plans.
- Show one red plan message across every page and search mode. Click it to see individual issues.
- Going in lists the combat spells used throughout the plan. Hover over a spell to see its targets.
- Room and target checkboxes fill two columns and take at most two rows.
- Prevent melee excludes melee attacks and specials for a target that can also be fought with ranged or magic.
- Smelling salts now sits beside In the plan on Tombs of Amascut room pages.
- Tombs of Amascut counts Baboons and Ba-Ba as one path, so smelling salts are only offered and used after two paths.
- Require salts reserves a Tombs of Amascut path for after the first two paths in Auto. Baboons and Ba-Ba count as one path.
- Raid progress includes each layout comparison so Auto no longer sits at 100% while planning.
- Auto prioritizes damageable targets and then combat time, regardless of warning count.
- Auto compares estimated combat times across Tombs of Amascut path orders and The Fractured Archive boss choices by default, including for older saved layouts. Explicit manual choices still persist.
- A phase nothing can damage no longer lets a much slower plan dressed for the first phase win.
- Turned on while logged in, the panel opens on the account's saved layout and limits rather than the defaults.
- Before a fight or raid is planned, a *No plan yet* card on every page says what the plan will show, in place of a line of text, and says *Planning...* while the plan is searched for.
- The pager has a mark for each page above it, the shown page's lit; a click on a mark turns to its page.
- *Carried* shows how many of the Switch slots the carried gear takes.
- A raid's layout rows: the button that leaves a room out is quiet until pointed at.
- A raid room's two switch limits are captioned *Room max* and *Target max*, which fit side by side.
- This plugin's own panel: the note about Best Gear Setup is a card with its points ticked and where to find it.
- The style tabs over a result sit centred in even rows, as in Best Gear Setup.
- Text fields, drop-downs and tick boxes take Best Gear Setup's rounded, hover-lit style from its controls, styled once.
- Ticking CoX Challenge Mode while Best Gear Setup shows the plan asks Best Gear Setup to store it, rather than writing
  its settings.
- Excluding or locking a second item before the plan follows the first keeps both.
- A raid room going without the raid's potions is searched again for targets raid scaling leaves alone, such as the
  Baboons.
- Searches kept for the next plan are safe to show while that plan is made, and show costs at the latest prices.
- Standalone, "Mark as owned" marks the item in this plugin, and "Lock to another item..." picks from the slot's items.
- Best Gear Setup's Version picker gets the "Full fight" entry back when it is rebuilt for the same boss.
- The specials stage reuses each switch search when no budget or Wilderness limit applies.
- A special attack against a target a party splits can deal the whole target, not one player's share of it.
- A plan nothing allowed can damage says so, and is not planned a second time.
- Without a plan, Best Gear Setup's bank shows no layout rather than the last plan's.
- Turning the plugin off resets its theme and forgets its prices and levels.
- Smaller source for the Plugin Hub's size limit: the engine classes this plugin never calls are left out of the mirror,
  and its own code is trimmed. Nothing it plans or shows changes.
- Monster pictures Best Gear Setup didn't draw are asked for again when it shows the plan next.
- The bank and other containers are saved whole, so gear a data update adds is found in a save made before it.

- A target that needs no overhead shows the Prayer icon crossed out in red, and the Going in page
  shows one for the phases that need none.
- Zebak can be planned with melee.
- Best Gear Setup's bank view puts the rune pouch and runes below the carried gear, not in the gaps between it.
- The Theatre of Blood plans Verzik's P1 again, with the Dawnbringer the room hands out and its special attack. The
  Dawnbringer is had in every mode and is never worn going in, carried or counted against the switch slots.
- A raid no longer leaves switch slots unused when fitting it to the slots drops an item whose setup also needed a
  slot to take an item off: the freed slots are filled again with the dropped items that save the most time.
- In Best Gear Setup, the page picker shows each boss, phase and room's monster picture, and a raid in the monster
  search has its final boss's.
- The going-in gear is the first encounter's setup: a boss fight's first phase while that costs at most 5% more
  time (a later phase with Max switches 0 can make it cost more), or the first target of the room a raid meets first
  (as far as its switch slots allow; moving a room to the front changes it). Only the weapon may
  differ, when going in with an offhand the first encounter's two-handed weapon takes off saves carrying it. What
  the other phases or rooms wear instead is carried.
- The Going in page shows no offensive prayer or prayer lines. A boss fight's shows each overhead its phases advise,
  named by phase on hover, and a raid's none. Its potions, marked as prepots, are those of a boss fight's every phase, or of every target in the room a raid meets first (in the Tombs of Amascut, the first path's puzzle and boss), without any the raid hands out inside (smelling salts, overloads). Its carried items have the item options on right-click, as the worn ones do.
- The plan's first page has **Switch slots** beside Max switches: a boss fight's Switch slots, or a raid's Raid switch slots.
- The Chambers of Xeric's Layout page has a **Challenge Mode** tick. With Best Gear Setup it sets that plugin's CoX Challenge Mode.
- A Chambers of Xeric room's page has an **Overloads** tick, and a Tombs of Amascut room's a **Smelling salts**
  tick: off, that room is planned with the potions you bring instead of the raid's own. Remembered per raid. The
  rooms met before the raid hands any out, the Chambers of Xeric's first and the Tombs of Amascut's first two
  (following the path order), are always planned without them and show no tick.
- Drop-downs, number boxes, the Budget box and tick boxes have rounded corners and more room around their values.
  Their outline lights under the pointer, the arrows and the tick are in the accent colour, and so are a box's
  caret and selection.
- Raids with rooms to choose have a Layout page, the first of the result's pages and the one a raid opens on, each room a tile with an icon. Dragged, a tile follows the pointer while the others slide apart for it. In the Chambers of Xeric you
  leave rooms out, put them back and drag them into your raid's order; in the Tombs of Amascut you drag the paths
  into the order you take them; in The Fractured Archive you pick the boss you fight of each pair. The result's pages follow the
  layout, and a room that isn't in it has no page. Each Tombs of Amascut path after the first is planned a path
  level higher, up to 6, so **ToA path level** is now the level of the first path.
- A fight's choices (styles, Max switches, a raid's layout and room settings) are kept for each account, whichever
  RuneLite profile is active. An account with none saved yet starts from the ones the RuneLite profile had. When
  another account logs in, a raid opens on its Layout page again.
- The Fractured Archive is a raid to plan: its eight bosses as rooms, with the boss of each pair picked on its Layout
  page, for a party of up to 8. Several of its fights are approximations, which the raid's note lists.
- The bank layout packs the inventory for switching: each combat style's carried pieces form one block along a
  click path (two rows at a time, cells 1, 5, 2, 6, 3, 7, 4, 8; two columns at a time when a block is too large
  for a row pair), the main weapon first, then cape, the pieces that add most, and the shield last. Eight pieces
  or fewer share one block; rarely used pieces and special attack weapons follow their style's block. Runes,
  boosts, restores and food then fill the free slots from the top.
- The bank layout's alternatives (other doses, potions and foods you own) sit in Best Gear Setup's four blocks:
  boosts, prayer restores, cures and antifires, food.
- A boss fight's phases of one combat style (melee, ranged, magic) share one kit: the same armour in every phase,
  the gear worn going in included, with only the weapon, shield and ammunition changing. A plan could carry part
  of one set for one phase and part of another for the next. Raids are unchanged.
- A Wilderness fight's max total risk counts the whole plan, worn and carried, not each phase's setup alone.
- In Best Gear Setup's panel a plan follows that plugin's Slayer task setting (Auto, On or Off) for the searched
  target, and the Going in page no longer has an On a Slayer task tick of its own there.
- In Best Gear Setup's panel a Wilderness fight's plan follows that plugin's Wilderness limit (items, the price an
  item is expensive from, max total risk) in place of Wilderness items risked, whose spinner is gone there, and
  prays only the unlocked prayers that plugin read from the account, in place of the Unlocked prayers setting.
- A held reskin of an item (an ornament kit, a recolour such as twisted ancestral) now counts as that item in a
  plan. Fights listed only the plain items, so a plan passed over a reskin for weaker gear.
- The phases of a fight, or the targets of a raid, are pages of one card with arrows to step through them, in place
  of a card each. The first page, Going in, has the gear to wear and carry; each other page shows the whole setup
  worn there. The card keeps one height whichever page shows, and the page stays when a setting changes the plan.
- Every page is Best Gear Setup's own result view: its style tabs, equipment, attack style, potions, DPS box, the
  cost of the fight's gear, the other setups found and Search details. Picking a style tab plans that phase with
  the style, in place of the Style picker.
- A phase is no longer switched to a bow or crossbow without ammunition it can fire.
- With Best Gear Setup, a boss fight is the first entry of its Version picker for the boss searched ("Full fight"),
  picked by default. While it is picked the plan shows in place of that plugin's result, and its bank layout shows
  the gear worn going in and everything carried.
- With Best Gear Setup, each raid is an item of its own in that plugin's search list (Chambers of Xeric, Theatre of
  Blood, Tombs of Amascut, The Fractured Archive), found by name or initials (cox, tob, toa, tfa), and picking it shows the raid's plan. A raid's bosses no longer offer the raid in the
  Version picker.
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
  a search again nor rewrite the saved items, standalone or inside Best Gear Setup. Inside Best Gear Setup a plan's
  supplies and cost still read everything it tracks.
- New settings: **On a Slayer task** (Alchemical Hydra, Araxxor and the Abyssal Sire always plan on task),
  **Ancient Magicks** and **Arceuus spells**, **Unlocked prayers**, and **Wilderness items risked** for Vet'ion and
  Calvar'ion.
- A boss fight's style and Max switches picks are saved by phase name, like a raid's, so they stay with their phase
  when a fight's phases change; picks saved by position are kept and saved by name at the next change.
- A raid keeps a target's style pick that fits your limits but not one of the planner's own tries (such as another
  room's spellbook); a pick the finished raid can't use is planned on Auto with a note saying why.
- A budget that isn't an amount fails the plan with a message instead of planning with 0; prices are read at most
  every few minutes; a plan that crashes says so instead of staying on "Searching...".
- A setting changed in RuneLite's configuration panel plans the shown fight again.
- A plan says which mode it used and what it assumed (Slayer task, prayers, potions) in its Search details, says to
  open the bank when it has never been read, and says when nothing damages the fight, when some targets are left out
  of the total, or when every room of a raid is left out.
- The plan's Going in page has an **On a Slayer task** tick for bosses not only fought on task and **Wilderness
  items risked** for Wilderness bosses; a plan's party stays within a raid's limit (Theatre of Blood 5, Tombs of
  Amascut 8).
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
