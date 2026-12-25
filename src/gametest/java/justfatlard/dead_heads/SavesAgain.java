package justfatlard.dead_heads;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestServerConnection;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestServerContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.nbt.NbtAccounter;
import net.minecraft.nbt.NbtIo;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.storage.LevelResource;

/**
 * A head made while the disk is full reaches the file once there is room, with no other head made
 * or opened to prompt it: the server that ran out of room forgot there was anything to save, and
 * would have lost it at the next restart.
 */
public final class SavesAgain implements FabricClientGameTest {
	/** Saves are at most every half minute, by the clock. */
	private static final long PATIENCE_MS = 50_000;

	@Override
	public void runTest(ClientGameTestContext context) {
		try (TestSingleplayerContext world = context.worldBuilder().create()) {
			TestServerContext server = world.getServer();
			TestServerConnection connection = world.getConnection();
			connection.waitForChunksRender();
			server.runCommand("gamemode survival @a");
			Path data = server.computeOnServer(s -> s.getWorldPath(LevelResource.ROOT).resolve("data"));
			Path file = data.resolve("dead-heads.dat"), temporary = data.resolve("dead-heads.dat.tmp");

			// A folder where the file is written first: the write fails, as it does with no room left.
			try {
				Files.createDirectories(temporary.resolve("in-the-way"));
			} catch (IOException e) {
				throw new AssertionError(e);
			}
			server.runOnServer(s -> DeadHeadManager.handleDeath(connection.getServerPlayer(),
				List.of(Kept.loose(new ItemStack(Items.DIAMOND))), List.of()));
			long until = System.currentTimeMillis() + PATIENCE_MS;
			while (System.currentTimeMillis() < until) context.waitTicks(20);
			if (heads(file) != 0) throw new AssertionError("the save went through with a folder in its way, so nothing here is tested");

			try {
				Files.delete(temporary.resolve("in-the-way"));
				Files.delete(temporary);
			} catch (IOException e) {
				throw new AssertionError(e);
			}
			until = System.currentTimeMillis() + PATIENCE_MS;
			while (heads(file) == 0) {
				if (System.currentTimeMillis() > until) throw new AssertionError("a head whose save failed was never saved once there was room");
				context.waitTicks(20);
			}
		}
	}

	private static int heads(Path file) {
		if (!Files.exists(file)) return 0;
		try {
			return NbtIo.readCompressed(file, NbtAccounter.unlimitedHeap()).getListOrEmpty("entries").size();
		} catch (IOException e) {
			throw new AssertionError(e);
		}
	}
}
