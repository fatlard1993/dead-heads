package justfatlard.dead_heads;

import java.util.ArrayList;
import java.util.List;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestServerContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.fabricmc.fabric.api.client.gametest.v1.world.TestWorldSave;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.Interaction;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.animal.sheep.Sheep;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.SkullBlock;
import net.minecraft.world.level.gamerules.GameRules;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.EntityHitResult;

/** A mob's whole body in place of its head: who leaves one, how it looks and lies, and that it is the head in every other way. */
public final class MobBodyRules implements FabricClientGameTest {
	private final List<String> wrong = new ArrayList<>();
	private ClientGameTestContext context;
	private TestServerContext server;
	private ServerLevel level;
	private ServerPlayer player;
	private BlockPos at;

	@Override
	public void runTest(ClientGameTestContext context) {
		if (!"full".equals(System.getProperty("pandorical.test.level"))) return;
		this.context = context;
		boolean body = DeadHeadsConfig.mobWholeBody(), limp = DeadHeadsConfig.mobRagdoll(), sharp = DeadHeadsConfig.sharpHarvest();
		int decay = DeadHeadsConfig.mobHeadDecaySeconds();
		try {
			TestWorldSave save = firstLife();
			context.waitTicks(10);
			restarted(save);
		} finally {
			DeadHeadsConfig.setMobWholeBody(body);
			DeadHeadsConfig.setMobRagdoll(limp);
			DeadHeadsConfig.setSharpHarvest(sharp);
			DeadHeadsConfig.setMobHeadDecaySeconds(decay);
		}
		context.waitTicks(10);
		if (!wrong.isEmpty()) throw new AssertionError("with mobs' whole bodies on: " + String.join("; ", wrong));
		System.out.println("[dead-heads test] PASSED MobBodyRules");
	}

