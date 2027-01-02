# Third-party notices

Best Gear Setup: Fights' own code is released under the BSD 2-Clause licence (see `LICENSE`). Its combat engine
(the `data` and `calc` packages and the data files they read) is mirrored unchanged from
[Best Gear Setup](https://github.com/aknaus1/best-gear-setup), by the same author under the same licence, at the
commit named in `ENGINE_VERSION`. That licence doesn't cover the OSRS Wiki data bundled with the plugin, or the
formula references listed below, which keep their own terms.

The Plugin Hub only ships the plugin JAR, so `LICENSE` and this file are included in it too, as
`META-INF/LICENSE` and `META-INF/THIRD_PARTY_NOTICES.md`.

## OSRS Wiki data

The bundled game data comes from the [Old School RuneScape Wiki](https://oldschool.runescape.wiki/) and its
contributors, and is published under **CC BY-NC-SA 3.0**
([licence](https://creativecommons.org/licenses/by-nc-sa/3.0/deed.en),
[legal code](https://creativecommons.org/licenses/by-nc-sa/3.0/legalcode.en),
[Wiki copyright page](https://oldschool.runescape.wiki/w/RuneScape:Copyrights)). Its attribution,
non-commercial and share-alike terms apply to this data, not the plugin's BSD licence.

| File | Where it comes from |
| --- | --- |
| `wiki-monsters.json.gz` | Built by Best Gear Setup's `tools/wiki_monsters.py` from the Wiki's `infobox_monster` bucket and `Category:Bosses`, retrieved `2026-12-19T03:52:29Z`. Variant names are normalised, and encounter tags, multi-NPC mappings, Nylocas colour variants and Challenge Mode exclusions are added. Attack styles have Wiki markup removed and the four appearances of Animated sword share one entry. 3,194 variants. |
| `wiki-gamedata.json.gz` | Built by Best Gear Setup's `tools/wiki_equipment.py` from the Wiki's `infobox_item`, `infobox_bonuses` and `infobox_spell` buckets, item page text (for wear requirements) and page categories, retrieved `2026-10-21` (UTC). Items with identical stats are merged, names are normalised, and League-only, beta and PvP Arena items are left out (League reward-shop cosmetics of main-game items are kept). It also has hand-written tables (weapon styles, ammunition tiers, autocast lists, spell max hits, prayer and potion boosts), each based on a named Wiki page. Wear levels also use requirement parameters read from a local copy of the game cache, and The Fractured Archive's rewards take their equipment bonuses from it while their Wiki pages are incomplete. |
| `status-immunities.json` | Built by Best Gear Setup's `tools/wiki_status_immunities.py` from the Wiki's monster resistance fields, retrieved `2026-12-19T03:53:58Z`. Resistance values are normalised and keyed by NPC ID. |
| `boss-fights.json` | This plugin's own: hand-written fight phases, shares and notes, each taken from the boss's Wiki page, so the same licence applies. |
| `raids.json` | This plugin's own: hand-written raid rooms, targets, shares, team counts and notes, taken from the raids' and their bosses' Wiki pages, so the same licence applies. |

Retrieval times are in UTC; in Pacific time, the monster snapshot was taken on 18 December 2026, the
status-immunity snapshot on 18 December 2026 and the equipment snapshot on 21 October 2026. The generator scripts record every change they make to the source data. If you
redistribute the data, keep its metadata and the per-rule source links with it.

## Game cache

`weights.json` records equipped weights in grams for the 2,993 item IDs in the equipment snapshot.
Best Gear Setup?s `tools/cache/WeightDump.java` reads the weights from a local copy of Jagex's Old School RuneScape
cache (item archive revision 1797332191, CRC `ddfe7207`). It uses the worn forms of the Agility capes.

## OSRS Wiki DPS calculator

The combat formulas are checked against the
[OSRS Wiki DPS calculator](https://github.com/weirdgloop/osrs-dps-calc), which is licensed under
[GPL-3.0](https://github.com/weirdgloop/osrs-dps-calc/blob/main/LICENSE), at revision
`89c3e25b344aea90d0189746e4b5f73dde0f0383`. [COMBAT_AUDIT.md](https://github.com/aknaus1/best-gear-setup/blob/main/docs/COMBAT_AUDIT.md) lists where each formula
comes from.

The reference supplies or corroborates game-mechanic formulas, numeric values and target classifications.
Reference-derived details include Chambers of Xeric scaling, Theatre of Blood entry-mode HP fractions and
fallback NPC IDs, some Tombs of Amascut scaling details, encounter classifications, and the burning-claw
burn-overlap observation credited to the reference authors. These sources are recorded in the code and
combat audit; they have not all been independently verified through game measurements.

The plugin implements these rules in Java. The reference library is not a runtime dependency and its
source files are not bundled in the plugin JAR. A scoped comparison of the flagged passages and selected
mechanics found no confirmed copied routine or substantial copied comment; see the
[source-provenance review](https://github.com/aknaus1/best-gear-setup/blob/main/docs/source-provenance.md)
for its exact scope and limitations. That comparison cannot establish the original development history.

Best Gear Setup's `tools/reference_similarity.py` is a review aid, not proof of independent authorship. It matches short
token windows after discarding names and much syntax, and compares comment vocabulary. Its regions can
combine unrelated matches from different reference positions; its reported token counts are not lengths
of contiguous copied code. Every flag requires manual inspection, and a clean report cannot exclude a
refactored translation. Attribution does not grant permission to redistribute protected reference code
under the plugin's BSD licence.
