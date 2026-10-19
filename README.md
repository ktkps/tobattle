# ToBattle

A datapack-driven CCG platform for Minecraft 1.21.1 on NeoForge, under development.

## Requirements

- Java 21
- Gradle wrapper (included)

## Build

    .\gradlew.bat build

## Run the development client

    .\gradlew.bat runClient

## Mod development

The working code is in src/main: a Minecraft-independent battle kernel, datapack card definitions, a Lua effect adapter, and operator-only development commands registered by the mod entry point.

See [the development plan and current status](docs/MOD_DEVELOPMENT.md) and [the current datapack contract](docs/DATAPACK_RUNTIME.md). In a development world with two players, use `/tobattle dev start <opponent>` and `/tobattle dev state`. Commands `play <card-id>`, `sacrifice <card-id>`, `move <card-id> <x> <y> <angle>` and `end` under the same prefix call the authoritative kernel.

The basic turn supports untargeted play, payment, drawing, automatic combat, death, cleanup and outcomes. Card effects are supplied by datapack Lua, including the sample creature's permission to attack on entry. Manual target selection, general event subscriptions and the remaining advanced effect systems are still pending. Client table, networking, collection, persistence and Minecraft outcome integration are not implemented yet.

The [game rules](docs/СПЕЦИФИКАЦИЯ_ПРАВИЛ_И_ДВИЖКА.md) and [planned decks](docs/колоды.md) are tracked alongside the code. This repository starts a new history from the current platform implementation; the previous project is retained on the `lgecy-1.21.1-neoforge` branch.

## Historical Lua experiment

An isolated experiment loads a JSON card descriptor and a Lua program from an example datapack:

    .\gradlew.bat luaPrototype

See [the prototype notes](docs/LUA_PROTOTYPE.md) for its scope and limitations. Numeric changes run in an isolated model; other operations use supplied host replies. It does not load into Minecraft. Its source set and dependencies are not included in the mod jar.

[Subscription and continuous-contribution examples](docs/LUA_LIFECYCLE.md) add event callbacks, one-shot registration consumption, source lifetimes, and stable contribution identities. Card-specific conditions and selection remain in datapack Lua files.

[Program state and typed references](docs/LUA_STATE_AND_REFERENCES.md) define author-declared state schemas, revision-checked updates, opaque battle references, and the current prototype action contracts. All examples now use one transcript and execution path.

[Ordered properties and health](docs/LUA_PROPERTIES_AND_HEALTH.md) add actual numeric calculations, chronological add/set, per-step cost clamping, health grants/removal, and creature lethal-state handling. Other battle operations still use supplied receipts; Minecraft is not loaded.

[Facts and nested reactions](docs/LUA_FACTS_AND_REACTIONS.md) connect numeric changes, resolved damage, and grouped creature deaths to the same queue used for supplied events. Lua handlers receive immutable facts and current state; nested consequences finish before the parent continuation resumes.

[Damage calculations](docs/LUA_DAMAGE_EXECUTOR.md) add the shared damage operation and read-only Lua transformations: outgoing first, incoming second, then one group commit and existing fact processing. The direct resolved-damage transcript input has been removed.

[State reservations](docs/LUA_DAMAGE_RESERVATIONS.md) let transformations propose schema-checked changes to their own program state. One draft per owner accounts for shared charges and limits across the group, then commits with health before reactions.

[Action replacements](docs/LUA_ACTION_REPLACEMENTS.md) extend the same executor to healing, damage conversion and redirection. Calculated amounts and used registrations survive type changes; facts describe only the committed results. Simultaneously competing replacements are explicitly unsupported pending an ordering policy.
