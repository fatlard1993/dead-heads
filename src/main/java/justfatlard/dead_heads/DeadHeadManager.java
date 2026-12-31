package justfatlard.dead_heads;

import net.minecraft.util.Prediction;
import com.mojang.authlib.GameProfile;
import java.io.IOException;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.BiFunction;
import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtAccounter;
import net.minecraft.nbt.NbtIo;
import net.minecraft.nbt.NbtOps;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.RegistryOps;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.tags.FluidTags;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.util.Util;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.ResolvableProfile;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.SkullBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.SkullBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.gamerules.GameRules;
import net.minecraft.world.level.storage.LevelResource;
import net.minecraft.world.phys.BlockHitResult;

public class DeadHeadManager {
	/** Bone meal wanders up to seven blocks over grass, and each block it grows reads the next. */
	private static final int GRASS_REACH = 8;
	private static final Map<DimPos, DeadHeadEntry> entries = new HashMap<>();
	private static int tickCounter = 0;
	private static boolean dirty = false;
	private static long lastSaveTimeMs = 0;
	private static final long SAVE_INTERVAL_MS = 30_000;
	/** Saves written off the server thread, one after another in the order they were made. */
	private static CompletableFuture<Void> writing = CompletableFuture.completedFuture(null);

	record DimPos(String dimension, BlockPos pos) {}

	/** Heads a ship has taken up, by the id she carries for each: what they hold stays here. */
	private static final Map<UUID, Aboard> aboard = new HashMap<>();

	private static final class Aboard {
		final DeadHeadEntry entry;
		/** Which way the head faced as it was taken up, so a body can be turned as she was. */
		final int rotation;
		DimPos at;
		/** Read from the save, and nothing has said yet that the ship really has it. */
		boolean unsure;

		Aboard(DeadHeadEntry entry, DimPos at, int rotation) {
			this.entry = entry;
			this.at = at;
			this.rotation = rotation;
		}
	}

	/** Compasses waiting on a player, held from death until respawn. */
	private static final Map<UUID, List<ItemStack>> pendingCompasses = new ConcurrentHashMap<>();

	/** Players whose next head is nobody's in particular: a potion took them there. */
	private static final Set<UUID> unlockNextDeath = ConcurrentHashMap.newKeySet();

	private record Placed(UUID dead, DimPos head) {}

	/** The head the death going on now has left, for the fall that ends on it. */
	private static Placed lastPlaced;

	/** The head this player's death has just left, or the one under this mob's body, or null; asked once a death. */
	static DimPos takeLastPlaced(LivingEntity dead) {
		Placed placed = lastPlaced;
		lastPlaced = null;
		return placed != null && placed.dead().equals(dead.getUUID()) ? placed.head() : null;
	}

	public static void unlockNextDeath(UUID player) {
		unlockNextDeath.add(player);
	}

	/**
	 * What is waiting on players, for a server that is stopping: a compass held for a respawn
	 * points into this world, and singleplayer opens the next one in the same game.
	 */
	public static void forgetPlayers() {
		pendingCompasses.clear();
		lastPlaced = null;
		unlockNextDeath.clear();
		answered.clear();
	}

	/** Places another mod gives heads a lock time of their own, in minutes. */
	private static final List<BiFunction<ServerLevel, BlockPos, Integer>> LOCK_TIMES = new CopyOnWriteArrayList<>();

	/**
	 * For another mod, by reflection if it likes: heads placed where {@code where} answers are
	 * locked that many minutes instead of the server's, and 0 leaves them anyone's from the start.
	 * The first answer wins; null leaves it to the next, and at the end to the server's.
	 */
	public static void lockTimeAt(BiFunction<ServerLevel, BlockPos, Integer> where) {
		LOCK_TIMES.add(where);
	}

	/** The lock time a place has of its own, or null where it has the server's. */
	private static Long placeLockMs(ServerLevel level, BlockPos pos) {
		for (BiFunction<ServerLevel, BlockPos, Integer> where : LOCK_TIMES) {
			Integer minutes = where.apply(level, pos);
			if (minutes != null) return Math.max(0, minutes) * 60_000L;
		}
		return null;
	}

	/** How long a head here stays its owner's: 0, and it never is. */
	private static long lockDurationMs(Level level, BlockPos pos) {
		Long own = level instanceof ServerLevel serverLevel ? placeLockMs(serverLevel, pos) : null;
		return own != null ? own : DeadHeadsConfig.getLockDurationMs();
	}

	/**
	 * A death this mod is staying out of: creative, spectator, the game rule keeping everything,
	 * or a pack on loan (see {@link Lent}). Nothing is placed, but the death still happened, so the potion's tour starts
	 * over and a promise to unlock the head there was never going to be is dropped rather than
	 * kept for whichever head comes next.
	 */
	public static void deathWithoutHead(ServerPlayer player) {
		lastPlaced = null;
		DeadReckoning.forget(player.getUUID());
		unlockNextDeath.remove(player.getUUID());
	}

	private static GlobalPos globalPos(DimPos key) {
		return GlobalPos.of(ResourceKey.create(Registries.DIMENSION, Identifier.parse(key.dimension())), key.pos());
	}

	/** This player's own heads, newest death first. */
	public static List<GlobalPos> headsOf(UUID player) {
		List<Map.Entry<DimPos, DeadHeadEntry>> own = new ArrayList<>();
		for (Map.Entry<DimPos, DeadHeadEntry> entry : entries.entrySet()) {
			if (player.equals(entry.getValue().ownerUuid)) own.add(entry);
		}
		own.sort(Comparator.comparingLong((Map.Entry<DimPos, DeadHeadEntry> entry) -> entry.getValue().deathTimeMs).reversed());
		List<GlobalPos> heads = new ArrayList<>(own.size());
		for (Map.Entry<DimPos, DeadHeadEntry> entry : own) heads.add(globalPos(entry.getKey()));
		for (Aboard one : aboard.values()) if (player.equals(one.entry.ownerUuid)) heads.add(globalPos(one.at));
		return heads;
	}

	/** Every head this player could open that is not theirs: unlocked player heads and mob heads alike. */
	public static List<GlobalPos> openHeads(UUID player) {
		List<GlobalPos> heads = new ArrayList<>();
		for (Map.Entry<DimPos, DeadHeadEntry> entry : entries.entrySet()) {
			DeadHeadEntry head = entry.getValue();
			if (head.unlocked && !player.equals(head.ownerUuid)) heads.add(globalPos(entry.getKey()));
		}
		return heads;
	}

