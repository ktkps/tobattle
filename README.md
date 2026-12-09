# ToBattle Datapack Guide

This guide covers ToBattle 0.1.0 on Minecraft Java Edition 1.21.1, NeoForge 21.1.228, and Java 21. The [example pack](examples/first-datapack/) adds a creature with a Lua effect, a deck, a random booster, and a sealed copy of that deck. It uses cards from the standard ToBattle pack, so keep that pack enabled.

## Set up a test world

1. Copy `examples/first-datapack` into your world's `datapacks/` folder. On a dedicated server, use the server's world folder. If you distribute a ZIP, put `pack.mcmeta` and `data/` at the root of the archive.
2. Run `/datapack list`. If Minecraft lists the pack as available, enable it with `/datapack enable` and pick its name from tab completion.
3. Run `/reload`, then `/tobattle validate`. In Creative mode, find both packs under **ToBattle Boosters & Sets**. Run `/tobattle admincollection` to see the card in the catalog.

When you make your own pack, replace `tobattle_example` in the paths, IDs, and translation keys. Use a namespace unique to your pack. Save all text files as UTF-8.

```text
first-datapack/
├── pack.mcmeta
├── LICENSE.txt
└── data/tobattle_example/tobattle/
    ├── cards/forest_guard.json
    ├── scripts/gain_armor.lua
    ├── lang/en_us.json
    ├── lang/ru_ru.json
    ├── decks/forest_patrol.json
    ├── boosters/
    │   ├── forest_pack.json
    │   └── forest_deck.json
    ├── edition.json          # optional edition art
    ├── visuals/              # optional glossary
    └── tests/                # optional test scenarios
```

In `pack.mcmeta`, set `pack.pack_format` to `48`. A file's namespace and path determine its ID. For instance, `data/tobattle_example/tobattle/cards/forest_guard.json` registers `tobattle_example:forest_guard`. Keep IDs stable once you publish a pack. Existing card items and decks refer to them.

## Standard pack updates and backups

ToBattle installs the standard pack as `tobattle_addons/tobattle-standard.zip` in the game or server directory. On startup it compares the integer `tobattle.version` in the installed ZIP's `pack.mcmeta` with the version bundled in the mod. A newer bundled version replaces the installed one. An installed version equal to or newer than the bundled version stays in place. This version check applies to the standard pack only. Your separate world datapacks follow Minecraft's usual loading rules.

Before replacing the standard pack, ToBattle saves the previous ZIP, including any local edits, in `tobattle_addons/backups/` as `tobattle-standard-v<version>-<id>.zip.disabled`. Backups stay inactive and later upgrades keep earlier copies.

To restore one as the standard pack, stop the game or server, keep a copy of the current ZIP, and copy the chosen backup to `tobattle_addons/tobattle-standard.zip`. If its version is older than the one bundled in your mod, the installer will upgrade it again. Find the bundled version in the root `pack.mcmeta` of `tobattle/standard-datapack.zip` inside the mod JAR. Set `tobattle.version` in the restored ZIP to at least that value, then restart and run `/tobattle validate`. Leave `pack.pack_format` set for your Minecraft version. A version edit does not make old card schemas or Lua compatible with a newer mod. For ongoing changes, use a separate datapack so your edits have their own files and version history.

## Define a card

Start with [forest_guard.json](examples/first-datapack/data/tobattle_example/tobattle/cards/forest_guard.json). Cards use `schema: 4` and Lua author API `4`. The Forest Guard costs 2 energy, has 1 attack and 3 health, and gives your hero armor when played. For a different card type, start with a working definition from the [standard card catalog](src/main/datapack/data/tobattle_catalog/tobattle/cards/).

| Field | What to put in it |
| --- | --- |
| `type` | `creature`, `hero`, `spell`, `item`, or `structure`. |
| `cost`, `attack`, `max_health`, `durability` | Non-negative integers. Creatures, heroes, and structures need positive health. Heroes and structures have zero intrinsic attack. Items need positive durability and zero health. All other types have zero durability. |
| `departure` | `default`, `ash`, or `void`. Structures accept `default` or `void`. |
| `programs`, `listeners` | Lua entry points and event handlers. Use `"programs": {}` for a card with no hooks. |
| `tags` | Namespaced IDs for rules and targeting. `tobattle:starting` marks a starting hero. `tobattle:vigor` skips the sleep normally applied when a creature enters play. `tobattle:ranged` classifies its attack. |
| `data` | Definition parameters. Use your own namespace for custom keys, such as `tobattle_example:armor`. |
| `properties` | Mutable fields on each copy of a card. For example, `"tobattle_example:charges": {"type": "integer", "default": 2}`. |
| `uncollectible` | Set to `true` for cards created by effects that should stay out of collections, authored decks, and random boosters. |
| `concealed`, `cleanup`, `continuous_access` | Advanced settings for visibility, cleanup, and the scope of continuous effects. Copy a working example before changing these. [Card definition reference](src/main/java/com/ktkps/tobattle/core/CardDefinition.java) |

