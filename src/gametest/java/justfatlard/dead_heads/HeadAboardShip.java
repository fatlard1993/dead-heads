package justfatlard.dead_heads;

import java.util.List;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.GlobalPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.SkullBlock;
import net.minecraft.world.phys.AABB;

/**
 * A filled head on the deck of a real Big Boats ship moored over the End's void, sailed out and back
 * and then to another mooring: everything it held is still in it, nothing is spilled on the way, and
 * the compass to it is kept and points at it. Then a cow's whole body goes with it, to a mooring where
 * she lies a quarter turn round: it still has its beef and lies the way the deck does. Needs {@code -Ptest.addMods} with Big Boats in it.
 */
public final class HeadAboardShip implements FabricClientGameTest {
	private static final int X = 3000, Z = 3000, DECK = 80, TOP = DECK + 1;

	@Override
	public void runTest(ClientGameTestContext context) {
		if (!FabricLoader.getInstance().isModLoaded("big-boats-justfatlard")) {
			System.out.println("[dead-heads test] SKIPPED HeadAboardShip: Big Boats is not loaded");
			return;
		}
		// Before a head can be carried, it is left standing at the mooring instead.
		boolean carries = HeadAboardShip.class.getClassLoader().getResource("justfatlard/dead_heads/HeadCarry.class") != null;
		try (TestSingleplayerContext world = context.worldBuilder().create()) {
			var server = world.getServer();
			var connection = world.getConnection();
			connection.waitForChunksRender();
			BlockPos head = new BlockPos(X + 2, TOP, Z + 2);
			server.runOnServer(s -> {
				ServerLevel end = s.getLevel(Level.END);
				for (int x = (X - 48) >> 4; x <= (X + 96) >> 4; x++) for (int z = (Z - 48) >> 4; z <= (Z + 48) >> 4; z++) end.setChunkForced(x, z, true);
				connection.getServerPlayer().setGameMode(GameType.SPECTATOR);
				to(connection.getServerPlayer(), end, TOP + 4);
			});
			context.waitTicks(40);
			for (String command : List.of(
					"fill %d %d %d %d %d %d minecraft:oak_planks".formatted(X - 3, DECK, Z - 4, X + 3, DECK, Z + 4),
					"setblock %d %d %d minecraft:spruce_log".formatted(X, TOP, Z - 4),
					"setblock %d %d %d big-boats-justfatlard:helm".formatted(X, TOP + 1, Z - 4),
					"summon big-boats-justfatlard:christening_bottle %d %d %d {Motion:[0.0,-0.4,0.0]}".formatted(X + 1, TOP + 6, Z - 1))) {
				server.runOnServer(s -> s.getCommands().performPrefixedCommand(s.createCommandSourceStack().withLevel(s.getLevel(Level.END)), command));
			}
			context.waitTicks(60);
			server.runOnServer(s -> {
				ServerPlayer player = connection.getServerPlayer();
				ServerLevel end = s.getLevel(Level.END);
				check(ship(s) != null, "no ship: the scene never christened");
				player.setGameMode(GameType.SURVIVAL);
				player.teleportTo(end, head.getX() + 0.5, head.getY(), head.getZ() + 0.5, java.util.Set.of(), 0, 0, true);
				DeadHeadManager.handleDeath(player, List.of(Kept.loose(new ItemStack(Items.DIAMOND, 7)), Kept.loose(new ItemStack(Items.ELYTRA))), List.of());
				DeadHeadManager.onRespawn(player);
				check(DeadHeadManager.headsOf(player.getUUID()).equals(List.of(GlobalPos.of(Level.END, head))), "the head is not on her deck to begin with: " + DeadHeadManager.headsOf(player.getUUID()));
			});

			sail(context, world, 0, 0);
			whole(world, head, "out and back");
			if (carries) {
				sail(context, world, 40, 0);
				whole(world, head.east(40), "at another mooring");
				bodyAboard(context, world, head.east(40));
				lostAtSea(context, world);
			}
			System.out.println("[dead-heads test] PASSED HeadAboardShip " + (carries ? "carried" : "left ashore"));
		}
	}

