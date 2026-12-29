package justfatlard.dead_heads;

import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.function.Function;
import justfatlard.dead_heads.DeadHeadManager.DeadHeadEntry;
import justfatlard.dead_heads.DeadHeadManager.DimPos;
import justfatlard.dead_heads.api.DeadHeadsApi;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestServerConnection;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestServerContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.fabricmc.fabric.api.client.gametest.v1.world.TestWorldSave;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.entity.ClientMannequin;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.GlobalPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.Interaction;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.monster.skeleton.Skeleton;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.ResolvableProfile;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.gamerules.GameRules;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.Vec3;

/**
 * Every rule a head keeps, kept by a whole body: with the setting on, real deaths, and what the
 * player's own client has been told is lying there. All of it is tried before any of it fails, so one
 * run says everything that is wrong.
 */
public final class BodyRules implements FabricClientGameTest {
	private static final UUID SAM = UUID.fromString("0f0f0f0f-1111-4222-8333-555555555555");

	private final List<String> wrong = new ArrayList<>();
	private ClientGameTestContext context;
	private TestServerContext server;
	private TestServerConnection connection;
	private BlockPos home;

	@Override
	public void runTest(ClientGameTestContext context) {
		if (!"full".equals(System.getProperty("pandorical.test.level"))) return;
		this.context = context;
		boolean before = DeadHeadsConfig.wholeBody();
		int lock = DeadHeadsConfig.lockDurationMinutes();
		TestWorldSave save;
		BlockPos kept;
		try {
			DeadHeadsConfig.setWholeBody(true);
			DeadHeadsConfig.setLockDurationMinutes(5);
			try (TestSingleplayerContext world = context.worldBuilder().create()) {
				save = world.getWorldSave();
				enter(world);
				home = server.computeOnServer(s -> connection.getServerPlayer().blockPosition());
				trying("slots and the compass", this::slotsAndCompass);
				trying("the lock", this::lock);
				trying("the death screen", this::deathScreen);
				trying("explosions", this::explosions);
				trying("water", this::water);
				trying("lava", this::lava);
				trying("the void", this::theVoid);
				trying("no room", this::noRoom);
				trying("keepInventory", this::keepInventory);
				trying("arenas", this::arena);
				trying("sending home", this::sentHome);
				trying("/deadheads", this::command);
				trying("unloaded chunks", this::unloaded);
				trying("switching", this::switching);
				BlockPos at = spot(0, 40);
				kept = die(at, player -> player.getInventory().setItem(4, new ItemStack(Items.TORCH, 12)));
				check(kept != null && drawn(kept, ClientMannequin.class) == 1, "no body to restart with");
			}
			context.waitTicks(10);
			try (TestSingleplayerContext again = save.open()) {
				enter(again);
				goTo(kept.offset(0, 0, 3));
				trying("a restart", () -> restarted(kept));
			}
		} finally {
			DeadHeadsConfig.setWholeBody(before);
			DeadHeadsConfig.setLockDurationMinutes(lock);
		}
		context.waitTicks(10);
		if (!wrong.isEmpty()) throw new AssertionError("with whole bodies on: " + String.join("; ", wrong));
		System.out.println("[dead-heads test] PASSED BodyRules");
	}

