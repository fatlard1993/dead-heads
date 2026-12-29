# Whole bodies and limp falls

Two choices for a server, off until an op turns them on, from the Dead Heads page of the mod menu or in `config/dead-heads.properties`.

## A whole body

With **A dead player leaves** set to their whole body (`death_leaves=body`), somebody who dies lies where they fell, on their back, in their own skin.

![A player's body lying on its back in the grass](../screenshots/body.jpg)

It is a head in everything but looks. [Your head](your-head.md) holds for it word for word: right-click anywhere along it to have your things back in the slots they came from, and for the first few minutes only you can. When the lock runs out, the body turns to a skeleton, as a head turns to a skull. The compass, `/deadheads`, lost-head maps and sending it home by mail all work as they do for a head.

- **On a server without Pandorical** a body is drawn too, with its head sitting upright. With it, the head lies as the rest does.
- **Where there is no room to lie down**, in a one-block hole or on top of a lava pool, a head is left as before. A body needs the block beside it clear, and ground under both.
- **Changing the setting changes the next death.** Heads and bodies already lying there stay as they are, and still open.
- **Mobs leave heads**, never bodies, and only where [mob heads](mob-heads.md) are on.

The head's block is still what holds everything, with the body drawn out from it. The body is not a creature, so nothing can push it, kill it or clear it away with your things in it.

## Falling limp

With **Players fall limp** (`ragdoll=true`), a dying player tumbles the way they were knocked, limbs loose, and settles on the ground, instead of tipping over sideways. **Mobs fall limp** (`mob_ragdoll=true`) is the same for mobs, and its own choice.

![A figure knocked off its feet, limbs loose, on its way to the ground](../screenshots/ragdoll.jpg)

- **With whole bodies on**, the fall ends as the body.
- **With heads**, the body lies a moment and fades, and the head is there.
- **Where nothing is left**, as with `keepInventory`, it only fades.

Your things are in the head from the moment you die, whatever the fall is doing.

It takes Pandorical 15.61 or later, on the server and for whoever is watching. On a server without it, everybody sees the game's own death.
