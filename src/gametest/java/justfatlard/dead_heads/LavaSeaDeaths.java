package justfatlard.dead_heads;

import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestServerConnection;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestServerContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;

/** The trip back to a head out on a nether lava sea lands beside it with a floor to stand on, not on top of the roof. */
public final class LavaSeaDeaths implements FabricClientGameTest {
	private static final int SURFACE = 31;

	@Override
	public void runTest(ClientGameTestContext context) {
		try (TestSingleplayerContext world = context.worldBuilder().create()) {
			TestServerContext server = world.getServer();
			TestServerConnection connection = world.getConnection();
			connection.waitForChunksRender();
			server.runCommand("gamemode survival @a");
			context.waitTicks(5);
			BlockPos head = new BlockPos(8, SURFACE + 1, 8);
			server.runOnServer(s -> {
				ServerPlayer player = connection.getServerPlayer();
				ServerLevel nether = s.getLevel(Level.NETHER);
				for (BlockPos at : BlockPos.betweenClosed(head.offset(-14, -8, -14), head.offset(14, 14, 14))) {
					nether.setBlock(at, (at.getY() <= SURFACE ? Blocks.LAVA : Blocks.AIR).defaultBlockState(), Block.UPDATE_CLIENTS);
				}
				for (int y = head.getY(); y < 122; y++) nether.setBlock(head.atY(y), Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS);
				nether.setBlock(head, Blocks.PLAYER_HEAD.defaultBlockState(), Block.UPDATE_CLIENTS);
				DeadReckoning.go(player, GlobalPos.of(Level.NETHER, head), "test");
				check(player.level() == nether && player.blockPosition().distManhattan(head) <= 2,
					"a head at " + head.toShortString() + ", and the trip to it ended at " + player.blockPosition().toShortString());
				// Emptied: the head goes, what is under it does not.
				nether.removeBlock(head, false);
			});
			context.waitTicks(40);
			server.runOnServer(s -> {
				ServerPlayer player = connection.getServerPlayer();
				check(player.isAlive() && player.onGround() && !player.isInLava(), "after emptying the head the player is at " + player.blockPosition().toShortString() + (player.isInLava() ? " in lava" : ""));
			});
		}
		context.waitTicks(10);
	}

	private static void check(boolean condition, String message) {
		if (!condition) throw new AssertionError(message);
	}
}
