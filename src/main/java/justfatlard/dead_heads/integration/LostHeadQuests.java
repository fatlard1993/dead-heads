package justfatlard.dead_heads.integration;

import java.util.List;
import java.util.Random;
import java.util.UUID;
import justfatlard.dead_heads.DeadHeadManager;
import justfatlard.dead_heads.DeadHeadsConfig;
import justfatlard.dead_heads.LostHeadMap;
import justfatlard.dead_heads.LostHeads;
import justfatlard.dead_heads.LostHeads.Ending;
import justfatlard.dead_heads.LostHeads.Search;
import justfatlard.pandorical.api.PandoricalApi;
import justfatlard.village_quests.api.QuestRegistry;
import justfatlard.village_quests.manager.ActiveQuestManager;
import justfatlard.village_quests.quest.VillagerQuest;
import justfatlard.village_quests.util.VillagerVoice;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Prediction;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/**
 * A villager who knows where somebody fell long ago, and has a map to it.
 *
 * <p>Names Village Quests' types, and Pandorical's, which it depends on, so it is only loaded where
 * that mod is.
 */
public final class LostHeadQuests {
	private LostHeadQuests() {}

	/** The ones who draw the land, bury people and walk about in it. */
	private static final List<String> PROFESSIONS = List.of("cartographer", "cleric", "shepherd", "fisherman");
	private static final float OFFER_CHANCE = 0.25F;
	private static final long PATIENCE_MS = 14L * 24 * 60 * 60 * 1000;

	/** One of this many nearest, so two players asking are not always sent to the same one. */
	private static final int NEAREST = 3;

	private static final int STANDING_KEPT = 4;
	private static final int STANDING_SENT = 8;
	private static final int EMERALDS_SENT = 5;

	public static void register() {
		for (String profession : PROFESSIONS) QuestRegistry.registerProfessionQuestFor(profession, LostHeadQuests::offer);
		ServerPlayConnectionEvents.JOIN.register((handler, sender, server) -> resume(handler.player));
		ServerTickEvents.END_SERVER_TICK.register(server -> {
			if (server.getTickCount() % 20 == 0) callOffTheBeaten(server);
		});
		ServerLivingEntityEvents.AFTER_DEATH.register((entity, source) -> {
			if (entity instanceof Villager villager) LostHeads.villagerGone(villager.getUUID());
		});
	}

	public static VillagerQuest offer(Villager villager, String name, int standing, Random random, UUID playerId) {
		if (standing < 0 || random.nextFloat() >= OFFER_CHANCE || LostHeads.of(playerId) != null) return null;
		if (!(villager.level() instanceof ServerLevel level) || !canBeWalked(level)) return null;

		List<DeadHeadManager.Unclaimed> heads = DeadHeadManager.unclaimedNear(level, villager.blockPosition(), playerId, DeadHeadsConfig.lostHeadDays());
		if (heads.isEmpty()) return null;
		DeadHeadManager.Unclaimed head = heads.get(random.nextInt(Math.min(NEAREST, heads.size())));

		String whereabouts = LostHeadMap.whereabouts(level, villager.blockPosition(), head.head().pos());
		String ago = LostHeadMap.ago(head.deathTimeMs());
		String[] words = {
			"Somebody fell out there, " + ago + ". " + head.ownerName() + ", they called them. It's " + whereabouts
				+ ". Nobody ever came for what they had on them. I've marked a map. Would you go and see to it?",
			head.ownerName() + " never came back for their things. " + capital(ago) + ", that was. I know where it is: "
				+ whereabouts + ". It bothers me, all of it just lying there. Take the map.",
			"There's a skull out there with " + head.ownerName() + "'s whole pack in it, " + whereabouts + ". " + capital(ago)
				+ ", and not a soul has been. I'd go, but look at me. Here, I drew you a map."
		};
		return new Errand(playerId, new Search(head.head(), head.deathTimeMs(), head.ownerName(),
			words[random.nextInt(words.length)], whereabouts, name, villager.getUUID()));
	}

	/**
	 * A world a map can be read in and a player can cross: not one under a roof, where a map is all
	 * bedrock, nor any world another mod keeps for itself. That is any realm at all, whatever its
	 * traits: the geodes behind amethyst doors have none, and nobody can walk into one.
	 */
	private static boolean canBeWalked(ServerLevel level) {
		return !level.dimensionType().hasCeiling() && PandoricalApi.realms().of(level.dimension()) == null;
	}

	private static String capital(String words) {
		return Character.toUpperCase(words.charAt(0)) + words.substring(1);
	}

