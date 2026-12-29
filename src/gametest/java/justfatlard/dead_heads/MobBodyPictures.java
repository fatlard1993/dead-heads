package justfatlard.dead_heads;

import java.util.List;
import justfatlard.pandorical.api.PandoricalApi;
import justfatlard.pandorical.client.body.Ragdolls;
import justfatlard.pandorical.gametest.Pictures;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestServerConnection;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestServerContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.fabricmc.fabric.api.client.gametest.v1.screenshot.TestScreenshotOptions;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.animal.sheep.Sheep;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;

/** Mobs lying where they fell: one picture for the docs, and every kind that lies down, to look over. */
public final class MobBodyPictures implements FabricClientGameTest {
	private static final List<List<EntityType<? extends Mob>>> ROWS = List.of(
		List.of(EntityTypes.COW, EntityTypes.PIG, EntityTypes.SHEEP, EntityTypes.CHICKEN, EntityTypes.HORSE, EntityTypes.WOLF),
		List.of(EntityTypes.ZOMBIE, EntityTypes.SKELETON, EntityTypes.VILLAGER, EntityTypes.PIGLIN, EntityTypes.ENDERMAN, EntityTypes.IRON_GOLEM),
		List.of(EntityTypes.CREEPER, EntityTypes.SPIDER, EntityTypes.CAVE_SPIDER, EntityTypes.SILVERFISH, EntityTypes.CAT, EntityTypes.RABBIT),
		List.of(EntityTypes.LLAMA, EntityTypes.POLAR_BEAR, EntityTypes.HOGLIN, EntityTypes.TURTLE, EntityTypes.FOX, EntityTypes.CAMEL),
		List.of(EntityTypes.GOAT, EntityTypes.PANDA, EntityTypes.STRIDER, EntityTypes.ARMADILLO, EntityTypes.WITCH, EntityTypes.DROWNED));

	@Override
	public void runTest(ClientGameTestContext context) {
		if (!Pictures.wanted()) return;
		try (TestSingleplayerContext world = Pictures.world(context, 20261218L)) {
			TestServerContext server = world.getServer();
			TestServerConnection connection = world.getConnection();
			server.waitFor(s -> PandoricalApi.isContentReady(connection.getServerPlayer()));
			Pictures.stage(context, server, Pictures.AFTERNOON);
			BlockPos at = server.computeOnServer(s -> {
				BlockPos spawn = connection.getServerPlayer().blockPosition();
				BlockPos ground = Pictures.dryGround(s.overworld(), spawn.getX(), spawn.getZ(), 24);
				Pictures.clearAround(s.overworld(), ground, 12, 8);
				for (BlockPos pos : BlockPos.betweenClosed(ground.offset(-11, -1, -11), ground.offset(11, -1, 11))) {
					s.overworld().setBlockAndUpdate(pos, Blocks.GRASS_BLOCK.defaultBlockState());
				}
				for (BlockPos pos : BlockPos.betweenClosed(ground.offset(-11, 0, -11), ground.offset(11, 6, 11))) {
					s.overworld().setBlockAndUpdate(pos, Blocks.AIR.defaultBlockState());
				}
				return ground;
			});
			Vec3 middle = Vec3.atBottomCenterOf(at);

			for (int row = 0; row < ROWS.size(); row++) {
				List<EntityType<? extends Mob>> kinds = ROWS.get(row);
				server.runOnServer(s -> {
					for (int i = 0; i < kinds.size(); i++) lay(s.overworld(), kinds.get(i), at.offset(i % 3 * 4 - 4, 0, i / 3 * 4 - 3), 0, false);
				});
				Pictures.look(server, middle.add(0, 4.2, 6.5), middle.add(0, 0, -0.5));
				context.waitTicks(30);
				take(context, "mob-bodies-" + row);
				Pictures.look(server, middle.add(-4, 0.5, 3.6), middle.add(-4, 0.3, 1));
				context.waitTicks(10);
				take(context, "mob-bodies-" + row + "-low");
				if (row < 2) {
					Pictures.look(server, middle.add(0, 4.2, 6.5), middle.add(0, 0, -0.5));
					context.runOnClient(client -> Ragdolls.clear());
					context.waitTicks(10);
					take(context, "mob-bodies-" + row + "-without-pandorical");
				}
				clear(server, at);
				context.waitTicks(5);
			}

			server.runOnServer(s -> {
				lay(s.overworld(), EntityTypes.COW, at.offset(-1, 0, 0), 20, false);
				lay(s.overworld(), EntityTypes.SHEEP, at.offset(1, 0, 1), 200, false);
				lay(s.overworld(), EntityTypes.SHEEP, at.offset(2, 0, 2), 100, true);
				lay(s.overworld(), EntityTypes.ZOMBIE, at.offset(1, 0, -2), 90, false);
				lay(s.overworld(), EntityTypes.CREEPER, at.offset(-3, 0, -1), 300, false);
			});
			Pictures.look(server, middle.add(0.6, 2.1, 5), middle.add(-0.3, 0, 0));
			context.waitTicks(30);
			Pictures.shoot(context, connection, "mob-bodies");
			clear(server, at);
		}
	}

	private static void clear(TestServerContext server, BlockPos at) {
		server.runOnServer(s -> {
			for (BlockPos pos : BlockPos.betweenClosed(at.offset(-9, 0, -9), at.offset(9, 2, 9))) s.overworld().removeBlock(pos, false);
			DeadHeadManager.forgetIn(net.minecraft.world.level.Level.OVERWORLD);
		});
	}

	private static void lay(ServerLevel level, EntityType<? extends Mob> type, BlockPos at, float yaw, boolean baby) {
		Mob mob = type.create(level, EntitySpawnReason.COMMAND);
		mob.snapTo(at.getX() + 0.5, at.getY(), at.getZ() + 0.5, yaw, 0);
		mob.setYBodyRot(yaw);
		if (mob instanceof Sheep sheep) sheep.setColor(baby ? DyeColor.WHITE : DyeColor.PINK);
		if (baby) mob.setBaby(true);
		boolean before = DeadHeadsConfig.mobWholeBody(), limp = DeadHeadsConfig.mobRagdoll();
		DeadHeadsConfig.setMobWholeBody(true);
		DeadHeadsConfig.setMobRagdoll(true);
		if (!DeadHeadManager.handleMobDeath(mob, List.of(new ItemStack(Items.BONE)), false)) throw new AssertionError("no room for a " + type);
		DeadHeadsConfig.setMobWholeBody(before);
		DeadHeadsConfig.setMobRagdoll(limp);
	}

	private static void take(ClientGameTestContext context, String name) {
		context.runOnClient(client -> client.gui.hud.getChat().clearMessages(false));
		System.out.println("[dead-heads test] picture " + context.takeScreenshot(TestScreenshotOptions.of(name).withSize(Pictures.WIDTH, Pictures.HEIGHT).disableCounterPrefix()));
	}
}