	private static void bodyAboard(ClientGameTestContext context, TestSingleplayerContext world, BlockPos head) {
		var server = world.getServer();
		boolean body = DeadHeadsConfig.mobWholeBody(), limp = DeadHeadsConfig.mobRagdoll(), sharp = DeadHeadsConfig.sharpHarvest();
		try {
			BlockPos cow = head.west(4);
			Direction feet = server.computeOnServer(s -> {
				DeadHeadsConfig.setMobWholeBody(true);
				DeadHeadsConfig.setMobRagdoll(false);
				DeadHeadsConfig.setSharpHarvest(false);
				ServerLevel end = s.getLevel(Level.END);
				end.getGameRules().set(DeadHeadsGameRules.MOB_HEADS, true, s);
				ServerPlayer player = world.getConnection().getServerPlayer();
				player.setGameMode(GameType.SURVIVAL);
				var dies = EntityTypes.COW.create(end, EntitySpawnReason.COMMAND);
				dies.snapTo(cow.getX() + 0.5, cow.getY(), cow.getZ() + 0.5, 0, 0);
				dies.setNoAi(true);
				end.addFreshEntity(dies);
				dies.hurtServer(end, end.damageSources().playerAttack(player), 0.01F);
				MobHeads.beginCapture(dies);
				dies.spawnAtLocation(end, new ItemStack(Items.BEEF));
				MobHeads.endCapture(dies);
				dies.discard();
				player.setGameMode(GameType.SPECTATOR);
				check(mobHeads().equals(List.of(GlobalPos.of(Level.END, cow))), "the cow's body is not on her deck to begin with: " + mobHeads());
				check(entry(GlobalPos.of(Level.END, cow)).lying instanceof MobBodies.Carcass, "the cow left only its head on her deck");
				return entry(GlobalPos.of(Level.END, cow)).lying.feet();
			});

			sail(context, world, 40, 90);
			BlockPos now = server.computeOnServer(s -> {
				List<GlobalPos> own = DeadHeadManager.headsOf(world.getConnection().getServerPlayer().getUUID());
				check(own.size() == 1 && mobHeads().size() == 1, "turned: the heads are " + own + " and " + mobHeads());
				GlobalPos lies = mobHeads().getFirst();
				check(lies.pos().equals(own.getFirst().pos().north(4)), "turned: the cow is at " + lies.pos() + " with the head at " + own.getFirst().pos());
				check(s.getLevel(Level.END).getBlockState(lies.pos()).getBlock() instanceof SkullBlock, "turned: no head stands at " + lies);
				check(entry(lies).lying instanceof MobBodies.Carcass cows && cows.type() == EntityTypes.COW, "turned: what lies there is " + entry(lies).lying);
				check(entry(lies).lying.feet() == feet.getClockWise(), "turned: its feet lay " + feet + " and lie " + entry(lies).lying.feet());
				check(holding(lies).equals(List.of("1 minecraft:beef")), "turned: the cow holds " + holding(lies));
				ServerPlayer player = world.getConnection().getServerPlayer();
				player.teleportTo(s.getLevel(Level.END), lies.pos().getX() + 0.5, TOP + 4, lies.pos().getZ() + 0.5, java.util.Set.of(), 0, 90, true);
				return lies.pos();
			});
			whole(world, now.south(4), "turned");
			context.waitTicks(40);
			String drawn = context.computeOnClient(client -> String.join(", ", client.level.getEntitiesOfClass(net.minecraft.world.entity.animal.cow.Cow.class, new AABB(now).inflate(3)).stream()
				.map(one -> (one.isDeadOrDying() ? "dead" : "standing") + " " + Math.round(Mth.wrapDegrees(one.getYRot()))).toList()));
			String want = "dead " + Math.round(MobBodies.yaw(MobBodies.Way.SIDE, feet.getClockWise()));
			check(drawn.equals(want), "turned: a player sees the cow " + drawn + ", not " + want);
			// Off her again, for what follows to be about the player's own head.
			server.runOnServer(s -> s.getLevel(Level.END).removeBlock(now, false));
			context.waitTicks(40);
			server.runOnServer(s -> {
				check(mobHeads().isEmpty() && spilled(s) == 1, "taken off her deck, the cow left " + mobHeads() + " and " + spilled(s) + " of its one beef");
				s.getLevel(Level.END).getEntitiesOfClass(ItemEntity.class, new AABB(now).inflate(20)).forEach(Entity::discard);
			});
		} finally {
			DeadHeadsConfig.setMobWholeBody(body);
			DeadHeadsConfig.setMobRagdoll(limp);
			DeadHeadsConfig.setSharpHarvest(sharp);
		}
	}

