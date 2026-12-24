package justfatlard.dead_heads;

import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.TreeMap;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicBoolean;
import justfatlard.dead_heads.DeadHeadManager.DeadHeadEntry;
import justfatlard.dead_heads.DeadHeadManager.DimPos;
import justfatlard.dead_heads.integration.LostHeadQuests;
import justfatlard.pandorical.api.PandoricalApi;
import justfatlard.pandorical.api.RealmApi;
import justfatlard.pandorical.gametest.Smoke;
import justfatlard.pandorical.protocol.ScreenActionC2S;
import justfatlard.village_mail.mail.MailMessage;
import justfatlard.village_mail.mail.PlayerMailStorage;
import justfatlard.village_quests.api.QuestRegistry;
import justfatlard.village_quests.manager.ActiveQuestManager;
import justfatlard.village_quests.quest.VillagerQuest;
import justfatlard.village_quests.util.VillagerVoice;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.GlobalPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.entity.npc.villager.VillagerProfession;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.ItemContainerContents;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;

/**
 * A villager's errand to a head nobody came back for: which heads are spoken of, the map, a restart
 * on the way, and every ending. Sent home, kept, broken, and beaten to it. Needs Village Quests,
 * Village Mail and Pandorical, which the full level loads.
 */
public final class LostHeadErrands implements FabricClientGameTest {
	private static final long DAY = 24L * 60 * 60 * 1000;
	private static final UUID SAM = UUID.fromString("0f0f0f0f-1111-4222-8333-444444444444");
	/** Rolls low, so what is only sometimes offered always is. */
	private static final Random ALWAYS = new Random(7) {
		@Override
		public float nextFloat() { return 0F; }
	};

	@Override
	public void runTest(ClientGameTestContext context) {
		for (String needed : List.of("pandorical", "village-quests-justfatlard", "village-mail")) {
			if (!FabricLoader.getInstance().isModLoaded(needed)) return;
		}
		if (!"full".equals(System.getProperty("pandorical.test.level"))) return;
		Smoke.run(context, "dead-heads", session -> new Errands(session).all());
		System.out.println("[dead-heads test] PASSED LostHeadErrands");
	}

	/** Names the other mods' types, so it is reached only where they are. */
	private static final class Errands {
		private static final AtomicBoolean END_IS_A_REALM = new AtomicBoolean();
		private final Smoke.Session session;
		private Villager villager;
		private BlockPos home;

		Errands(Smoke.Session session) {
			this.session = session;
		}

		void all() {
			server(player -> {
				player.setGameMode(GameType.SURVIVAL);
				home = player.blockPosition();
				villager = cartographer(player.level(), home);
			});
			spokenOf();
			sentHome();
			ownedSlots();
			kept();
			broken();
			beaten();
		}

