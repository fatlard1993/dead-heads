package justfatlard.dead_heads;

import java.util.Comparator;
import java.util.List;
import java.util.stream.Stream;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.TagKey;
import net.minecraft.util.Mth;
import net.minecraft.util.ProblemReporter;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.level.storage.TagValueInput;
import net.minecraft.world.level.storage.TagValueOutput;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * The whole bodies mobs leave: which mobs do, how each lies and what it looked like. Drawing one is
 * {@link Bodies}'s, as for a player's.
 */
final class MobBodies {
	private MobBodies() {}

	private static final TagKey<EntityType<?>> ON_BACK = tag("lies_on_its_back");
	private static final TagKey<EntityType<?>> ON_SIDE = tag("lies_on_its_side");

	private static TagKey<EntityType<?>> tag(String name) {
		return TagKey.create(Registries.ENTITY_TYPE, Identifier.fromNamespaceAndPath(Main.MOD_ID, name));
	}

	/** More than this in one chunk, as at a farm, and the next leaves its head. */
	static final int MOST_IN_CHUNK = 6;

	/** Asleep on its back as a player lies, or toppled on its side as the game leaves the dead. */
	enum Way { BACK, SIDE }

	/**
	 * @param feet   the way from the head's block to the feet
	 * @param look   its saved form, less what it carried and was doing
	 * @param height standing
	 */
	record Carcass(Direction feet, Way way, EntityType<?> type, CompoundTag look, float height, float width) implements Bodies.Shape {
		@Override
		public Carcass turnedTo(Direction feet) {
			return new Carcass(feet, way, type, look, height, width);
		}
	}

	/** What is saved of a mob and is no part of how it looks dead, or is somebody's to have. */
	private static final List<String> NOT_LOOKS = List.of("UUID", "Pos", "Motion", "Rotation", "Passengers", "Brain", "Inventory", "Items",
		"equipment", "drop_chances", "Offers", "Gossips", "active_effects", "leash", "fabric:attachments", "Fire", "HasVisualFire", "Glowing",
		"TicksFrozen", "Invulnerable", "PortalCooldown", "Health", "HurtTime", "DeathTime", "sleeping_pos", "carriedBlockState", "ignited", "Sitting",
		"Sleeping", "Crouching", "LastPoseTick", "ConversionTime", "DrownedConversionTime", "StrayConversionTime", "home_pos", "anger_end_time", "angry_at");

	/** How this mob's body would lie from a head here, or null where it leaves a head: by its kind, or for want of room. */
	static @Nullable Carcass lying(LivingEntity mob, ServerLevel level, BlockPos head) {
		Way way = mob.typeHolder().is(ON_BACK) ? Way.BACK : mob.typeHolder().is(ON_SIDE) ? Way.SIDE : null;
		if (way == null || !Bodies.ground(level, head.below()) || Bodies.mobsInChunk(level, head) >= MOST_IN_CHUNK) return null;
		var size = mob.getDimensions(Pose.STANDING);
		Direction feet = Stream.of(Direction.SOUTH, Direction.WEST, Direction.NORTH, Direction.EAST)
			.sorted(Comparator.comparingDouble(way == Way.BACK ? to -> Math.abs(Mth.wrapDegrees(to.toYRot() - mob.yBodyRot))
				: to -> Math.abs(Mth.wrapDegrees(yaw(way, to) - mob.yBodyRot))))
			.filter(to -> fits(level, head, to, way, size.height(), size.width())).findFirst().orElse(null);
		if (feet == null) return null;

		TagValueOutput saved = TagValueOutput.createWithContext(ProblemReporter.DISCARDING, level.registryAccess());
		mob.saveWithoutId(saved);
		CompoundTag look = saved.buildResult();
		NOT_LOOKS.forEach(look::remove);
		return new Carcass(feet, way, mob.getType(), look, size.height(), size.width());
	}

