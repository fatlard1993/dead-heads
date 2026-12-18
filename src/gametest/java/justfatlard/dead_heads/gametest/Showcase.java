package justfatlard.dead_heads.gametest;

import java.util.List;
import justfatlard.dead_heads.DeadHeadManager;
import justfatlard.dead_heads.Kept;
import justfatlard.pandorical.gametest.Pictures;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestServerConnection;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestServerContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;

/**
 * The picture for the readme and the mod page: a player's head at the edge of a lava pool, where
 * they fell, holding everything they had, none of it in the lava.
 */
public final class Showcase implements FabricClientGameTest {
	private static final long SEED = 20261218L;

	@Override
	public void runTest(ClientGameTestContext context) {
		// Only a picture comes of this, so without -Ppictures its world is not built at all.
		if (!Pictures.wanted()) return;
		try (TestSingleplayerContext world = Pictures.world(context, SEED)) {
			TestServerContext server = world.getServer();
			TestServerConnection connection = world.getConnection();
			Pictures.stage(context, server, Pictures.AFTERNOON);

			BlockPos at = server.computeOnServer(s -> {
				BlockPos spawn = connection.getServerPlayer().blockPosition();
				BlockPos ground = Pictures.dryGround(s.overworld(), spawn.getX(), spawn.getZ(), 24);
				if (ground != null) Pictures.clearAround(s.overworld(), ground, 8, 8);
				return ground;
			});
			if (at == null) throw new AssertionError("no dry ground near spawn");
			int x = at.getX(), y = at.getY(), z = at.getZ();

			fill(server, x - 6, y - 2, z - 5, x + 6, y - 2, z + 8, "minecraft:dirt");
			fill(server, x - 6, y - 1, z - 5, x + 6, y - 1, z + 8, "minecraft:grass_block");
			fill(server, x - 6, y, z - 5, x + 6, y + 5, z + 8, "minecraft:air");
			// The pool it all would have gone into.
			fill(server, x - 3, y - 2, z - 3, x - 1, y - 1, z - 1, "minecraft:stone");
			fill(server, x - 3, y - 1, z - 3, x - 1, y - 1, z - 1, "minecraft:lava");

			server.runOnServer(s -> {
				ServerPlayer player = connection.getServerPlayer();
				// The head faces the way its player looked: north here turns its face south, to the camera.
				player.teleportTo(s.overworld(), x + 0.5, y, z + 0.5, java.util.Set.of(), 180, 0, true);
				DeadHeadManager.handleDeath(player, List.of(
					Kept.loose(new ItemStack(Items.DIAMOND_PICKAXE)),
					Kept.loose(new ItemStack(Items.IRON_CHESTPLATE)),
					Kept.loose(new ItemStack(Items.TORCH, 40)),
					Kept.loose(new ItemStack(Items.BREAD, 12))), List.of());
			});
			boolean placed = server.computeOnServer(s -> s.overworld().getBlockState(at).is(Blocks.PLAYER_HEAD));
			if (!placed) throw new AssertionError("no head was placed where the player fell");

			Vec3 head = Vec3.atBottomCenterOf(at).add(0, 0.25, 0);
			Pictures.look(server, head.add(0.9, -0.6, 2.6), head.add(-0.5, 0, -0.5));
			Pictures.shoot(context, connection, "dead-head");
		}
	}

	private static void fill(TestServerContext server, int x1, int y1, int z1, int x2, int y2, int z2, String block) {
		server.runCommand("fill %d %d %d %d %d %d %s".formatted(x1, y1, z1, x2, y2, z2, block));
	}
}