	private void slotsAndCompass() {
		BlockPos head = die(spot(0, 0), player -> {
			player.getInventory().setItem(39, new ItemStack(Items.DIAMOND_HELMET));
			player.getInventory().setItem(40, new ItemStack(Items.SHIELD));
			player.getInventory().setItem(4, new ItemStack(Items.TORCH, 12));
		});
		check(head != null, "no head");
		check(on(level -> level.getBlockState(head).is(Blocks.PLAYER_HEAD)), "the head's block is not under the body");
		check(drawn(head, ClientMannequin.class) == 1, drawn(head, ClientMannequin.class) + " bodies are drawn");
		String how = context.computeOnClient(client -> {
			for (Entity one : near(client.level, head)) {
				if (one instanceof ClientMannequin body) {
					return !body.hasPose(Pose.SLEEPING) ? "standing" : body.getY() < head.getY() || body.getY() > head.getY() + 0.3 ? "at y " + body.getY() : "";
				}
			}
			return "gone";
		});
		check(how.isEmpty(), "the body is not lying where it was put: " + how);
		check(on(level -> near(level, head).isEmpty()), "the server has an entity where the body lies: " + server.computeOnServer(s -> near(s.overworld(), head).toString()));
		check(on(level -> near(level, head).stream().noneMatch(one -> one instanceof ItemEntity)), "things were scattered as well");
		check(has(stack -> DeathCompass.isDeathCompass(stack)) == 1, "no compass came back with the player");

		goTo(head.offset(2, 0, 2));
		clickBody(head);
		check(server.computeOnServer(s -> {
			var pack = connection.getServerPlayer().getInventory();
			return pack.getItem(39).is(Items.DIAMOND_HELMET) && pack.countItem(Items.SHIELD) == 1 && pack.getItem(4).getCount() == 12;
		}), "a click on the body did not put everything back where it was");
		check(!recorded(head) && on(level -> level.getBlockState(head).isAir()), "the head outlived its things");
		check(drawn(head, Entity.class) == 0, "the emptied body still lies there");
		check(has(stack -> DeathCompass.isDeathCompass(stack)) == 0, "the compass outlived the body");
	}

	private void lock() {
		BlockPos head = spot(10, 0);
		put(head, SAM, System.currentTimeMillis());
		goTo(head.offset(2, 0, 2));
		check(drawn(head, ClientMannequin.class) == 1, "a body beside the player is not drawn");
		clickBody(head);
		check(recorded(head) && count(Items.DIAMOND) == 0, "somebody else emptied a locked body");
		server.runOnServer(s -> connection.getServerPlayer().gameMode.destroyBlock(head));
		check(recorded(head) && on(level -> level.getBlockState(head).is(Blocks.PLAYER_HEAD)), "somebody else broke a locked body");

		server.runOnServer(s -> put(s.overworld(), head, SAM, System.currentTimeMillis() - 6 * 60_000L));
		context.waitTicks(30);
		check(on(level -> level.getBlockState(head).is(Blocks.SKELETON_SKULL)), "the lock never ran out");
		check(drawn(head, Skeleton.class) == 1 && drawn(head, ClientMannequin.class) == 0, "an open body is not a skeleton: "
			+ drawn(head, Skeleton.class) + " skeletons, " + drawn(head, ClientMannequin.class) + " players");
		server.runOnServer(s -> connection.getServerPlayer().gameMode.destroyBlock(head));
		context.waitTicks(5);
		check(!recorded(head) && drawn(head, Skeleton.class) == 0, "a broken body still lies there");
		context.waitTicks(20);
		check(count(Items.DIAMOND) + lying(head, Items.DIAMOND) == 1, "a broken body gave " + (count(Items.DIAMOND) + lying(head, Items.DIAMOND)) + " of its one diamond");
	}

	private void deathScreen() {
		BlockPos at = spot(15, 0);
		server.runOnServer(s -> {
			ServerPlayer player = connection.getServerPlayer();
			player.teleportTo(s.overworld(), at.getX() + 0.5, at.getY(), at.getZ() + 0.5, java.util.Set.of(), 0, 0, true);
			player.getInventory().clearContent();
			player.getInventory().setItem(4, new ItemStack(Items.TORCH, 12));
			player.kill(s.overworld());
		});
		context.waitTicks(60);
		check(drawn(at, ClientMannequin.class) == 1, "somebody on their death screen sees " + drawn(at, ClientMannequin.class) + " of their own body");
		server.runOnServer(s -> DeadHeadsApi.forgetWithin(Level.OVERWORLD, at.offset(-1, 0, -1), at.offset(1, 0, 1)));
		context.runOnClient(client -> client.player.respawn());
		context.waitTicks(20);
		goTo(at.offset(0, 0, 3));
		check(drawn(at, Entity.class) == 0, "a body taken away while its owner was dead still lies there for them");
	}

