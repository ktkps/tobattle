# Interactive bundle-style deck tooltip

## Cutover
The dedicated container screen and its screen/menu registration have been removed. Hover no
longer calls ServerPlayer.openMenu, changes Minecraft.screen or replaces player.containerMenu.
The inventory screen (including creative) stays open behind the tooltip.

## Ownership
- DeckTooltip owns a pinned hover session, input occlusion and display of confirmed snapshots.
- DeckTooltipLayout owns geometry shared by rendering, cell picking and pointer focus. It anchors
  the panel to the right of the source slot, or to the left if there is insufficient room.
- Rendering uses Minecraft's vanilla TooltipRenderUtil background/border and the container/bundle/slot sprite for pixel-rounded slots.
- DeckTooltipSessions binds ordered commands to a parent menu, source ItemStack identity and its
  expected contents. Stable deck_identity distinguishes an edited deck from a replacement. Outside edits rebase the transfer engine and refresh the existing tooltip; replacement by a different identified deck invalidates the session.
- DeckTransferMenu is a server-side vanilla transfer engine, never an opened player screen/menu.
  Native clicked/quickMoveStack operations move the parent menu's cursor into and out of its slots.
  There is one carried stack after every transaction. Vanilla parent-menu packets synchronize it.
- CardInventoryNetwork carries open/click/close input and confirmed snapshots. Each token starts
  at sequence zero; one command is in flight on the client. Replayed or out-of-order clicks fail.

## Behavior
Inventory does not move. Header reads vanilla item/anvil name + bullet + total unit count.
The panel shows real stacks plus a final empty cell, scrolling for large contents. Empty positions
remain stable during a hover session; opening again compacts them. Leaving source/panel focus
closes immediately unless pinned. The header pin keeps the panel open; dragging the pinned header moves it within screen bounds. Moving/replacing the source deck or closing the inventory releases the pin. Editing its contents preserves the pin and window position. Mouse presses, releases, drags, wheel and item hotkeys over the panel do not
reach the inventory. Underlying item tooltips are suppressed; the panel can show its own card tip.
Creative visual slots resolve to inventoryMenu addresses, never ItemPickerMenu indices.

## Validation
GameTests cover native transfers and source locking, plus the tooltip session path: parent menu
identity unchanged, cursor pickup/return, holes retained, replay refused, quantities conserved.
Geometry tests cover side anchoring, header exclusion and painted cell addresses.
Manual mouse acceptance remains with the user, as requested.

## Creative cursor synchronization
Minecraft deliberately ignores the usual carried-item server packet while the creative screen is open. Protocol 5 therefore includes the confirmed cursor in each tooltip snapshot. The client applies source item and cursor together. Creative requests supply their locally owned cursor, under the same creative permission boundary as vanilla inventory editing; survival requests never supply inventory authority. After a creative handoff the server cursor is cleared, so closing the inventory cannot return a second copy. Tests cover creative insertion, codec roundtrip and singleton unwrapping. When exactly one occupied slot remains, its card ItemStack replaces the deck in the original inventory slot and the tooltip session ends. The quantity and finish are preserved. An empty deck remains a container.

## Whole-stack right-click
Right-click a deck with an empty cursor extracts its last nonempty stack. Right-click an empty slot while carrying a deck deposits that entire stack and unwraps the remaining deck when one occupied slot remains. Holding the button visits each empty inventory slot once via its ordinary screen click/release route; the gesture stops issuing operations once the cursor is a plain card stack. Existing occupied-slot interactions are left to vanilla item overrides. Server GameTests verify whole quantities and conservation.

## Live external edits
Refresh action 3 shares the ordered session token and sequence. It returns current data without compacting holes or moving items. On refresh the client updates its confirmed display but does not overwrite the native source/cursor, which may have advanced through direct creative-inventory actions. A changed transfer request is refreshed without executing its stale slot address. GameTests cover direct right-click extraction, live refresh under the same token, subsequent insertion, native ItemStack replacement retaining deck identity, and rejection of a different deck.