		private void spokenOf() {
			server(player -> {
				ServerLevel level = player.level();
				reset(player);
				check(offers(player) == null, "an errand was offered with no head anywhere");

				never(player, "a head a day short of a month", level, home.offset(200, 0, 0), SAM, 29, false, plenty());
				never(player, "a mob's head", level, home.offset(200, 0, 0), null, 60, true, plenty());
				never(player, "the asker's own head", level, home.offset(200, 0, 0), player.getUUID(), 60, false, plenty());
				never(player, "a head in the village", level, home.offset(20, 0, 0), SAM, 60, false, plenty());
				never(player, "a head too far to walk to", level, home.offset(1600, 0, 0), SAM, 60, false, plenty());
				never(player, "a head in another world", level.getServer().getLevel(Level.NETHER), home.offset(200, 0, 0), SAM, 60, false, plenty());
				never(player, "a head full of dirt", level, home.offset(200, 0, 0), SAM, 60, false,
					List.of(Kept.loose(new ItemStack(Items.DIRT, 64)), Kept.loose(new ItemStack(Items.DIRT, 64)), Kept.loose(new ItemStack(Items.DIRT, 64)),
						Kept.loose(new ItemStack(Items.DIRT, 64)), Kept.loose(new ItemStack(Items.DIRT, 64)), Kept.loose(new ItemStack(Items.DIRT, 64))));

				ServerLevel nether = level.getServer().getLevel(Level.NETHER);
				put(nether, home.offset(200, 0, 0), SAM, 60, false, plenty());
				check(offers(player, cartographer(nether, home)) == null, "an errand was offered under the Nether's roof, where a map shows nothing");
				if (END_IS_A_REALM.compareAndSet(false, true)) {
					PandoricalApi.realms().register(RealmApi.Realm.covering(Identifier.parse("dead-heads-test:closed"), Component.literal("a closed world"), java.util.Set.of(Level.END)));
				}
				ServerLevel end = level.getServer().getLevel(Level.END);
				put(end, home.offset(200, 0, 0), SAM, 60, false, plenty());
				check(offers(player, cartographer(end, home)) == null, "an errand was offered in a world another mod keeps");
				reset(player);

				put(level, home.offset(200, 0, 0), SAM, 60, false, plenty());
				VillagerQuest offer = offers(player);
				check(offer != null, "a month-old head in walking distance was never spoken of");
				check(offer.getDescription().contains("Sam"), "the villager does not say whose head it is: " + offer.getDescription());
				check(offer.getObjective().contains("200 blocks east"), "the errand says where wrongly: " + offer.getObjective());
				check(QuestRegistry.tryGenerateQuest(villager, "Ro", 10, ALWAYS, player.getUUID()) != null, "Village Quests was never told of the errand");
				check(LostHeadQuests.offer(villager, "Ro", -1, ALWAYS, player.getUUID()) == null, "a village that thinks ill of a player sent them");
				DeadHeadsConfig.setLostHeadDays(0);
				check(offers(player) == null, "an errand was offered with lost heads turned off");
				DeadHeadsConfig.setLostHeadDays(30);
			});
		}

		private void sentHome() {
			BlockPos at = new BlockPos(home.getX() + 200, home.getY(), home.getZ());
			List<Kept> packed = new ArrayList<>();
			server(player -> {
				reset(player);
				packed.addAll(aWholePack(player.level()));
				put(player.level(), at, SAM, 60, false, packed);
				accept(player);
				ItemStack map = theMap(player);
				check(map.get(DataComponents.MAP_DECORATIONS).decorations().values().stream()
					.anyMatch(mark -> mark.x() == at.getX() && mark.z() == at.getZ()), "the map has no X on the head");
				check(offers(player) == null, "a second errand was offered with one under way");

				restart(player);
				check(ActiveQuestManager.getActiveQuests(player).size() == 1, "after a restart the errand was not put back");
				check(LostHeads.of(player.getUUID()).ending == LostHeads.Ending.LOOKING, "after a restart the errand was not still open");
			});

			goTo(at);
			server(player -> {
				check(!quest(player).checkCompletion(player), "the errand was over before anything was done");
				check(use(player, at) == InteractionResult.SUCCESS, "the head did not answer");
				check(DeadHeadManager.hasHead(GlobalPos.of(Level.OVERWORLD, at)), "the head was emptied before the player chose");
			});
			press(0);
			server(player -> {
				check(!DeadHeadManager.hasHead(GlobalPos.of(Level.OVERWORLD, at)), "the head is still on record once sent");
				check(player.level().getBlockState(at).isAir(), "the skull is still standing once sent");
				check(counts(player).keySet().stream().noneMatch(name -> !name.contains("filled_map")), "something went into the finder's pack: " + counts(player));
				restart(player);

				VillagerQuest quest = quest(player);
				check(quest.checkCompletion(player), "sending it home did not finish the errand");
				check(quest.getReputationShift() == 8, "sending it home is worth " + quest.getReputationShift());
				ActiveQuestManager.completeQuest(player, quest, null, 0);
				check(player.getInventory().countItem(Items.EMERALD) == 5, "the villager gave " + player.getInventory().countItem(Items.EMERALD) + " emeralds");
				check(player.getInventory().countItem(Items.FILLED_MAP) == 0, "the map outlived its errand");
				quest.onComplete(player);
				check(player.getInventory().countItem(Items.EMERALD) == 5, "the villager paid twice");
				check(LostHeads.of(player.getUUID()) == null, "the errand is still on record");

				// Everything that was in it, from the one letter: more than a pack holds, so in two goes.
				player.getInventory().clearContent();
				ItemStack claim = letterTo(player.level().getServer(), SAM);
				player.setItemInHand(InteractionHand.MAIN_HAND, claim);
				check(SentHome.onUseBlock(player, player.level(), InteractionHand.MAIN_HAND, null) == InteractionResult.SUCCESS, "the head from the letter would be set down as a skull");
				Map<String, Integer> out = counts(player);
				check(name(player.getMainHandItem()).contains("dead_heads_sent_home"), "a head with things left in it is not still in hand");
				out.keySet().removeIf(name -> name.contains("dead_heads_sent_home"));
				ItemStack again = claimIn(player);
				player.getInventory().clearContent();
				player.setItemInHand(InteractionHand.MAIN_HAND, again);
				SentHome.onUseItem(player, player.level(), InteractionHand.MAIN_HAND);
				counts(player).forEach((name, count) -> out.merge(name, count, Integer::sum));
				Map<String, Integer> in = new TreeMap<>();
				for (Kept kept : packed) in.merge(name(kept.stack()), kept.stack().getCount(), Integer::sum);
				check(out.equals(in), "what went in is not what came out: in " + in + ", out " + out);
			});
		}