	private static DeadHeadManager.DeadHeadEntry entry(GlobalPos head) {
		return LostHeadErrands.entries().get(new DeadHeadManager.DimPos(head.dimension().identifier().toString(), head.pos()));
	}

	private static List<GlobalPos> mobHeads() {
		return LostHeadErrands.entries().entrySet().stream().filter(one -> one.getValue().mobHead).map(one -> GlobalPos.of(Level.END, one.getKey().pos())).toList();
	}

	private static void castOff(TestSingleplayerContext world, double by, float turn) {
		world.getServer().runOnServer(s -> {
			Entity ship = ship(s);
			ServerPlayer player = world.getConnection().getServerPlayer();
			player.setGameMode(GameType.SURVIVAL);
			check((boolean) call(ship, "tryMount", net.minecraft.world.entity.player.Player.class, player), "the ship took no pilot");
			call(ship, "undock", null, null);
			ServerLevel end = s.getLevel(Level.END);
			var cow = EntityTypes.COW.create(end, EntitySpawnReason.COMMAND);
			cow.snapTo(ship.getX(), ship.getY(), ship.getZ(), 0, 0);
			end.addFreshEntity(cow);
			check(cow.startRiding(ship, true, false), "no second rider to keep her sailing");
			player.stopRiding();
			player.setGameMode(GameType.SPECTATOR);
			to(player, end, TOP + 6);
			if (by != 0 || turn != 0) sail(ship, by, turn);
		});
	}

	private static void sail(ClientGameTestContext context, TestSingleplayerContext world, double by, float turn) {
		var server = world.getServer();
		castOff(world, by, turn);
		// Long enough for the once-a-second look at every head and compass to come round several times.
		context.waitTicks(100);
		server.runOnServer(s -> {
			ServerPlayer player = world.getConnection().getServerPlayer();
			check(spilled(s) == 0, "the head spilled what it held when she cast off");
			check(DeadHeadManager.headsOf(player.getUUID()).size() == 1, "at sea there is no head of theirs any more");
			check(DeathCompass.isDeathCompass(compass(player)), "the compass was spent while she sailed");
			savedAndReadBack(s);
			ship(s).getPassengers().forEach(Entity::stopRiding);
		});
		context.waitTicks(60);
		server.runOnServer(s -> {
			for (var cow : s.getLevel(Level.END).getEntitiesOfClass(net.minecraft.world.entity.animal.cow.Cow.class, new net.minecraft.world.phys.AABB(new BlockPos(X, TOP, Z)).inflate(80))) cow.discard();
		});
	}

	/** Knocked off her on the way: everything it held is dropped, and the compass has nothing left to point at. */
	private static void lostAtSea(ClientGameTestContext context, TestSingleplayerContext world) {
		var server = world.getServer();
		castOff(world, 0, 0);
		context.waitTicks(40);
		server.runOnServer(s -> {
			check(DeathCompass.isDeathCompass(compass(world.getConnection().getServerPlayer())), "the compass was spent before the head was lost");
			Entity ship = ship(s);
			try {
				List<?> blocks = (List<?>) ship.getClass().getMethod("getBlocks").invoke(ship);
				int skull = -1;
				for (int i = 0; i < blocks.size(); i++) {
					var state = (net.minecraft.world.level.block.state.BlockState) blocks.get(i).getClass().getMethod("blockState").invoke(blocks.get(i));
					if (state.getBlock() instanceof SkullBlock) skull = i;
				}
				check(skull >= 0, "no head among her blocks at sea");
				ship.getClass().getMethod("removeShipBlock", int.class).invoke(ship, skull);
			} catch (ReflectiveOperationException e) {
				throw new AssertionError(e);
			}
			check(spilled(s) == 2, "a head lost at sea dropped " + spilled(s) + " of the two stacks it held");
		});
		context.waitTicks(40);
		server.runOnServer(s -> {
			ServerPlayer player = world.getConnection().getServerPlayer();
			check(DeadHeadManager.headsOf(player.getUUID()).isEmpty(), "a head lost at sea is still counted: " + DeadHeadManager.headsOf(player.getUUID()));
			check(!DeathCompass.isDeathCompass(compass(player)), "the compass still points at a head lost at sea");
		});
	}