	/**
	 * Keep a compass through the death that would otherwise take it. Anything put in a dead
	 * player's inventory goes down with them, so it waits here until they are standing again.
	 */
	private static void hold(ServerPlayer player, ItemStack compass) {
		pendingCompasses.computeIfAbsent(player.getUUID(), uuid -> new ArrayList<>()).add(compass);
	}

	/** Hand over the compasses this player died holding, plus the one for the head they left. */
	public static void onRespawn(ServerPlayer player) {
		List<ItemStack> pending = pendingCompasses.remove(player.getUUID());
		if (pending == null) {
			DeathCompass.trace(player, "respawned with none waiting");
			return;
		}

		for (ItemStack compass : pending) DeathCompass.give(player, compass);
	}

	/** A player's head nobody has emptied for a long time. */
	public record Unclaimed(GlobalPos head, String ownerName, long deathTimeMs) {}

	/** Nearer than this and the village would have seen to it; further is no errand on foot. */
	private static final int NEAREST_LOST = 48;
	private static final int FURTHEST_LOST = 1500;
	/** Kinds of thing in a head before it is worth sending anybody. Kinds, as a pack of dirt is easily died with. */
	private static final int WORTH_THE_WALK = 5;

	/** Heads of players other than this one, unclaimed this many days, in walking distance: nearest first. None at 0 days. */
	public static List<Unclaimed> unclaimedNear(ServerLevel level, BlockPos from, UUID asker, int days) {
		if (days <= 0) return List.of();
		String dimension = level.dimension().identifier().toString();
		List<Unclaimed> found = new ArrayList<>();
		entries.forEach((key, head) -> {
			if (head.mobHead || head.ownerUuid == null || head.ownerUuid.equals(asker) || !key.dimension().equals(dimension)) return;
			if (daysSince(head.deathTimeMs) < days) return;
			double distance = Math.sqrt(flatDistSqr(from, key.pos()));
			if (distance < NEAREST_LOST || distance > FURTHEST_LOST) return;
			if (head.items.stream().map(kept -> kept.stack().getItem()).distinct().count() < WORTH_THE_WALK) return;
			found.add(new Unclaimed(globalPos(key), head.ownerName, head.deathTimeMs));
		});
		found.sort(Comparator.comparingDouble(head -> flatDistSqr(from, head.head().pos())));
		return found;
	}

	private static double flatDistSqr(BlockPos one, BlockPos other) {
		double dx = one.getX() - other.getX();
		double dz = one.getZ() - other.getZ();
		return dx * dx + dz * dz;
	}

	public static long daysSince(long timeMs) {
		return (System.currentTimeMillis() - timeMs) / (24L * 60 * 60 * 1000);
	}

	/** Whether that death's own head is still there, and not another's that has since taken its place. */
	public static boolean isStanding(GlobalPos head, long deathTimeMs) {
		GlobalPos now = whereNow(head);
		if (now == null) return false;
		DeadHeadEntry entry = entries.get(keyFor(now));
		// None there: it is at sea, and was found by where it was taken up.
		return entry == null || entry.deathTimeMs == deathTimeMs;
	}

	public static void markDirty() {
		dirty = true;
	}

	private static DimPos keyFor(GlobalPos head) {
		return new DimPos(head.dimension().identifier().toString(), head.pos());
	}

	private static DimPos keyFor(Level world, BlockPos pos) {
		return new DimPos(world.dimension().identifier().toString(), pos);
	}

	/**
	 * Whether a player's head stands here, locked or not: what water and the dragon pass around
	 * (HeadKeepsFluidOutMixin, DragonSparesHeadsMixin). Either would take it within a second of
	 * the death that placed it, spilling what it holds - into the void, where the dragon is. Not a
	 * mob head, which at a farm would dam the stream that carries the drops.
	 */
	public static boolean isPlayerHead(Level world, BlockPos pos) {
		DeadHeadEntry entry = entries.get(keyFor(world, pos));
		return entry != null && !entry.mobHead;
	}

	/**
	 * Whether the head here is one nothing is allowed to break yet.
	 *
	 * <p>A locked head is the owner's alone for the lock's duration, and that promise is worth
	 * nothing if a creeper can undo it. Explosions are the case that matters: a blast calculates
	 * which blocks it will clear, <em>then</em> kills whoever is standing there, and only then
	 * clears them - so a head placed by that death lands in a list drawn up before it existed and
	 * is removed by the same explosion, a few milliseconds after being placed. The contents go on
	 * the floor and despawn while their owner is still on the respawn screen.
	 *
	 * <p>Mob heads are not covered: they have no owner, no lock, and rot by design.
	 */
	public static boolean isProtected(Level world, BlockPos pos) {
		DeadHeadEntry entry = entries.get(keyFor(world, pos));
		return entry != null && !entry.mobHead && !entry.unlocked;
	}

	/**
	 * Whether a head is still standing here.
	 *
	 * <p>Answered from the record rather than from the world, deliberately: a head in an unloaded
	 * chunk is still a head, and asking the world would either force the chunk or report the head
	 * missing because nobody is nearby. A compass should not expire because its owner walked
	 * away.
	 */
	public static boolean hasHead(GlobalPos target) {
		return whereNow(target) != null;
	}

	/** Where the head that stood here is now: here, or wherever a ship has taken it since. Null if it is gone. */
	static GlobalPos whereNow(GlobalPos head) {
		DimPos key = keyFor(head);
		return entries.containsKey(key) ? head : carried(key);
	}

	/** Where the head a ship took from here is now, whoever's stands here since. Null if it is gone. */
	static GlobalPos whereCarried(GlobalPos mooring) {
		DimPos key = keyFor(mooring);
		GlobalPos now = carried(key);
		return now == null && entries.containsKey(key) ? mooring : now;
	}

	private static GlobalPos carried(DimPos from) {
		for (Aboard one : aboard.values()) if (one.entry.left.contains(from)) return globalPos(one.at);
		for (Map.Entry<DimPos, DeadHeadEntry> one : entries.entrySet()) if (one.getValue().left.contains(from)) return globalPos(one.getKey());
		return null;
	}

	/** Whether a head stands here, rather than sailing past. */
	static boolean stands(GlobalPos at) {
		return entries.containsKey(keyFor(at));
	}

	/** Whether this very head still stands here. */
	static boolean stillStands(DimPos key, DeadHeadEntry entry) {
		return entries.get(key) == entry;
	}

