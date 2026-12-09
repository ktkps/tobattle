# ToBattle

A collectible card game for Minecraft 1.21.1. Build a deck, fight mobs and players in tactical card battles, and collect new cards from boosters.

## Install and play

Use Minecraft Java Edition **1.21.1**, **NeoForge 21.1.228 or later in the 21.1 series**, and **Java 21**. Put the ToBattle JAR in `mods/`. On a dedicated server, install the same mod version on the server and every client.

Start with a starter deck from the ToBattle creative inventory if you are trying the mod in a test world. Keep a valid deck in your hotbar and attack an eligible mob equipped for card battles. A valid deck contains 20–100 cards, including exactly one starting hero.

- [Create a datapack with cards, decks, and boosters (Russian)](docs/datapack-authoring.md)
- [Release notes](CHANGELOG.md)

ToBattle's original mod code and assets are **All Rights Reserved**. The [bundled datapack](src/main/datapack/LICENSE.txt) and the [example datapack](examples/first-datapack/LICENSE.txt) are licensed under MIT. The NeoForge project template has its own [license](TEMPLATE_LICENSE.txt).

## Battle rules

Creatures have attack, health and consumable armor. Health does not regenerate automatically.
Each attacker has one forward ray: the nearest enemy creature or structure blocks it;
a nearer enemy hero or an empty ray directs the attack at the enemy hero. Allies do not block.
Ranged is a classification tag with no built-in attack or retaliation effect.
Creatures retaliate; heroes do not retaliate by default. A hero's attack uses the equipped
item's attack and spends one durability. Structures remain movable.

Cards use **schema 4**, Lua author API **4**. Battle network protocol is **56**;
clients and server must match. Directional stats have been removed.

Cards move individually and may overlap freely. There are no attack groups or automatic displacement.
RMB skips only that card's ordinary attacks in the upcoming attack phase. A flattened chevron
becomes a grey bar for a skipped attack. White/red rim lighting forecasts damage/lethal damage.
Sequential attacks use two-card edge contact, survivor recovery and delayed death recoil.

The Standard catalog and its seven decks include
physical starting heroes, current item/structure types, datapack localization and new armor.
Both boosters use authored content. A starting hero is part of the deck's total card count
and starts on the board instead of entering the draw pile.

See [combat migration and rules](docs/scalar-combat-migration.md),
[card composition](docs/card-visual-design.md), [battle table](docs/battle-table.md),
[attack targeting](docs/attack-targeting.md), and [verification guide](testing/README.md).

## Player cards

Cards live in the Minecraft inventory: ordinary stacks hold up to four matching cards;
legendary cards remain single items. Decks contain card stacks and are edited through
interactive hover slots. A valid hotbar deck is chosen randomly by the server when a world battle starts.
See [physical card inventory and migration](docs/card-inventory.md).

## Development

~~~powershell
.\gradlew.bat runClient
~~~

In a development run, start a test battle with `/tobattle dev start <opponent> tobattle_catalog:starter`.
Drag cards to play or move them; the wheel scrolls inspection/history and does not rotate cards. RMB retains building demolition and gesture cancellation. Server rules authorize all actions.
Both players see shared card motion and permitted target previews. Cards remain at their released positions; ending a turn freezes current server positions for combat.

## Verification without a JAR

~~~powershell
.\gradlew.bat compileJava scalarCombatAcceptance battleSceneAcceptance platformAcceptance cardDesignAcceptance boosterAcceptance
~~~

The targeted suites use production rules, Lua and public/client-model contracts.
They do not open the Minecraft client. In-game visual checks and FPS measurements remain necessary.
In development runs, use `/tobattle_client render_stats` to inspect face-cache and model-capture counters. Server operators can validate active datapacks with `/tobattle validate` in both development and release builds.

The complete build/check pipeline also runs server GameTests, release-content checks and
JAR isolation verification. Run it when a release artifact is wanted:

~~~powershell
.\gradlew.bat build
~~~

No new collectible finish or drop-rate rules are part of this combat cutover.

Booster definitions may include an optional `description` object with localized back-of-pack text (up to 240 characters per language). When omitted, the wrapper uses a localized description for its pack type.
