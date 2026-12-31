package justfatlard.dead_heads;

import java.io.IOException;
import java.lang.reflect.Field;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.UUID;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestServerConnection;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestServerContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.nbt.NbtAccounter;
import net.minecraft.nbt.NbtIo;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.storage.LevelResource;

/**
 * A head made while the disk is full reaches the file once there is room, with no other head made
 * or opened to prompt it: the server that ran out of room forgot there was anything to save, and
 * would have lost it at the next restart. So does what goes in the file beside the heads: a villager's
 * errand, and what was sent home by mail.
 */
public final class SavesAgain implements FabricClientGameTest {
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
			server.runOnServer(s -> {
				DeadHeadManager.handleDeath(connection.getServerPlayer(), List.of(Kept.loose(new ItemStack(Items.DIAMOND))), List.of());
				UUID somebody = UUID.randomUUID();
				LostHeads.begin(somebody, new LostHeads.Search(GlobalPos.of(Level.OVERWORLD, BlockPos.ZERO), 1L, "Sam", "", "", "Ro", somebody));
				SentHome.pack(new DeadHeadManager.DeadHeadEntry(somebody, "Sam", List.of(Kept.loose(new ItemStack(Items.DIAMOND))), 1L, false, true));
			});
			for (int time = 0; time < 3; time++) {
				halfMinuteOn(server);
				context.waitTicks(41);
				if (server.computeOnServer(s -> lastSave(false)) == 0 && time == 0) throw new AssertionError("no save was tried, so nothing here is tested");
			}
			if (saved(file, "entries") != 0) throw new AssertionError("the save went through with a folder in its way, so nothing here is tested");

			try {
				Files.delete(temporary.resolve("in-the-way"));
				Files.delete(temporary);
			} catch (IOException e) {
				throw new AssertionError(e);
			}
			for (int time = 0; saved(file, "entries") == 0; time++) {
				if (time == 40) throw new AssertionError("a head whose save failed was never saved once there was room");
				halfMinuteOn(server);
				context.waitTicks(41);
			}
			if (saved(file, "searches") == 0) throw new AssertionError("an errand whose save failed was never saved once there was room");
			if (saved(file, "sentHome") == 0) throw new AssertionError("things sent home whose save failed were never saved once there was room");
		}
	}

	/** Saves are at most every half minute, by the clock: as though the last was long ago, so that none is sat out. */
	private static void halfMinuteOn(TestServerContext server) {
		server.runOnServer(s -> lastSave(true));
	}

	private static long lastSave(boolean forget) {
		try {
			Field field = DeadHeadManager.class.getDeclaredField("lastSaveTimeMs");
			field.setAccessible(true);
			if (forget) field.setLong(null, 0);
			return field.getLong(null);
		} catch (ReflectiveOperationException e) {
			throw new AssertionError(e);
		}
	}

	private static int saved(Path file, String what) {
		if (!Files.exists(file)) return 0;
		try {
			return NbtIo.readCompressed(file, NbtAccounter.unlimitedHeap()).getListOrEmpty(what).size();
		} catch (IOException e) {
			throw new AssertionError(e);
		}
	}
}