	private void explosions() {
		BlockPos head = spot(20, 0);
		put(head, SAM, System.currentTimeMillis());
		goTo(head.offset(0, 0, 30));
		server.runOnServer(s -> s.overworld().explode(null, head.getX() + 1.5, head.getY() + 0.5, head.getZ() + 0.5, 4F, Level.ExplosionInteraction.TNT));
		context.waitTicks(30);
		check(on(level -> !level.getBlockState(head.below()).is(Blocks.STONE)), "the blast cleared nothing, so nothing here is tested");
		check(recorded(head) && on(level -> level.getBlockState(head).is(Blocks.PLAYER_HEAD)), "a blast took a locked body");
		check(lying(head, Items.DIAMOND) == 0, "a blast spilled a locked body");
	}

	private void water() {
		BlockPos at = spot(30, 0);
		fill(at.offset(-3, -4, -3), at.offset(3, -1, 3), Blocks.STONE);
		fill(at.offset(-2, -3, -2), at.offset(2, -1, 2), Blocks.WATER);
		BlockPos head = die(at.below(), player -> player.getInventory().setItem(4, new ItemStack(Items.TORCH, 12)));
		check(at.below(3).equals(head), "the head is not on the bottom: " + head);
		if (head == null) return;
		check(drawn(head, ClientMannequin.class) == 1, "no body on the bottom");
		context.waitTicks(20);
		check(recorded(head) && on(level -> level.getBlockState(head).is(Blocks.PLAYER_HEAD)), "the water took the head");
	}

	private void lava() {
		BlockPos at = spot(40, 0);
		fill(at.offset(-3, -3, -3), at.offset(3, -1, 3), Blocks.STONE);
		fill(at.offset(-2, -2, -2), at.offset(2, -1, 2), Blocks.LAVA);
		BlockPos head = die(at.below(), player -> player.getInventory().setItem(4, new ItemStack(Items.TORCH, 12)));
		check(at.equals(head), "the head is not on top of the lava: " + head);
		if (head == null) return;
		check(drawn(head, Entity.class) == 0, "a body lies on lava, with nothing under it");
		check(recorded(head) && holds(head, Items.TORCH) == 12, "the head on the lava does not hold what they had");
	}

	private void theVoid() {
		BlockPos ground = spot(50, 0);
		goTo(ground);
		context.waitTicks(10);
		server.runOnServer(s -> {
			ServerPlayer player = connection.getServerPlayer();
			ServerLevel level = s.overworld();
			player.teleportTo(level, ground.getX() + 8.5, level.getMinY() - 10, ground.getZ() + 0.5, java.util.Set.of(), 0, 0, true);
			DeadHeadManager.handleDeath(player, List.of(Kept.loose(new ItemStack(Items.DIAMOND))), List.of());
			player.teleportTo(level, ground.getX() + 2.5, ground.getY(), ground.getZ() + 2.5, java.util.Set.of(), 0, 0, true);
		});
		context.waitTicks(20);
		BlockPos head = newest();
		check(head != null && head.getX() == ground.getX() && head.getZ() == ground.getZ(), "a fall out of the world left its head at " + head);
		check(head != null && drawn(head, ClientMannequin.class) == 1, "no body where they last stood");
	}

	private void noRoom() {
		BlockPos at = spot(60, 0);
		fill(at.offset(-1, 0, -1), at.offset(1, 1, 1), Blocks.STONE);
		fill(at, at.above(), Blocks.AIR);
		BlockPos head = die(at, player -> player.getInventory().setItem(4, new ItemStack(Items.TORCH, 12)));
		check(at.equals(head), "no head in the hole: " + head);
		if (head != null) check(drawn(head, Entity.class) == 0 && holds(head, Items.TORCH) == 12, "a body lies in the walls");
	}

	private void keepInventory() {
		BlockPos at = spot(70, 0);
		server.runOnServer(s -> s.overworld().getGameRules().set(GameRules.KEEP_INVENTORY, true, s));
		int before = server.computeOnServer(s -> DeadHeadManager.headsOf(connection.getServerPlayer().getUUID()).size());
		die(at, player -> player.getInventory().setItem(4, new ItemStack(Items.TORCH, 12)));
		server.runOnServer(s -> s.overworld().getGameRules().set(GameRules.KEEP_INVENTORY, false, s));
		check(server.computeOnServer(s -> DeadHeadManager.headsOf(connection.getServerPlayer().getUUID()).size()) == before, "a head was left");
		check(count(Items.TORCH) == 12, "the player came back with " + count(Items.TORCH) + " torches of 12");
		goTo(at.offset(0, 0, 2));
		check(drawn(at, Entity.class) == 0, "a body was left");
	}