	static class DeadHeadEntry {
		/** Null for mob heads: they belong to nobody, exactly like the item entities they replace. */
		final UUID ownerUuid;
		final String ownerName;
		final List<Kept> items;
		final long deathTimeMs;
		final boolean mobHead;
		boolean unlocked;
		/** An animal whose meat and leather want something sharp, by the setting on the day it died. */
		boolean toCutUp;
		/** Everywhere a ship has taken it up from: what a compass made or left since may still point at. */
		final Set<DimPos> left = new java.util.LinkedHashSet<>();
		/** How the body drawn from this head lies, or null for a head alone. */
		Bodies.Shape lying;

		DeadHeadEntry(UUID ownerUuid, String ownerName, List<Kept> items, long deathTimeMs, boolean mobHead, boolean unlocked) {
			this.ownerUuid = ownerUuid;
			this.ownerName = ownerName;
			this.items = items;
			this.deathTimeMs = deathTimeMs;
			this.mobHead = mobHead;
			this.unlocked = unlocked;
		}

		boolean isOwner(Player player) {
			return ownerUuid != null && ownerUuid.equals(player.getUUID());
		}
	}

	/**
	 * @param items     everything the player died with, bound for the head
	 * @param compasses our own compasses, taken off the body rather than stored in it: a pointer
	 *                  buried with the thing it points at is no pointer at all
	 */
	public static void handleDeath(ServerPlayer player, List<Kept> items, List<ItemStack> compasses) {
		lastPlaced = null;
		for (ItemStack compass : compasses) hold(player, compass);
		DeadReckoning.forget(player.getUUID());
		boolean unlocked = unlockNextDeath.remove(player.getUUID());

		ServerLevel level = player.level();
		BlockPos deathPos = player.blockPosition();
		ServerLevel fellFrom = null;
		if (deathPos.getY() < level.getMinY()) {
			GlobalPos ground = Footing.lastGround(player.getUUID());
			ServerLevel there = ground == null ? null : level.getServer().getLevel(ground.dimension());
			if (there != null) {
				fellFrom = there;
				level = there;
				deathPos = ground.pos();
			}
		}

		// A head is the better thing for the compass to point at, but a death always has a
		// place. The two deaths that produced no compass at all were the two where no head was
		// placed: dying empty-handed, and dying somewhere a head will not fit. Neither is a
		// moment to withhold the one item that says where you were.
		BlockPos headPos = items.isEmpty() ? null : findHeadPosition(level, deathPos, false);

		if (!items.isEmpty() && headPos == null) {
			dropItems(level, deathPos, items);
			player.sendSystemMessage(Component.literal("No room for your head here, your items dropped on the ground"));
		}

		// No head to point at, so point at the place instead, and stop here: everything below
		// builds the head and the entry that tracks it.
		if (headPos == null) {
			hold(player, DeathCompass.forPlace(level.dimension(), deathPos));
			DeathCompass.trace(player, "died with no head placed, held one for " + deathPos.toShortString());
			return;
		}

		Footing.floorUnder(level, headPos);
		Bodies.Lying lying = DeadHeadsConfig.wholeBody() ? Bodies.lying(player, level, headPos) : null;
		int rotation = lying != null ? Bodies.skullRotation(lying.feet())
			: Mth.floor((player.getYRot() * 16.0F / 360.0F) + 0.5F) & 15;
		if (lockDurationMs(level, headPos) <= 0) unlocked = true;
		// A head that starts unlocked starts as what an unlocked head turns into.
		Block headBlock = unlocked ? Blocks.SKELETON_SKULL : Blocks.PLAYER_HEAD;
		BlockState headState = headBlock.defaultBlockState().setValue(SkullBlock.ROTATION, rotation);
		level.setBlock(headPos, headState, Block.UPDATE_ALL);

		if (!unlocked && level.getBlockEntity(headPos) instanceof SkullBlockEntity skull) {
			ItemStack profileStack = new ItemStack(Items.PLAYER_HEAD);
			profileStack.set(DataComponents.PROFILE, ResolvableProfile.createResolved(player.getGameProfile()));
			skull.applyComponentsFromItemStack(profileStack);
			skull.setChanged();
		}

		hold(player, DeathCompass.forHead(level.dimension(), headPos));
		DeathCompass.trace(player, "died, head placed and compass held for " + headPos.toShortString());

		DimPos key = keyFor(level, headPos);
		DeadHeadEntry entry = new DeadHeadEntry(
			player.getUUID(),
			player.getGameProfile().name(),
			items,
			System.currentTimeMillis(),
			false,
			unlocked
		);
		entry.lying = lying;
		entries.put(key, entry);
		Bodies.show(key, entry);
		lastPlaced = new Placed(player.getUUID(), key);
		dirty = true;

		String at = headPos.getX() + ", " + headPos.getY() + ", " + headPos.getZ();
		if (fellFrom != null && fellFrom != player.level()) at += " in " + worldName(fellFrom.dimension());
		player.sendSystemMessage(Component.literal(
			(fellFrom != null ? "You fell out of the world. Your items are stored in your head where you last stood, at "
				: "Your items are stored in your head at ") + at
				+ (unlocked ? ", and it is already anyone's" : "")
		));
	}

	/**
	 * A player-killed mob's drops, placed as a head at the death spot instead of
	 * scattered. Unlike a player head this one is unowned and never locked (mob
	 * loot is free for all in vanilla too) and it rots on a timer, which is what
	 * keeps a mob farm from carpeting the world in skulls.
	 *
	 * @return false where there is nowhere to put the head, and the drops are the
	 *         caller's to let fall: better plain vanilla than swallowed loot
	 */
	static boolean handleMobDeath(LivingEntity mob, List<ItemStack> drops, boolean toCutUp) {
		// A mob was not wearing its loot in any particular slot.
		List<Kept> items = new ArrayList<>(drops.size());
		for (ItemStack stack : drops) items.add(Kept.loose(stack));
		if (!(mob.level() instanceof ServerLevel level)) return false;

		BlockPos deathPos = mob.blockPosition();
		// Below the world there is nothing to put a head on, and nobody should go to fetch it
		BlockPos headPos = deathPos.getY() < level.getMinY() ? null : findHeadPosition(level, deathPos, true);

		if (headPos == null) return false;

		Bodies.Shape lying = DeadHeadsConfig.mobWholeBody() ? MobBodies.lying(mob, level, headPos) : null;
		int rotation = lying != null ? Bodies.skullRotation(lying.feet()) : Mth.floor((mob.getYRot() * 16.0F / 360.0F) + 0.5F) & 15;
		BlockState headState = MobHeads.headBlockFor(mob.getType())
			.defaultBlockState()
			.setValue(SkullBlock.ROTATION, rotation);
		level.setBlock(headPos, headState, Block.UPDATE_ALL);

		DeadHeadEntry entry = new DeadHeadEntry(
			null,
			mob.getName().getString(),
			items,
			System.currentTimeMillis(),
			true,
			true
		);
		entry.toCutUp = toCutUp;
		entry.lying = lying;
		DimPos key = keyFor(level, headPos);
		entries.put(key, entry);
		Bodies.showMob(key, entry);
		lastPlaced = lying == null ? null : new Placed(mob.getUUID(), key);
		dirty = true;
		return true;
	}

