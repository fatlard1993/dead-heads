package justfatlard.dead_heads;

import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestServerConnection;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestServerContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.GlobalPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;

/**
 * A pack on loan (an arena's loadout, a lesson's props) goes in no head when its holder dies, and no
 * head is opened into one. Only where Pandorical is loaded, as in a run beside other mods: it is
 * Pandorical that says a pack is on loan, and alone this mod ships without it.
 */
public final class OnLoanHeads implements FabricClientGameTest {
	static final AtomicBoolean LENT = new AtomicBoolean();

	/** Names Pandorical, so it is reached only once Pandorical is known to be there. */
	private static final class Lender {
		static final AtomicBoolean REGISTERED = new AtomicBoolean();

		static void register() {
			if (REGISTERED.compareAndSet(false, true)) {
				justfatlard.pandorical.api.PandoricalApi.loans().register(player -> LENT.get() ? Component.literal("playing a test game") : null);
			}
		}
	}

	@Override
	public void runTest(ClientGameTestContext context) {
		if (!FabricLoader.getInstance().isModLoaded("pandorical")) return;
		if (!"full".equals(System.getProperty("pandorical.test.level"))) return;
		Lender.register();
		try (TestSingleplayerContext world = context.worldBuilder().create()) {
			TestServerContext server = world.getServer();
			TestServerConnection connection = world.getConnection();
			connection.waitForChunksRender();
			server.runCommand("gamemode survival @a");
			context.waitTicks(5);
			try {
				// Dying on loan: no head, so the loadout is not kept to be taken home.
				LENT.set(true);
				server.runOnServer(s -> {
					ServerPlayer player = connection.getServerPlayer();
					player.getInventory().clearContent();
					player.getInventory().add(new ItemStack(Items.DIAMOND, 5));
					player.kill(s.overworld());
				});
				context.waitTicks(5);
				check(server.computeOnServer(s -> DeadHeadManager.headsOf(connection.getServerPlayer().getUUID()).isEmpty()),
					"a head was placed for a death on loan");
				context.runOnClient(client -> client.player.respawn());
				context.waitTicks(20);
				LENT.set(false);

				// A head of the player's own, opened on loan: refused, and the head stays.
				BlockPos head = server.computeOnServer(s -> {
					ServerPlayer player = connection.getServerPlayer();
					player.getInventory().clearContent();
					DeadHeadManager.handleDeath(player, List.of(Kept.loose(new ItemStack(Items.EMERALD, 4))), List.of());
					List<GlobalPos> heads = DeadHeadManager.headsOf(player.getUUID());
					check(heads.size() == 1, "the test's own head was not placed: " + heads.size());
					return heads.get(0).pos();
				});
				LENT.set(true);
				server.runOnServer(s -> {
					ServerPlayer player = connection.getServerPlayer();
					InteractionResult result = DeadHeadManager.onUseBlock(player, player.level(), InteractionHand.MAIN_HAND,
						new BlockHitResult(Vec3.atCenterOf(head), Direction.UP, head, false));
					check(result == InteractionResult.FAIL, "opening a head on loan was not refused: " + result);
					check(player.getInventory().countItem(Items.EMERALD) == 0, "a head's things went into a pack on loan");
					check(!DeadHeadManager.headsOf(player.getUUID()).isEmpty(), "a head opened on loan was taken away");
				});
				LENT.set(false);
				server.runOnServer(s -> {
					ServerPlayer player = connection.getServerPlayer();
					DeadHeadManager.onUseBlock(player, player.level(), InteractionHand.MAIN_HAND,
						new BlockHitResult(Vec3.atCenterOf(head), Direction.UP, head, false));
					check(player.getInventory().countItem(Items.EMERALD) == 4, "the head could not be opened once the loan was over");
				});
			} finally {
				LENT.set(false);
			}
		}
		context.waitTicks(10);
	}

	private static void check(boolean ok, String what) {
		if (!ok) throw new AssertionError(what);
	}
}
