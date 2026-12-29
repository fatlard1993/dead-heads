# Dead Heads

<a href="https://fatlard1993.github.io/ender-index/mod/github/fatlard1993/dead-heads"><img src="https://fatlard1993.github.io/ender-index/badge.svg" alt="Get it on ender index"></a>

Dying leaves a head where you fell, holding everything you had, and a compass that knows the way back.

![A player's head sitting on the grass at the edge of a lava pool, wearing that player's face, with everything they carried inside it and nothing in the lava](screenshots/dead-head.jpg)

## What this mod does

Vanilla scatters your inventory across the ground and starts a five-minute timer on it. Everything about that is hostile: the pile drifts, half of it is in lava, and the clock runs whether or not you know where you are.

Here your things go **into your head**: a real player head, wearing your face, placed at the spot. Nothing despawns. Nothing scatters. The head sits there until somebody empties it, and for the first few minutes that somebody can only be you.

You also respawn holding a compass pointed at it, because knowing your things are safe is not the same as knowing where they are.

Optionally, mobs do the same: one killed by a player leaves its drops in a head at the spot it fell, and that head rots if nobody claims it.

A server can also have dead players, mobs or both leave their whole body instead of a head, and have them fall limp instead of toppling over. It can also ask for something sharp to get the meat and leather off an animal.

## The few things to know

- **Right-click the head** to get your things back, each into the slot it came from. It empties and disappears.
- **For the first few minutes only you can empty it.** After that it unlocks for anyone, and turns into a skeleton skull.
- **The compass is pinned to one head**, not to your last death, and it is spent when its head is gone.
- **It respects `keepInventory`.** Creative, spectator, or the game rule on, and this mod does nothing at all.

## Learn more

- [Your head](docs/your-head.md): getting your things back into the slots they came from, and whose head it is, the lock, and what breaking one does.
- [The death compass](docs/compass.md): what it points at, when it is spent, and where it is put.
- [Soulbound](docs/soulbound.md): the one enchantment, what it keeps, and where it is found.
- [Dead Reckoning](docs/dead-reckoning.md): the potion, the order of its jumps, where it lands you, and the chests that carry a bottle.
- [Mob heads](docs/mob-heads.md): heads for mobs a player kills, how they rot, and asking for a blade to take meat and leather.
- [Lost heads](docs/lost-heads.md): with Village Quests, a villager's map to a head nobody came back for, and sending it home.
- [Whole bodies and limp falls](docs/bodies.md): a body in place of a head, and deaths that tumble instead of toppling, both for a server to turn on.
- [Details worth knowing](docs/details.md): water, lava, the void, extra slots, unloaded chunks and restarts.
- [Commands](docs/commands.md): `/deadheads tp` and `/deadheads where`, for ops, where they send a player, and the same trip for every player from TP Me Plz's menu.

## For server owners

### Configuration

With Pandorical installed, all nine are on the Dead Heads page of the mod menu, for ops. The file is where they are kept, `config/dead-heads.properties`:

| Key | Default | |
|---|---|---|
| `lock_duration_minutes` | 5 | How long a head stays yours. 0 disables locking |
| `lost_head_days` | 30 | Days a player's head lies unclaimed before a villager may send somebody else to it. 0 and they never do. Needs Village Quests |
| `mob_heads_default` | false | Starting value of the game rule for new worlds |
| `mob_head_decay_seconds` | 600 | How long an unclaimed mob head lasts. 0 keeps them forever |
| `death_leaves` | head | What a dead player leaves: `head`, or `body` for a whole body lying where they fell |
| `mob_leaves` | head | What a mob leaves where it leaves a head: `head`, or `body` for [the whole mob](docs/bodies.md#a-mobs-whole-body) |
| `ragdoll` | false | A dying player falls limp, for players with Pandorical to see |
| `mob_ragdoll` | false | The same for mobs |
| `sharp_harvest` | false | Meat and leather come off an animal only with [something sharp](docs/mob-heads.md#meat-and-leather-need-a-blade) in hand |

The decay timer is wall-clock, so mob heads age while the server is offline.

Mob heads are turned on per world with the game rule, or for new worlds with `mob_heads_default`.

### Pandorical

Dead Heads runs server-side, needs [Fabric API](https://modrinth.com/mod/fabric-api), and works on a vanilla client. [Pandorical](https://github.com/fatlard1993/pandorical) is optional. With it on the server, every Java player needs it to join, and it is used for three things: the settings page above, drawing [limp falls](docs/bodies.md) and a body's own head, and telling the client that a right-click on a player head is the server's to answer. Without that the client predicts a block placement, the server opens the head instead, and the skull flickers in and out with the stack count briefly wrong. The extra inventory slots other mods add are Pandorical's too, so without it there are none to empty.

Dead Reckoning is brewed by an ordinary datapack recipe into an ordinary potion carrying a colour, an effect, a name and a mark, rather than a new entry in the potion registry. To a player the two are the same bottle; the difference is that a registry entry would have to be on every client, and this mod's promise is that a vanilla client needs nothing.

Map++, Chest Utils, Village Quests and Village Mail integrations are likewise optional and guarded: absent, their features simply are not there.

### Works with other mods

Universal Graves, You're in Grave Danger, Forgotten Graves and Gravestones keep a death's drops too, so a death could leave both a grave and a head. Each is listed as a conflict in this mod's manifest, so the loader says so at startup.

### Development

Installing and the map of the source are in [DEVELOPMENT.md](DEVELOPMENT.md).

### License

MIT, see [LICENSE](LICENSE).