	/**
	 * Armour goes back on, not in.
	 *
	 * <p>Everything left the body as one flat list, so which piece was worn is not recorded - but
	 * a helmet is a helmet, and an empty head slot on somebody who just walked back to their own
	 * corpse is where it came from. Walking home and then re-dressing out of the pack is a chore
	 * the death already charged for.
	 *
	 * <p>Only into an empty slot: anything they are wearing now they put on after dying, and
	 * swapping it for the older piece is not a favour. Slot type rather than an armour tag, so a
	 * carved pumpkin or a skull goes back to the head it was on.
	 *
	 * @return false where the pack is full, with what would not fit left in the stack
	 */
	private static boolean handBack(ServerPlayer player, ItemStack stack) {
		EquipmentSlot slot = player.getEquipmentSlotForItem(stack);

		if (slot.getType() == EquipmentSlot.Type.HUMANOID_ARMOR && player.getItemBySlot(slot).isEmpty()) {
			player.setItemSlot(slot, stack);
			return true;
		}

		return player.getInventory().add(stack);
	}

	/**
	 * Give a player their own kit back the way they were wearing it.
	 *
	 * <p>Only ever into a slot that is empty. Somebody who died naked, ran back in borrowed
	 * armour and picked up their head should not have the borrowed set silently swapped out from
	 * under them - so anything whose place is taken simply goes into the pack, which is what
	 * every death before this one did with everything.
	 *
	 * <p>Armour is put on by writing the slot rather than by equipping it, because at this point
	 * it is not a thing being put on: it is the thing that was already on, coming back.
	 *
	 * @return what there was no room for
	 */
	private static List<Kept> restore(ServerPlayer player, List<Kept> items) {
		var inventory = player.getInventory();
		List<Kept> homeless = new ArrayList<>();

		for (Kept kept : items) {
			if (kept.stack().isEmpty()) continue;
			ItemStack stack = kept.stack().copy();

			if (kept.isVanillaSlot() && kept.slot() < inventory.getContainerSize()
					&& inventory.getItem(kept.slot()).isEmpty()) {
				inventory.setItem(kept.slot(), stack);
				continue;
			}

			if (kept.isExtraSlot() && ExtraSlots.putBack(player, kept.namespace(), kept.slot(), stack)) {
				continue;
			}

			homeless.add(new Kept(stack, "", Kept.NOWHERE));
		}

		// After the placed ones, so that a stack with a home does not lose it to something that
		// had none arriving first.
		homeless.removeIf(kept -> handBack(player, kept.stack()));

		inventory.setChanged();

		// And now that everything is back, tidy what could not go home. Only for the owner, and
		// only ever their own head: sorting somebody's pack because they looted a stranger's
		// skull would be a rummage they did not ask for.
		PackSorting.sort(player);
		return homeless;
	}

	/**
	 * A head's things into a pack: back where they were for its owner, and in as they come for anybody
	 * else.
	 *
	 * @return what there was no room for
	 */
	static List<Kept> giveBack(ServerPlayer player, List<Kept> items, boolean owner) {
		if (owner) return restore(player, items);
		List<Kept> left = new ArrayList<>();
		for (Kept kept : items) {
			if (kept.stack().isEmpty()) continue;
			ItemStack stack = kept.stack().copy();
			if (!handBack(player, stack)) left.add(new Kept(stack, kept.namespace(), kept.slot()));
		}
		return left;
	}

	private static void dropItems(ServerLevel level, BlockPos pos, List<Kept> items) {
		for (Kept kept : items) {
			if (!kept.stack().isEmpty()) Block.popResource(level, pos, kept.stack().copy());
		}
	}

	/** The items alone, for the things that only care what is in a head and not where it was. */
	private static List<ItemStack> stacksOf(List<Kept> items) {
		List<ItemStack> stacks = new ArrayList<>(items.size());
		for (Kept kept : items) stacks.add(kept.stack());
		return stacks;
	}

	public static InteractionResult onUseBlock(Player player, Level world, InteractionHand hand, BlockHitResult hitResult) {
		if (world.isClientSide() || hand != InteractionHand.MAIN_HAND) return InteractionResult.PASS;

		BlockPos pos = hitResult.getBlockPos();
		DimPos key = keyFor(world, pos);
		DeadHeadEntry entry = entries.get(key);
		if (entry == null) return InteractionResult.PASS;

		boolean isOwner = entry.isOwner(player);
		boolean sentForIt = LostHeads.isSeeking((ServerPlayer) player, globalPos(key), entry.deathTimeMs);

		if (!entry.unlocked && !isOwner && !sentForIt) {
			long remainingMs = lockDurationMs(world, pos) - (System.currentTimeMillis() - entry.deathTimeMs);
			long remainingSec = Math.max(1, remainingMs / 1000);
			String timeStr = remainingSec >= 60
				? (remainingSec / 60) + "m " + (remainingSec % 60) + "s"
				: remainingSec + "s";
			player.sendSystemMessage(Component.literal(
				"This head belongs to " + entry.ownerName + ". Unlocks in " + timeStr
			));
			return InteractionResult.FAIL;
		}

		ServerPlayer serverPlayer = (ServerPlayer) player;

		// Not into a pack on loan, where it would be lost when the loan ends: see Lent.
		Component lent = Lent.why(serverPlayer);
		if (lent != null) {
			player.sendSystemMessage(Component.empty().append("You can't take a head's things while ").append(lent)
				.append(": they would be lost with what you are carrying when you hand it back"));
			return InteractionResult.FAIL;
		}

		if (sentForIt && LostHeads.ask(serverPlayer, globalPos(key), entry)) return InteractionResult.SUCCESS;

		if (entry.mobHead) answered.put(player.getUUID(), serverPlayer.level().getServer().getTickCount());
		if (entry.toCutUp && Butchery.outOfReach(player, entry.items)) return takeUncut(serverPlayer, entry);

		empty(serverPlayer, key, entry);
		return InteractionResult.SUCCESS;
	}