In `data`, `tobattle:initial_armor` gives a creature or hero starting armor. `tobattle:sacrifice_allowed: false` prevents sacrifice. `tobattle:booster_eligible: false` keeps a collectible card out of random boosters. `tobattle:ai_target` can guide the AI's target choice with `any`, `harm`, `heal`, `benefit`, `ally`, or `enemy`.

A `tobattle:subtype` also acts as a tag and supplies the printed type label. For a subtype of `tobattle_example:scout`, add the translation key `tobattle_example.scout`.

## Card art, poses, and equipment

Set `data["tobattle:appearance"]` to choose a Minecraft item or entity model. Use `item` for something like `minecraft:golden_apple` and `entity` for a portrait like `minecraft:skeleton`. If the entity model is available, the renderer uses it first. Set `frame` to `common`, `rare`, `mythic`, or `legendary`. Keep `frame` and `tobattle:collection.rarity` in sync. Booster guarantees read the frame's rarity.

Merge this example into the card's `data` object:

~~~json
{
  "tobattle:appearance": {
    "frame": "common",
    "entity": "minecraft:skeleton",
    "entity_visual": {
      "yaw": 225,
      "pose": "standing",
      "arm_pose": "bow_and_arrow",
      "equipment": {
        "mainhand": "minecraft:bow",
        "head": "minecraft:chainmail_helmet",
        "chest": "minecraft:chainmail_chestplate"
      }
    }
  },
  "tobattle:collection": { "rarity": "common" }
}
~~~

| Field in `entity_visual` | Use |
| --- | --- |
| `yaw` | Model rotation, 0–360 degrees. The default is 225. |
| `pose` | A lowercase Minecraft entity pose, such as `standing`, `crouching`, `swimming`, or `sleeping`. Check the result on the particular model. |
| `arm_pose` | A humanoid arm pose, such as `item`, `block`, `bow_and_arrow`, `crossbow_hold`, `throw_spear`, or `toot_horn`. Pair it with a suitable held item. |
| `equipment` | Item IDs in `mainhand`, `offhand`, `head`, `chest`, `legs`, and `feet`. This equipment is part of the portrait. Use `tobattle:initial_armor` or a Lua effect for combat armor. |
| `profession` | A villager profession ID, for example `minecraft:librarian`. |
| `saddled` | Set to `true` on a model that supports saddles, such as a pig. |

See the standard cards for a [skeleton holding a horn](src/main/datapack/data/tobattle_catalog/tobattle/cards/skeleton_archer.json), [chainmail on a portrait](src/main/datapack/data/tobattle_catalog/tobattle/cards/pigstep_fan.json), and a [saddled pig](src/main/datapack/data/tobattle_catalog/tobattle/cards/battle_pig.json).

### Custom textures and models

Cards in 0.1.0 take registry IDs for art. There is no card field for a PNG path or a model file. To customize an item's appearance, ship a **client resource pack** alongside the datapack.

For example, put this model in `assets/minecraft/models/item/golden_apple.json` and the image in `assets/tobattle_example/textures/item/forest_emblem.png`:

~~~json
{
  "parent": "minecraft:item/generated",
  "textures": { "layer0": "tobattle_example:item/forest_emblem" }
}
~~~

A card with `"item": "minecraft:golden_apple"` will use that model. So will other golden apples on clients that load the resource pack. For a model with its own registry ID, use an item or entity from a companion mod and declare that mod as a dependency.

For 3D item art, use a Java Edition item model with geometry, textures, and display transforms. Keep `assets/` in the resource pack and `data/` in the datapack, each with its own `pack.mcmeta`. Make the resource pack available to everyone who should see the custom art. A booster mascot can also reference a PNG directly, as shown below.

