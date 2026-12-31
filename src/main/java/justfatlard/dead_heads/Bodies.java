package justfatlard.dead_heads;

import it.unimi.dsi.fastutil.ints.Int2ObjectOpenHashMap;
import it.unimi.dsi.fastutil.ints.IntArrayList;
import it.unimi.dsi.fastutil.ints.IntList;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import justfatlard.dead_heads.DeadHeadManager.DeadHeadEntry;
import justfatlard.dead_heads.DeadHeadManager.DimPos;
import net.fabricmc.fabric.api.event.player.UseBlockCallback;
import net.fabricmc.fabric.api.networking.v1.PlayerLookup;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.nbt.Tag;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.protocol.game.ClientboundAddEntityPacket;
import net.minecraft.network.protocol.game.ClientboundBundlePacket;
import net.minecraft.network.protocol.game.ClientboundRemoveEntitiesPacket;
import net.minecraft.network.protocol.game.ClientboundSetEntityDataPacket;
import net.minecraft.network.protocol.game.ClientboundUpdateAttributesPacket;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.RegistryOps;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.ProblemReporter;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.Interaction;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.decoration.Mannequin;
import net.minecraft.world.entity.player.PlayerModelPart;
import net.minecraft.world.item.component.ResolvableProfile;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.TagValueInput;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * Whole bodies, drawn lying out from the heads that hold what they died with.
 *
 * <p>A body is a drawing and nothing else. The head's block and its record are the grave, as they are
 * without one; the figure is sent to whoever is sent the chunk, as an entity the server itself never
 * has. So there is none to tick, unload, shove, kill or save, and none another mod can remove with
 * somebody's things in it. What the body says is read from the record each time it is sent.
 */
public final class Bodies {
	private Bodies() {}

	/**
	 * How a body lies and whose it is, kept with its head.
	 *
	 * @param feet    the way from the head to the feet
	 * @param profile the player as they looked, their skin with it
	 * @param hidden  the layers of the skin they had switched off
	 */
	record Lying(Direction feet, ResolvableProfile profile, List<PlayerModelPart> hidden, HumanoidArm arm) implements Shape {
		@Override
		public Lying turnedTo(Direction feet) {
			return new Lying(feet, profile, hidden, arm);
		}
	}

	/** A body to draw from a head: a player's, or a mob's. */
	sealed interface Shape permits Lying, MobBodies.Carcass {
		/** The way from the head to the feet. */
		Direction feet();

		/** The same body, its feet this way: the ground it lies on has been turned. */
		Shape turnedTo(Direction feet);
	}

	/** From the head's middle to the soles, for a player's figure and for the longer skeleton's. */
	private static final double PLAYER_LENGTH = 1.54, BONES_LENGTH = 1.65;
	/** Half the depth of a trunk: the figure turns about the line down its middle. */
	private static final double LIFT = 0.13;

	private static final class Figure {
		final ResourceKey<Level> dimension;
		final BlockPos head;
		final DeadHeadEntry entry;
		/** The figure, then what takes the clicks along it. Null until the first player to see it. */
		int @Nullable [] ids;
		@Nullable Packet<? super ClientGamePacketListener> arrives;

		Figure(ResourceKey<Level> dimension, BlockPos head, DeadHeadEntry entry) {
			this.dimension = dimension;
			this.head = head;
			this.entry = entry;
		}
	}

	private static final Map<DimPos, Figure> figures = new HashMap<>();
	private static final Map<ResourceKey<Level>, Long2ObjectOpenHashMap<List<Figure>>> byChunk = new HashMap<>();
	private static final Int2ObjectOpenHashMap<Figure> byId = new Int2ObjectOpenHashMap<>();
	/** Figures a player on their death screen still has, though the server no longer tracks their chunks for them. */
	private static final Map<UUID, IntList> keptWhileDead = new HashMap<>();
	private static @Nullable MinecraftServer server;

	private record Coming(DimPos key, DeadHeadEntry entry, int tick) {}

	private static final List<Coming> coming = new ArrayList<>();
	/** How long the game takes over a death before it takes the dead away. */
	private static final int DYING = 20;

	static void begin(MinecraftServer started) {
		clear();
		server = started;
	}