		/** Their own head, back from the post: everything where it was. */
		private void ownedSlots() {
			server(player -> {
				reset(player);
				BlockPos at = player.blockPosition().offset(2, 0, 0);
				put(player.level(), at, player.getUUID(), 60, false, List.of(new Kept(new ItemStack(Items.DIAMOND_HELMET), "", 39),
					new Kept(new ItemStack(Items.TORCH, 12), "", 4), new Kept(new ItemStack(Items.SHIELD), "", 40)));
				DeadHeadManager.sendHome(player, GlobalPos.of(Level.OVERWORLD, at), deathAt(at));
				player.setItemInHand(InteractionHand.MAIN_HAND, letterTo(player.level().getServer(), player.getUUID()));
				SentHome.onUseItem(player, player.level(), InteractionHand.MAIN_HAND);
				check(player.getInventory().getItem(39).is(Items.DIAMOND_HELMET) && player.getInventory().getItem(4).getCount() == 12
					&& player.getInventory().getItem(40).is(Items.SHIELD), "the owner's things did not go back where they were: " + counts(player));
				check(player.getMainHandItem().isEmpty(), "the emptied head is still in hand");
			});
		}

		private void kept() {
			BlockPos at = new BlockPos(home.getX() + 210, home.getY(), home.getZ());
			server(player -> {
				reset(player);
				put(player.level(), at, SAM, 60, false, plenty());
				accept(player);
			});
			goTo(at);
			server(player -> use(player, at));
			press(1);
			server(player -> {
				check(player.getInventory().countItem(Items.DIAMOND) == 3, "keeping it kept " + counts(player));
				VillagerQuest quest = quest(player);
				check(quest.checkCompletion(player), "keeping it did not finish the errand");
				check(quest.getReputationShift() == 4, "keeping it is worth " + quest.getReputationShift());
				ActiveQuestManager.completeQuest(player, quest, null, 0);
				check(player.getInventory().countItem(Items.EMERALD) == 0, "the villager paid for a head that was kept");
				check(PlayerMailStorage.get(player.level().getServer()).getPendingCount(SAM) == 0, "a kept head was posted as well");
			});
		}

		private void broken() {
			server(player -> {
				reset(player);
				BlockPos at = player.blockPosition().offset(2, 0, 0);
				BlockPos far = home.offset(100, 0, 0);
				put(player.level(), at, SAM, 60, false, plenty());
				villager.snapTo(far.getX(), far.getY(), far.getZ() + 60, 0, 0);
				accept(player);
				DeadHeadManager.onBlockBreakAfter(player.level(), player, at, Blocks.SKELETON_SKULL.defaultBlockState(), null);
				check(quest(player).checkCompletion(player), "breaking the head open did not finish the errand");
				villager.snapTo(home.getX(), home.getY(), home.getZ(), 0, 0);
			});
		}

