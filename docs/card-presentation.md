# Card inspection and effect presentation

## Ownership

- `InspectionGesture` owns click/drag discrimination and the pinned identity. Battle `CardInspection` additionally admits only visible, readable cards and gives choices priority. Collection and battle use the same `CardInspectionRenderer` and `CardInspectionLayout`.
- `CardTextLayout` owns the actual wrapped description layout, including keyword hit rectangles. `CardMarkers` owns badge packing. Renderers consume these layouts rather than duplicating coordinates or gameplay state.
- `EffectFlights` owns travel timing and captured visible endpoints. `BattleAnimator` inserts its travel node before the committed health delta. Health and outcomes are already resolved on the server; only their presentation waits for arrival. Source identities remain unchanged.
- `EffectFlightRenderer` paints immutable frame records. Waves share one expanding front for an atomic group; different distances have different impact times. Baseline/recovery cancels all flights.

## Datapack visual glossary

`data/<namespace>/tobattle/visuals/*.json` contains arrays of display-only keyword definitions, merged into public card faces. Titles and descriptions are localization references from datapack language files. Card-local appearance keywords take precedence by title.

```json
{
  "title": "@tobattle.sleep",
  "description": "@tobattle.sleep.description",
  "symbol": "☾",
  "tag": "tobattle:sleeping",
  "color": 9237247
}
```

`symbol`, `tag`, `field`, and `color` are optional. A tag binds a badge to a public tag in confirmed stats. Alternatively `field` binds to a positive public scalar (`target_priority`, `armor`, `attack`, `health`, `durability`). These bindings never apply rules. Without a symbol the definition supplies a keyword tooltip only. Definitions with symbols are packed above the artwork.

Sleep's Lua calls the native `sleep` tool. The public `tobattle:sleeping` tag is the canonical modifier-backed state used by combat, the badge and ambient Z particles. The Guard shield binds to public `target_priority`; no card-ID checks or client-side targeting rule exist.

Cards can declare `data["tobattle:preview_markers"] = ["tobattle:sleeping"]`. A ghost badge appears over the hovered target only when a server-provided choice admits that target. The client does not simulate effect targeting.

## Authored travel metadata

Damage and health-group actions may include the following inert metadata in `data`:

```lua
["tobattle:visual"] = {kind = "projectile", color = 10279679}
```

Kinds are `projectile` and `wave`; color is a 24-bit integer. The shared catalog Lua library authors these defaults for targeted and group damage. A card may override the shared style with `tobattle:damage_visual`. The final resolved action supplies the visual, so redirection uses the actual victim. Non-damage actions ignore travel metadata. Recipient projection removes it when the source face is hidden.

Battle protocol 54, collection 17, card-display 9 and booster 8 carry the expanded public face metadata. No executable Lua or hidden card data is transported by these additions.

## Input

LMB click opens a readable card; dragging never opens it, including a drag that returns to its starting point. Clicking outside or Escape closes the modal. Hovering cost, attack/type, health, armor, durability or a displayed keyword shows its contextual explanation. The equipped-item widget opens the item, using its existing identity. ALT inspection and the former keyword side panels have been removed.