	static void clear() {
		figures.clear();
		byChunk.clear();
		byId.clear();
		keptWhileDead.clear();
		coming.clear();
		server = null;
	}

	/**
	 * How this player's body would lie from a head here, or null where there is no room for one: it
	 * needs the block beside the head clear, and ground under both. Feet to whoever struck them, or
	 * the way they faced, where there is a choice.
	 */
	static @Nullable Lying lying(ServerPlayer player, ServerLevel level, BlockPos head) {
		if (!ground(level, head.below())) return null;
		Direction first = player.getDirection();
		var struck = player.getLastDamageSource();
		Vec3 from = struck == null ? null : struck.getSourcePosition();
		if (from != null && from.subtract(player.position()).horizontalDistanceSqr() > 0.01) {
			first = Direction.getApproximateNearest(from.x - player.getX(), 0, from.z - player.getZ());
		}
		if (first.getAxis().isVertical()) first = Direction.SOUTH;
		for (Direction feet : new Direction[] {first, first.getClockWise(), first.getCounterClockWise(), first.getOpposite()}) {
			BlockPos beside = head.relative(feet);
			if (!clear(level, beside)) continue;
			List<PlayerModelPart> hidden = new ArrayList<>();
			for (PlayerModelPart part : PlayerModelPart.values()) if (!player.isModelPartShown(part)) hidden.add(part);
			return new Lying(feet, ResolvableProfile.createResolved(player.getGameProfile()), List.copyOf(hidden), player.getMainArm());
		}
		return null;
	}

	/** Room for part of a body here, and something under it. */
	static boolean clear(ServerLevel level, BlockPos beside) {
		if (!Land.here(level, beside)) return false;
		BlockState there = level.getBlockState(beside);
		return there.getCollisionShape(level, beside).isEmpty() && !there.getFluidState().is(net.minecraft.tags.FluidTags.LAVA)
			&& ground(level, beside.below());
	}

	/** Something to lie on whose top is the block's, near enough: a farm's soil or a path is. */
	static boolean ground(ServerLevel level, BlockPos pos) {
		var shape = level.getBlockState(pos).getCollisionShape(level, pos);
		double top = shape.isEmpty() ? 0 : shape.max(Direction.Axis.Y);
		return top >= 0.87 && top <= 1;
	}

	/** The way a head's block is turned to look down its body, which is the head a client without Pandorical sees. */
	static int skullRotation(Direction feet) {
		return switch (feet) {
			case EAST -> 4;
			case SOUTH -> 8;
			case WEST -> 12;
			default -> 0;
		};
	}

	/** A body for this head from now on, if it is one that has a body, shown to whoever has its chunk. */
	static void show(DimPos key, DeadHeadEntry entry) {
		gone(key);
		if (entry.lying == null) return;
		Figure figure = new Figure(ResourceKey.create(Registries.DIMENSION, Identifier.parse(key.dimension())), key.pos(), entry);
		figures.put(key, figure);
		byChunk.computeIfAbsent(figure.dimension, d -> new Long2ObjectOpenHashMap<>())
			.computeIfAbsent(ChunkPos.containing(figure.head).pack(), c -> new ArrayList<>()).add(figure);
		ServerLevel level = server == null ? null : server.getLevel(figure.dimension);
		if (level == null) return;
		for (ServerPlayer viewer : PlayerLookup.tracking(level, figure.head)) send(viewer, level, figure);
	}

	/** A mob's body: there at once for a limp fall to end as, and otherwise once the mob itself has toppled and gone. */
	static void showMob(DimPos key, DeadHeadEntry entry) {
		if (entry.lying == null) return;
		if (server == null || Falls.mobsFallLimp()) show(key, entry);
		else coming.add(new Coming(key, entry, server.getTickCount() + DYING));
	}

	static void tick(MinecraftServer ticking) {
		if (coming.isEmpty()) return;
		coming.removeIf(one -> {
			if (ticking.getTickCount() < one.tick) return false;
			if (DeadHeadManager.stillStands(one.key, one.entry)) show(one.key, one.entry);
			return true;
		});
	}

