# Server placement

- Apply batches on the server thread, including in singleplayer. Match `/setblock` permissions so payload and fallback placement have the same operator requirement.
- Suppress block side effects during undo so dependents can be restored before their supports. Notify neighbours after the final batch so connections and updates settle. Track pending restores per player and clear them on a new placement.
- Keep completion messages to one overlay line. Minecraft cannot wrap them.
- Undo restores the cushions a placement broke. The client's snapshot holds only block states and cushions are entities, so the server saves the ones near a placement. The game checks their support every 100 ticks, so a buried or unsupported cushion can outlive the placement. A cushion can also stand on a column that falls or breaks when the placement clears its support, so search as far up and down as the client follows those columns. Restore only missing ones, after the blocks that hold them. Minecraft 26.2 and older have no cushions, so leave `Cushions` out of those ports.
