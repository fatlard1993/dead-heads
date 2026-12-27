package justfatlard.dead_heads;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestServerConnection;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestServerContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.SkullBlock;
import net.minecraft.world.level.gamerules.GameRules;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;

/** Meat and leather that come off an animal only with something sharp, and everything that does not ask for it. */
public final class SharpHarvest implements FabricClientGameTest {
	private final List<String> wrong = new ArrayList<>();
	private ServerLevel level;
	private ServerPlayer player;
	private BlockPos at;

	@Override
	public void runTest(ClientGameTestContext context) {
		if (!"full".equals(System.getProperty("pandorical.test.level"))) return;
		boolean before = DeadHeadsConfig.sharpHarvest();
		try (TestSingleplayerContext world = context.worldBuilder().create()) {
			TestServerContext server = world.getServer();
			TestServerConnection connection = world.getConnection();
			connection.waitForChunksRender();
			server.runCommand("gamemode survival @a");
			server.runCommand("time set noon");
			server.runOnServer(s -> {
				level = s.overworld();
				player = connection.getServerPlayer();
				level.getGameRules().set(GameRules.SPAWN_MOBS, false, s);
				BlockPos home = player.blockPosition().above(20);
				for (BlockPos pos : BlockPos.betweenClosed(home.offset(-6, -1, -6), home.offset(6, -1, 6))) {
					level.setBlockAndUpdate(pos, Blocks.GRASS_BLOCK.defaultBlockState());
				}
				player.teleportTo(level, home.getX() + 0.5, home.getY(), home.getZ() + 0.5, java.util.Set.of(), 0, 35, true);
				at = home.offset(0, 0, 2);
			});
			context.waitTicks(20);

			set(server, false, false);
			server.runOnServer(s -> {
				kill(EntityTypes.COW, Items.BEEF, Items.LEATHER);
				check(!skull() && lying(Items.BEEF) == 1, "with the setting off, a cow's beef did not fall");
				clear();
			});

			set(server, true, false);
			server.runOnServer(s -> {
				kill(EntityTypes.COW, Items.BEEF, Items.LEATHER, Items.SADDLE);
				check(skull(), "a cow left no skull");
				check(lying(Items.BEEF) == 0 && lying(Items.LEATHER) == 0, "a cow's meat or leather fell to the ground");
				check(lying(Items.SADDLE) == 1, "what is not cut did not fall: " + lying(Items.SADDLE));
				hold(new ItemStack(Items.STICK));
				check(click() == InteractionResult.FAIL && skull() && has(Items.BEEF) == 0, "a stick took a cow's meat");
				check(!player.gameMode.destroyBlock(at) && skull() && lying(Items.BEEF) == 0, "a stick broke a cow's skull open");
				DeadHeadManager.onServerStopping(s);
				DeadHeadManager.onServerStarted(s);
				check(click() == InteractionResult.FAIL && skull(), "after a restart, a stick took a cow's meat");
				hold(new ItemStack(Items.STONE_AXE));
				check(click() == InteractionResult.SUCCESS && !skull(), "an axe did not open a cow's skull");
				check(has(Items.BEEF) == 1 && has(Items.LEATHER) == 1, "an axe took " + has(Items.BEEF) + " beef and " + has(Items.LEATHER) + " leather");
				clear();

				kill(EntityTypes.COW, Items.BEEF);
				hold(new ItemStack(Items.IRON_SWORD));
				check(player.gameMode.destroyBlock(at) && lying(Items.BEEF) == 1, "a sword did not break a cow's skull open");
				clear();

				kill(EntityTypes.HOGLIN, Items.PORKCHOP, Items.LEATHER);
				check(!skull() && lying(Items.PORKCHOP) == 1, "a hoglin had to be cut up");
				clear();
				kill(EntityTypes.CHICKEN, Items.FEATHER);
				check(!skull() && lying(Items.FEATHER) == 1, "a chicken with no meat on it left a skull");
				clear();

				kill(EntityTypes.COW, Items.BEEF);
				DeadHeadsConfig.setSharpHarvest(false);
				hold(ItemStack.EMPTY);
				check(click() == InteractionResult.SUCCESS && has(Items.BEEF) == 1, "with the setting off again, a skull still asked for a blade");
				clear();
			});

			set(server, true, true);
			server.runOnServer(s -> {
				kill(EntityTypes.CHICKEN, Items.CHICKEN, Items.FEATHER);
				hold(new ItemStack(Items.STICK));
				check(lying(Items.FEATHER) == 0, "with mob heads on, feathers fell");
				check(click() == InteractionResult.SUCCESS && has(Items.FEATHER) == 1 && has(Items.CHICKEN) == 0 && skull(),
					"bare-handed, a chicken gave " + has(Items.FEATHER) + " feathers and " + has(Items.CHICKEN) + " meat");
				check(click() == InteractionResult.FAIL && has(Items.FEATHER) == 1, "the feathers came twice");
				hold(new ItemStack(Items.IRON_SWORD));
				check(click() == InteractionResult.SUCCESS && has(Items.CHICKEN) == 1 && has(Items.FEATHER) == 1 && !skull(), "a sword did not take what was left");
				clear();
				kill(EntityTypes.ZOMBIE, Items.ROTTEN_FLESH, Items.LEATHER);
				hold(ItemStack.EMPTY);
				check(click() == InteractionResult.SUCCESS && has(Items.LEATHER) == 1, "a zombie's head asked for a blade");
				clear();
			});

			// A real click, which the game follows with a throw of what is in hand.
			set(server, true, false);
			thrown(context, server, new ItemStack(Items.SNOWBALL, 4), false);
			for (String stone : List.of("flint", "obsidian")) {
				Item knife = BuiltInRegistries.ITEM.getValue(Identifier.parse("fletch_craft:" + stone + "_throwing_knife"));
				if (knife == Items.AIR) continue;
				System.out.println("[dead-heads test] with a real " + stone + " throwing knife");
				thrown(context, server, new ItemStack(knife, 4), true);
			}
			server.runOnServer(s -> {
				hold(new ItemStack(Items.SNOWBALL, 4));
				player.setXRot(-60);
				player.connection.teleport(player.getX(), player.getY(), player.getZ(), 0, -60);
			});
			context.waitTicks(10);
			context.getInput().pressKey(options -> options.keyUse);
			context.waitTicks(5);
			server.runOnServer(s -> check(player.getMainHandItem().getCount() == 3, "a snowball cannot be thrown any more"));
		} finally {
			DeadHeadsConfig.setSharpHarvest(before);
		}
		context.waitTicks(10);
		if (!wrong.isEmpty()) throw new AssertionError(String.join("; ", wrong));
		System.out.println("[dead-heads test] PASSED SharpHarvest");
	}

