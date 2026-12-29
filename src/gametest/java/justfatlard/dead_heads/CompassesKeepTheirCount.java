package justfatlard.dead_heads;

import justfatlard.dead_heads.integration.CompassSlot;
import justfatlard.pandorical.api.PandoricalApi;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;

/**
 * Compasses moved out of Map++'s slot, to make way for a death compass, into a pack with room for only
 * some of them are as many as they were: the rest keep the slot. Map++ is loaded beside it with
 * -Ptest.addMods; without it there is no slot, and this says so and leaves.
 */
public final class CompassesKeepTheirCount implements FabricClientGameTest {
	private static final int COMPASS_SLOT = 1;

	@Override
	public void runTest(ClientGameTestContext context) {
		if (!FabricLoader.getInstance().isModLoaded("map-plus-plus") || !FabricLoader.getInstance().isModLoaded("pandorical")) {
			System.out.println("[dead-heads test] SKIPPED CompassesKeepTheirCount: Map++ is not loaded");
			return;
		}
		try (TestSingleplayerContext world = context.worldBuilder().create()) {
			world.getConnection().waitForChunksRender();
			world.getServer().runOnServer(server -> {
				ServerPlayer player = world.getConnection().getServerPlayer();
				Identifier slots = namespace();
				player.setGameMode(GameType.SURVIVAL);
				for (int slot = 0; slot < 36; slot++) player.getInventory().setItem(slot, new ItemStack(slot == 9 ? Items.COMPASS : Items.COBBLESTONE, slot == 9 ? 60 : 64));
				PandoricalApi.playerInventory().setSlot(player, slots, COMPASS_SLOT, new ItemStack(Items.COMPASS, 10));
				boolean taken = CompassSlot.offer(player, new ItemStack(Items.RECOVERY_COMPASS));
				ItemStack kept = PandoricalApi.playerInventory().getSlot(player, slots, COMPASS_SLOT);
				int carried = player.getInventory().countItem(Items.COMPASS);
				if (taken || !kept.is(Items.COMPASS) || carried + kept.getCount() != 70) {
					throw new AssertionError("60 compasses in the pack and 10 in the slot came to " + carried + " and " + kept + (taken ? ", and the new one was put in" : ""));
				}
			});
		}
		context.waitTicks(10);
		System.out.println("[dead-heads test] PASSED CompassesKeepTheirCount");
	}

	/** Map++ is built against, and is no part of what a test compiles with. */
	/** What lies in the slot Map++ gives a compass, which is no part of the pack. Nothing, without Map++. */
	static ItemStack inTheSlot(ServerPlayer player) {
		return FabricLoader.getInstance().isModLoaded("map-plus-plus") ? PandoricalApi.playerInventory().getSlot(player, namespace(), COMPASS_SLOT) : ItemStack.EMPTY;
	}

	private static Identifier namespace() {
		try {
			return (Identifier) Class.forName("justfatlard.map_plus_plus.Main").getField("SLOTS_NAMESPACE").get(null);
		} catch (ReflectiveOperationException e) {
			throw new AssertionError("Map++ no longer names its slots", e);
		}
	}
}