	/** How many mobs' bodies lie in this chunk, those on their way among them. */
	static int mobsInChunk(ServerLevel level, BlockPos pos) {
		ChunkPos chunk = ChunkPos.containing(pos);
		var chunks = byChunk.get(level.dimension());
		List<Figure> here = chunks == null ? null : chunks.get(chunk.pack());
		int found = here == null ? 0 : (int) here.stream().filter(one -> one.entry.mobHead).count();
		String dimension = level.dimension().identifier().toString();
		for (Coming one : coming) {
			if (one.key.dimension().equals(dimension) && ChunkPos.containing(one.key.pos()).equals(chunk) && DeadHeadManager.stillStands(one.key, one.entry)) found++;
		}
		return found;
	}

	/** The head here is gone, and its body with it. */
	static void gone(DimPos key) {
		Figure figure = figures.remove(key);
		if (figure == null) return;
		var chunks = byChunk.get(figure.dimension);
		long chunk = ChunkPos.containing(figure.head).pack();
		List<Figure> beside = chunks.get(chunk);
		beside.remove(figure);
		if (beside.isEmpty()) chunks.remove(chunk);
		if (figure.ids == null) return;
		for (int id : figure.ids) byId.remove(id);
		ServerLevel level = server == null ? null : server.getLevel(figure.dimension);
		if (level == null) return;
		var leaves = new ClientboundRemoveEntitiesPacket(figure.ids);
		for (ServerPlayer viewer : PlayerLookup.tracking(level, figure.head)) viewer.connection.send(leaves);
	}

	/** This player has just been sent this chunk. */
	public static void chunkSent(ServerPlayer viewer, ServerLevel level, ChunkPos chunk) {
		if (figures.isEmpty()) return;
		var chunks = byChunk.get(level.dimension());
		List<Figure> here = chunks == null ? null : chunks.get(chunk.pack());
		if (here != null) for (Figure figure : here) send(viewer, level, figure);
	}

	/**
	 * This player no longer has this chunk; a client keeps entities it is not told to forget. The dead
	 * lose every chunk a second in, and the game leaves theirs drawn behind the death screen: so with
	 * bodies, their own among them, until they are back.
	 */
	public static void chunkDropped(ServerPlayer viewer, ChunkPos chunk) {
		if (figures.isEmpty()) return;
		var chunks = byChunk.get(viewer.level().dimension());
		List<Figure> here = chunks == null ? null : chunks.get(chunk.pack());
		if (here == null) return;
		for (Figure figure : here) {
			if (figure.ids == null) continue;
			if (viewer.isAlive()) viewer.connection.send(new ClientboundRemoveEntitiesPacket(figure.ids));
			else keptWhileDead.computeIfAbsent(viewer.getUUID(), id -> new IntArrayList()).addAll(IntList.of(figure.ids));
		}
	}

	/** Back from the dead: whatever still lies there is sent again with its chunk. */
	static void respawned(ServerPlayer player) {
		IntList kept = keptWhileDead.remove(player.getUUID());
		if (kept != null) player.connection.send(new ClientboundRemoveEntitiesPacket(kept));
	}

	static void left(ServerPlayer player) {
		keptWhileDead.remove(player.getUUID());
	}

	private static void send(ServerPlayer viewer, ServerLevel level, Figure figure) {
		if (figure.arrives == null && !make(level, figure)) return;
		viewer.connection.send(figure.arrives);
		Falls.drawnInstead(viewer, figure.ids[0], figure.head);
	}