	/** What comes off an animal without a blade, leaving the meat and leather in its head. */
	private static InteractionResult takeUncut(ServerPlayer player, DeadHeadEntry entry) {
		List<Kept> loose = entry.items.stream().filter(kept -> !Butchery.isCut(kept.stack())).toList();
		Butchery.explain(player);
		if (loose.isEmpty()) return InteractionResult.FAIL;

		entry.items.removeAll(loose);
		dirty = true;
		for (Kept left : giveBack(player, loose, false)) player.drop(left.stack(), false, Prediction.SERVER_ONLY);
		return InteractionResult.SUCCESS;
	}

	/** The server tick each player last clicked a mob's head. */
	private static final Map<UUID, Integer> answered = new HashMap<>();

	/**
	 * A client takes a skull for a block with no answer of its own, and goes on to use what is in hand:
	 * the knife that cut up a kill would be thrown by the same click.
	 */
	public static InteractionResult onUseItem(Player player, Level world, InteractionHand hand) {
		if (!(player instanceof ServerPlayer serverPlayer) || hand != InteractionHand.MAIN_HAND) return InteractionResult.PASS;
		Integer at = answered.remove(player.getUUID());
		if (at == null || serverPlayer.level().getServer().getTickCount() - at > 1) return InteractionResult.PASS;
		serverPlayer.containerMenu.sendAllDataToRemote();
		return InteractionResult.FAIL;
	}

	/** Everything in a head to the player emptying it, and the head gone. */
	private static void empty(ServerPlayer serverPlayer, DimPos key, DeadHeadEntry entry) {
		boolean isOwner = entry.isOwner(serverPlayer);
		LostHeads.found(serverPlayer, globalPos(key), entry.deathTimeMs, LostHeads.Ending.KEPT);
		for (Kept left : giveBack(serverPlayer, entry.items, isOwner)) {
			serverPlayer.drop(left.stack(), false, Prediction.SERVER_ONLY);
		}

		// The consolation trophy is a player-head thing: a mob head has no owner
		// to bear, and handing out a skull per looted mob would be a free supply
		if (!isOwner && !entry.mobHead) {
			ItemStack headItem = new ItemStack(Items.PLAYER_HEAD);
			headItem.set(DataComponents.PROFILE, ResolvableProfile.createResolved(
				new GameProfile(entry.ownerUuid, entry.ownerName)
			));
			if (!serverPlayer.getInventory().add(headItem)) {
				serverPlayer.drop(headItem, false, Prediction.SERVER_ONLY);
			}
		}

		remove(serverPlayer, key);
	}

	private static void remove(ServerPlayer serverPlayer, DimPos key) {
		serverPlayer.level().removeBlock(key.pos(), false);
		entries.remove(key);
		Bodies.gone(key);
		dirty = true;

		// The head is gone, so the compass that pointed at it is spent. Only this player's, and
		// only now: everybody else's goes on the next sweep, which is the same rule reaching
		// them a second later.
		DeathCompass.settle(serverPlayer);
	}

	/** How far from a head an answer about it still counts: the screen may have been open a while. */
	private static final double REACH = 8;

	/** The head an answer is about, or null, and the player told, where it can no longer be acted on. */
	private static DeadHeadEntry answerable(ServerPlayer player, GlobalPos head, long deathTimeMs) {
		DeadHeadEntry entry = isStanding(head, deathTimeMs) ? entries.get(keyFor(head)) : null;
		if (entry == null) {
			player.sendSystemMessage(Component.literal("The head is gone"));
			return null;
		}
		if (!player.isAlive() || !player.level().dimension().equals(head.dimension())
				|| !head.pos().closerToCenterThan(player.position(), REACH)) {
			player.sendSystemMessage(Component.literal("You are too far from the head"));
			return null;
		}
		if (Lent.why(player) != null) {
			player.sendSystemMessage(Component.literal("The head is as you found it"));
			return null;
		}
		return entry;
	}

	/** Chosen at a lost head: what is in it is the finder's. */
	public static void keep(ServerPlayer player, GlobalPos head, long deathTimeMs) {
		DeadHeadEntry entry = answerable(player, head, deathTimeMs);
		if (entry != null) empty(player, keyFor(head), entry);
	}

	/**
	 * Chosen at a lost head: all of it by post to its owner, passing through nobody's pack.
	 *
	 * <p>The letter goes first and this record is written straight after it. A crash between the two
	 * leaves a claim to nothing with the head still standing, and never things with no claim to them.
	 */
	public static void sendHome(ServerPlayer player, GlobalPos head, long deathTimeMs) {
		DeadHeadEntry entry = answerable(player, head, deathTimeMs);
		if (entry == null) return;

		MinecraftServer server = player.level().getServer();
		ItemStack claim = SentHome.pack(entry);
		try {
			justfatlard.dead_heads.integration.HeadPost.send(server, entry.ownerUuid, player.getGameProfile().name(),
				daysSince(deathTimeMs), claim);
		} catch (RuntimeException | LinkageError e) {
			SentHome.unpack(claim);
			Main.LOGGER.error("[{}] Could not send a head home, so it stays where it is", Main.MOD_ID, e);
			player.sendSystemMessage(Component.literal("The post would not take it. The head is as you found it"));
			return;
		}

		LostHeads.found(player, head, deathTimeMs, LostHeads.Ending.SENT);
		remove(player, keyFor(head));
		save(server);
	}

	public static boolean onBlockBreakBefore(Level world, Player player, BlockPos pos, BlockState state, BlockEntity entity) {
		if (world.isClientSide()) return true;

		DeadHeadEntry entry = entries.get(keyFor(world, pos));
		if (entry == null) return true;

		if (!entry.unlocked && !entry.isOwner(player)) {
			player.sendSystemMessage(Component.literal("This head belongs to " + entry.ownerName));
			return false;
		}

		if (entry.toCutUp && !player.hasInfiniteMaterials() && Butchery.outOfReach(player, entry.items)) {
			Butchery.explain(player);
			return false;
		}

		return true;
	}

	public static void onBlockBreakAfter(Level world, Player player, BlockPos pos, BlockState state, BlockEntity entity) {
		if (world.isClientSide()) return;

		DeadHeadEntry entry = entries.remove(keyFor(world, pos));
		if (entry == null) return;
		Bodies.gone(keyFor(world, pos));
		if (player instanceof ServerPlayer finder) {
			LostHeads.found(finder, GlobalPos.of(world.dimension(), pos), entry.deathTimeMs, LostHeads.Ending.KEPT);
		}

		dropItems((ServerLevel) world, pos, entry.items);
		dirty = true;

		// Broken rather than harvested, but the head is just as gone.
		if (player instanceof ServerPlayer serverBreaker) {
			DeathCompass.settle(serverBreaker);
		}
	}