	/** What the player still owes, back on their slate, unless it has waited too long. */
	public static void resume(ServerPlayer player) {
		Search search = LostHeads.of(player.getUUID());
		if (search == null) return;
		if (System.currentTimeMillis() - search.promisedMs >= PATIENCE_MS) {
			drop(player, search);
			return;
		}
		Errand errand = new Errand(player.getUUID(), search);
		errand.setAcceptedAtMs(search.promisedMs);
		QuestRegistry.resume(player, errand);
	}

	/** Whoever's head has been emptied or broken by somebody else has nothing left to look for. */
	public static void callOffTheBeaten(MinecraftServer server) {
		for (ServerPlayer player : server.getPlayerList().getPlayers()) {
			Search search = LostHeads.of(player.getUUID());
			if (search == null || search.ending != Ending.LOOKING || DeadHeadManager.isStanding(search.head, search.deathTimeMs)) continue;
			if (PandoricalApi.isHeld(player)) continue;
			ActiveQuestManager.callOff(server, quest -> quest instanceof Errand errand && errand.search == search, (who, quest) -> {});
			drop(player, search);
			player.sendSystemMessage(Component.literal("Somebody got to " + search.ownerName + "'s head before you. "
				+ search.villagerName + " isn't waiting on you for it"));
			VillagerVoice.queue(player, search.villager, search.villagerName,
				"I heard somebody got there first. Well. It isn't lying out there any more, and that's all I wanted. Thank you for going.");
		}
	}

	private static void drop(ServerPlayer player, Search search) {
		LostHeads.forget(player.getUUID());
		LostHeadMap.take(player, search);
	}

	private static final class Errand extends VillagerQuest {
		private final UUID playerId;
		private final Search search;

		Errand(UUID playerId, Search search) {
			super(QuestType.FETCH, search.villagerName, search.villager, STANDING_KEPT);
			this.playerId = playerId;
			this.search = search;
		}

		@Override
		public String getDescription() {
			return search.words;
		}

		@Override
		public String getObjective() {
			return switch (search.ending) {
				case LOOKING -> "Find " + search.ownerName + "'s head, a skull " + search.whereabouts + ": it is the X on the map";
				case KEPT -> "Tell " + requesterName + " you found " + search.ownerName + "'s head";
				case SENT -> "Tell " + requesterName + " that " + search.ownerName + "'s things are on their way home";
			};
		}

		@Override
		public boolean checkCompletion(ServerPlayer player) {
			return search.ending != Ending.LOOKING;
		}

		@Override
		public int getReputationShift() {
			return search.ending == Ending.SENT ? STANDING_SENT : STANDING_KEPT;
		}

		@Override
		public Item getGiveItem() {
			return Items.FILLED_MAP;
		}

		@Override
		public Item getSubmissionItem() {
			return Items.FILLED_MAP;
		}

		@Override
		public String getProgressHint(ServerPlayer player) {
			return "Not found it? It's " + search.whereabouts + ". Look for a skull. You may have to dig.";
		}

		@Override
		public void onAccept(ServerPlayer player) {
			LostHeads.begin(playerId, search);
			ServerLevel level = player.level().getServer().getLevel(search.head.dimension());
			player.getInventory().placeItemBackInInventory(LostHeadMap.draw(level, search), Prediction.SERVER_ONLY);
		}

		@Override
		public void setVillagerUuid(UUID villager) {
			super.setVillagerUuid(villager);
			search.villager = villager;
			DeadHeadManager.markDirty();
		}

		@Override
		public void onDropped(ServerPlayer player) {
			drop(player, search);
		}

		@Override
		public void onComplete(ServerPlayer player) {
			if (completed || search.ending == Ending.LOOKING) return;
			completed = true;
			drop(player, search);
			if (search.ending == Ending.KEPT) {
				VillagerVoice.queue(player, villagerUuid, requesterName, "So that's what became of it. Better in your hands than in the ground. "
					+ search.ownerName + " had long enough to come back for it.");
				return;
			}
			VillagerVoice.queueBeats(player, villagerUuid, requesterName, List.of(
				"You sent it home? All of it? *sits down* I didn't think anybody would.",
				"Here. It isn't much. " + search.ownerName + " would give you more, I expect."));
			player.getInventory().placeItemBackInInventory(new ItemStack(Items.EMERALD, EMERALDS_SENT), Prediction.SERVER_ONLY);
		}

		@Override
		public long patienceMs() {
			return PATIENCE_MS;
		}

		@Override
		public boolean keptByItsMod() {
			return true;
		}

		@Override
		public boolean sendsThankYouLetter() {
			return false;
		}
	}
}
