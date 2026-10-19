# ToBattle Architecture Rules for AI Agents

These rules apply to work in the ToBattle project. The goal is one understandable path for each gameplay action and its presentation. A small class count or a low line count is not an architectural goal.

## 1. Boundaries and ownership

- Each subsystem owns a coherent set of state and invariants. Put a change where the reason for that change belongs. If unrelated changes repeatedly touch the same class, split by responsibility and move the relevant state with its behavior.
- Battle rules own legal actions, phases, zones, resources, effects, and outcomes. The server is authoritative. Client input and animation must never decide a gameplay result.
- The network layer transports versioned commands, ordered results, and snapshots. It may validate packet shape and route messages, but must not contain card rules or render decisions.
- The client battle model owns visible object identity, confirmed public state, permitted private state, and temporary gestures. Every visible card or board object has one lifecycle across movement and zone changes.
- The animator and renderer consume client-model facts. They own timing, interpolation, physics, and drawing, but do not create an alternative gameplay state or reveal hidden information.
- The UI translates input into commands and displays the client model. It does not resolve effects or maintain a competing copy of zones and cards.
- Minecraft-specific entity, persistence, and platform calls belong at the boundary around game rules where practical. Shared and server-side code must not import net.minecraft.client.*.

## 2. One path through a subsystem

- Do not add a second route for the same action as a fallback for an old implementation. Replace the old route, update its callers, then remove it in the same bounded migration.
- A temporary adapter is allowed only when a subsystem cannot be replaced atomically. Keep it at an explicit boundary, document its removal condition, and do not let new features depend on it.
- A card gesture has one identity and one server result. The client keeps the same visual object from its source through motion, resolution, and destination. Reconciliation may correct that object; it must not silently substitute another.
- Hidden information is decided by server visibility and sent only to entitled clients. A card's face state must follow visibility and zone facts, not the source of a drag or an animation shortcut.
- Hero cards remain board cards with stable identities throughout their own lifetime. They use the same board-object position and gesture path as other cards. The designer explicitly permits atomic hero replacement: retire the previous card, create the replacement with a new identity, preserve the participant, and do not treat retirement during replacement as defeat.

## 3. Refactoring decisions

- Judge a class by cohesion, independent reasons to change, unclear ownership, duplicated state, and dependency direction. Line count is only a prompt to inspect it, never a target or a reason by itself to split it.
- Do not create tiny wrappers merely to shorten a class. Keep closely related state, invariants, and operations together. Do not create a generic abstraction for one special case without a concrete need.
- Before replacing a subsystem, identify its authoritative state, inputs, outputs, callers, and obsolete paths. Define a bounded cutover. Remove old paths after the new path covers their required scenarios.
- Prefer replacing a badly coupled subsystem over accumulating local patches when the same invariant is implemented in several places. Do not discard working, independent rules merely because presentation code is being rebuilt.
- New code must not depend on deprecated adapters. If an existing dependency prevents this, make that dependency part of the current migration rather than hiding it behind another fallback.

## 4. Content and platform safety

- Card mechanics and balance belong in server-side data and the DSL, not in Java branches keyed by card ID. Client descriptions and animation instructions must not contain executable rules or hidden opponent data.
- Keep client-only classes under com.ktkps.tobattle.client and register or access them only on the client distribution. No net.minecraft.client.* imports in battle, card, deck, network, addon, or event packages.
- Preserve intentional game-rule fallbacks defined by the DSL. The word "fallback" alone does not mark code as legacy; determine whether a path duplicates an implementation before removing it.
