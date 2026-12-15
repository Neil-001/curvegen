# Client screens

## Controls and layout

- Use `AccentButton` for actions that commit a choice and for Cancel. Blue confirms, grey cancels, green enters placement and red deletes. Keep navigation and settings on standard buttons so opening a question looks different from confirming it. Use `Lang.optionStatus` for the same On and Off labels in every view.
- Use `NameDialogScreen.frame` for dialogs. Leave the world live and undimmed behind radial input. Reserve room for validation before centring the panel so typing never moves the field or buttons. Give the field its full syntax hint even when an error replaces the visible hint.
- Open `ConfirmDialogScreen` for deletion. A second click can land on Delete, so start on Cancel and keep Delete inactive for the first half second. Explain the wait on the button. Resizing restores focus to Cancel without restarting the wait.
- Set a spinner's reason with `fieldTip` so each arrow explains the same lock as its field. A lock takes priority over a limit. Use the option's own step in radial input so the wheel, buttons and keys agree, and apply the result only on confirmation. Keep four decimals for stepped settings to preserve the minimum thickness of 0.0625. Point coordinates use three decimals.
- A number field's width and wheel hit area include its arrows. Let focused fields handle the wheel before scrolling a point list. Return after a right-click callback because it can rebuild the widget list.
- Put the colour controls under the preview in both modes. The header has no room for them beside the 3D tabs at 427 pixels. The Outline toggle and the paint shortcut join them when the strip has room. A paint shortcut the strip can't fit becomes a palette icon beside the cog, and in a tight header Outline becomes an icon too, so the tabs keep their padding. Icon tooltips lead with the name and state. Reserve room for the widest paint source so the Blocks tab row stays put. Use wheel steps for the three 3D point coordinates where arrows would not fit.
- Update only unfocused fields after a drag. Scroll to the dragged 3D point and keep its grab offset and starting camera depth. Scale torus edits from dimensions at focus entry to avoid accumulating rounding during typing. On unlocking a valid equation, copy its derived dimensions to keep the shape.
- Give compact fields without visible labels tooltips. Use the dialog title to narrate its field. A modal gets its own render stratum and owns input and hover.
- Keep dark bands behind text over the world. Paint status, image-drop hints and the radial footer allow two lines. Put clipped text in the tooltip and preserve filename extensions when shortening image names.

## Previews and counts

- Screens share a preview worker. Drop superseded solves, but allow one to finish during continuous editing. Update the ideal outline from live settings. Keep the original comparison settings apart from the 2D solver's mutable copy.
- Retain the completed preview during repaint. Capture the catalog and face colours on the client thread, and include the Chroma matcher version when checking whether paint is current. Use fresh paint for export.
- Use settled geometry for holes in every colour mode and leave holes out of counts. The 2D canvas reports the front layer. Match count icon colours and silhouettes to the preview. Lighten the outline of dark blocks instead of darkening it so they stand out from the dark background. Keep the percentage when the full error line cannot fit.
- Give each preview its own texture ID because parents and children can both draw. Draw 3D control polygons and nets dashed in the handle colour, as in 2D, and keep them out of the outline. After a fit, the full menu zooms its 3D view onto the occupied cells and guide lines, because the grid's projected box leaves round shapes small. It waits for a solve of the new size and skips the zoom once the player moves the view. Release covered screens' textures and recreate them when they draw again. A padding-only change keeps the main preview's view.
- Preview presets with the live orientation, depth and piece choices. The Blocks toggle determines whether saved block choices and paint apply. Include it in the preview cache key and cancel work when the target changes.

## Paint and libraries

- Keep the Pattern controls visible and its chooser usable when paint is off. Keep the material option in the same row with a separate value per source. Refresh the displayed default fit once the preview can tell whether the 2D shape is a line.
- Put a reason in the label of a Pattern control that the shape or pattern rules out, as tooltips are easy to miss. Keep that label while paint is off so the row does not change when paint turns on. Players read the paint status card for what to do next, so it carries a hint line, and it follows the last control so no gap opens above it.
- Without Chroma Studio, skip Gradient in the source cycle. A saved Gradient selection stays visible with disabled controls and an explanation. It still paints, so the status card keeps its block count under the notice. Apply the same rule in the radial menu. Explain missing Chroma Studio before a missing gradient. With Chroma Studio available, keep the chooser usable and explain why adjustments need a selection.
- Include the active item in a chooser even if it is absent from its library, including an unsaved pattern used to make a mix. Flag saved gradient blocks that cannot be placed because painting substitutes the closest placeable blocks.
- Use whole pixels per cell for small thumbnails. Apply a chosen pattern before rebuilding its parent. Release dropped image data when the import dialog closes. Keep the drop error until the next attempt.

## Radial input

- Keep the world live behind the menu and number box. Ignore repeat presses from the opening key and check its physical state for a release before the screen received events. Mouse bindings can use the next click because they do not repeat.
- In Hold mode a release selects the wedge. Submenus stay open for clicks. Return to the root when the hologram ends. Group consecutive wheel edits to one option into one undo entry.
- The hub is the back button on submenus and the close button on the root, so no wedge is spent on Back and its position never moves. `Radial.layout` keeps each label's nearest point the same distance outside the ring. The ring grows with the wedge count into the room the labels leave, up to a cap so menus stay alike. The layout stays round and stretches into an oval only where the screen is too short, because the 427×240 screen still has to fit twelve labels. Reserve two lines for the footer and keep its bottom fixed on each page. If the band would touch the lowest label, move it over the hotbar. Show a disabled reason before a clipped name or other help. Draw the ring at the window's scale so its edges stay smooth.