	private TestWorldSave firstLife() {
		try (TestSingleplayerContext world = context.worldBuilder().create()) {
			server = world.getServer();
			var connection = world.getConnection();
			connection.waitForChunksRender();
			server.runCommand("gamemode survival @a");
			server.runCommand("time set noon");
			server.runOnServer(s -> {
				level = s.overworld();
				player = connection.getServerPlayer();
				level.getGameRules().set(GameRules.SPAWN_MOBS, false, s);
				level.getGameRules().set(DeadHeadsGameRules.MOB_HEADS, true, s);
				// All in one chunk, for the most that lie in one.
				BlockPos home = new BlockPos((player.getBlockX() >> 4 << 4) + 8, player.getBlockY() + 20, (player.getBlockZ() >> 4 << 4) + 8);
				for (BlockPos pos : BlockPos.betweenClosed(home.offset(-8, -1, -8), home.offset(7, -1, 7))) {
					level.setBlockAndUpdate(pos, Blocks.GRASS_BLOCK.defaultBlockState());
				}
				player.teleportTo(level, home.getX() + 0.5, home.getY(), home.getZ() - 1.5, java.util.Set.of(), 0, 35, true);
				at = home;
				DeadHeadsConfig.setMobRagdoll(false);
				DeadHeadsConfig.setSharpHarvest(false);
				DeadHeadsConfig.setMobHeadDecaySeconds(600);
			});
			context.waitTicks(20);

			set(false);
			kill(EntityTypes.COW, at, false);
			check(skull(at) && drawn(at).isEmpty(), "with the setting off, a cow left " + drawn(at));
			clear();

			set(true);
			for (EntityType<? extends Mob> type : List.of(EntityTypes.COW, EntityTypes.CREEPER, EntityTypes.SPIDER, EntityTypes.ZOMBIE, EntityTypes.VILLAGER, EntityTypes.ENDERMAN)) {
				kill(type, at, false);
				boolean onBack = type == EntityTypes.ZOMBIE || type == EntityTypes.VILLAGER || type == EntityTypes.ENDERMAN;
				check(skull(at), type + " left no head's block to hold its things");
				check(drawn(at).equals(type + (onBack ? " asleep" : " dead")), type + " is drawn as: " + drawn(at));
				check(server.computeOnServer(s -> level.getEntitiesOfClass(Mob.class, new AABB(at).inflate(4)).isEmpty()), type + " is an entity on the server too");
				clear();
				check(drawn(at).isEmpty(), type + " still lies there with its head gone: " + drawn(at));
			}

			kill(EntityTypes.SHEEP, at, true);
			check(lamb().equals(DyeColor.PINK + " baby"), "a pink lamb lies there as: " + lamb());
			clear();

			kill(EntityTypes.SLIME, at, false);
			check(skull(at) && drawn(at).isEmpty(), "a slime left " + drawn(at));
			clear();

			// A cow lies in the one block it stood in. These are too long, or too broad.
			for (EntityType<? extends Mob> type : List.of(EntityTypes.ZOMBIE, EntityTypes.HORSE)) {
				walls(true);
				kill(type, at, false);
				check(skull(at) && drawn(at).isEmpty(), "with no room, " + type + " left " + drawn(at));
				walls(false);
				clear();
			}

			kill(EntityTypes.COW, at, false);
			clickBody();
			check(!skull(at) && has() == 1 && drawn(at).isEmpty(), "a click on the body: beef " + has() + ", left " + drawn(at));
			clear();
			server.runOnServer(s -> DeadHeadsConfig.setSharpHarvest(true));
			kill(EntityTypes.COW, at, false);
			clickBody();
			check(skull(at) && has() == 0 && !drawn(at).isEmpty(), "a bare hand took a cow's beef off its body");
			server.runOnServer(s -> player.getInventory().setItem(player.getInventory().getSelectedSlot(), new ItemStack(Items.IRON_SWORD)));
			context.waitTicks(5);
			clickBody();
			check(!skull(at) && has() == 1 && drawn(at).isEmpty(), "a sword on the body: beef " + has() + ", left " + drawn(at));
			clear();
			server.runOnServer(s -> DeadHeadsConfig.setSharpHarvest(false));

			int most = server.computeOnServer(s -> {
				for (int i = 0; i < MobBodies.MOST_IN_CHUNK + 2; i++) die(EntityTypes.CHICKEN, at.offset(i % 4 * 3 - 6, 0, i / 4 * 4 - 2), false);
				return Bodies.mobsInChunk(level, at);
			});
			check(most == MobBodies.MOST_IN_CHUNK, most + " bodies lie in one chunk");
			clear();

			if (net.fabricmc.loader.api.FabricLoader.getInstance().isModLoaded("pandorical")) limpFall();
			server.runOnServer(s -> DeadHeadsConfig.setMobRagdoll(false));
			kill(EntityTypes.SHEEP, at, true);
			return world.getWorldSave();
		}
	}

	private void restarted(TestWorldSave save) {
		try (TestSingleplayerContext again = save.open()) {
			server = again.getServer();
			again.getConnection().waitForChunksRender();
			server.runOnServer(s -> {
				level = s.overworld();
				player = again.getConnection().getServerPlayer();
			});
			context.waitTicks(20);
			check(drawn(at).equals(EntityTypes.SHEEP + " dead") && lamb().equals(DyeColor.PINK + " baby"), "after a restart, a pink lamb is drawn as: " + drawn(at) + ", " + lamb());
			server.runOnServer(s -> DeadHeadsConfig.setMobHeadDecaySeconds(1));
			context.waitTicks(60);
			check(!skull(at) && drawn(at).isEmpty(), "a body did not rot away: " + drawn(at));
		}
	}

	private String lamb() {
		return context.computeOnClient(client -> client.level.getEntitiesOfClass(Sheep.class, new AABB(at).inflate(3)).stream()
			.map(one -> one.getColor() + (one.isBaby() ? " baby" : " grown")).findFirst().orElse("none"));
	}

	private void limpFall() {
		server.runOnServer(s -> {
			DeadHeadsConfig.setMobRagdoll(true);
			die(EntityTypes.COW, at, false);
		});
		context.waitTicks(4);
		check(context.computeOnClient(client -> justfatlard.pandorical.client.body.Ragdolls.falling()) == 1, "a cow did not fall limp to its body");
		check(hiddenFigures() == 1, "the body lies there before the fall is over");
		context.waitTicks(140);
		check(hiddenFigures() == 0 && drawn(at).equals(EntityTypes.COW + " dead"), "the fall did not end as the body: " + drawn(at));
		check(context.computeOnClient(client -> justfatlard.pandorical.client.body.Ragdolls.covered(client.level, at)), "the skull shows through the body");
		clear();
	}

