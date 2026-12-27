package justfatlard.dead_heads;

import java.util.ArrayList;
import java.util.List;
import justfatlard.pandorical.client.body.Ragdolls;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestServerConnection;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestServerContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.entity.ClientMannequin;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.gamerules.GameRules;

/**
 * Who falls limp, by the two settings, and what the fall comes to: a head uncovered, or the body that
 * lies there from then on.
 */
public final class LimpFalls implements FabricClientGameTest {
	private final List<String> wrong = new ArrayList<>();

	@Override
	public void runTest(ClientGameTestContext context) {
		if (!FabricLoader.getInstance().isModLoaded("pandorical") || !"full".equals(System.getProperty("pandorical.test.level"))) return;
		boolean body = DeadHeadsConfig.wholeBody(), players = DeadHeadsConfig.ragdoll(), mobs = DeadHeadsConfig.mobRagdoll();
		try (TestSingleplayerContext world = context.worldBuilder().create()) {
			TestServerContext server = world.getServer();
			TestServerConnection connection = world.getConnection();
			connection.waitForChunksRender();
			server.waitFor(s -> justfatlard.pandorical.api.PandoricalApi.isContentReady(connection.getServerPlayer()));
			server.runCommand("gamemode survival @a");
			server.runOnServer(s -> s.overworld().getGameRules().set(GameRules.SPAWN_MOBS, false, s));
			BlockPos home = server.computeOnServer(s -> connection.getServerPlayer().blockPosition());

			set(false, false, false);
			check(mobDies(context, server, home.offset(4, 0, 4)) == 0, "a mob fell limp with both settings off");
			check(playerDies(context, server, connection, home) == 0, "a player fell limp with both settings off");
			respawn(context);

			set(false, false, true);
			check(mobDies(context, server, home.offset(4, 0, 4)) == 1, "a mob did not fall limp with mobs on");
			context.waitTicks(140);
			check(falling(context) == 0, "a mob's body never faded");
			check(playerDies(context, server, connection, home) == 0, "a player fell limp with only mobs on");
			respawn(context);

			set(false, true, false);
			check(mobDies(context, server, home.offset(4, 0, 4)) == 0, "a mob fell limp with only players on");
			check(playerDies(context, server, connection, home) == 1, "a player did not fall limp with players on");
			BlockPos head = newest(server, connection);
			check(context.computeOnClient(client -> Ragdolls.covered(client.level, head)), "the head shows while the body it came from is still falling");
			check(server.computeOnServer(s -> DeadHeadManager.isProtected(s.overworld(), head)), "the head was not there from the moment of the death");
			context.waitTicks(140);
			check(falling(context) == 0, "a player's body never faded");
			check(!context.computeOnClient(client -> Ragdolls.covered(client.level, head)), "the head never showed");
			respawn(context);

			set(true, true, false);
			check(playerDies(context, server, connection, home.offset(8, 0, 0)) == 1, "a player did not fall limp with bodies on");
			BlockPos under = newest(server, connection);
			String early = context.computeOnClient(client -> figures(client, under, true) + "/" + figures(client, under, false));
			check(early.equals("0/1"), "the body lies there before the fall is over: shown/hidden " + early);
			context.waitTicks(140);
			String late = context.computeOnClient(client -> figures(client, under, true) + "/" + figures(client, under, false));
			check(falling(context) == 0 && late.equals("1/0"), "the fall did not end as the body: shown/hidden " + late);
			check(context.computeOnClient(client -> Ragdolls.covered(client.level, under)), "the head's block shows through the body");
			respawn(context);

			server.runOnServer(s -> s.overworld().getGameRules().set(GameRules.KEEP_INVENTORY, true, s));
			check(playerDies(context, server, connection, home.offset(0, 0, 8)) == 1, "a player who keeps everything did not fall limp");
			context.waitTicks(140);
			check(falling(context) == 0, "a fall that leaves nothing never faded");
			respawn(context);
		} finally {
			set(body, players, mobs);
		}
		context.waitTicks(10);
		if (!wrong.isEmpty()) throw new AssertionError(String.join("; ", wrong));
		System.out.println("[dead-heads test] PASSED LimpFalls");
	}

	private static void set(boolean body, boolean players, boolean mobs) {
		DeadHeadsConfig.setWholeBody(body);
		DeadHeadsConfig.setRagdoll(players);
		DeadHeadsConfig.setMobRagdoll(mobs);
	}

	private static int figures(net.minecraft.client.Minecraft client, BlockPos head, boolean shown) {
		int found = 0;
		for (var one : client.level.entitiesForRendering()) {
			if (one instanceof ClientMannequin && one.blockPosition().closerThan(head, 3) && Ragdolls.hidden(one) != shown) found++;
		}
		return found;
	}

	private static int mobDies(ClientGameTestContext context, TestServerContext server, BlockPos at) {
		int id = server.computeOnServer(s -> {
			Mob mob = EntityTypes.ZOMBIE.create(s.overworld(), EntitySpawnReason.COMMAND);
			mob.snapTo(at.getX() + 0.5, at.getY(), at.getZ() + 0.5, 0, 0);
			mob.setNoAi(true);
			s.overworld().addFreshEntity(mob);
			return mob.getId();
		});
		context.waitTicks(10);
		server.runOnServer(s -> ((Mob) s.overworld().getEntity(id)).hurtServer(s.overworld(), s.overworld().damageSources().generic(), 1000F));
		context.waitTicks(3);
		return falling(context);
	}

	private static int playerDies(ClientGameTestContext context, TestServerContext server, TestServerConnection connection, BlockPos at) {
		server.runOnServer(s -> {
			ServerPlayer player = connection.getServerPlayer();
			player.teleportTo(s.overworld(), at.getX() + 0.5, at.getY(), at.getZ() + 0.5, java.util.Set.of(), 0, 0, true);
			player.getInventory().clearContent();
			player.getInventory().add(new ItemStack(Items.DIAMOND));
		});
		context.waitTicks(10);
		server.runOnServer(s -> connection.getServerPlayer().kill(s.overworld()));
		context.waitTicks(3);
		return falling(context);
	}

	private static int falling(ClientGameTestContext context) {
		return context.computeOnClient(client -> Ragdolls.falling());
	}

	private static BlockPos newest(TestServerContext server, TestServerConnection connection) {
		return server.computeOnServer(s -> DeadHeadManager.headsOf(connection.getServerPlayer().getUUID()).getFirst().pos());
	}

	private static void respawn(ClientGameTestContext context) {
		context.runOnClient(client -> client.player.respawn());
		context.waitTicks(20);
	}

	private void check(boolean ok, String otherwise) {
		if (!ok) wrong.add(otherwise);
	}
}
