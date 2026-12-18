# Mob heads

Off unless the server turns it on: `/gamerule dead-heads:mob_heads true`, per world.

- **Player kills only.** A mob that drowns, burns, falls, or is killed by another mob behaves exactly as vanilla, which is how vanilla already gates most loot.
- **The head matches the mob** where vanilla has one (zombie, creeper, piglin, skeleton, wither skeleton), and everything else gets a plain skeleton skull. No custom skins, so nothing is needed client-side.
- **No owner and no lock**, exactly like the item entities they replace.
- **Nothing dropped means no head.**
- **Bosses are excluded.** A unique drop on a decay timer is a bad trade.
- **Experience is untouched.** XP orbs drop and behave normally.
- **They rot.** An unclaimed mob head disappears after a while and its contents are consumed rather than dropped: the ground around it gets a bonemeal growth instead, scaled to how much was inside. Take the kill before it turns, or feed the garden.

Player death heads never rot, and none of this touches them.
