package justfatlard.dead_heads.gametest;

import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import justfatlard.dead_heads.DeadHeadManager;
import justfatlard.dead_heads.Footing;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.level.TicketType;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;

/** A player, a head or a head's old place where the land is still on its way is no reason for the server to stop and make it. */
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
				heads(server, level);
			});
		}
		System.out.println("[dead-heads test] PASSED NoWaitForLand");
	}

	/** A head standing on it, one that sailed from it before a crash, and one standing beside it: one at a time, since waiting for any land gives all of it the time to be made. */
	private static void heads(MinecraftServer server, ServerLevel level) {
		try {
			Map<Object, Object> entries = map("entries"), aboard = map("aboard");
			// Old enough to rot, so the one beside the land is taken away.
			Object rotten = entry();
			BlockPos on = asked(level, 1, false);
			entries.put(place(level, on), rotten);
			try {
				second(server, level, on, "a head stands on");
				if (!entries.containsKey(place(level, on))) throw new AssertionError("a head was forgotten before its land was there");
			} finally {
				entries.remove(place(level, on));
			}

			BlockPos from = asked(level, 2, false);
			Object sailed = entry();
			field(sailed.getClass(), "left").set(sailed, new LinkedHashSet<>(List.of(place(level, from))));
			Object head = make("DeadHeadManager$Aboard", sailed, place(level, from), 0);
			field(head.getClass(), "unsure").set(head, true);
			UUID ship = UUID.randomUUID();
			aboard.put(ship, head);
			try {
				second(server, level, from, "a head sailed from");
				if (!aboard.containsKey(ship)) throw new AssertionError("a head at sea was forgotten before the land it left was there");
			} finally {
				aboard.remove(ship);
			}

			BlockPos beside = asked(level, 3, true);
			Object standing = place(level, beside.west());
			level.setBlock(beside.west(), Blocks.ZOMBIE_HEAD.defaultBlockState(), Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
			entries.put(standing, rotten);
			try {
				second(server, level, beside, "beside a head");
				if (!entries.containsKey(standing)) throw new AssertionError("a head rotted before the land beside it was there");
				for (int x = -1; x <= 0; x++) for (int z = -1; z <= 1; z++) level.getChunk(beside.offset(x * 16, 0, z * 16));
				for (int tick = 0; tick < 20; tick++) DeadHeadManager.tick(server);
				if (entries.containsKey(standing)) throw new AssertionError("a head did not rot once the land beside it was there");
			} finally {
				entries.remove(standing);
			}
		} catch (ReflectiveOperationException e) {
			throw new AssertionError(e);
		}
	}

	/** The heads are looked over once a second. */
	private static void second(MinecraftServer server, ServerLevel level, BlockPos unmade, String where) {
		if (made(level, unmade)) throw new AssertionError("the land came before anything asked, so this shows nothing");
		for (int tick = 0; tick < 20; tick++) DeadHeadManager.tick(server);
		if (made(level, unmade)) throw new AssertionError("the server stopped to make the land " + where);
	}

	/** The first block, seen from the west, of land asked for and not made; at an edge, the land west of it is made. */
	private static BlockPos asked(ServerLevel level, int place, boolean edge) {
		BlockPos at = new BlockPos(2 * UNMADE + 1600 * place, 120, 8);
		if (edge) level.getChunk(at.west());
		level.getChunkSource().addTicketWithRadius(TicketType.PORTAL, ChunkPos.containing(at), 2);
		level.getChunkSource().tick(() -> false, false);
		if (!level.hasChunkAt(at) || made(level, at)) throw new AssertionError("the land at " + at + " is not on its way, so this shows nothing");
		return at;
	}

	private static boolean made(ServerLevel level, BlockPos at) {
		return level.getChunkSource().getChunkNow(at.getX() >> 4, at.getZ() >> 4) != null;
	}

	private static Object entry() throws ReflectiveOperationException {
		return make("DeadHeadManager$DeadHeadEntry", null, "", List.of(), 0L, true, true);
	}

	private static Object place(ServerLevel level, BlockPos pos) throws ReflectiveOperationException {
		return make("DeadHeadManager$DimPos", level.dimension().identifier().toString(), pos);
	}

	private static Object make(String type, Object... with) throws ReflectiveOperationException {
		Constructor<?> make = Class.forName("justfatlard.dead_heads." + type).getDeclaredConstructors()[0];
		make.setAccessible(true);
		return make.newInstance(with);
	}

	private static Field field(Class<?> of, String name) throws ReflectiveOperationException {
		Field field = of.getDeclaredField(name);
		field.setAccessible(true);
		return field;
	}

	@SuppressWarnings("unchecked")
	private static Map<Object, Object> map(String name) throws ReflectiveOperationException {
		return (Map<Object, Object>) field(DeadHeadManager.class, name).get(null);
	}
}
