# Physical player card inventory

The player inventory is the only live storage for player cards. The former personal
collection command and K binding are removed. The existing tabletop editor remains
available to operators for mob authoring only.

## Cards and decks

* A card item holds one definition/finish template and uses Minecraft's item count.
  Stack limits come from server `DeckRules`: four normally, one for legendary cards.
  Standard and holographic finishes have different components and cannot merge.
* Inventory templates use a deterministic identity and foil seed per definition and
  finish. Individual item units do not have collection UUIDs, which would prevent
  vanilla stacking. Deck assembly creates distinct visual copy identities per slot
  and unit; battle objects retain their own normal lifecycle.
* Dropping matching cards onto one another uses vanilla stacking while the result fits.
  Non-stackable cards or a result above the stack limit create the mod's deck item.
  No crafting step, key or separate creation action is required. Different finishes
  of the same definition also form a deck because they cannot stack.
* A deck is unstackable and holds `minecraft:container` item contents, including
  actual card stacks. Only card items may enter; decks cannot contain other decks.
  Capacity is 100 individual cards. Empty decks remain usable containers.
* Adding cards to a deck is possible with either the deck or the cards on the cursor.
  Primary click inserts as many as fit; secondary click inserts one.

## Interactive deck tooltip

See [bundle-style tooltip architecture](deck-menu-rebuild.md). Hovering opens a pinned interactive
contents tooltip over the current inventory; there is no separate screen or menu switch.
The header uses the vanilla item/anvil name followed by a bullet and total card count.
Vanilla transfer operations execute on the server and synchronize the existing inventory cursor.
Empty positions remain during the session; the next opening compacts them. Large decks scroll.

## Active deck and battle entry

Every valid deck in hotbar slots 0–8 is marked ready with a small green icon indicator.
At world battle entry the server chooses one of these decks uniformly at random using
its RNG. The chosen card prints are captured once for that battle; rendering and
inventory ticks never reroll the choice. Decks outside the hotbar do not participate.

Existing rules are unchanged: 20–100 cards including exactly one starting hero,
at most four copies of a non-legendary definition and one copy of each legendary
definition. Finishes count together for these construction limits. Unknown and
non-collectible definitions invalidate a battle deck. Deck editing is blocked during battle.

## Save migration boundary

The old `collection` player attachment remains only as a durable migration queue.
No card issuance, editing, activation or battle entry writes/reads it as a collection.
On server ticks old piles move into physical items as inventory space permits.
Only successfully delivered units leave the queue, including partial stack merges.
The remainder survives saves, disconnects and death. Legacy deck items with the old
flat contents component are converted to nested vanilla contents on access through
the player's inventory/open menu. Oversized legacy piles are split without deletion.

This compatibility boundary can be removed only after old world/player/item saves
have been upgraded or an explicit offline migration is provided. New features must
use physical items, not the migration attachment.

## Verification

`runAcceptanceServer` tests vanilla merging, finish separation, legendary limits,
automatic deck formation, nested clicks, denied menu addresses, serialization,
random eligible-hotbar selection, migration and partial delivery without duplication.
The existing battle and booster GameTests exercise physical decks and reward counts.
`collectionAcceptance` retains mob authoring and shared construction rule coverage.
