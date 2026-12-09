# ToBattle

ToBattle is a collectible card game built into Minecraft. Open boosters, build a deck from the cards in your inventory, and face mobs and other players in turn-based card battles.

## Install and play

ToBattle 0.1.0 requires **Minecraft Java Edition 1.21.1**, **NeoForge 21.1.228 or later in the 21.1 series**, and **Java 21**. Put the ToBattle JAR in your `mods/` folder. For multiplayer, install the same ToBattle version on the server and all clients.

1. **Open your starter pack.** You receive it once when you join a world with the standard ToBattle datapack active. Use the pack while holding it to get your starter deck.
2. **Put the deck in your hotbar.** Attack a mob that supports card battles to start a match. A playable deck contains 20–100 cards and includes exactly one starting hero.
3. **Play and position your cards.** Drag cards from your hand onto the table, equip items, and position creatures to attack or protect your hero.
4. **Collect more cards.** Win card battles against mobs carrying boosters. Eligible bosses carry the seven-card Boss Trophy Edition. Try the ToBattle Boosters & Sets tab in Creative mode to preview the available packs.

The battle interface and standard card texts are available in English and Russian. Read the [0.1.0 changelog](CHANGELOG.md) for release details.

## Create a datapack

Add custom cards, decks, and boosters through server datapacks. Card effects can use ToBattle's Lua API. Start with the [step-by-step guide in Russian](docs/datapack-authoring.md) and the [working example pack](examples/first-datapack/). Server operators can run `/tobattle validate` after reloading to check the active content, or use `/tobattle admincollection` to browse the catalog and manage mob collections.

## Build from source

With JDK 21, run `./gradlew build` on Linux/macOS or `.\gradlew.bat build` on Windows. The JAR is written to `build/libs/`. Use the `runClient` Gradle task to start a development client. See the [verification guide](testing/README.md) for targeted checks.

## License

ToBattle's original mod code and assets are **All Rights Reserved**. The [bundled datapack](src/main/datapack/LICENSE.txt) and [example datapack](examples/first-datapack/LICENSE.txt) are licensed under **MIT**. The NeoForge project template and embedded LuaJ dependency include their own [template license](TEMPLATE_LICENSE.txt) and [LuaJ license notice](src/main/resources/META-INF/LICENSE-LUAJ.txt).
