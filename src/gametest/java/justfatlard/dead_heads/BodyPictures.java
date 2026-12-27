package justfatlard.dead_heads;

import justfatlard.pandorical.api.BodyApi;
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
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;

/**
 * A body where somebody fell; and, for looking over, as other clients and times have it, and falls frame
 * by frame. The docs' picture of a fall is one of those frames: Pictures.shoot waits longer than a fall lasts.
 */
public final class BodyPictures implements FabricClientGameTest {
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
				Pictures.clearAround(s.overworld(), ground, 8, 8);
				for (BlockPos pos : BlockPos.betweenClosed(ground.offset(-7, -1, -7), ground.offset(7, -1, 7))) {
					s.overworld().setBlockAndUpdate(pos, Blocks.GRASS_BLOCK.defaultBlockState());
				}
				for (BlockPos pos : BlockPos.betweenClosed(ground.offset(-7, 0, -7), ground.offset(7, 5, 7))) {
					s.overworld().setBlockAndUpdate(pos, Blocks.AIR.defaultBlockState());
				}
				return ground;
			});
			Vec3 middle = Vec3.atBottomCenterOf(at);

			long now = System.currentTimeMillis();
			server.runOnServer(s -> BodyRules.put(s.overworld(), at, java.util.UUID.randomUUID(), now));
			Pictures.look(server, middle.add(1.4, 0.6, 2.4), middle.add(0.7, 0.1, 0));
			context.waitTicks(20);
			Pictures.shoot(context, connection, "body");
			context.runOnClient(client -> Ragdolls.clear());
			take(context, "body-without-pandorical");
			server.runOnServer(s -> BodyRules.put(s.overworld(), at, java.util.UUID.randomUUID(), now - 3_600_000L));
			context.waitTicks(40);
			take(context, "body-unlocked");
			context.runOnClient(client -> Ragdolls.clear());
			take(context, "body-unlocked-without-pandorical");
			server.runOnServer(s -> {
				DeadHeadManager.forgetIn(net.minecraft.world.level.Level.OVERWORLD);
				s.overworld().removeBlock(at, false);
			});

			server.runOnServer(s -> s.overworld().setBlockAndUpdate(at, Blocks.SKELETON_SKULL.defaultBlockState()
				.setValue(net.minecraft.world.level.block.SkullBlock.ROTATION, 9)));
			Pictures.carry(server, connection, new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.STICK));
			Pictures.look(server, middle.add(0.3, 0.7, 2.2), middle.add(0, 0.25, 0));
			context.waitTicks(100);
			context.runOnClient(client -> client.gui.hud.toggle());
			server.runOnServer(s -> Butchery.explain(connection.getServerPlayer()));
			context.waitTicks(5);
			take(context, "sharp-harvest");
			context.runOnClient(client -> client.gui.hud.toggle());
			server.runOnServer(s -> s.overworld().removeBlock(at, false));

			Pictures.look(server, middle.add(0.4, 0.9, 3.4), middle.add(0.4, 0.5, 0));
			context.waitTicks(20);
			fall(context, server, at, EntityTypes.MANNEQUIN, "ragdoll");
			fall(context, server, at, EntityTypes.ZOMBIE, "ragdoll-zombie");
			fall(context, server, at, EntityTypes.COW, "ragdoll-cow");
		}
	}

	private static void fall(ClientGameTestContext context, TestServerContext server, BlockPos at, EntityType<? extends LivingEntity> type, String name) {
		int id = server.computeOnServer(s -> {
			ServerLevel level = s.overworld();
			LivingEntity one = type.create(level, EntitySpawnReason.COMMAND);
			one.snapTo(at.getX() - 0.3, at.getY(), at.getZ() + 0.5, 60, 0);
			one.setYBodyRot(60);
			one.setYHeadRot(60);
			if (one instanceof Mob mob) mob.setNoAi(true);
			level.addFreshEntity(one);
			return one.getId();
		});
		context.waitTicks(20);
		server.runOnServer(s -> {
			LivingEntity one = (LivingEntity) s.overworld().getEntity(id);
			PandoricalApi.bodies().fall(one, new Vec3(0.2, 0.24, 0.02), BodyApi.Landing.FADES);
			one.setHealth(0F);
		});
		for (int frame = 0; frame < 9; frame++) {
			context.waitTicks(frame < 5 ? 3 : 9);
			take(context, name + "-" + frame);
		}
		context.waitTicks(80);
	}

	private static void take(ClientGameTestContext context, String name) {
		context.runOnClient(client -> client.gui.hud.getChat().clearMessages(false));
		System.out.println("[dead-heads test] picture " + context.takeScreenshot(TestScreenshotOptions.of(name).withSize(Pictures.WIDTH, Pictures.HEIGHT).disableCounterPrefix()));
	}
}
