# Shared client

## Loader hooks

- Give capture priority over editor clicks. Forward fresh in-world presses to `StepHold` as key mapping clicks include repeats. Drain inapplicable clicks so they cannot act on the next hologram.
- The two loaders must observe outgoing commands in send order and filter incoming system replies. See the [core guide](../../../../../../core/src/main/java/dev/curvegen/core/AGENTS.md) for ambiguous replies.
- Block colour matching needs model parts and particle material without a world or position. Use the loader's `ClientPlatform` implementation.

## Blocks and paint

- Full block choices exclude falling and game master blocks. Preserve Minecraft's attachment exceptions, such as leaves and pumpkins. Set placed leaves persistent and leave placed states dry.
- Use the solver's resolved joins and upright wall posts. In a flat stack, an identical wall above makes the lower wall's sides tall. For 2D holes use the settled joins from `Painted`.
- Index colours from the active resource packs. Weight overlays by alpha so fringe contributes less than its opaque base. Use particle and map colours when face textures are unavailable. Match the same face in the picker and painter.
- Capture the catalog and fallback choices on the client thread. Its matcher must be safe on a worker. Preserve eligible captured full states and use the material's full block for shaped states.
- Cushions match the block that holds them unless the player picks one colour, because painted and mixed shapes would clash with a single dye. Matching every block to a colour returns cushions to that default so they follow it.
- Use the world-independent rotation for full states. NeoForge's replacement requires a world and position, which a pattern may lack.

## Saved files and export

- Load Blocks tab choices on the first tick. NeoForge's client entrypoint can run before other mods register blocks. Presets and `blocks.json` share block and toggle encoding. Missing or incompatible choices and absent legacy toggles keep current values.
- Apply paint from a block preset as a fresh snapshot so omitted defaults replace live values. Older block presets load unpainted. Without Chroma Studio, disable restored gradient paint, keep its data and tell the player.
- Leave unreadable or future files alone and reserve their filenames. Replace files atomically where supported. Replacing a library entry keeps its pin. Bundled names stay as translation keys until renamed. Pattern files without pin and save time load unpinned with time zero.
- Close `ImageFile` on success and cancellation because it owns the native pixel buffer.
- Export a single Litematica region with schema 6.1 for compatibility. Palette indices advance along x, z, then y. Use the hologram's world orientation when present. Otherwise drawing x points east and drawing y points up for a wall or north for a floor.
- Grow the exported region to include every cushion's cell, because Litematica leaves out entities outside the region. Store cushion positions and `block_pos` relative to the region's corner, as Litematica does. It pastes entities after blocks, so cushions find their support. Export every cushion the shape has, whatever the world around the hologram holds.

## Placement fallback

- Match feedback by component structure. Acknowledgements can supply coordinates as text. Keep the first unexpected error visible and give the player's own commands priority. Leave `sendCommandFeedback` under server control.
- Check permission before queueing fallback commands. Use `/setblock` strict mode for undo so block updates leave restored dependents intact.
- Without the cushion channel, summon cushions with a tag unique to the placement so undo can kill them. `/summon` and `/kill` replies carry no position, so match them by order. `block_pos` must be near the cushion or the server logs an error for each one. Undo can't restore cushions a placement broke there. With Replace on, a placement there summons over existing cushions, because the client can't tell them from ones a queued undo is about to remove.
- Bound dependent searches so adjacent vegetation cannot amplify placement cost. Follow vertical support chains and include snow layers. Undo can restore a dependent even if its support is gone, provided the position is replaceable. Dropped items stay in the world. Redo merges new dependents into the original snapshot because it can run before undo finishes.
- Keep placement messages short. `Placement.say` draws them on a dark band above the hotbar, because the game's overlay has no backdrop over the world, and reads them to the narrator. The band wraps to three lines so translations keep their ending. It clears the game's overlay so the two don't stack, and it takes over the mod's own overlay messages. Labels above the band measure from a one-line band when none shows, so a new message never covers them. `Editor.renderHud` draws the band after the editor card, and even when no shape is out.