	public static void tick(MinecraftServer server) {
		if (++tickCounter < 20) return;
		tickCounter = 0;

		// Once a second. A head can stop existing without the player who holds its compass being
		// anywhere near it - somebody else harvested it, or it rotted - so the compass cannot
		// wait for them to do something before it notices.
		for (ServerPlayer player : server.getPlayerList().getPlayers()) {
			DeathCompass.settle(player);
		}

		ashoreAfterAll(server);

		long now = System.currentTimeMillis();
		long decayDuration = DeadHeadsConfig.getMobHeadDecayMs();

		Iterator<Map.Entry<DimPos, DeadHeadEntry>> iter = entries.entrySet().iterator();
		while (iter.hasNext()) {
			Map.Entry<DimPos, DeadHeadEntry> mapEntry = iter.next();
			DimPos dimPos = mapEntry.getKey();
			DeadHeadEntry entry = mapEntry.getValue();

			ResourceKey<Level> dimKey = ResourceKey.create(Registries.DIMENSION, Identifier.parse(dimPos.dimension()));
			ServerLevel level = server.getLevel(dimKey);
			if (level == null) continue;

			// A head in land not here waits its turn: with mob heads there can be a lot of these. What
			// lies about it too, which unlocking it reads, or a mob's feeding the grass as it rots.
			if (!Land.around(level, dimPos.pos(), entry.mobHead ? GRASS_REACH : 1)) continue;

			BlockState state = level.getBlockState(dimPos.pos());
			boolean isSkull = state.getBlock() instanceof SkullBlock;

			if (!isSkull) {
				dropItems(level, dimPos.pos(), entry.items);
				iter.remove();
				Bodies.gone(dimPos);
				dirty = true;
				continue;
			}

			// A mob head rots: the loot is consumed and the ground gets it
			// instead. Take the kill before it turns, or feed the garden.
			if (entry.mobHead) {
				if (decayDuration > 0 && (now - entry.deathTimeMs) >= decayDuration) {
					int charges = MobHeads.fertilityCharges(stacksOf(entry.items));
					level.removeBlock(dimPos.pos(), false);
					MobHeads.fertilize(level, dimPos.pos(), charges);
					iter.remove();
					Bodies.gone(dimPos);
					dirty = true;
				}
				continue;
			}

			long lockDuration = lockDurationMs(level, dimPos.pos());
			if (!entry.unlocked && (now - entry.deathTimeMs) >= lockDuration) {
				entry.unlocked = true;
				int rotation = state.getValue(SkullBlock.ROTATION);
				level.setBlock(dimPos.pos(), Blocks.SKELETON_SKULL.defaultBlockState().setValue(SkullBlock.ROTATION, rotation), Block.UPDATE_ALL);
				Bodies.show(dimPos, entry);
				dirty = true;

				ServerPlayer owner = server.getPlayerList().getPlayer(entry.ownerUuid);
				if (owner != null) {
					owner.sendSystemMessage(Component.literal(
						"Your death head at " + dimPos.pos().getX() + ", " + dimPos.pos().getY() + ", " + dimPos.pos().getZ() + " is now unlocked"
					));
				}
			}
		}

		if (dirty) {
			long now2 = System.currentTimeMillis();
			if (now2 - lastSaveTimeMs >= SAVE_INTERVAL_MS) {
				save(server);
				dirty = false;
				lastSaveTimeMs = now2;
			}
		}
	}

	/**
	 * A crash can keep this mod's word that a head sailed and lose the world's, leaving the head
	 * standing where it was with nothing in it. Looked at once for each head read back as aboard,
	 * when the ground it was taken up from is there to look at.
	 */
	private static void ashoreAfterAll(MinecraftServer server) {
		aboard.entrySet().removeIf(one -> {
			Aboard head = one.getValue();
			if (!head.unsure || head.entry.left.isEmpty()) return false;
			DimPos last = null;
			for (DimPos from : head.entry.left) last = from;
			ServerLevel level = server.getLevel(globalPos(last).dimension());
			if (level == null || !Land.here(level, last.pos())) return false;
			head.unsure = false;
			if (entries.containsKey(last) || !(level.getBlockState(last.pos()).getBlock() instanceof SkullBlock)) return false;
			head.entry.left.remove(last);
			entries.put(last, head.entry);
			Bodies.show(last, head.entry);
			dirty = true;
			return true;
		});
	}

	/** Take up the head standing here, holding on to what is in it: the id to set it down by, or null if none is ours. */
	static UUID takeUp(ServerLevel level, BlockPos pos) {
		DimPos key = keyFor(level, pos);
		DeadHeadEntry entry = entries.remove(key);
		if (entry == null) return null;
		Bodies.gone(key);
		entry.left.remove(key);
		entry.left.add(key);
		UUID id = UUID.randomUUID();
		aboard.put(id, new Aboard(entry, key, rotationAt(level, pos)));
		dirty = true;
		return id;
	}

	static void setDown(ServerLevel level, BlockPos pos, UUID id) {
		Aboard head = aboard.remove(id);
		if (head == null) return;
		DimPos key = keyFor(level, pos);
		DeadHeadEntry entry = head.entry;
		entry.left.remove(key);
		if (entry.lying != null) {
			int quarters = Math.floorMod(Math.round((rotationAt(level, pos) - head.rotation) / 4.0F), 4);
			net.minecraft.core.Direction feet = entry.lying.feet();
			for (int turn = 0; turn < quarters; turn++) feet = feet.getClockWise();
			entry.lying = entry.lying.turnedTo(feet);
		}
		entries.put(key, entry);
		Bodies.show(key, entry);
		dirty = true;
	}

	static void carriedTo(ServerLevel level, BlockPos pos, UUID id) {
		Aboard head = aboard.get(id);
		if (head == null) return;
		head.unsure = false;
		head.at = keyFor(level, pos);
	}

	/** No room for the head where she has docked: what it holds is dropped there. */
	static void spill(ServerLevel level, BlockPos pos, UUID id) {
		Aboard head = aboard.remove(id);
		if (head == null) return;
		dropItems(level, pos, head.entry.items);
		dirty = true;
	}

	private static int rotationAt(ServerLevel level, BlockPos pos) {
		BlockState state = level.getBlockState(pos);
		return state.hasProperty(SkullBlock.ROTATION) ? state.getValue(SkullBlock.ROTATION) : 0;
	}

	public static void onServerStarted(MinecraftServer server) {
		Bodies.begin(server);
		load(server);
	}

