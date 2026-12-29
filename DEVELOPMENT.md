# Dead Heads - Development Guide

For what the mod is and how it plays, see [README.md](README.md).

## Source Map

| File | What is in it |
|---|---|
| `Main.java` | Entrypoint: config, game rule, commands, events and integrations wired up |
| `DeadHeadManager.java` | Every tracked head: placing, opening, breaking, decay, persistence |
| `DeathCompass.java` | Making a compass, giving it, and taking it back when it is spent |
| `Bodies.java` | Whole bodies: whether one fits, and drawing it to whoever is sent the chunk. The head's block and record hold everything; no entity exists on the server |
| `MobBodies.java` | Which mobs leave a whole body, how each lies, and what it looked like |
| `Falls.java` | Which deaths fall limp, and what the fall ends as |
| `Kept.java` | One item and the slot it came out of |
| `Soulbound.java` | The enchantment, and carrying what wears it across the respawn |
| `DeadReckoning.java` | The potion: which head is next, and getting you there |
| `Footing.java` | Where each player last stood, what counts as ground, and a floor over the void |
| `ReckoningLoot.java` | The potion in structure chests |
| `DeadHeadCommands.java` | `/deadheads tp` and `where`, for ops |
| `DeadHeadsGameRules.java` | The `dead-heads:mob_heads` game rule |
| `DeadHeadsConfig.java` | The properties file, and its page in Pandorical's mod menu |
| `ExtraSlots.java` | Emptying and refilling the slots other mods add |
| `Butchery.java` | Which kills have to be cut up, and what cuts them. What counts as sharp and what has to be cut are the item tags `dead-heads:sharp` and `dead-heads:cut_from_animals` |
| `MobHeads.java` | Which head a mob gets, and what its loot fertilises |
| `LostHeads.java` | Who has been sent after whose head, and how it went; saved with the heads |
| `LostHeadMap.java` | The map a villager draws, and the words for where a head is |
| `SentHome.java` | Heads on their way to their owners: the item that claims one, and what it gives back |
| `PackSorting.java` | The guard in front of the Chest Utils sort |
| `api/DeadHeadsApi.java` | `forgetWithin` and `forgetIn`: a mod that flattens ground (PvP Dimensions' arenas) drops the heads recorded on it, so the save does not grow with heads nobody can reach |
| `integration/BlastGuard.java` | Sparing locked heads through Pandorical's blast hook, where Pandorical is 15.37.0 or newer |
| `integration/CompassSlot.java` | Map++'s compass slot |
| `integration/ChestUtilsSort.java` | Chest Utils' sort |
| `integration/HeadInteraction.java` | Telling a Pandorical client the right-click is ours |
| `integration/LostHeadQuests.java` | The errand itself, on Village Quests |
| `integration/HeadChoice.java` | Keep it or send it home, on Pandorical's dialog |
| `integration/HeadPost.java` | The letter, through Village Mail |
| `integration/PandoricalBodies.java` | The Pandorical half of `Falls` |
| `integration/PandoricalSlots.java` | The Pandorical half of `ExtraSlots` |
| `mixin/ServerPlayerDeathMixin.java` | Taking the inventory, slot indices and all, before vanilla scatters it; putting the soulbound back after |
| `mixin/BodiesWithChunksMixin.java` | Bodies sent and taken back with their chunk |
| `mixin/BodyClickMixin.java` | A click on a body, answered as a click on its head |
| `mixin/DrinkMixin.java` | The last swallow of a potion |
| `mixin/LivingEntityDeathLootMixin.java` | The window around a mob's death loot |
| `mixin/EntityDropCaptureMixin.java` | Swallowing drops inside that window |
| `mixin/ExplosionProtectionMixin.java` | Taking locked heads out of a blast's list, when `BlastGuard` could not register |
| `mixin/HeadKeepsFluidOutMixin.java` | Water and lava flowing around a player's head |

`resources/pvp-dimensions/demo.json` is the demo arena PvP Dimensions offers for this mod: a kit with TNT to die by, and the compass back to the head.

## Installation

Install server-side alongside its declared dependencies (see `fabric.mod.json`). Vanilla clients need nothing. Version targets live in `gradle.properties` (Minecraft, loader, Fabric API) and `fabric.mod.json` (Java).