		private void beaten() {
			server(player -> {
				reset(player);
				put(player.level(), home.offset(200, 0, 0), SAM, 60, false, plenty());
				accept(player);
				DeadHeadManager.forgetIn(Level.OVERWORLD);
			});
			session.waitTicks(45);
			server(player -> {
				check(ActiveQuestManager.getActiveQuests(player).isEmpty(), "the errand is still on the slate with the head gone");
				check(LostHeads.of(player.getUUID()) == null, "the errand is still on record with the head gone");
				check(player.getInventory().countItem(Items.FILLED_MAP) == 0, "the map is still in the pack with the head gone");
				check(VillagerVoice.hasPending(player, villager.getUUID()), "the villager has nothing to say about it");
				reset(player);
			});
		}

		// --- Helpers ---

		private void server(java.util.function.Consumer<ServerPlayer> what) {
			session.onServer(server -> what.accept(session.player()));
		}

		private VillagerQuest offers(ServerPlayer player) {
			return offers(player, villager);
		}

		private VillagerQuest offers(ServerPlayer player, Villager from) {
			return LostHeadQuests.offer(from, "Ro", 10, ALWAYS, player.getUUID());
		}

		private void never(ServerPlayer player, String what, ServerLevel level, BlockPos at, UUID owner, int days, boolean mob, List<Kept> items) {
			reset(player);
			put(level, at, owner, days, mob, items);
			check(offers(player) == null, what + " was spoken of");
		}

		private void accept(ServerPlayer player) {
			VillagerQuest offer = offers(player);
			check(offer != null, "nothing was offered");
			check(ActiveQuestManager.acceptQuest(player, offer, null), "the errand was not taken on");
			theMap(player);
		}

		private VillagerQuest quest(ServerPlayer player) {
			return ActiveQuestManager.getActiveQuests(player).getFirst();
		}

		/** The server stopping and starting: what is only remembered is lost, and what is saved comes back. */
		private void restart(ServerPlayer player) {
			MinecraftServer server = player.level().getServer();
			ActiveQuestManager.saveInterruptedQuests(server);
			DeadHeadManager.markDirty();
			DeadHeadManager.onServerStopping(server);
			check(LostHeads.of(player.getUUID()) == null, "a stop left the errand in memory");
			DeadHeadManager.onServerStarted(server);
			LostHeadQuests.resume(player);
		}

		private void goTo(BlockPos at) {
			server(player -> player.teleportTo(at.getX() + 2.5, at.getY(), at.getZ() + 0.5));
			session.waitTicks(30);
		}

		private void press(int answer) {
			session.waitTicks(5);
			server(player -> {
				String screen = PandoricalApi.screensImpl().openScreenId(player.getUUID());
				check(screen != null && screen.startsWith("pandorical_dialog:"), "the head asked nothing: " + screen);
				PandoricalApi.screensImpl().handleAction(player, new ScreenActionC2S(screen, "answer:" + answer, "click", Map.of()));
			});
			session.waitTicks(5);
		}

		private static InteractionResult use(ServerPlayer player, BlockPos at) {
			return DeadHeadManager.onUseBlock(player, player.level(), InteractionHand.MAIN_HAND, new BlockHitResult(Vec3.atCenterOf(at), Direction.UP, at, false));
		}

		private static ItemStack theMap(ServerPlayer player) {
			for (int slot = 0; slot < player.getInventory().getContainerSize(); slot++) {
				ItemStack stack = player.getInventory().getItem(slot);
				if (stack.is(Items.FILLED_MAP)) return stack;
			}
			throw new AssertionError("no map was handed over");
		}

		private static ItemStack letterTo(MinecraftServer server, UUID owner) {
			PlayerMailStorage post = PlayerMailStorage.get(server);
			post.collectPending(owner);
			List<MailMessage> letters = post.getMessages(owner);
			check(letters.size() == 1, "the owner has " + letters.size() + " letters, not one");
			ItemStack claim = letters.getFirst().getAttachments().getFirst();
			post.deleteMessage(owner, letters.getFirst().getId());
			return claim;
		}

		private static ItemStack claimIn(ServerPlayer player) {
			for (int slot = 0; slot < player.getInventory().getContainerSize(); slot++) {
				if (name(player.getInventory().getItem(slot)).contains("dead_heads_sent_home")) return player.getInventory().getItem(slot);
			}
			throw new AssertionError("the head is not in the pack");
		}

		private static Villager cartographer(ServerLevel level, BlockPos at) {
			Villager villager = EntityTypes.VILLAGER.create(level, EntitySpawnReason.COMMAND);
			villager.setVillagerData(villager.getVillagerData().withProfession(level.registryAccess(), VillagerProfession.CARTOGRAPHER));
			villager.snapTo(at.getX(), at.getY(), at.getZ(), 0, 0);
			return villager;
		}