	private void arena() {
		BlockPos head = spot(80, 0);
		put(head, SAM, System.currentTimeMillis());
		goTo(head.offset(0, 0, 3));
		check(drawn(head, ClientMannequin.class) == 1, "no body to clear away");
		server.runOnServer(s -> DeadHeadsApi.forgetWithin(Level.OVERWORLD, head.offset(-3, 0, -3), head.offset(3, 0, 3)));
		context.waitTicks(5);
		check(!recorded(head), "the head is still on record");
		check(drawn(head, Entity.class) == 0, "a body lies on an arena's ground after the arena is gone");
	}

	private void sentHome() {
		if (!FabricLoader.getInstance().isModLoaded("village-mail")) return;
		BlockPos head = spot(90, 0);
		long died = System.currentTimeMillis() - 60L * 24 * 60 * 60 * 1000;
		put(head, SAM, died);
		goTo(head.offset(2, 0, 2));
		GlobalPos at = GlobalPos.of(Level.OVERWORLD, head);
		server.runOnServer(s -> {
			if (DeadHeadManager.unclaimedNear(s.overworld(), head.offset(100, 0, 0), connection.getServerPlayer().getUUID(), 30).stream()
					.noneMatch(lost -> lost.head().equals(at))) wrong.add("sending home: no villager would speak of a long unclaimed body");
			DeadHeadManager.sendHome(connection.getServerPlayer(), at, died);
		});
		context.waitTicks(5);
		check(!recorded(head) && drawn(head, Entity.class) == 0, "the body still lies there once sent");
		check(count(Items.DIAMOND) == 0, "the sender kept some of it");
	}

	private void command() {
		BlockPos head = die(spot(100, 0), player -> player.getInventory().setItem(4, new ItemStack(Items.TORCH, 12)));
		goTo(home);
		server.runCommand("deadheads tp @p");
		context.waitTicks(20);
		check(head != null && server.computeOnServer(s -> connection.getServerPlayer().blockPosition().closerThan(head, 3)), "/deadheads tp did not go to the body");
		check(head != null && recorded(head), "going to it took it");
	}

	private void unloaded() {
		BlockPos head = spot(110, 0);
		put(head, SAM, System.currentTimeMillis());
		goTo(head.offset(0, 0, 3));
		check(drawn(head, ClientMannequin.class) == 1, "no body to walk away from");
		goTo(head.offset(0, 0, 900));
		context.waitTicks(60);
		int far = context.computeOnClient(client -> {
			int all = 0;
			for (Entity one : client.level.entitiesForRendering()) if (one instanceof ClientMannequin || one instanceof Interaction) all++;
			return all;
		});
		check(far == 0, far + " parts of bodies are still with a client that has walked away from them");
		check(recorded(head), "a body in an unloaded chunk was forgotten");
		goTo(head.offset(0, 0, 3));
		context.waitTicks(40);
		check(drawn(head, ClientMannequin.class) == 1, "on coming back there are " + drawn(head, ClientMannequin.class) + " bodies");
		check(recorded(head) && holds(head, Items.DIAMOND) == 1, "the body came back without its things");
	}