	private static void whole(TestSingleplayerContext world, BlockPos head, String when) {
		world.getServer().runOnServer(s -> {
			ServerPlayer player = world.getConnection().getServerPlayer();
			GlobalPos want = GlobalPos.of(Level.END, head);
			check(s.getLevel(Level.END).getBlockState(head).getBlock() instanceof SkullBlock, when + ": no head stands at " + head);
			check(DeadHeadManager.headsOf(player.getUUID()).equals(List.of(want)), when + ": their heads are " + DeadHeadManager.headsOf(player.getUUID()) + ", not " + want);
			check(spilled(s) == 0, when + ": something was spilled");
			ItemStack compass = compass(player);
			check(DeathCompass.isDeathCompass(compass), when + ": the compass is gone");
			GlobalPos points = compass.get(DataComponents.LODESTONE_TRACKER).target().orElse(null);
			check(want.equals(points), when + ": the compass points at " + points + ", not " + want);
			check(holding(want).equals(List.of("7 minecraft:diamond", "1 minecraft:elytra")), when + ": it holds " + holding(want));
		});
	}

	/** Where a death compass is given: Map++'s own slot, or the off hand without it. */
	private static ItemStack compass(ServerPlayer player) {
		ItemStack slotted = CompassesKeepTheirCount.inTheSlot(player);
		return slotted.isEmpty() ? player.getItemBySlot(EquipmentSlot.OFFHAND) : slotted;
	}

	private static List<String> holding(GlobalPos head) {
		return entry(head).items.stream()
			.map(kept -> kept.stack().getCount() + " " + BuiltInRegistries.ITEM.getKey(kept.stack().getItem())).toList();
	}

	/** What a restart does to what this mod keeps. */
	private static void savedAndReadBack(MinecraftServer server) {
		try {
			DeadHeadManager.save(server);
			var writing = DeadHeadManager.class.getDeclaredField("writing");
			writing.setAccessible(true);
			((java.util.concurrent.CompletableFuture<?>) writing.get(null)).join();
			var load = DeadHeadManager.class.getDeclaredMethod("load", MinecraftServer.class);
			load.setAccessible(true);
			load.invoke(null, server);
		} catch (ReflectiveOperationException e) {
			throw new AssertionError(e);
		}
	}

	private static int spilled(MinecraftServer server) {
		int found = 0;
		for (Entity entity : server.getLevel(Level.END).getAllEntities()) {
			if (entity instanceof ItemEntity item && (item.getItem().is(Items.DIAMOND) || item.getItem().is(Items.ELYTRA) || item.getItem().is(Items.BEEF))) found++;
		}
		return found;
	}

	private static void to(ServerPlayer player, ServerLevel level, double y) {
		player.teleportTo(level, X + 0.5, y, Z + 0.5, java.util.Set.of(), 0, 0, true);
	}

	private static void check(boolean holds, String otherwise) {
		if (!holds) throw new AssertionError(otherwise);
	}

	/** Sets her somewhere else on another heading, as if somebody had flown her there. */
	private static void sail(Entity ship, double by, float turn) {
		try {
			Class<?> her = ship.getClass();
			var helmX = her.getDeclaredField("helmX");
			var yaw = her.getDeclaredField("yawRadians");
			helmX.setAccessible(true);
			yaw.setAccessible(true);
			helmX.setDouble(ship, helmX.getDouble(ship) + by);
			yaw.setFloat(ship, (float) Math.toRadians(ship.getYRot() + turn));
			ship.setYRot(ship.getYRot() + turn);
		} catch (ReflectiveOperationException e) {
			throw new AssertionError("could not sail the ship on", e);
		}
	}

	private static Entity ship(MinecraftServer server) {
		for (Entity entity : server.getLevel(Level.END).getAllEntities()) {
			if (BuiltInRegistries.ENTITY_TYPE.getKey(entity.getType()).getNamespace().equals("big-boats-justfatlard")
				&& entity.getClass().getSimpleName().equals("MultiBlockShipEntity")) return entity;
		}
		return null;
	}

	private static Object call(Entity ship, String name, Class<?> takes, Object with) {
		try {
			for (var method : ship.getClass().getMethods()) {
				if (method.getName().equals(name) && method.getParameterCount() == (takes == null ? 0 : 1)) return takes == null ? method.invoke(ship) : method.invoke(ship, with);
			}
			throw new AssertionError("no " + name + " on a ship");
		} catch (ReflectiveOperationException e) {
			throw new AssertionError("could not " + name + " the ship", e);
		}
	}
}
