# ToBattle

A datapack-driven CCG platform for Minecraft 1.21.1 on NeoForge, under development.

## Requirements

- Java 21
- Gradle wrapper (included)

## Build

    .\gradlew.bat build

## Run the development client

    .\gradlew.bat runClient

## Current development state — 22 October 2026

`main` contains the current battle platform **without a battle interface**. The eight kernel blocks,
Lua mechanics, generated external datapack, game commands, recipient-filtered snapshots and stable
client card identities are retained. No battle screen opens; there is no board renderer, physics,
custom camera, seating or battle hotkey. Both IDE development clients and the server run remain available.

The complete 3D tabletop implementation is preserved in the separate GitHub branch
[`codex/3d-table`](https://github.com/ktkps/tobattle-1.21.1-neoforge/tree/codex/3d-table),
commit `bd8c9ff`. It is not merged into `main`. The earlier legacy project remains on
`lgecy-1.21.1-neoforge`. History was retained; no force push is needed.

The next step is [the interface concept](docs/UI_CONCEPT.md): a readable 2D battle view with both hands
in the interface, minimal persistent controls and a deliberate animation sequence. This is a design
brief; no replacement interface has been implemented.

The working code is in `src/main`: a Minecraft-independent battle kernel, JSON content, a bounded Lua
adapter, authoritative sessions and transport. See [development status](docs/MOD_DEVELOPMENT.md),
[the datapack contract](docs/DATAPACK_RUNTIME.md) and [network protocol 20](docs/NETWORK_PROTOCOL.md).
The author API is still **1**, the standard ZIP version is still **9**. Card mechanics remain datapack content.

Diagnostic entry points are `/tobattle dev validate`, `/tobattle dev start <opponent> [deck]` and
`/tobattle dev reset`. Client diagnostics remain under `/tobattle_client`: `state`, `play`, `sacrifice`,
`end`, `sync` and `retry`. They do not open a GUI. The new interface will supply normal player input;
command diagnostics do not constitute a playable end-user interface.

A clean compilation of main and the existing diagnostic source sets, and JAR creation, succeeded after
presentation removal. No test tasks or game clients were run for this change. The historical
[120 platform scenarios and 4 server GameTests](docs/ACCEPTANCE_RESULTS.md) describe the 20 October
baseline; they are not a new regression result. Test tasks remain available for an explicitly requested run.

The [rules](docs/СПЕЦИФИКАЦИЯ_ПРАВИЛ_И_ДВИЖКА.md), [planned decks](docs/колоды.md) and
[deck coverage](docs/CARD_COVERAGE.md) remain the content references. The old GUI notes are historical.
Collection, persistence and Minecraft health/outcome integration remain separate work.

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
