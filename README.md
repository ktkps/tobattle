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

See [the development plan and current status](docs/MOD_DEVELOPMENT.md), [the datapack contract](docs/DATAPACK_RUNTIME.md) and [the network protocol](docs/NETWORK_PROTOCOL.md). In a development world with two players, an operator starts a session using `/tobattle dev start <opponent>`. Participants can then use `/tobattle_client state`, `play <card-id>`, `sacrifice <card-id>`, `grab <card-id>`, `move <card-id> <x> <y> <angle>`, `release <card-id>`, `end`, `sync` and `retry` under that client prefix. Operator commands use the same session dispatcher.

The basic turn supports targeted and untargeted play, payment, drawing, automatic combat, death, cleanup and outcomes. Card effects are supplied by datapack Lua, including the sample creature's permission to attack on entry. Networking supports revision checks, duplicate request protection, filtered facts, authoritative card grabs and per-player snapshot recovery. The confirmed client model preserves card objects across zone changes.

The [first graphical table](docs/CLIENT_TABLE.md) opens automatically after session creation and can be reopened with B or `/tobattle_client open`. Drag a hand card onto the field to play, or onto the sacrifice area; hold board cards to move and use the mouse wheel to rotate. The UI includes zone browsing, authoritative target hints and basic movement/combat/departure presentation. Card names and descriptions come from permitted datapack metadata. Networking uses protocol 8, with server-owned choices and per-viewer hidden-card projection.

The eight kernel blocks are implemented: stateful Lua continuations, subscriptions, card lifecycles, modifier terms, action transformations/reservations, choices and scripted play, shared combat and composition, and the author API contract. 120 automated platform scenarios and 4 real-server GameTests pass. Two-window visual/input acceptance remains pending; see [the single overall acceptance plan](docs/PLATFORM_ACCEPTANCE.md). Artwork/models/audio, collection, persistence and Minecraft outcome integration are separate stages. Repeat automated checks with `gradlew platformAcceptance` and `gradlew runAcceptanceServer`; see [the results](docs/ACCEPTANCE_RESULTS.md). Run `/tobattle dev validate` to preflight resources and `/tobattle dev start <opponent> tobattle_lab:composition` for the new composition deck. [Deck coverage](docs/CARD_COVERAGE.md) distinguishes implemented datapack content from unresolved design.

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
