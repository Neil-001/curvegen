# Editor geometry and input

## Boxes and shape edits

- Preserve the doubled x and z pivot across quarter turns. A turn that swaps odd and even sizes rounds the box origin. Recomputing the pivot from that origin would move the box after four turns.
- Keep both face handles on thin axes even when thinning the other handles. A symmetric resize changes size in pairs to preserve the centre and parity. When a lock resizes an undragged axis, anchor its lateral centre or its vertical bottom.
- Facing a player forward puts the shape's x to their right, y up and z away. On a reversed axis a point maps to size minus coordinate, and a cell maps to size minus one minus index. Keep the cell transform valid outside the box for carve cells.
- Solve `Turned` shapes in world axes so pieces settle with the correct up direction. Remap the quarter-block lattice, with x changing fastest, then z, then y, for both `lattice` and `follows`. A `uniform` run is valid along own +x. Keep the full run when that axis points east or the shape guarantees the bound in all directions. Otherwise use just the current cell.
- Keep equation scale locks consistent with the solver. A 2D resize uses width when both dimensions move. A 3D resize uses the first dragged own axis. Equation x, z and y supply width, height and depth. Keep the ranges fixed when stretching the box. Disable fill or thickness controls made inapplicable by an inequality.
- Torus resize handles stretch the box. Changes to the ring or tube setting preserve its stretch by scaling the affected dimensions together. Keep the tube within the ring diameter when the ring shrinks.
- Point edits return shifts of the box minimum in own axes. Pass them to `Box.regrown` to keep unaffected geometry fixed in the world. Limit a stretch before scaling so bounds preserve proportions. Preserve the opposite bound on a bump. After reducing a surface, refit because the control points can move outside the box. Allow for arithmetic roundoff near integer boundaries during refitting and keep direct drags at their actual targets.
- 2D Bézier insertion follows the nearest curve parameter. 3D insertion elevates the degree. For surfaces, point actions operate on rows by default and columns with Alt.

## Picking and key holds

- Start one `HandleDrag` per grab. Feed each frame's ray to `target`. It returns world coordinates for `Box.dragSize` and own coordinates for control points. Add the displacement between hits to the original point so a stationary ray preserves it even at large world coordinates.
- Keep the last valid hit when a ray is nearly parallel or out of reach. Measure reach along the ray for planes and along the moving axis for faces. Scrolling can still move a corner or a free point in depth when the ray misses.
- Match in-world pick radii to rendered sizes. Compare the miss distance as a fraction of the radius and slightly prefer nearer handles when they overlap. In the preview, the hit area is square and depth breaks equal cursor distances.
- `Orbit` is orthographic. It looks north at zero yaw with depth growing away from the camera. Preserve the starting depth during a drag and anchor zoom under the cursor.
- Feed `HoldTimer` fresh in-world key-downs. Vanilla queues repeats even when a held key outlives a screen. A fresh press starts its own hold and emits `STEP`, including a release and press between ticks. Cancel holds on undo and redo because the number box would replace a different edit.

## Radial menu

- Shape option setters change the setting. The editor handles undo and fitting. Keep fixed labels within 72 pixels and twelve wedges within 427 by 240, with room for two lines below them. Let those lines cover the hotbar only on short screens.
- Keep pattern controls in fixed slots across sources, including disabled slots. The client inserts Choose in its own slot. For a shape without wrapping, show the projection actually in use even if the saved direction wraps.
- Use the label ellipse's proportions for wedge picks in both ring styles. Apply those proportions to the dead zone only for the stretched ring. Keep its half-pixel cursor offset on odd screens. The round ring picks from the integer centre it draws around and leaves pixels whose corners cross a wedge boundary empty, so neighbouring wedges stay a GUI pixel or two apart at every scale.
- Place each label so its nearest edge sits the same distance outside the ring along its wedge's middle. Keep the menu round where the screen has room and stretch it sideways only as far as a short screen needs. Labels move only with the sum of ring and gap, so try the largest ring with the smallest gap first. Menus with more wedges spread their labels further, so their largest ring grows with the wedge count. A crowded short screen lets labels sit closer together before it gives up the even gap. If nothing fits, fall back to the smallest oval that keeps the labels apart and clear of the ring.
- Store both top-level orders in one list. `presets` is their only shared ID, which lets both menus retain their order. Insert an unsaved wedge after its default predecessor so it stays near related actions in a custom order.
