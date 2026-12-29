# Mob heads

Off unless the server turns it on: `/gamerule dead-heads:mob_heads true`, per world.

- **Player kills only.** A mob that drowns, burns, falls, or is killed by another mob behaves exactly as vanilla, which is how vanilla already gates most loot.
- **The head matches the mob** where vanilla has one (zombie, creeper, piglin, skeleton, wither skeleton), and everything else gets a plain skeleton skull. No custom skins, so nothing is needed client-side.
- **No owner and no lock**, exactly like the item entities they replace.
- **Nothing dropped means no head.**
- **Bosses are excluded.** A unique drop on a decay timer is a bad trade.
- **Experience is untouched.** XP orbs drop and behave normally.
- **They can be bodies.** A server can have the [whole mob](bodies.md#a-mobs-whole-body) lie there in place of its head.
- **They rot.** An unclaimed mob head disappears after a while and its contents are consumed rather than dropped: the ground around it gets a bonemeal growth instead, scaled to how much was inside. Take the kill before it turns, or feed the garden.

Player death heads never rot, and none of this touches them.

## Meat and leather need a blade

A choice for a server, off until an op turns on **Meat and leather need a blade** on the Dead Heads page of the mod menu, or sets `sharp_harvest=true` in `config/dead-heads.properties`. It works with mob heads on or off.

![A skull left on the grass by a cow, and a message saying meat and leather need something sharp](../screenshots/sharp-harvest.jpg)

An animal killed by a player leaves a skull holding its meat and leather. Right-click it with a **sword, an axe or a throwing knife** in your main hand to take them. How you killed it makes no difference.

- **Bare-handed, or with anything else,** you get a message and the meat and leather stay in the skull. It cannot be broken open that way either.
- **Everything else is yours as before.** With mob heads off, wool, feathers, a saddle and the like fall to the ground. With them on, they are in the skull and any hand takes them.
- **Monsters and players are unchanged.** That includes hoglins, which are monsters, pork and all.
- **The skull rots like any mob head,** and feeds the ground with what was in it.
- **Only a player's kill.** An animal that drowns, falls or is killed by another mob drops its things as ever.
- **Turning it off** opens the skulls already standing to any hand.

Data packs can add to what counts as sharp and what has to be cut, with the item tags `dead-heads:sharp` and `dead-heads:cut_from_animals`. Rotten flesh and fish are left out.