	private static boolean fits(ServerLevel level, BlockPos head, Direction feet, Way way, float height, float width) {
		if (way == Way.BACK && height > 1.2F) {
			for (int along = 1; along <= Mth.ceil(height - 1); along++) if (!Bodies.clear(level, head.relative(feet, along))) return false;
		}
		Vec3 from = feet(head, feet, way, height, width, 0), to = from.relative(feet.getOpposite(), height);
		double across = width / 2 * (way == Way.SIDE ? 1.4 : 1);
		boolean alongX = feet.getAxis() == Direction.Axis.X;
		AABB lies = new AABB(from, to).inflate(alongX ? 0 : across, 0, alongX ? across : 0).inflate(-0.2, 0, -0.2)
			.setMinY(head.getY() + 0.1).setMaxY(head.getY() + 0.5);
		return level.noBlockCollision(null, lies);
	}

	/** Where its feet are, as far from the head's block as puts its head there, or its middle where it is on its side. */
	static Vec3 feet(BlockPos head, Carcass carcass) {
		if (overOntoItsBack(carcass.type())) return Vec3.atBottomCenterOf(head).add(0, carcass.height() * (carcass.type() == EntityTypes.CAVE_SPIDER ? 1.14 : 0.9), 0);
		return feet(head, carcass.feet(), carcass.way(), carcass.height(), carcass.width(), lift(carcass));
	}

	/** The kinds the game turns right over as they die, not onto a side: they hang down from their feet. */
	private static boolean overOntoItsBack(EntityType<?> type) {
		return type == EntityTypes.SPIDER || type == EntityTypes.CAVE_SPIDER || type == EntityTypes.SILVERFISH || type == EntityTypes.ENDERMITE;
	}

	private static Vec3 feet(BlockPos head, Direction feet, Way way, float height, float width, double lift) {
		double along = way == Way.BACK ? Math.max(0, height - 0.3 * Math.min(1, height / 1.8)) : height / 2;
		return new Vec3(head.getX() + 0.5 + feet.getStepX() * along, head.getY() + lift, head.getZ() + 0.5 + feet.getStepZ() * along);
	}

	/** The way its feet lie, to the yaw that lays it so. */
	static float yaw(Way way, Direction feet) {
		// The game topples the dead to the left of where they face.
		return way == Way.BACK ? Bodies.yaw(feet) : Mth.wrapDegrees(feet.toYRot() - 90F);
	}

	/** From the ground to the line it is turned about: half its trunk, as its model has it. */
	static double lift(Carcass carcass) {
		if (carcass.way() == Way.BACK) return carcass.type() == EntityTypes.IRON_GOLEM ? 0.34 : 0.13 * Math.max(1, carcass.width() / 0.6);
		return Math.min(carcass.width(), carcass.height()) * thickness(carcass.type());
	}

	/** Half how wide its trunk is, to the size of its box. */
	private static double thickness(EntityType<?> type) {
		if (type == EntityTypes.HORSE || type == EntityTypes.DONKEY || type == EntityTypes.MULE || type == EntityTypes.SKELETON_HORSE
				|| type == EntityTypes.ZOMBIE_HORSE || type == EntityTypes.CAMEL || type == EntityTypes.CAMEL_HUSK) return 0.24;
		if (type == EntityTypes.CAT || type == EntityTypes.OCELOT) return 0.21;
		if (type == EntityTypes.POLAR_BEAR || type == EntityTypes.PIG) return 0.34;
		if (type == EntityTypes.CHICKEN) return 0.6;
		return 0.41;
	}

	/** The mob as it lies, for the client alone, or null where it can no longer be made. */
	static @Nullable LivingEntity figure(ServerLevel level, BlockPos head, Carcass carcass) {
		if (!(carcass.type().create(level, EntitySpawnReason.LOAD) instanceof Mob mob)) return null;
		mob.load(TagValueInput.create(ProblemReporter.DISCARDING, level.registryAccess(), carcass.look()));
		mob.setInvisible(false);
		mob.setCustomNameVisible(false);
		mob.setAggressive(false);
		if (carcass.way() == Way.BACK) {
			mob.setPose(Pose.SLEEPING);
		} else {
			mob.setPose(Pose.STANDING);
			mob.setHealth(0F);
		}
		return mob;
	}
}