	private void switching() {
		BlockPos body = die(spot(0, 20), player -> player.getInventory().setItem(4, new ItemStack(Items.TORCH, 12)));
		DeadHeadsConfig.setWholeBody(false);
		BlockPos head = die(spot(10, 20), player -> player.getInventory().setItem(4, new ItemStack(Items.TORCH, 7)));
		DeadHeadsConfig.setWholeBody(true);
		if (body == null || head == null) {
			check(false, "nothing was left");
			return;
		}
		check(drawn(head, Entity.class) == 0, "with heads set, a body was left");
		goTo(body.offset(2, 0, 2));
		check(drawn(body, ClientMannequin.class) == 1, "switching took away a body already lying there");
		clickBody(body);
		check(count(Items.TORCH) == 12, "a body from before the switch gave " + count(Items.TORCH) + " torches of 12");
		server.runOnServer(s -> connection.getServerPlayer().getInventory().clearContent());
		goTo(head.offset(2, 0, 2));
		server.runOnServer(s -> DeadHeadManager.onUseBlock(connection.getServerPlayer(), s.overworld(), InteractionHand.MAIN_HAND,
			new net.minecraft.world.phys.BlockHitResult(Vec3.atCenterOf(head), Direction.UP, head, false)));
		check(count(Items.TORCH) == 7, "a head from before the switch gave " + count(Items.TORCH) + " torches of 7");
	}

	private void restarted(BlockPos head) {
		check(recorded(head), "the head is not on record");
		check(drawn(head, ClientMannequin.class) == 1, drawn(head, ClientMannequin.class) + " bodies are drawn");
		server.runOnServer(s -> connection.getServerPlayer().getInventory().clearContent());
		clickBody(head);
		check(server.computeOnServer(s -> connection.getServerPlayer().getInventory().getItem(4).getCount()) == 12, "the body did not give back what was in it");
	}

	// --- Helpers ---

	private String trying = "";

	private void trying(String what, Runnable rule) {
		trying = what;
		try {
			rule.run();
		} catch (RuntimeException | AssertionError e) {
			wrong.add(what + ": " + e);
		}
	}

	private void check(boolean ok, String otherwise) {
		if (!ok) wrong.add(trying + ": " + otherwise);
	}

	private void enter(TestSingleplayerContext world) {
		server = world.getServer();
		connection = world.getConnection();
		connection.waitForChunksRender();
		server.runCommand("gamemode survival @a");
		server.runOnServer(s -> s.overworld().getGameRules().set(GameRules.SPAWN_MOBS, false, s));
		context.waitTicks(5);
	}

	/** Flat stone with air over it, that far from where the player came in. */
	private BlockPos spot(int east, int south) {
		BlockPos at = home.offset(east, 0, south);
		goTo(at.offset(0, 0, 3));
		fill(at.offset(-3, -4, -4), at.offset(3, -1, 4), Blocks.STONE);
		fill(at.offset(-3, 0, -4), at.offset(3, 3, 4), Blocks.AIR);
		return at;
	}

	private void fill(BlockPos one, BlockPos other, Block with) {
		server.runOnServer(s -> {
			for (BlockPos pos : BlockPos.betweenClosed(one, other)) s.overworld().setBlock(pos, with.defaultBlockState(), Block.UPDATE_CLIENTS);
		});
	}

	/** Dies there for real, holding only what is given, and comes back. Where the head is, or null. */
	private BlockPos die(BlockPos at, Consumer<ServerPlayer> holding) {
		BlockPos before = newest();
		server.runOnServer(s -> {
			ServerPlayer player = connection.getServerPlayer();
			player.teleportTo(s.overworld(), at.getX() + 0.5, at.getY(), at.getZ() + 0.5, java.util.Set.of(), 0, 0, true);
			player.getInventory().clearContent();
			holding.accept(player);
			player.kill(s.overworld());
		});
		context.waitTicks(5);
		context.runOnClient(client -> client.player.respawn());
		context.waitTicks(20);
		BlockPos after = newest();
		if (after == null || after.equals(before)) return null;
		goTo(after.offset(0, 0, 3));
		return after;
	}

	private void goTo(BlockPos at) {
		server.runOnServer(s -> connection.getServerPlayer().teleportTo(s.overworld(), at.getX() + 0.5, at.getY(), at.getZ() + 0.5, java.util.Set.of(), 180, 20, true));
		context.waitTicks(15);
	}

	/** The way a player's own click goes: at what their client has along the body. */
	private void clickBody(BlockPos head) {
		boolean clicked = context.computeOnClient(client -> {
			for (Entity one : near(client.level, head)) {
				if (!(one instanceof Interaction)) continue;
				client.gameMode.interact(client.player, one, new EntityHitResult(one, one.position()), InteractionHand.MAIN_HAND);
				return true;
			}
			return false;
		});
		check(clicked, "there is nothing to click along the body");
		context.waitTicks(5);
	}