## Lua effects

JSON defines the cards. Lua adds rules that run on the server. Put Lua modules in `data/<namespace>/tobattle/scripts/` and reference them by ID. You can build and test an addon without writing Java or running Gradle.

### A play effect

`"programs": {"play": "tobattle_example:gain_armor"}` calls [gain_armor.lua](examples/first-datapack/data/tobattle_example/tobattle/scripts/gain_armor.lua) when the card is played:

~~~lua
return {api_version = 4, run = function(c)
  return api.perform('change_card', {
    target = c.hero,
    property = 'armor',
    operation = 'add',
    value = c.data['tobattle_example:armor']
  }, function() return api.finish() end)
end}
~~~

`c.source` is the card that owns the effect, `c.hero` is the hero, and `c.target` is the chosen target when there is one. `c.actor` identifies the participant. `c.objects` contains the cards available in that context. Use `refs.same` to compare references. Read effect parameters from `c.data` so you can reuse a script with different card values.

### Common operations

Call `api.perform(operation, parameters, continuation)` and finish the last continuation with `api.finish()`. The continuation receives the result of the operation. Check that result when a later action depends on what happened.

| Action | Operation | Example parameters |
| --- | --- | --- |
| Draw a card | `draw` | `{count = 1}` |
| Damage a target | `damage` | `{targets = {{target = c.target, amount = 3}}}` |
| Heal your hero | `heal` | `{target = c.hero, amount = 2}` |
| Put a target to sleep | `sleep` | `{target = c.target}` |
| Add armor | `change_card` | `{target = c.hero, property = 'armor', operation = 'add', value = 2}` |
| Summon a creature | `summon` | `{definition = 'tobattle_example:forest_guard'}` |

Pass multiple targets to one `damage` call to resolve them as a group. For an effect that first grants armor and then draws a card, see [absorption.lua](src/main/datapack/data/tobattle_catalog/tobattle/scripts/absorption.lua).

### Hooks, targets, and listeners

| What you are writing | Where it goes |
| --- | --- |
| An effect tied to a card or turn | Use `battle_start`, `enter_board`, `play`, `sacrifice`, `turn_start`, `turn_end`, or `death` under `programs`. Structures do not support `play`, `enter_board`, or `death` hooks. |
| A target selector or play requirement | `play_targets` returns the list of eligible card references. `play_check` returns whether the card can be played. See the [standard selector](src/main/datapack/data/tobattle_catalog/tobattle/scripts/targets.lua) and [targeted healing card](src/main/datapack/data/tobattle_catalog/tobattle/cards/heal.json). |
| An attack cost or an aura | Use `attack_cost` or `continuous`. See the [tower aura](src/main/datapack/data/tobattle/tobattle/scripts/tower.lua). |
| A reaction to a battle event | Under `listeners`, use a [signal name](src/main/java/com/ktkps/tobattle/core/BattleSignal.java) as the key. Give it a program ID or an object with `program`, `handler`, `condition`, `active`, `zones`, `once`, `last_known`, `priority`, and `per_level` as needed. Defaults include the `run` handler and the `play_area` zone. See the [creature secret](src/main/datapack/data/tobattle_catalog/tobattle/cards/creature_secret.json). |

The [Lua runtime](src/main/java/com/ktkps/tobattle/scripting/LuaEffectRuntime.java) lists the accepted payload fields for operations such as `modify_card`, `change_resource`, `query_cards`, and `subscribe`. See the [delayed damage script](src/main/datapack/data/tobattle_catalog/tobattle/scripts/delayed.lua) for an effect that spans turns and the [standalone Lua examples](examples/lua-prototype/pack/) for state, subscriptions, and action replacement.

### State and effect lifetime

- Read the battle-start snapshot of Minecraft attributes from `c.participant_attributes` by registry ID. For example, `math.floor(c.participant_attributes["minecraft:generic.armor"] or 0)` turns the armor attribute into an integer for a card effect.
- To disable a card's own effects or clear its active modifiers, call `configure_effects` with `target` and the flags you need: `enabled`, `modifiers_allowed`, `clear_modifiers`, and `clear_behaviors`. Subscriptions created with `card_bound = false` have their own lifetime.
- For a rebirth effect, call `restore_card` with `target` and a positive `current` during that card's death handling. It brings back the same card if the death window is open and the board has room.
- Use `random` for references or `random_values` with `choices`, `count`, and `replacement` for plain values. Both use the battle's seeded random stream.
- Use `modify_resource` for a temporary bonus to `creature_limit` or `hand_limit`. Set `resource`, `value`, `recipient` (`actor` or `controller`), and `duration`. Use `per_level` if the bonus scales with a structure's level.