	private static boolean make(ServerLevel level, Figure figure) {
		Shape lying = figure.entry.lying;
		LivingEntity body = switch (lying) {
			case Lying player when figure.entry.unlocked -> asleep(EntityTypes.SKELETON.create(level, EntitySpawnReason.LOAD));
			case Lying player -> asleep(mannequin(level, player));
			case MobBodies.Carcass carcass -> MobBodies.figure(level, figure.head, carcass);
		};
		if (body == null) return false;
		Vec3 feet = feet(figure);
		float yaw = yaw(lying);
		body.snapTo(feet.x, feet.y, feet.z, yaw, 0F);
		body.setYHeadRot(yaw);
		body.setYBodyRot(yaw);
		body.setNoGravity(true);
		body.setSilent(true);
		if (body instanceof Mob mob) mob.setNoAi(true);

		List<Packet<? super ClientGamePacketListener>> packets = new ArrayList<>();
		List<Entity> all = new ArrayList<>();
		all.add(body);
		boolean side = lying instanceof MobBodies.Carcass carcass && carcass.way() == MobBodies.Way.SIDE;
		double length = lying instanceof MobBodies.Carcass carcass ? carcass.height() : 1.8;
		for (double along : side ? new double[] {0} : new double[] {0.6, 1.2, 1.8, 2.4}) {
			if (along > length - 0.35 && !side) break;
			Interaction click = new Interaction(EntityTypes.INTERACTION, level);
			click.setWidth(side ? (float) Math.clamp(length, 0.6, 1.6) : 0.6F);
			click.setHeight(side ? (float) Math.clamp(MobBodies.lift((MobBodies.Carcass) lying) * 2, 0.4, 0.9) : 0.4F);
			click.setResponse(true);
			click.snapTo(figure.head.getX() + 0.5 + lying.feet().getStepX() * along, figure.head.getY(),
				figure.head.getZ() + 0.5 + lying.feet().getStepZ() * along, 0F, 0F);
			all.add(click);
		}
		figure.ids = new int[all.size()];
		for (int i = 0; i < all.size(); i++) {
			Entity one = all.get(i);
			figure.ids[i] = one.getId();
			byId.put(one.getId(), figure);
			packets.add(new ClientboundAddEntityPacket(one.getId(), one.getUUID(), one.getX(), one.getY(), one.getZ(), one.getXRot(), one.getYRot(),
				one.getType(), 0, Vec3.ZERO, one.getYHeadRot()));
			var data = one.getEntityData().getNonDefaultValues();
			if (data != null) packets.add(new ClientboundSetEntityDataPacket(one.getId(), data));
		}
		var scale = body.getAttribute(Attributes.SCALE);
		if (scale != null && scale.getValue() != 1) packets.add(new ClientboundUpdateAttributesPacket(body.getId(), List.of(scale)));
		figure.arrives = new ClientboundBundlePacket(packets);
		return true;
	}

	private static @Nullable LivingEntity asleep(@Nullable LivingEntity body) {
		if (body != null) body.setPose(Pose.SLEEPING);
		return body;
	}

	/** Read from its saved form, where the game lets anybody say what a mannequin is. */
	private static @Nullable Mannequin mannequin(ServerLevel level, Lying lying) {
		Mannequin figure = Mannequin.create(EntityTypes.MANNEQUIN, level);
		if (figure == null) return null;
		RegistryOps<Tag> ops = level.registryAccess().createSerializationContext(NbtOps.INSTANCE);
		CompoundTag tag = new CompoundTag();
		tag.store("profile", ResolvableProfile.CODEC, ops, lying.profile());
		tag.store("hidden_layers", PlayerModelPart.CODEC.listOf(), ops, lying.hidden());
		tag.store("main_hand", HumanoidArm.CODEC, ops, lying.arm());
		tag.store("pose", Mannequin.POSE_CODEC, ops, Pose.SLEEPING);
		tag.putBoolean("immovable", true);
		tag.putBoolean("hide_description", true);
		figure.load(TagValueInput.create(ProblemReporter.DISCARDING, level.registryAccess(), tag));
		return figure;
	}

	/** A sleeper with no bed lies with their feet where they are and their head to the west of their yaw. */
	static float yaw(Direction feet) {
		return switch (feet) {
			case SOUTH -> 270F;
			case WEST -> 180F;
			case NORTH -> 90F;
			default -> 0F;
		};
	}

	private static float yaw(Shape lying) {
		return lying instanceof MobBodies.Carcass carcass ? MobBodies.yaw(carcass.way(), carcass.feet()) : yaw(lying.feet());
	}

	private static Vec3 feet(Figure figure) {
		BlockPos head = figure.head;
		Shape lying = figure.entry.lying;
		if (lying instanceof MobBodies.Carcass carcass) return MobBodies.feet(head, carcass);
		double length = figure.entry.unlocked ? BONES_LENGTH : PLAYER_LENGTH;
		return new Vec3(head.getX() + 0.5 + lying.feet().getStepX() * length, head.getY() + LIFT, head.getZ() + 0.5 + lying.feet().getStepZ() * length);
	}

