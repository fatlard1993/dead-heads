package justfatlard.dead_heads;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.core.GlobalPos;
import net.minecraft.core.UUIDUtil;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;

/**
 * Who a villager has sent after whose long-unclaimed head, and how it went.
 *
 * <p>Kept in the heads' own record rather than with the quests, which Village Quests forgets at a
 * stop: the server restarts every night and the walk can take longer than a day. Names no other
 * mod's types; the quest itself is {@link justfatlard.dead_heads.integration.LostHeadQuests}.
 */
public final class LostHeads {
	private LostHeads() {}

	private static final boolean QUESTS = FabricLoader.getInstance().isModLoaded("village-quests-justfatlard");
	private static final boolean MAIL = FabricLoader.getInstance().isModLoaded("village-mail");

	public enum Ending { LOOKING, KEPT, SENT }

	/** One player's errand. The quest on their slate holds this same object. */
	public static final class Search {
		public final GlobalPos head;
		public final long deathTimeMs;
		public final String ownerName;
		public final String words;
		public final String whereabouts;
		public final String villagerName;
		public UUID villager;
		public long promisedMs;
		public Ending ending = Ending.LOOKING;

		public Search(GlobalPos head, long deathTimeMs, String ownerName, String words, String whereabouts, String villagerName, UUID villager) {
			this.head = head;
			this.deathTimeMs = deathTimeMs;
			this.ownerName = ownerName;
			this.words = words;
			this.whereabouts = whereabouts;
			this.villagerName = villagerName;
			this.villager = villager;
		}
	}

	private static final Map<UUID, Search> searches = new HashMap<>();

	/** What this player was sent to find and has not reported back on, or null. */
	public static Search of(UUID player) {
		return searches.get(player);
	}

	public static void begin(UUID player, Search search) {
		search.promisedMs = System.currentTimeMillis();
		searches.put(player, search);
		DeadHeadManager.markDirty();
	}

	public static void forget(UUID player) {
		if (searches.remove(player) != null) DeadHeadManager.markDirty();
	}

	public static void villagerGone(UUID villager) {
		if (searches.values().removeIf(search -> search.villager.equals(villager))) DeadHeadManager.markDirty();
	}

	static boolean isSeeking(ServerPlayer player, GlobalPos head, long deathTimeMs) {
		Search search = QUESTS ? searches.get(player.getUUID()) : null;
		return search != null && search.ending == Ending.LOOKING && search.deathTimeMs == deathTimeMs && search.head.equals(head);
	}

	/** The head is dealt with by the one sent for it. Called before it is taken away, or it reads as beaten to it. */
	static void found(ServerPlayer player, GlobalPos head, long deathTimeMs, Ending ending) {
		if (!isSeeking(player, head, deathTimeMs)) return;
		Search search = searches.get(player.getUUID());
		search.ending = ending;
		DeadHeadManager.markDirty();
		player.sendSystemMessage(Component.literal(ending == Ending.SENT
			? search.ownerName + "'s things are on their way home. " + search.villagerName + " will want to hear it"
			: "You found " + search.ownerName + "'s head. " + search.villagerName + " will want to hear it"));
	}

	/**
	 * Ask the player sent for this head what becomes of what is in it.
	 *
	 * @return false where there is nothing to choose between: no post to send it by, or no screen to
	 *         ask on. The head then opens as any other does
	 */
	static boolean ask(ServerPlayer player, GlobalPos head, DeadHeadManager.DeadHeadEntry entry) {
		if (!MAIL || !FabricLoader.getInstance().isModLoaded("pandorical")) return false;
		try {
			return justfatlard.dead_heads.integration.HeadChoice.ask(player, head, entry.ownerUuid, entry.ownerName, entry.deathTimeMs, entry.items.size());
		} catch (LinkageError older) {
			Main.LOGGER.warn("[{}] this Pandorical has no dialogs, so a head can't be sent home: {}", Main.MOD_ID, older.toString());
			return false;
		}
	}

	static ListTag write() {
		ListTag list = new ListTag();
		searches.forEach((player, search) -> {
			CompoundTag tag = new CompoundTag();
			tag.store("player", UUIDUtil.CODEC, player);
			tag.store("head", GlobalPos.CODEC, search.head);
			tag.putLong("deathTime", search.deathTimeMs);
			tag.putString("ownerName", search.ownerName);
			tag.putString("words", search.words);
			tag.putString("whereabouts", search.whereabouts);
			tag.putString("villagerName", search.villagerName);
			tag.store("villager", UUIDUtil.CODEC, search.villager);
			tag.putLong("promised", search.promisedMs);
			tag.putString("ending", search.ending.name());
			list.add(tag);
		});
		return list;
	}

	static void read(ListTag list) {
		searches.clear();
		list.compoundStream().forEach(tag -> {
			UUID player = tag.read("player", UUIDUtil.CODEC).orElse(null);
			UUID villager = tag.read("villager", UUIDUtil.CODEC).orElse(null);
			GlobalPos head = tag.read("head", GlobalPos.CODEC).orElse(null);
			if (player == null || villager == null || head == null) return;
			Search search = new Search(head, tag.getLongOr("deathTime", 0L), tag.getStringOr("ownerName", ""), tag.getStringOr("words", ""),
				tag.getStringOr("whereabouts", ""), tag.getStringOr("villagerName", ""), villager);
			search.promisedMs = tag.getLongOr("promised", 0L);
			String ending = tag.getStringOr("ending", "");
			for (Ending one : Ending.values()) if (one.name().equals(ending)) search.ending = one;
			searches.put(player, search);
		});
	}

	static void clear() {
		searches.clear();
	}
}