		private static void reset(ServerPlayer player) {
			for (VillagerQuest left : List.copyOf(ActiveQuestManager.getActiveQuests(player))) ActiveQuestManager.abandonByPlayer(player, left);
			LostHeads.forget(player.getUUID());
			VillagerVoice.clearAll();
			entries().clear();
			player.getInventory().clearContent();
		}
	}

	private static List<Kept> plenty() {
		List<Kept> items = new ArrayList<>();
		for (Item item : List.of(Items.DIAMOND, Items.TORCH, Items.BREAD, Items.IRON_PICKAXE, Items.OAK_LOG)) {
			items.add(Kept.loose(new ItemStack(item, item == Items.IRON_PICKAXE ? 1 : 3)));
		}
		return items;
	}

	/** Every slot a player has and three from another mod's, some of it hard to carry: enchanted, holding more, unstackable. */
	private static List<Kept> aWholePack(ServerLevel level) {
		List<Kept> items = new ArrayList<>();
		for (int slot = 0; slot < 41; slot++) {
			ItemStack stack = slot % 2 == 0 ? new ItemStack(Items.COBBLESTONE, 64) : new ItemStack(Items.IRON_SWORD);
			if (slot == 0) {
				stack = new ItemStack(Items.DIAMOND_PICKAXE);
				stack.enchant(level.registryAccess().lookupOrThrow(Registries.ENCHANTMENT).getOrThrow(Enchantments.EFFICIENCY), 5);
			}
			if (slot == 1) {
				stack = new ItemStack(BuiltInShulker.item());
				stack.set(DataComponents.CONTAINER, ItemContainerContents.fromItems(List.of(new ItemStack(Items.EMERALD, 40), new ItemStack(Items.GOLDEN_APPLE, 7))));
			}
			if (slot == 2) stack = new ItemStack(Items.TORCH, 13);
			if (slot == 3) stack = new ItemStack(Items.BREAD, 9);
			items.add(new Kept(stack, "", slot));
		}
		for (int slot = 0; slot < 3; slot++) items.add(new Kept(new ItemStack(Items.SPYGLASS), "dead-heads-test:slots", slot));
		return items;
	}

	private static final class BuiltInShulker {
		static Item item() { return net.minecraft.core.registries.BuiltInRegistries.ITEM.getValue(Identifier.withDefaultNamespace("shulker_box")); }
	}

	private static String name(ItemStack stack) {
		return stack.getItem() + " " + stack.getComponentsPatch();
	}

	private static Map<String, Integer> counts(ServerPlayer player) {
		Map<String, Integer> counts = new TreeMap<>();
		for (int slot = 0; slot < player.getInventory().getContainerSize(); slot++) {
			ItemStack stack = player.getInventory().getItem(slot);
			if (!stack.isEmpty()) counts.merge(name(stack), stack.getCount(), Integer::sum);
		}
		return counts;
	}

	@SuppressWarnings("unchecked")
	static Map<DimPos, DeadHeadEntry> entries() {
		try {
			Field field = DeadHeadManager.class.getDeclaredField("entries");
			field.setAccessible(true);
			return (Map<DimPos, DeadHeadEntry>) field.get(null);
		} catch (ReflectiveOperationException e) {
			throw new AssertionError("cannot reach the record of heads", e);
		}
	}

	private static long deathAt(BlockPos at) {
		return entries().get(new DimPos("minecraft:overworld", at)).deathTimeMs;
	}

	/** A head somebody left this many days ago, on record and standing. */
	static void put(ServerLevel level, BlockPos at, UUID owner, int days, boolean mob, List<Kept> items) {
		level.setBlockAndUpdate(at, Blocks.SKELETON_SKULL.defaultBlockState());
		entries().put(new DimPos(level.dimension().identifier().toString(), at.immutable()), new DeadHeadEntry(owner, "Sam", items,
			System.currentTimeMillis() - days * DAY - 1000, mob, true));
	}

	private static void check(boolean holds, String otherwise) {
		if (!holds) throw new AssertionError(otherwise);
	}
}
