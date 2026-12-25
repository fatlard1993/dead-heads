package justfatlard.dead_heads;

import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import justfatlard.dead_heads.DeadHeadManager.DeadHeadEntry;
import justfatlard.dead_heads.DeadHeadManager.DimPos;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestServerConnection;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestServerContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;

/**
 * A lock time of 0 is no lock: on a head made while it is set, and on one made and saved under a lock
 * before it was. A place with a lock time of its own, as an arena has, keeps it.
 */
public final class LocksOff implements FabricClientGameTest {
	/** Where the test's own arena is, while it has one. */
	private static volatile BlockPos arena;
	private static boolean asked;

	@Override
	public void runTest(ClientGameTestContext context) {
		if (!asked) DeadHeadManager.lockTimeAt((level, pos) -> pos.equals(arena) ? 5 : null);
		asked = true;
		int before = DeadHeadsConfig.lockDurationMinutes();
		List<String> wrong = new ArrayList<>();
		try (TestSingleplayerContext world = context.worldBuilder().create()) {
			TestServerContext server = world.getServer();
			TestServerConnection connection = world.getConnection();
			connection.waitForChunksRender();
			server.runCommand("gamemode survival @a");
			BlockPos old = server.computeOnServer(s -> connection.getServerPlayer().blockPosition().offset(3, 0, 0));
			BlockPos kept = old.offset(0, 0, 3);

			server.runOnServer(s -> {
				DeadHeadsConfig.setLockDurationMinutes(5);
				arena = kept;
				put(s.overworld(), old);
				put(s.overworld(), kept);
				DeadHeadManager.markDirty();
				DeadHeadManager.onServerStopping(s);
				DeadHeadManager.onServerStarted(s);
			});
			context.waitTicks(45);
			server.runOnServer(s -> {
				if (!DeadHeadManager.isProtected(s.overworld(), old)) throw new AssertionError("a new head is not locked at five minutes, so nothing here is tested");
				DeadHeadsConfig.setLockDurationMinutes(0);
			});
			context.waitTicks(45);
			server.runOnServer(s -> {
				ServerPlayer player = connection.getServerPlayer();
				ServerLevel level = s.overworld();
				if (DeadHeadManager.isProtected(level, old)) wrong.add("a head from before the lock was turned off is still locked");
				if (!level.getBlockState(old).is(Blocks.SKELETON_SKULL)) wrong.add("a head from before the lock was turned off does not look unlocked");
				player.getInventory().clearContent();
				DeadHeadManager.onUseBlock(player, level, InteractionHand.MAIN_HAND, new BlockHitResult(Vec3.atCenterOf(old), Direction.UP, old, false));
				if (player.getInventory().countItem(Items.DIAMOND) != 1) wrong.add("somebody else cannot empty a head from before the lock was turned off");
				if (!DeadHeadManager.isProtected(level, kept)) wrong.add("an arena's own lock went with the server's");

				DeadHeadManager.handleDeath(player, List.of(Kept.loose(new ItemStack(Items.EMERALD))), List.of());
				BlockPos fresh = DeadHeadManager.headsOf(player.getUUID()).getFirst().pos();
				if (DeadHeadManager.isProtected(level, fresh)) wrong.add("a head made with the lock off is locked");
				if (!level.getBlockState(fresh).is(Blocks.SKELETON_SKULL)) wrong.add("a head made with the lock off does not look unlocked");
			});
		} finally {
			arena = null;
			DeadHeadsConfig.setLockDurationMinutes(before);
		}
		if (!wrong.isEmpty()) throw new AssertionError(String.join("; ", wrong));
	}

	/** Somebody else's head, made this moment and locked. */
	@SuppressWarnings("unchecked")
	private static void put(ServerLevel level, BlockPos at) {
		level.setBlockAndUpdate(at, Blocks.PLAYER_HEAD.defaultBlockState());
		try {
			Field field = DeadHeadManager.class.getDeclaredField("entries");
			field.setAccessible(true);
			((Map<DimPos, DeadHeadEntry>) field.get(null)).put(new DimPos(level.dimension().identifier().toString(), at),
				new DeadHeadEntry(UUID.randomUUID(), "Sam", List.of(Kept.loose(new ItemStack(Items.DIAMOND))), System.currentTimeMillis(), false, false));
		} catch (ReflectiveOperationException e) {
			throw new AssertionError("cannot reach the record of heads", e);
		}
	}
}