	private void thrown(ClientGameTestContext context, TestServerContext server, ItemStack stack, boolean sharp) {
		server.runOnServer(s -> {
			clear();
			kill(EntityTypes.COW, Items.BEEF);
			hold(stack.copy());
			Vec3 eyes = player.getEyePosition(), to = Vec3.atBottomCenterOf(at).add(0, 0.25, 0).subtract(eyes);
			player.connection.teleport(player.getX(), player.getY(), player.getZ(), 0,
				(float) -Math.toDegrees(Math.atan2(to.y, Math.sqrt(to.x * to.x + to.z * to.z))));
		});
		context.waitTicks(10);
		context.getInput().pressKey(options -> options.keyUse);
		context.waitTicks(3);
		if (!sharp) context.takeScreenshot("sharp-harvest-refused");
		context.waitTicks(5);
		server.runOnServer(s -> {
			check(player.getMainHandItem().getCount() == 4, "a click on a skull threw a " + stack.getItem());
			check(skull() != sharp && has(Items.BEEF) == (sharp ? 1 : 0), stack.getItem() + (sharp ? " did not cut" : " cut") + " the meat out");
		});
	}

	private void set(TestServerContext server, boolean sharp, boolean heads) {
		server.runOnServer(s -> {
			DeadHeadsConfig.setSharpHarvest(sharp);
			level.getGameRules().set(DeadHeadsGameRules.MOB_HEADS, heads, s);
			clear();
		});
	}

	/** Dies of a player's hand, dropping one of each through the window its loot would. */
	private void kill(EntityType<? extends Mob> type, Item... drops) {
		Mob mob = type.create(level, EntitySpawnReason.COMMAND);
		mob.snapTo(at.getX() + 0.5, at.getY(), at.getZ() + 0.5, 0, 0);
		mob.setNoAi(true);
		level.addFreshEntity(mob);
		mob.hurtServer(level, level.damageSources().playerAttack(player), 0.5F);
		check(MobHeads.shouldCapture(mob) == (DeadHeadsGameRules.mobHeadsEnabled(level) || Butchery.applies(mob)), type + " is taken for the wrong kind of kill");
		if (MobHeads.shouldCapture(mob)) MobHeads.beginCapture(mob);
		for (Item drop : drops) mob.spawnAtLocation(level, new ItemStack(drop));
		MobHeads.endCapture(mob);
		mob.discard();
	}

	private boolean skull() {
		return level.getBlockState(at).getBlock() instanceof SkullBlock;
	}

	private InteractionResult click() {
		return DeadHeadManager.onUseBlock(player, level, InteractionHand.MAIN_HAND, new BlockHitResult(Vec3.atCenterOf(at), Direction.UP, at, false));
	}

	private void hold(ItemStack stack) {
		player.getInventory().setSelectedSlot(0);
		player.getInventory().setItem(0, stack);
	}

	private int has(Item item) {
		return player.getInventory().countItem(item);
	}

	private int lying(Item item) {
		return level.getEntitiesOfClass(ItemEntity.class, new AABB(at).inflate(4), one -> one.getItem().is(item)).stream().mapToInt(one -> one.getItem().getCount()).sum();
	}

	private void clear() {
		DeadHeadManager.forgetIn(level.dimension());
		level.removeBlock(at, false);
		level.getEntitiesOfClass(ItemEntity.class, new AABB(at).inflate(8)).forEach(ItemEntity::discard);
		player.getInventory().clearContent();
	}

	private void check(boolean ok, String otherwise) {
		if (!ok) wrong.add(otherwise);
	}
}
