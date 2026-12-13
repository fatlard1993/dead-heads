package justfatlard.dead_heads;

import java.lang.reflect.Method;
import java.util.List;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestServerConnection;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestServerContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.boss.enderdragon.EnderDragon;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.gamerules.GameRules;
import net.minecraft.world.phys.AABB;

/** The dragon that kills a player flies through their head rather than erasing it. */
public final class DragonDeaths implements FabricClientGameTest {

	@Override
	public void runTest(ClientGameTestContext context) {
		try (TestSingleplayerContext world = context.worldBuilder().create()) {
			TestServerContext server = world.getServer();
			TestServerConnection connection = world.getConnection();
			connection.waitForChunksRender();
			server.runCommand("gamemode survival @a");
			context.waitTicks(5);

			server.runOnServer(s -> {
				ServerPlayer player = connection.getServerPlayer();
				ServerLevel level = s.overworld();
				level.getGameRules().set(GameRules.MOB_GRIEFING, true, s);

				BlockPos spawn = player.blockPosition();
				player.teleportTo(level, spawn.getX() + 16.5, spawn.getY() + 20, spawn.getZ() + 0.5, java.util.Set.of(), 0, 0, true);
				DeadHeadManager.handleDeath(player, List.of(Kept.loose(new ItemStack(Items.DIAMOND))), List.of());
				BlockPos head = DeadHeadManager.headsOf(player.getUUID()).get(0).pos();
				player.teleportTo(level, spawn.getX() + 0.5, spawn.getY(), spawn.getZ() + 0.5, java.util.Set.of(), 0, 0, true);
				check(level.getBlockState(head).is(Blocks.PLAYER_HEAD), "no head was placed to test against");

				// Beside the head, so the same sweep that spares it is seen to clear something
				BlockPos dirt = head.east();
				level.setBlockAndUpdate(dirt, Blocks.DIRT.defaultBlockState());

				EnderDragon dragon = EntityTypes.ENDER_DRAGON.create(level, EntitySpawnReason.COMMAND);
				check(dragon != null, "no dragon could be made");
				sweep(dragon, level, new AABB(head).minmax(new AABB(dirt)));

				check(level.getBlockState(dirt).isAir(), "the dragon's sweep cleared nothing: the test is testing nothing");
				check(level.getBlockState(head).is(Blocks.PLAYER_HEAD), "the dragon erased the head");
				check(DeadHeadManager.isPlayerHead(level, head), "the head's record went with it");
			});
		}
		context.waitTicks(10);
	}

	/** The dragon's own block-clearing pass, the one it runs over its body every tick. */
	private static void sweep(EnderDragon dragon, ServerLevel level, AABB box) {
		try {
			Method checkWalls = EnderDragon.class.getDeclaredMethod("checkWalls", ServerLevel.class, AABB.class);
			checkWalls.setAccessible(true);
			checkWalls.invoke(dragon, level, box);
		} catch (ReflectiveOperationException e) {
			throw new AssertionError("could not run the dragon's sweep", e);
		}
	}

	private static void check(boolean condition, String message) {
		if (!condition) throw new AssertionError(message);
	}
}