## Card text, keywords, and translations

Put card translations in `data/<namespace>/tobattle/lang/<locale>.json`. The key starts with the file's namespace. Reference it from a card with `@`, for example `"name": "@tobattle_example.forest_guard.name"`. Provide `en_us.json` as a base and add files like `ru_ru.json` for other languages.

Example `en_us.json`:

~~~json
{
  "tobattle_example.forest_guard.name": "Forest Guard",
  "tobattle_example.forest_guard.description": "When played, your hero gains {armor} armor.",
  "tobattle_example.keyword.scout": "Scout",
  "tobattle_example.keyword.scout.description": "A card from the forest patrol."
}
~~~

Bind `{armor}` to the same value your effect reads by adding this to `data`:

~~~json
{
  "tobattle_example:armor": 2,
  "tobattle:description_values": {
    "armor": { "kind": "number", "data": "tobattle_example:armor" }
  }
}
~~~

Use `kind: "number"` for a plain number. It accepts either a `data` key or a literal integer in `value`. The `damage` and `heal` kinds use `data` and let the game account for applicable modifiers. See the [Battle Stance definition](src/main/datapack/data/tobattle_catalog/tobattle/cards/absorb_draw.json).

Add a keyword to `data["tobattle:appearance"].keywords` for one card, or put an array of keyword definitions in `visuals/keywords.json` for a shared glossary:

~~~json
[
  {
    "title": "@tobattle_example.keyword.scout",
    "description": "@tobattle_example.keyword.scout.description",
    "symbol": "✦",
    "tag": "tobattle_example:scout",
    "color": 14272098
  }
]
~~~

Add the corresponding tag to a card to display its symbol. You can also use `field` to make a symbol appear when `armor`, `attack`, `health`, `durability`, or `target_priority` is positive. `color` is an RGB integer. To highlight a keyword in the description, use the translated title exactly as it occurs in that description. You can omit `symbol` for a text-only tooltip. For a catalog preview, set `preview: true` on a card keyword or list glossary tags in `data["tobattle:preview_markers"]`.

Keywords describe mechanics. Use a gameplay tag or a Lua effect to implement the rule itself.

## Decks

A [deck definition](examples/first-datapack/data/tobattle_example/tobattle/decks/forest_patrol.json) uses `schema: 2` and a `cards` array. Repeat an ID for each copy. An ID can refer to a card in another active datapack.

A playable collection deck contains 20–100 collectible cards, including exactly one starting hero. You can include up to four copies of a non-legendary card and one copy of each legendary. The starting hero counts toward the total and starts on the board. For a deck intended for automatic mob assignment, set the optional `value` to an integer from 1 to 100.

## Boosters

Booster files use `schema: 1`, a localized `name` object, `cost`, and `style`. The optional `description` object supplies up to 240 characters per locale for the back of the wrapper. Choose one way to fill the booster:

| Type | Contents |
| --- | --- |
| [Random pack](examples/first-datapack/data/tobattle_example/tobattle/boosters/forest_pack.json) | Set `cards` to the pack size. The pool is made up of eligible collectible cards from the same **datapack**. A pack can draw the same card more than once. |
| [Sealed deck](examples/first-datapack/data/tobattle_example/tobattle/boosters/forest_deck.json) | Set `deck` to a deck ID. The pack contains the defined deck, including its hero. |

A random pack can reserve slots with `guarantees`, for example `[{"rarity": "rare", "count": 1}]`. Each reserved slot draws from that rarity or higher. From lowest to highest: `common`, `rare`, `mythic`, `legendary`. The guarantees must fit within the pack size, and every guarantee needs an eligible card in the pool. Use `holographic_chance` for the probability from 0 to 1. The example's random pack draws three Forest Guards because the example declares only one eligible card.

### Wrappers and edition art

Set `style.background` and `style.accent` to colors in `#RRGGBB` format. `style.pattern` is the pattern seed. To change the layout, supply all five `style.layout` fields: `logo_angle`, `edition_angle`, `logo_y`, `edition_y`, `art_y`. The defaults are `-2`, `1`, `81`, `119`, and `250`, respectively.

