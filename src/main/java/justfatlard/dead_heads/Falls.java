package justfatlard.dead_heads;

import justfatlard.dead_heads.DeadHeadManager.DimPos;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.boss.enderdragon.EnderDragon;
import net.minecraft.world.phys.Vec3;

/**
 * Deaths that fall limp, where the server asks for them and the player watching has a Pandorical that
 * draws them. Names none of Pandorical's types: those are in
 * {@link justfatlard.dead_heads.integration.PandoricalBodies}.
 */
public final class Falls {
	private Falls() {}

	private static final boolean PRESENT = FabricLoader.getInstance().isModLoaded("pandorical");
	private static volatile boolean older;

	/** The figure a fall ends as, and how it lies. */
	public record Rest(int figure, Vec3 feet, float yaw) {}

	/** Further from the figure than this, as where a head went to the bottom of a lake, and the fall is its own. */
	private static final double FAR = 3.5;

	/** After everything else a death does, so the head it left is there to land on. */
	public static void onDeath(LivingEntity dying, DamageSource source) {
		DimPos head = DeadHeadManager.takeLastPlaced(dying);
		if (!(dying.level() instanceof ServerLevel level) || dying.getY() < level.getMinY()) return;
		if (dying instanceof ServerPlayer player) {
			if (!DeadHeadsConfig.ragdoll() || player.isSpectator()) return;
		} else if (!DeadHeadsConfig.mobRagdoll() || !(dying instanceof Mob) || dying instanceof EnderDragon) {
			return;
		}
		if (!usable()) return;
		boolean here = head != null && head.dimension().equals(level.dimension().identifier().toString())
			&& head.pos().closerToCenterThan(dying.position(), FAR);
		try {
			justfatlard.dead_heads.integration.PandoricalBodies.fall(dying, source, here ? head.pos() : null, here ? Bodies.restOf(head) : null);
		} catch (LinkageError e) {
			tooOld();
		}
	}

	/** Pandorical draws the figure's own head, lying as it does, and not the block's upright one. */
	static void drawnInstead(ServerPlayer viewer, int figure, BlockPos head) {
		if (!usable()) return;
		try {
			justfatlard.dead_heads.integration.PandoricalBodies.drawnInstead(viewer, figure, head);
		} catch (LinkageError e) {
			tooOld();
		}
	}

	static boolean mobsFallLimp() {
		return DeadHeadsConfig.mobRagdoll() && usable();
	}

	private static boolean usable() {
		return PRESENT && !older;
	}

	private static void tooOld() {
		older = true;
		Main.LOGGER.warn("[{}] this Pandorical draws no bodies (15.61.0 and on): deaths fall as the game has them", Main.MOD_ID);
	}
}
