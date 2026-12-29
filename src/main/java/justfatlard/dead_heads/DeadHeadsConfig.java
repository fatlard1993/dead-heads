package justfatlard.dead_heads;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Properties;
import net.fabricmc.loader.api.FabricLoader;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public class DeadHeadsConfig {
	private static final Logger LOGGER = LoggerFactory.getLogger("DeadHeads");
	private static final Path CONFIG_PATH = FabricLoader.getInstance().getConfigDir().resolve("dead-heads.properties");

	private static int lockDurationMinutes = 5;
	private static int lostHeadDays = 30;
	private static boolean mobHeadsDefault = false;
	private static int mobHeadDecaySeconds = 600;
	private static boolean wholeBody = false;
	private static boolean mobWholeBody = false;
	private static boolean ragdoll = false;
	private static boolean mobRagdoll = false;
	private static boolean sharpHarvest = false;

	private static final String DEFAULT_CONFIG = """
			# Dead Heads Configuration
			# Delete this file to regenerate with defaults.

			# Minutes before a death head unlocks for other players to loot.
			# Set to 0 to disable locking entirely.
			lock_duration_minutes=5

			# Days a player's head lies unclaimed before a villager may send somebody
			# else to find it, with Village Quests installed.
			# Set to 0 and villagers never do.
			lost_head_days=30

			# Starting value of the dead-heads:mob_heads game rule for worlds that
			# have never set it. With the rule on, a mob killed by a player leaves
			# its drops inside a head block instead of scattering item entities.
			# Off by default so existing worlds are unchanged; any world can still
			# override this in-game with /gamerule dead-heads:mob_heads true
			mob_heads_default=false

			# Seconds a mob head survives before it rots. Vanilla items despawn
			# after 6000 ticks (300 seconds), so the default is twice that.
			# When a head rots its contents are consumed, not dropped, and the
			# ground around it gets a bonemeal growth instead.
			# Set to 0 to keep mob heads forever.
			mob_head_decay_seconds=600

			# What a dead player leaves: head, or body for a whole body lying where
			# they fell, in their skin. Both hold everything the same way.
			death_leaves=head

			# What a mob leaves where it leaves a head: head, or body for the whole mob
			# lying where it fell. Needs mob heads, or sharp_harvest for animals.
			mob_leaves=head

			# A dying player falls limp the way they were knocked, instead of the
			# game's sideways topple. Seen by players with Pandorical.
			ragdoll=false

			# The same for mobs.
			mob_ragdoll=false

			# An animal killed by a player leaves a skull holding its meat and leather,
			# and only something sharp in hand (a sword, an axe or a throwing knife)
			# gets them out. Monsters and players are unchanged.
			sharp_harvest=false
			""";

	public static void load() {
		if (!Files.exists(CONFIG_PATH)) {
			createDefaultConfig();
			LOGGER.info("[{}] Created default config at {}", Main.MOD_ID, CONFIG_PATH);
			return;
		}

		Properties props = new Properties();
		try (InputStream in = Files.newInputStream(CONFIG_PATH)) {
			props.load(in);
		} catch (IOException e) {
			LOGGER.error("[{}] Failed to read config, using defaults: {}", Main.MOD_ID, e.getMessage());
			return;
		}

		lockDurationMinutes = getInt(props, "lock_duration_minutes", lockDurationMinutes);
		lostHeadDays = getInt(props, "lost_head_days", lostHeadDays);
		mobHeadsDefault = getBoolean(props, "mob_heads_default", mobHeadsDefault);
		mobHeadDecaySeconds = getInt(props, "mob_head_decay_seconds", mobHeadDecaySeconds);
		wholeBody = getWholeBody(props, "death_leaves");
		mobWholeBody = getWholeBody(props, "mob_leaves");
		ragdoll = getBoolean(props, "ragdoll", ragdoll);
		mobRagdoll = getBoolean(props, "mob_ragdoll", mobRagdoll);
		sharpHarvest = getBoolean(props, "sharp_harvest", sharpHarvest);
		LOGGER.info("[{}] Config loaded from {}", Main.MOD_ID, CONFIG_PATH);
	}

	public static long getLockDurationMs() {
		return lockDurationMinutes * 60L * 1000L;
	}

	public static boolean mobHeadsDefault() {
		return mobHeadsDefault;
	}

	public static long getMobHeadDecayMs() {
		return mobHeadDecaySeconds * 1000L;
	}

	/** Whether a player's death leaves a whole body, and not a head alone. */
	public static boolean wholeBody() { return wholeBody; }
	/** Whether a mob that leaves a head leaves a whole body in its place. */
	public static boolean mobWholeBody() { return mobWholeBody; }
	public static boolean ragdoll() { return ragdoll; }
	public static boolean mobRagdoll() { return mobRagdoll; }
	public static boolean sharpHarvest() { return sharpHarvest; }

	private static boolean getWholeBody(Properties props, String key) {
		String value = props.getProperty(key, "head").trim();
		if (value.equalsIgnoreCase("body")) return true;
		if (!value.isEmpty() && !value.equalsIgnoreCase("head")) {
			LOGGER.warn("[{}] Invalid value for '{}': '{}', using head", Main.MOD_ID, key, value);
		}
		return false;
	}

	private static int getInt(Properties props, String key, int defaultValue) {
		String value = props.getProperty(key);
		if (value == null || value.isBlank()) return defaultValue;
		try {
			return Integer.parseInt(value.trim());
		} catch (NumberFormatException e) {
			LOGGER.warn("[{}] Invalid value for '{}': '{}', using default {}", Main.MOD_ID, key, value, defaultValue);
			return defaultValue;
		}
	}

	private static boolean getBoolean(Properties props, String key, boolean defaultValue) {
		String value = props.getProperty(key);
		if (value == null || value.isBlank()) return defaultValue;
		String trimmed = value.trim();
		if (trimmed.equalsIgnoreCase("true")) return true;
		if (trimmed.equalsIgnoreCase("false")) return false;
		LOGGER.warn("[{}] Invalid value for '{}': '{}', using default {}", Main.MOD_ID, key, value, defaultValue);
		return defaultValue;
	}

	private static void createDefaultConfig() {
		try {
			Files.createDirectories(CONFIG_PATH.getParent());
			Files.writeString(CONFIG_PATH, DEFAULT_CONFIG);
		} catch (IOException e) {
			LOGGER.error("[{}] Failed to create default config: {}", Main.MOD_ID, e.getMessage());
		}
	}

	/**
	 * Write one value back into the config file, keeping the file's comments and order: the
	 * line for the key is replaced where it stands, or added at the end when it is missing.
	 */
	private static void store(String key, String value) {
		try {
			java.nio.file.Path path = CONFIG_PATH;
			java.util.List<String> lines = java.nio.file.Files.exists(path)
				? new java.util.ArrayList<>(java.nio.file.Files.readAllLines(path))
				: new java.util.ArrayList<>();
			boolean found = false;
			for (int i = 0; i < lines.size(); i++) {
				if (lines.get(i).trim().startsWith(key + "=") || lines.get(i).trim().startsWith(key + " =")) {
					lines.set(i, key + "=" + value);
					found = true;
				}
			}
			if (!found) lines.add(key + "=" + value);
			java.nio.file.Files.createDirectories(path.getParent());
			java.nio.file.Files.write(path, lines);
		} catch (java.io.IOException e) {
			LOGGER.warn("Could not write dead-heads config", e);
		}
	}

	public static int lockDurationMinutes() { return lockDurationMinutes; }
	public static int lostHeadDays() { return lostHeadDays; }
	public static int mobHeadDecaySeconds() { return mobHeadDecaySeconds; }

	public static void setLockDurationMinutes(int minutes) { lockDurationMinutes = minutes; store("lock_duration_minutes", String.valueOf(minutes)); }
	public static void setLostHeadDays(int days) { lostHeadDays = days; store("lost_head_days", String.valueOf(days)); }
	public static void setMobHeadsDefault(boolean on) { mobHeadsDefault = on; store("mob_heads_default", String.valueOf(on)); }
	public static void setMobHeadDecaySeconds(int seconds) { mobHeadDecaySeconds = seconds; store("mob_head_decay_seconds", String.valueOf(seconds)); }

	public static void setWholeBody(boolean on) { wholeBody = on; store("death_leaves", on ? "body" : "head"); }
	public static void setMobWholeBody(boolean on) { mobWholeBody = on; store("mob_leaves", on ? "body" : "head"); }
	public static void setRagdoll(boolean on) { ragdoll = on; store("ragdoll", String.valueOf(on)); }
	public static void setMobRagdoll(boolean on) { mobRagdoll = on; store("mob_ragdoll", String.valueOf(on)); }
	public static void setSharpHarvest(boolean on) { sharpHarvest = on; store("sharp_harvest", String.valueOf(on)); }

	/** The file's knobs in the mod menu, for ops. */
	public static void menu() {
		justfatlard.pandorical.api.PandoricalApi.commandHelp().describe("/deadheads", "For operators: where a player last died, and sending them back there");
		justfatlard.pandorical.api.PandoricalApi.settings().serverGroup(Main.MOD_ID, "Dead Heads")
			.number("lockDuration", "Head lock, minutes", 0, 60, 1, 5)
			.describe("How long a dropped head is the dead player's alone; 0 and it is anyone's from the start")
			.backedBy(player -> lockDurationMinutes(), (player, v) -> setLockDurationMinutes(v));
		justfatlard.pandorical.api.PandoricalApi.settings().serverGroup(Main.MOD_ID, "Dead Heads")
			.number("lostHeadDays", "Lost heads, days", 0, 180, 5, 30)
			.describe("How long a player's head lies unclaimed before a villager may send somebody else to find it; 0 and they never do. Needs Village Quests")
			.backedBy(player -> lostHeadDays(), (player, v) -> setLostHeadDays(v));
		justfatlard.pandorical.api.PandoricalApi.settings().serverGroup(Main.MOD_ID, "Dead Heads")
			.toggle("mobHeads", "Mob heads by default", false)
			.describe("Mobs drop heads without being asked")
			.backedBy(player -> mobHeadsDefault(), (player, v) -> setMobHeadsDefault(v));
		justfatlard.pandorical.api.PandoricalApi.settings().serverGroup(Main.MOD_ID, "Dead Heads")
			.number("mobHeadDecay", "Mob head decay, seconds", 0, 3600, 60, 600)
			.describe("How long an unclaimed mob head lasts before it rots into the ground around it; 0 keeps it")
			.backedBy(player -> mobHeadDecaySeconds(), (player, v) -> setMobHeadDecaySeconds(v));
		java.util.Map<String, String> leaves = new java.util.LinkedHashMap<>();
		leaves.put("head", "Their head");
		leaves.put("body", "Their whole body");
		justfatlard.pandorical.api.PandoricalApi.settings().serverGroup(Main.MOD_ID, "Dead Heads")
			.choice("deathLeaves", "A dead player leaves", leaves, "head")
			.describe("A head, or a whole body lying where they fell, in their skin. Both hold everything the same way; ones already lying there stay as they are")
			.backedBy(player -> wholeBody() ? "body" : "head", (player, v) -> setWholeBody(v.equals("body")));
		java.util.Map<String, String> mobLeaves = new java.util.LinkedHashMap<>();
		mobLeaves.put("head", "Its head");
		mobLeaves.put("body", "Its whole body");
		justfatlard.pandorical.api.PandoricalApi.settings().serverGroup(Main.MOD_ID, "Dead Heads")
			.choice("mobLeaves", "A dead mob leaves", mobLeaves, "head")
			.describe("Where a mob you kill leaves a head: that, or the whole mob lying where it fell. Needs mob heads on, or for animals, meat and leather needing a blade")
			.backedBy(player -> mobWholeBody() ? "body" : "head", (player, v) -> setMobWholeBody(v.equals("body")));
		justfatlard.pandorical.api.PandoricalApi.settings().serverGroup(Main.MOD_ID, "Dead Heads")
			.toggle("ragdoll", "Players fall limp", false)
			.describe("A dying player tumbles the way they were knocked, instead of toppling sideways. Seen by players with Pandorical")
			.backedBy(player -> ragdoll(), (player, v) -> setRagdoll(v));
		justfatlard.pandorical.api.PandoricalApi.settings().serverGroup(Main.MOD_ID, "Dead Heads")
			.toggle("mobRagdoll", "Mobs fall limp", false)
			.describe("The same for mobs. Seen by players with Pandorical")
			.backedBy(player -> mobRagdoll(), (player, v) -> setMobRagdoll(v));
		justfatlard.pandorical.api.PandoricalApi.settings().serverGroup(Main.MOD_ID, "Dead Heads")
			.toggle("sharpHarvest", "Meat and leather need a blade", false)
			.describe("An animal a player kills leaves a skull holding its meat and leather, and only a sword, an axe or a throwing knife gets them out. Monsters and players are unchanged")
			.backedBy(player -> sharpHarvest(), (player, v) -> setSharpHarvest(v));
	}

}