	public static void onServerStopping(MinecraftServer server) {
		if (dirty) {
			save(server);
			dirty = false;
		}
		writing.join();
		entries.clear();
		aboard.clear();
		Bodies.clear();
		SentHome.clear();
		LostHeads.clear();
	}

	private static Path getDataPath(MinecraftServer server) {
		return server.getWorldPath(LevelResource.ROOT).resolve("data").resolve("dead-heads.dat");
	}

	private static void load(MinecraftServer server) {
		Path path = getDataPath(server);
		if (!Files.exists(path)) return;

		RegistryOps<Tag> ops = server.registryAccess().createSerializationContext(NbtOps.INSTANCE);

		try {
			// Unlimited, because this is a file we wrote. The default quota is two megabytes and
			// exists to bound NBT arriving over a network from somebody else; a death head keeps
			// a whole inventory, so a server with a few hundred deaths on it writes a save it then
			// refuses to read - and refuses at startup, which takes the server down with it.
			CompoundTag root = NbtIo.readCompressed(path, NbtAccounter.unlimitedHeap());
			ListTag list = root.getListOrEmpty("entries");

			entries.clear();
			for (int i = 0; i < list.size(); i++) {
				if (!(list.get(i) instanceof CompoundTag tag)) continue;
				DimPos key = readPlace(tag);
				DeadHeadEntry entry = readEntry(tag, ops);
				entries.put(key, entry);
				Bodies.show(key, entry);
			}
			aboard.clear();
			ListTag sailing = root.getListOrEmpty("aboard");
			for (int i = 0; i < sailing.size(); i++) {
				if (!(sailing.get(i) instanceof CompoundTag tag)) continue;
				UUID id = tag.read("aboardAs", net.minecraft.core.UUIDUtil.CODEC).orElse(null);
				if (id == null) continue;
				Aboard head = new Aboard(readEntry(tag, ops), readPlace(tag), tag.getIntOr("facing", 0));
				head.unsure = true;
				aboard.put(id, head);
			}

			SentHome.read(root.getListOrEmpty("sentHome"), ops);
			LostHeads.read(root.getListOrEmpty("searches"));

			Main.LOGGER.info("[{}] Loaded {} death heads", Main.MOD_ID, entries.size());
		} catch (IOException e) {
			Main.LOGGER.error("[{}] Failed to load death head data: {}", Main.MOD_ID, e.getMessage());
		}
	}

	/**
	 * Forget every head standing in a box, for ground that is about to be built over.
	 *
	 * <p>The y of the box is ignored: a plot is flattened top to bottom, so anything in that
	 * column goes with it.
	 */
	public static int forgetWithin(ResourceKey<Level> dimension, BlockPos one, BlockPos other) {
		String key = dimension.identifier().toString();
		int minX = Math.min(one.getX(), other.getX());
		int maxX = Math.max(one.getX(), other.getX());
		int minZ = Math.min(one.getZ(), other.getZ());
		int maxZ = Math.max(one.getZ(), other.getZ());
		return forget(entry -> entry.dimension().equals(key)
			&& entry.pos().getX() >= minX && entry.pos().getX() <= maxX
			&& entry.pos().getZ() >= minZ && entry.pos().getZ() <= maxZ);
	}

	/** Forget every head in a dimension. */
	public static int forgetIn(ResourceKey<Level> dimension) {
		String key = dimension.identifier().toString();
		return forget(entry -> entry.dimension().equals(key));
	}

	private static int forget(java.util.function.Predicate<DimPos> which) {
		int before = entries.size();
		entries.keySet().removeIf(head -> {
			if (!which.test(head)) return false;
			Bodies.gone(head);
			return true;
		});
		int gone = before - entries.size();
		if (gone > 0) {
			// Marked so the next save writes the smaller file; a head nobody can reach is only
			// weight, and enough of it stops the save being readable at all.
			dirty = true;
			Main.LOGGER.info("forgot {} head(s) on ground that is gone", gone);
		}
		return gone;
	}

	static void save(MinecraftServer server) {
		Path path = getDataPath(server);
		RegistryOps<Tag> ops = server.registryAccess().createSerializationContext(NbtOps.INSTANCE);

		CompoundTag root = new CompoundTag();
		ListTag list = new ListTag();

		for (Map.Entry<DimPos, DeadHeadEntry> one : entries.entrySet()) list.add(writeEntry(one.getKey(), one.getValue(), ops));
		ListTag sailing = new ListTag();
		for (Map.Entry<UUID, Aboard> one : aboard.entrySet()) {
			CompoundTag tag = writeEntry(one.getValue().at, one.getValue().entry, ops);
			tag.store("aboardAs", net.minecraft.core.UUIDUtil.CODEC, one.getKey());
			tag.putInt("facing", one.getValue().rotation);
			sailing.add(tag);
		}

		root.put("entries", list);
		root.put("aboard", sailing);
		root.put("sentHome", SentHome.write(ops));
		root.put("searches", LostHeads.write());

		// Whoever saves clears the mark once this returns, so a write that fails has to set it again:
		// on the server's thread, which is after that.
		writing = writing.thenRunAsync(() -> {
			if (!write(root, path)) server.execute(() -> dirty = true);
		}, Util.ioPool());
	}

	private static CompoundTag writeEntry(DimPos at, DeadHeadEntry entry, RegistryOps<Tag> ops) {
		CompoundTag tag = writePlace(at);
		if (entry.ownerUuid != null) {
			tag.putLong("uuidMost", entry.ownerUuid.getMostSignificantBits());
			tag.putLong("uuidLeast", entry.ownerUuid.getLeastSignificantBits());
		}
		tag.putString("ownerName", entry.ownerName);
		tag.putLong("deathTime", entry.deathTimeMs);
		tag.putBoolean("mobHead", entry.mobHead);
		tag.putBoolean("unlocked", entry.unlocked);
		if (entry.toCutUp) tag.putBoolean("toCutUp", true);

		tag.put("items", writeItems(entry.items, ops));
		if (entry.lying != null) Bodies.write(tag, entry.lying, ops);
		if (!entry.left.isEmpty()) {
			ListTag left = new ListTag();
			for (DimPos from : entry.left) left.add(writePlace(from));
			tag.put("left", left);
		}
		return tag;
	}

