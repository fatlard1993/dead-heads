# Details worth knowing

- **It respects `keepInventory`.** Creative, spectator, or the game rule on, and this mod does nothing at all.
- **A death in water leaves the head on the bottom** beneath you, and water and lava flow around a player's head instead of washing it away. Mob heads are not held dry: at a farm that would dam the stream carrying the drops.
- **Out of the fluid otherwise.** Anywhere else the head goes at the death spot or the first open block above it that is not fluid, so it climbs out of a lava pool onto its surface. Where nothing within ten blocks up will do, it goes where you died, lava or not, rather than your inventory going into it.
- **Falling out of the world leaves the head where you last stood** on solid ground, not floating over the void at the bottom of the world, where emptying it would drop you straight back in. Should there be nowhere on record, the head gets a block of obsidian under it. A mob that falls out of the world leaves no head; its drops fall into the void as in vanilla.
- **Two deaths cannot share a spot.** A tracked head is never a candidate position for the next one, which is rare for players and routine at a mob grinder.
- **Extra inventory slots come too.** Slots other mods add to the inventory screen are emptied into the head with everything else, and put back on recovery.
- **Heads in unloaded chunks are still heads.** The record, not the world, is what a compass asks, so a compass does not expire because its owner walked away.
- **It survives restarts.** Head data is saved periodically and on shutdown, and reloaded on start.
- **Older heads still open.** Ones written before this mod recorded slots hand their contents back the way they always did, in the first free square.