Add one `data/<namespace>/tobattle/edition.json` per datapack to share a mascot and edition title across the pack's boosters:

~~~json
{
  "schema": 1,
  "name": { "en_us": "Forest Edition", "ru_ru": "Лесное издание" },
  "mascot": { "type": "entity", "id": "minecraft:wolf", "pose": "portrait", "effect": "none" },
  "ornament": {
    "text": { "en_us": "FOREST", "ru_ru": "ЛЕС" },
    "angle": -12
  }
}
~~~

The mascot type can be `entity`, `item`, or `texture`. For `texture`, give the full resource path, such as `tobattle_example:textures/booster/wolf.png` from the client resource pack. Available poses are `portrait`, `head`, `head_angry`, and `floating_head`. A texture in the `head` pose uses the Minecraft skin layout. For a floating head, use an entity as the body, set `secondary` to the head entity ID, and choose the head pose with `secondary_pose`. The print effect can be `none`, `split_sepia_holo`, or `split_holo`.

The optional `mascot.composition` object lets you adjust the floating-head setup. Use `head_x`, `head_y`, `head_z`, `head_pitch`, `head_yaw`, and `head_roll` for the head. Use `view_yaw`, `view_pitch`, `scale`, and `body_center_y` for framing. Limbs have `left_arm_pitch`, `right_arm_pitch`, `left_arm_roll`, `right_arm_roll`, `left_leg_pitch`, and `right_leg_pitch`. Omitted fields keep their defaults. See [BoosterDefinition](src/main/java/com/ktkps/tobattle/booster/BoosterDefinition.java) for accepted ranges.

Boosters show up in the ToBattle Creative tab. To give a custom pack to roaming mobs or bosses, set the server's `worldBooster` or `bossBooster` option to its ID. `worldBoosters` toggles carrier assignment. Normal carriers are eligible adult mobs spawned naturally or during chunk generation. Their pack is awarded for winning a card battle against them. Boss carriers use the `tobattle:bosses` entity type tag and have a separate reward setting.

## Validate and test

ToBattle commands below require operator level 2.

| Command | Use |
| --- | --- |
| `/datapack list` | Check whether Minecraft loaded the pack. |
| `/reload` and `/tobattle validate` | Reload and check definitions, Lua, translations, deck references, boosters, and scenarios. If loading fails, look for the resource ID and error in `logs/latest.log`. |
| `/tobattle admincollection [mob]` | Inspect cards and mob decks. For instance, use `/tobattle admincollection minecraft:zombie`. |
| `/tobattle grantcard <player> <card> [count] [finish]` | Give yourself a test copy with `/tobattle grantcard @s tobattle_example:forest_guard 1`. Use tab completion for finishes. |
| `/tobattle test bots <games> [seed]` | Run matches using loaded decks. Try `/tobattle test bots 10 42`. |
| `/tobattle test scenarios` | Run tests declared under `tests/`. |
| `/tobattle test status` and `/tobattle test stop` | Read progress or stop the current run. |

For a repeatable check, save this as `tests/forest_setup.json` under your pack's `tobattle/` directory:

~~~json
{
  "schema": 1,
  "seed": 42,
  "first": "tobattle_example:forest_patrol",
  "second": "tobattle_catalog:starter",
  "steps": [
    { "action": "assert", "actor": 0, "card": "tobattle_catalog:hero", "zone": "play_area", "count": 1 }
  ]
}
~~~

This checks that the first player's starting hero reaches the board. Use `actor: 0` or `actor: 1` for the two participants. Steps support `play`, `sacrifice`, `choose`, `end_turn`, and `assert`. A play or sacrifice names a `card` currently in hand. A choice uses option indices in `selected`. An assertion checks hero `health` or the `count` of a specific `card` in a `zone`. Reports are written to `logs/tobattle-tests/`.

Before sharing your pack, open both booster types in a test world and play the cards that use Lua. Inspect long translations and equipped portraits in the client. Ship the pack with `pack.mcmeta` at the root and tell players which version of ToBattle and which additional packs or mods they need.

## License

The [standard datapack](src/main/datapack/LICENSE.txt) and the [example pack](examples/first-datapack/LICENSE.txt) are MIT-licensed. Keep the copyright notice and license text when you copy or share them. See the [repository license](LICENSE.md) for the terms covering the mod code, assets, and bundled components.