	/** Where a fall that ends as this head's body comes to rest, or null when it has no body. */
	static Falls.@Nullable Rest restOf(DimPos key) {
		Figure figure = figures.get(key);
		if (figure == null) return null;
		ServerLevel level = server == null ? null : server.getLevel(figure.dimension);
		if (level == null || figure.arrives == null && !make(level, figure)) return null;
		return new Falls.Rest(figure.ids[0], feet(figure), yaw(figure.entry.lying));
	}

	/**
	 * A click somewhere along a body is a click on its head, and asked of every mod as one: whatever
	 * keeps a player's hands off the head keeps them off the body.
	 */
	public static void clicked(ServerPlayer player, int entityId, InteractionHand hand) {
		Figure figure = byId.isEmpty() ? null : byId.get(entityId);
		if (figure == null || hand != InteractionHand.MAIN_HAND || player.isSpectator() || !player.isAlive()) return;
		if (!player.level().dimension().equals(figure.dimension)) return;
		Direction feet = figure.entry.lying.feet();
		AABB along = new AABB(figure.head).minmax(new AABB(figure.head.relative(feet)));
		if (!player.isWithinEntityInteractionRange(along, 3.0) || !player.level().mayInteract(player, figure.head)) return;
		UseBlockCallback.EVENT.invoker().interact(player, player.level(), hand,
			new BlockHitResult(Vec3.atCenterOf(figure.head), Direction.UP, figure.head, false));
	}

	/** Every id drawn for this head's body: none where it has none, or nobody has seen it. */
	static int[] idsAt(DimPos key) {
		Figure figure = figures.get(key);
		return figure == null || figure.ids == null ? new int[0] : figure.ids.clone();
	}

	static void write(CompoundTag tag, Shape shape, RegistryOps<Tag> ops) {
		CompoundTag body = new CompoundTag();
		if (shape instanceof MobBodies.Carcass carcass) {
			body.store("feet", Direction.CODEC, carcass.feet());
			body.putString("way", carcass.way().name());
			body.store("type", EntityType.CODEC, carcass.type());
			body.put("look", carcass.look());
			body.putFloat("height", carcass.height());
			body.putFloat("width", carcass.width());
			tag.put("mobBody", body);
			return;
		}
		Lying lying = (Lying) shape;
		body.store("feet", Direction.CODEC, lying.feet());
		body.store("profile", ResolvableProfile.CODEC, ops, lying.profile());
		body.store("hidden", PlayerModelPart.CODEC.listOf(), lying.hidden());
		body.store("arm", HumanoidArm.CODEC, lying.arm());
		tag.put("body", body);
	}

	/** Null for a head without one, and for one that cannot be read: the head is still a head. */
	static @Nullable Shape read(CompoundTag tag, RegistryOps<Tag> ops) {
		CompoundTag mob = tag.getCompound("mobBody").orElse(null);
		if (mob != null) {
			Direction feet = mob.read("feet", Direction.CODEC).orElse(null);
			EntityType<?> type = mob.read("type", EntityType.CODEC).orElse(null);
			if (feet == null || feet.getAxis().isVertical() || type == null) return null;
			return new MobBodies.Carcass(feet, mob.getStringOr("way", "").equals("BACK") ? MobBodies.Way.BACK : MobBodies.Way.SIDE, type,
				mob.getCompoundOrEmpty("look"), mob.getFloatOr("height", 1F), mob.getFloatOr("width", 1F));
		}
		CompoundTag body = tag.getCompound("body").orElse(null);
		if (body == null) return null;
		Direction feet = body.read("feet", Direction.CODEC).orElse(null);
		ResolvableProfile profile = body.read("profile", ResolvableProfile.CODEC, ops).orElse(null);
		if (feet == null || feet.getAxis().isVertical() || profile == null) return null;
		return new Lying(feet, profile, body.read("hidden", PlayerModelPart.CODEC.listOf()).orElse(List.of()),
			body.read("arm", HumanoidArm.CODEC).orElse(HumanoidArm.RIGHT));
	}
}