	private long hiddenFigures() {
		return context.computeOnClient(client -> client.level.getEntitiesOfClass(Mob.class, new AABB(at).inflate(3)).stream()
			.filter(one -> justfatlard.pandorical.client.body.Ragdolls.lies(one) && justfatlard.pandorical.client.body.Ragdolls.hidden(one)).count());
	}

	private void set(boolean on) {
		server.runOnServer(s -> DeadHeadsConfig.setMobWholeBody(on));
	}

	private void kill(EntityType<? extends Mob> type, BlockPos where, boolean pinkLamb) {
		server.runOnServer(s -> die(type, where, pinkLamb));
		context.waitTicks(45);
	}

	/** A death at a player's hand, with one thing of its own to drop whatever its loot comes to. */
	private void die(EntityType<? extends Mob> type, BlockPos where, boolean pinkLamb) {
		Mob mob = type.create(level, EntitySpawnReason.COMMAND);
		mob.snapTo(where.getX() + 0.5, where.getY(), where.getZ() + 0.5, 0, 0);
		mob.setNoAi(true);
		if (mob instanceof Sheep sheep) sheep.setColor(DyeColor.PINK);
		if (pinkLamb) mob.setBaby(true);
		level.addFreshEntity(mob);
		mob.hurtServer(level, level.damageSources().playerAttack(player), 0.01F);
		MobHeads.beginCapture(mob);
		mob.spawnAtLocation(level, new ItemStack(Items.BEEF));
		MobHeads.endCapture(mob);
		mob.setHealth(0F);
		mob.level().broadcastEntityEvent(mob, net.minecraft.world.entity.EntityEvent.DEATH);
		Falls.onDeath(mob, level.damageSources().playerAttack(player));
	}

	private void clickBody() {
		boolean clicked = context.computeOnClient(client -> {
			for (Entity one : client.level.getEntitiesOfClass(Entity.class, new AABB(at).inflate(2))) {
				if (!(one instanceof Interaction)) continue;
				client.gameMode.interact(client.player, one, new EntityHitResult(one, one.position()), InteractionHand.MAIN_HAND);
				return true;
			}
			return false;
		});
		check(clicked, "there is nothing to click on the body");
		context.waitTicks(5);
	}

	/** What a client has lying here, and how. */
	private String drawn(BlockPos where) {
		return context.computeOnClient(client -> String.join(", ", client.level.getEntitiesOfClass(Mob.class, new AABB(where).inflate(3.2)).stream()
			.map(one -> one.getType() + (one.hasPose(Pose.SLEEPING) ? " asleep" : one.isDeadOrDying() ? " dead" : " standing")).toList()));
	}

	private boolean skull(BlockPos where) {
		return server.computeOnServer(s -> level.getBlockState(where).getBlock() instanceof SkullBlock);
	}

	private int has() {
		return server.computeOnServer(s -> player.getInventory().countItem(Items.BEEF));
	}

	private void walls(boolean up) {
		server.runOnServer(s -> {
			for (BlockPos pos : BlockPos.betweenClosed(at.offset(-1, 0, -1), at.offset(1, 0, 1))) {
				if (!pos.equals(at)) level.setBlockAndUpdate(pos, (up ? Blocks.STONE : Blocks.AIR).defaultBlockState());
			}
		});
	}

	private void clear() {
		server.runOnServer(s -> {
			for (BlockPos pos : BlockPos.betweenClosed(at.offset(-8, 0, -8), at.offset(7, 3, 7))) {
				if (level.getBlockState(pos).getBlock() instanceof SkullBlock) level.removeBlock(pos, false);
			}
			DeadHeadManager.forgetIn(level.dimension());
			level.getEntitiesOfClass(Entity.class, new AABB(at).inflate(12), one -> !(one instanceof net.minecraft.world.entity.player.Player)).forEach(Entity::discard);
			player.getInventory().clearContent();
		});
		context.waitTicks(5);
	}

	private void check(boolean ok, String otherwise) {
		if (!ok) wrong.add(otherwise);
	}
}
