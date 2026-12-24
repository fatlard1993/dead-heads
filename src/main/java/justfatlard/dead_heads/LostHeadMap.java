package justfatlard.dead_heads;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.MapItem;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.item.component.ItemLore;
import net.minecraft.world.level.saveddata.maps.MapDecorationTypes;
import net.minecraft.world.level.saveddata.maps.MapItemSavedData;

/** The map a villager draws to a lost head, an ordinary filled map with an X, and the words for where that is. */
public final class LostHeadMap {
	private LostHeadMap() {}

	/** The death it was drawn for, which is how a map is known again when its errand is over. */
	private static final String MARKER_KEY = "dead_heads_lost_head";
	/** 512 blocks across. */
	private static final byte ZOOM = 2;
	/** Shallower than this against the sea, a head may as well be on the ground. */
	private static final int DEEP = 8;
	private static final int HIGH = 50;
	private static final String[] WINDS = {"south", "south-west", "west", "north-west", "north", "north-east", "east", "south-east"};

	public static ItemStack draw(ServerLevel level, LostHeads.Search search) {
		BlockPos head = search.head.pos();
		ItemStack map = MapItem.create(level, head.getX(), head.getZ(), ZOOM, true, true);
		MapItem.renderBiomePreviewMap(level, map);
		MapItemSavedData.addTargetDecoration(map, head, "+", MapDecorationTypes.RED_X);
		map.set(DataComponents.ITEM_NAME, Component.literal("Map to " + search.ownerName + "'s Head"));

		List<Component> lore = new ArrayList<>();
		lore.add(line(search.ownerName + " fell here " + ago(search.deathTimeMs)));
		lore.add(line("Look for a skull at height " + head.getY()));
		map.set(DataComponents.LORE, new ItemLore(lore));

		CompoundTag marker = new CompoundTag();
		marker.putLong(MARKER_KEY, search.deathTimeMs);
		map.set(DataComponents.CUSTOM_DATA, CustomData.of(marker));
		return map;
	}

	private static Component line(String text) {
		return Component.literal(text).withStyle(style -> style.withItalic(false).withColor(ChatFormatting.GRAY));
	}

	public static boolean isFor(ItemStack stack, LostHeads.Search search) {
		CustomData data = stack.get(DataComponents.CUSTOM_DATA);
		return data != null && data.copyTag().getLongOr(MARKER_KEY, -1L) == search.deathTimeMs;
	}

	/** Out of the player's pack. One left in a chest or a frame is only a picture by now. */
	public static void take(ServerPlayer player, LostHeads.Search search) {
		Inventory inventory = player.getInventory();
		for (int slot = 0; slot < inventory.getContainerSize(); slot++) {
			if (isFor(inventory.getItem(slot), search)) inventory.setItem(slot, ItemStack.EMPTY);
		}
	}

	/** "about 600 blocks north-west, 40 below the sea": measured, not looked at, since nothing there need be loaded. */
	public static String whereabouts(ServerLevel level, BlockPos from, BlockPos to) {
		int dx = to.getX() - from.getX();
		int dz = to.getZ() - from.getZ();
		// Clockwise from south, as the game measures a yaw.
		int wind = Math.floorMod(Math.round((float) (Math.toDegrees(Math.atan2(-dx, dz)) / 45.0)), 8);
		long blocks = Math.max(1, Math.round(Math.sqrt((double) dx * dx + (double) dz * dz) / 50.0)) * 50;
		String where = "about " + blocks + " blocks " + WINDS[wind];
		int height = to.getY() - level.getSeaLevel();
		if (height < -DEEP) return where + " and " + -height + " below the sea";
		if (height > HIGH) return where + " and " + height + " above the sea";
		return where;
	}

	public static String ago(long deathTimeMs) {
		long days = DeadHeadManager.daysSince(deathTimeMs);
		if (days >= 60) return days / 30 + " months ago";
		if (days >= 30) return "more than a month ago";
		return days == 1 ? "a day ago" : days + " days ago";
	}
}
