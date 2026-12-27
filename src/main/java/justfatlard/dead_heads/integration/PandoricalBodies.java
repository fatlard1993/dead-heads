package justfatlard.dead_heads.integration;

import justfatlard.dead_heads.Falls;
import justfatlard.pandorical.api.BodyApi;
import justfatlard.pandorical.api.PandoricalApi;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.LivingEntity;
import org.jspecify.annotations.Nullable;

/** The Pandorical half of {@link Falls}. */
public final class PandoricalBodies {
	private PandoricalBodies() {}

	public static void fall(LivingEntity dying, DamageSource source, @Nullable BlockPos head, Falls.@Nullable Rest rest) {
		BodyApi.Landing landing = head == null ? BodyApi.Landing.FADES
			: rest == null ? BodyApi.Landing.on(head)
			: new BodyApi.Landing(head, rest.figure(), rest.feet(), rest.yaw());
		PandoricalApi.bodies().fall(dying, PandoricalApi.bodies().push(dying, source), landing);
	}

	public static void drawnInstead(ServerPlayer viewer, int figure, BlockPos head) {
		PandoricalApi.bodies().drawnInstead(viewer, figure, head);
	}
}
