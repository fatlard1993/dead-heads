package justfatlard.dead_heads.gametest;

import justfatlard.dead_heads.Footing;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.level.TicketType;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.phys.Vec3;

/** A player standing where the land is still on its way is no reason for the server to stop and make it. */
public final class NoWaitForLand implements FabricClientGameTest {

	private static final int UNMADE = 100_000;

	@Override
	public void runTest(ClientGameTestContext context) {
		if (!"full".equals(System.getProperty("pandorical.test.level", "smoke"))) return;

		try (TestSingleplayerContext world = context.worldBuilder().create()) {
			world.getConnection().waitForChunksRender();
			world.getServer().runOnServer(server -> {
				ServerPlayer player = world.getConnection().getServerPlayer();
				ServerLevel level = player.level();
				Vec3 home = player.position();
				BlockPos far = player.blockPosition().offset(UNMADE, 0, 0);
				boolean made;
				try {
					player.setPos(Vec3.atBottomCenterOf(far));
					player.setOnGround(false); // forgets the block at home, which a player is still held to be on for a moment
					player.setOnGround(true);
					level.getChunkSource().addTicketWithRadius(TicketType.PORTAL, ChunkPos.containing(far), 1);
					level.getChunkSource().tick(() -> false, false);
					if (!level.hasChunkAt(far) || level.getChunkSource().getChunkNow(far.getX() >> 4, far.getZ() >> 4) != null) throw new AssertionError("the land is not on its way, so this shows nothing");
					Footing.track(server);
					made = level.getChunkSource().getChunkNow(far.getX() >> 4, far.getZ() >> 4) != null;
				} finally {
					level.getChunkSource().removeTicketWithRadius(TicketType.PORTAL, ChunkPos.containing(far), 1);
					player.setPos(home);
				}
				if (made) throw new AssertionError("the server stopped to make the land under a player");
			});
		}
		System.out.println("[dead-heads test] PASSED NoWaitForLand");
	}
}
