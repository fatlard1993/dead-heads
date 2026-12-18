# The death compass

You respawn with a compass aimed at your head. It is an ordinary compass carrying a lodestone target, so there is no new item, no model, and nothing client-side.

**It is pinned to one head, not to your last death.** Vanilla's recovery compass forgets the body you were walking to the moment you die again on the way. This one does not: a second death hands you a second compass and the first still points where it pointed.

**It is spent when its head is gone**: harvested by you, looted by somebody else, broken, blown up, or rotted where it stood. That is the moment it stops pointing at anything worth walking to, and it is the same moment for everyone carrying one. You are told when it happens.

Walking to the place is not enough. Arriving and *not* picking the head up is a thing people do (hands full, wrong tools, coming back with a shulker), and the compass that got you there should still be there for the second trip.

The one exception is a death that left no head at all: you died with nothing on you, or somewhere there was no room for one. That compass points at bare ground nothing will ever harvest, so arriving is the only end it can have.

Being handed your first one earns **Retracing Your Steps**.

## Where the compass lives

It is put somewhere you will look rather than a square in the pack: [Map++](https://github.com/fatlard1993/map-plus-plus)'s compass slot if you have that mod, otherwise your offhand, then the pack, then the floor. An ordinary compass already in the slot is moved down into the pack rather than thrown away.

It is also lifted **out** of that slot when you die, because the slot's store is inventory like any other and a compass buried in the head it points at is no compass at all.