	private int drawn(BlockPos head, Class<? extends Entity> kind) {
		return context.computeOnClient(client -> (int) near(client.level, head).stream()
			.filter(one -> kind == Entity.class ? one instanceof ClientMannequin || one instanceof Interaction || one instanceof Skeleton : kind.isInstance(one)).count());
	}

	private static List<Entity> near(Level level, BlockPos head) {
		return level.getEntitiesOfClass(Entity.class, new AABB(head).inflate(1.8, 1, 1.8), one -> !(one instanceof net.minecraft.world.entity.player.Player));
	}

	private boolean on(Function<ServerLevel, Boolean> what) {
		return server.computeOnServer(s -> what.apply(s.overworld()));
	}

	private BlockPos newest() {
		return server.computeOnServer(s -> {
			List<GlobalPos> heads = DeadHeadManager.headsOf(connection.getServerPlayer().getUUID());
			return heads.isEmpty() ? null : heads.getFirst().pos();
		});
	}

	private boolean recorded(BlockPos head) {
		return server.computeOnServer(s -> DeadHeadManager.hasHead(GlobalPos.of(Level.OVERWORLD, head)));
	}

	private int count(Item item) {
		return server.computeOnServer(s -> connection.getServerPlayer().getInventory().countItem(item));
	}

	private int has(java.util.function.Predicate<ItemStack> which) {
		return server.computeOnServer(s -> {
			ServerPlayer player = connection.getServerPlayer();
			int found = 0;
			for (int i = 0; i < player.getInventory().getContainerSize(); i++) if (which.test(player.getInventory().getItem(i))) found++;
			if (which.test(CompassesKeepTheirCount.inTheSlot(player))) found++;
			return found;
		});
	}

	private int lying(BlockPos head, Item item) {
		return server.computeOnServer(s -> s.overworld().getEntitiesOfClass(ItemEntity.class, new AABB(head).inflate(6)).stream()
			.filter(one -> one.getItem().is(item)).mapToInt(one -> one.getItem().getCount()).sum());
	}

	private int holds(BlockPos head, Item item) {
		return server.computeOnServer(s -> entries().get(new DimPos("minecraft:overworld", head)).items.stream()
			.filter(kept -> kept.stack().is(item)).mapToInt(kept -> kept.stack().getCount()).sum());
	}

	/** Somebody else's body. */
	private void put(BlockPos head, UUID owner, long died) {
		server.runOnServer(s -> put(s.overworld(), head, owner, died));
		context.waitTicks(5);
	}

	static void put(ServerLevel level, BlockPos head, UUID owner, long died) {
		level.setBlockAndUpdate(head, Blocks.PLAYER_HEAD.defaultBlockState()
			.setValue(net.minecraft.world.level.block.SkullBlock.ROTATION, Bodies.skullRotation(Direction.EAST)));
		DeadHeadEntry entry = new DeadHeadEntry(owner, "Sam", List.of(Kept.loose(new ItemStack(Items.DIAMOND)), Kept.loose(new ItemStack(Items.BREAD)),
			Kept.loose(new ItemStack(Items.TORCH)), Kept.loose(new ItemStack(Items.BOOK)), Kept.loose(new ItemStack(Items.BUCKET))), died, false, false);
		entry.lying = new Bodies.Lying(Direction.EAST, ResolvableProfile.createResolved(new com.mojang.authlib.GameProfile(owner, "Sam")), List.of(), HumanoidArm.RIGHT);
		DimPos key = new DimPos(level.dimension().identifier().toString(), head);
		entries().put(key, entry);
		Bodies.show(key, entry);
	}

	@SuppressWarnings("unchecked")
	private static Map<DimPos, DeadHeadEntry> entries() {
		try {
			Field field = DeadHeadManager.class.getDeclaredField("entries");
			field.setAccessible(true);
			return (Map<DimPos, DeadHeadEntry>) field.get(null);
		} catch (ReflectiveOperationException e) {
			throw new AssertionError("cannot reach the record of heads", e);
		}
	}
}