	private static DeadHeadEntry readEntry(CompoundTag tag, RegistryOps<Tag> ops) {
		boolean mobHead = tag.getBooleanOr("mobHead", false);
		UUID ownerUuid = mobHead
			? null
			: new UUID(tag.getLongOr("uuidMost", 0L), tag.getLongOr("uuidLeast", 0L));
		DeadHeadEntry entry = new DeadHeadEntry(ownerUuid, tag.getStringOr("ownerName", ""), readItems(tag.getListOrEmpty("items"), ops),
			tag.getLongOr("deathTime", 0L), mobHead, tag.getBooleanOr("unlocked", false));
		entry.toCutUp = tag.getBooleanOr("toCutUp", false);
		entry.lying = Bodies.read(tag, ops);
		ListTag left = tag.getListOrEmpty("left");
		for (int i = 0; i < left.size(); i++) if (left.get(i) instanceof CompoundTag from) entry.left.add(readPlace(from));
		return entry;
	}

	private static CompoundTag writePlace(DimPos at) {
		CompoundTag tag = new CompoundTag();
		tag.putString("dimension", at.dimension());
		tag.putInt("x", at.pos().getX());
		tag.putInt("y", at.pos().getY());
		tag.putInt("z", at.pos().getZ());
		return tag;
	}

	private static DimPos readPlace(CompoundTag tag) {
		return new DimPos(tag.getStringOr("dimension", ""), new BlockPos(tag.getIntOr("x", 0), tag.getIntOr("y", 0), tag.getIntOr("z", 0)));
	}

	static ListTag writeItems(List<Kept> items, RegistryOps<Tag> ops) {
		ListTag itemList = new ListTag();
		for (Kept kept : items) {
			if (kept.stack().isEmpty()) continue;

			CompoundTag itemNbt = new CompoundTag();
			itemNbt.store(ItemStack.MAP_CODEC, ops, kept.stack());
			if (kept.slot() != Kept.NOWHERE) itemNbt.putInt("slot", kept.slot());
			if (!kept.namespace().isEmpty()) itemNbt.putString("ns", kept.namespace());
			itemList.add(itemNbt);
		}
		return itemList;
	}

	static List<Kept> readItems(ListTag itemList, RegistryOps<Tag> ops) {
		List<Kept> items = new ArrayList<>();
		for (int j = 0; j < itemList.size(); j++) {
			if (!(itemList.get(j) instanceof CompoundTag itemNbt)) continue;

			// Written before this mod recorded where things were: everything in an older
			// head comes back the way it always did, in the first free square.
			String namespace = itemNbt.getStringOr("ns", "");
			int slot = itemNbt.getIntOr("slot", Kept.NOWHERE);

			itemNbt.read(ItemStack.MAP_CODEC, ops).ifPresent(stack -> items.add(new Kept(stack, namespace, slot)));
		}
		return items;
	}

	/** Through a temporary file, so a crash mid-write leaves the last save whole. False if it could not be written. */
	private static boolean write(CompoundTag root, Path path) {
		try {
			Files.createDirectories(path.getParent());
			Path temporary = path.resolveSibling(path.getFileName() + ".tmp");
			NbtIo.writeCompressed(root, temporary);
			try {
				Files.move(temporary, path, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
			} catch (AtomicMoveNotSupportedException e) {
				Files.move(temporary, path, StandardCopyOption.REPLACE_EXISTING);
			}
			return true;
		} catch (IOException | RuntimeException e) {
			Main.LOGGER.error("[{}] Failed to save death head data, and will try again: {}", Main.MOD_ID, e.getMessage());
			return false;
		}
	}

	/**
	 * Where a death's head goes: always in the column the body fell in.
	 *
	 * <p>A player who died in water leaves it on the bottom beneath them, the fluid held out of it.
	 * Anywhere else it is the death spot or the first replaceable block above that isn't fluid, so
	 * a head climbs out of a lava pool onto its surface rather than sitting in it.
	 *
	 * <p>A tracked head is never a candidate: two deaths in the same place would otherwise
	 * overwrite the first head and take its contents with it, which is rare for players and
	 * routine at a mob grinder.
	 *
	 * <p>requireFree decides what happens when nothing is available. Mob heads give up and let the
	 * drops fall as vanilla would. A player death falls back to replacing whatever is at the death
	 * spot, fluid included since fluid is held out of it, because scattering a full inventory is
	 * the thing this mod exists to prevent.
	 */
	private static BlockPos findHeadPosition(ServerLevel level, BlockPos deathPos, boolean requireFree) {
		int minY = level.getMinY();
		int maxY = Footing.top(level, deathPos);

		int x = deathPos.getX();
		int y = Math.clamp(deathPos.getY(), minY + 1, maxY - 1);
		int z = deathPos.getZ();

		if (!requireFree) {
			BlockPos bottom = bottomOfWater(level, new BlockPos(x, y, z));
			if (bottom != null) return bottom;
		}

		for (int dy = 0; dy <= 10; dy++) {
			BlockPos candidate = new BlockPos(x, Math.min(y + dy, maxY - 1), z);
			if (entries.containsKey(keyFor(level, candidate))) continue;

			BlockState at = level.getBlockState(candidate);
			if (at.canBeReplaced() && at.getFluidState().isEmpty()) return candidate;
		}

		if (requireFree) return null;

		BlockPos fallback = new BlockPos(x, y, z);
		return entries.containsKey(keyFor(level, fallback)) ? null : fallback;
	}

	/**
	 * The lowest open water straight down from here, or null where here is not open water. A head
	 * already on the bottom is not water, so a second death in the same place stacks on the first.
	 */
	private static BlockPos bottomOfWater(ServerLevel level, BlockPos from) {
		if (!openWater(level, from)) return null;
		BlockPos bottom = from;
		while (bottom.getY() > level.getMinY() && openWater(level, bottom.below())) bottom = bottom.below();
		return bottom;
	}

	/** Water a head can take the place of: a source, a current or seagrass, not a waterlogged block. */
	private static boolean openWater(ServerLevel level, BlockPos pos) {
		BlockState state = level.getBlockState(pos);
		return state.getFluidState().is(FluidTags.WATER) && state.canBeReplaced();
	}

	/** As Pandorical's WorldNames reads it, which this mod cannot lean on: Pandorical is only suggested. */
	static String worldName(net.minecraft.resources.ResourceKey<net.minecraft.world.level.Level> dimension) {
		var id = dimension.identifier();
		return net.minecraft.locale.Language.getInstance()
			.getOrDefault("dimension." + id.getNamespace() + "." + id.getPath(), unnamedWorld(id));
	}

	static String unnamedWorld(net.minecraft.resources.Identifier world) {
		if (world.getNamespace().equals("minecraft")) {
			switch (world.getPath()) {
				case "overworld": return "the Overworld";
				case "the_nether": return "the Nether";
				case "the_end": return "the End";
				default: break;
			}
		}
		String words = world.getPath().replace('_', ' ');
		return words.startsWith("the ") ? words : "the " + words;
	}
}
