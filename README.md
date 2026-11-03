# ToBattle

A datapack-driven CCG platform for Minecraft 1.21.1 on NeoForge, under development.

## Requirements

- Java 21
- Gradle wrapper (included)

## Build

    .\gradlew.bat build

## Verification

`./gradlew build` runs the complete isolated verification module, including server GameTests and simulations of shipped content.
After `/reload`, operators can run `/tobattle test bots 100`, `/tobattle test scenarios`, and `/tobattle test server` in chat.
See [testing module and datapack author guide](testing/README.md) for commands, scenario format, reports and limits.

## Run the development client

    .\gradlew.bat runClient

## Current development state — 22 October 2026

`main` now contains a new 2D battle presentation over the retained eight kernel blocks.
The screen opens automatically for a received battle. Both hands, draw/discard piles, energy,
custom-token counters, end turn, recent actions, choices, surrender and result acknowledgement
use the current recipient-filtered state. Legacy supplies card materials and the procedural art
algorithm; it does not supply gameplay rules or a second input path.

The 3D implementation remains separately preserved in
[`codex/3d-table`](https://github.com/ktkps/tobattle-1.21.1-neoforge/tree/codex/3d-table), commit `bd8c9ff`.
The older project remains on `lgecy-1.21.1-neoforge`.

See [the approved layout](docs/UI_CONCEPT.md), [client ownership and current scope](docs/CLIENT_TABLE.md),
[the datapack contract](docs/DATAPACK_RUNTIME.md) and [network protocol 24](docs/NETWORK_PROTOCOL.md).
The [client rebuild plan](docs/CLIENT_REBUILD_PLAN.md) defines the next four implementation stages;
stage 1 is implemented on `codex/client-state-migration` ([implementation report](docs/CLIENT_STAGE1.md)).
The 2D baseline is preserved on `main` at `5ae7bb0`; stages 2–4 remain pending. Protocol **24** requires matching clients and server.
The author API remains **1**; the standard datapack is **11** (visual appearance metadata).
Mechanics remain datapack content. Minecraft health/outcome integration, collection and persistence
remain separate work.

Start a development battle: `/tobattle dev start <opponent> [deck]`.
Drag a hand card into the free field to request play, outside the viewport to request sacrifice,
or back into the hand/control regions to cancel. Drag board cards and release to publish their
position; wheel while holding rotates them. Click the /\ attack marker to toggle attack skip. RMB cancels an allowed choice, or toggles an allied
character's voluntary attack skip. ESC opens the battle menu; T and / open chat. Server authorization
is required for every gameplay action. Card throws use local inertia with friction; token counters do not yet have shared physical gestures.
Opponents receive confirmed positions at rest, not a live drag stream.

Compilation of main and existing diagnostic sources, and JAR creation, succeeded for this change.
No tests or Minecraft clients were run. The historical
[120 platform scenarios and 4 server GameTests](docs/ACCEPTANCE_RESULTS.md) are the 20 October baseline,
not a regression result for this interface. Readability, animation timing and two-client interaction
still need an in-game review.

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

Visual corrections now follow the newer local legacy UI (not only its older remote branch).
See docs/CLIENT_TABLE.md for source, rendering/layering changes, server timer and outstanding limits.
