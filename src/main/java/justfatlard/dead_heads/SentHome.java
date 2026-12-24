package justfatlard.dead_heads;

import com.mojang.authlib.GameProfile;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.minecraft.ChatFormatting;
import net.minecraft.core.UUIDUtil;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.RegistryOps;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.item.component.ItemLore;
import net.minecraft.world.item.component.ResolvableProfile;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.BlockHitResult;

/**
 * Heads sent home by post: one item in one letter, whatever was inside.
 *
 * <p>The item is only a claim. What was in the head stays in the heads' own record under the claim's
 * id, because a letter carries a single stack, and because a pack can hold what an item cannot:
 * stacks past 99 crash a vanilla client that is shown them inside another item. The record already
 * keeps all of it, slots of other mods included.
 */
public final class SentHome {
	private SentHome() {}

	private static final String CLAIM_KEY = "dead_heads_sent_home";

	private record Parcel(UUID owner, List<Kept> items) {}

	private static final Map<UUID, Parcel> parcels = new HashMap<>();

	/** Put a head's contents by for its owner, and make the item that claims them. */
	static ItemStack pack(DeadHeadManager.DeadHeadEntry head) {
		UUID id = UUID.randomUUID();
		parcels.put(id, new Parcel(head.ownerUuid, List.copyOf(head.items)));

		ItemStack claim = new ItemStack(Items.PLAYER_HEAD);
		claim.set(DataComponents.PROFILE, ResolvableProfile.createResolved(new GameProfile(head.ownerUuid, head.ownerName)));
		claim.set(DataComponents.CUSTOM_NAME, Component.literal(head.ownerName + "'s Head").withStyle(style -> style.withItalic(false)));
		claim.set(DataComponents.LORE, new ItemLore(List.of(
			line("Everything you had when you fell is in it"),
			line("Hold it and right-click to have it back"))));
		CompoundTag marker = new CompoundTag();
		marker.store(CLAIM_KEY, UUIDUtil.CODEC, id);
		claim.set(DataComponents.CUSTOM_DATA, CustomData.of(marker));
		return claim;
	}

	private static Component line(String text) {
		return Component.literal(text).withStyle(style -> style.withItalic(false).withColor(ChatFormatting.GRAY));
	}

	/** The letter never went: the contents are the head's again. */
	static void unpack(ItemStack claim) {
		parcels.remove(idOf(claim));
	}

	private static UUID idOf(ItemStack stack) {
		CustomData data = stack.get(DataComponents.CUSTOM_DATA);
		return data == null ? null : data.copyTag().read(CLAIM_KEY, UUIDUtil.CODEC).orElse(null);
	}

	public static InteractionResult onUseItem(Player player, Level level, InteractionHand hand) {
		ItemStack held = player.getItemInHand(hand);
		UUID id = idOf(held);
		if (id == null) return InteractionResult.PASS;
		if (player instanceof ServerPlayer serverPlayer) open(serverPlayer, hand, id);
		return InteractionResult.SUCCESS;
	}

	/** Against a block too, where it would otherwise be set down as an ordinary skull and the claim lost. */
	public static InteractionResult onUseBlock(Player player, Level level, InteractionHand hand, BlockHitResult hit) {
		return onUseItem(player, level, hand);
	}

	private static void open(ServerPlayer player, InteractionHand hand, UUID id) {
		Component lent = Lent.why(player);
		if (lent != null) {
			player.sendSystemMessage(Component.empty().append("You can't open this while ").append(lent)
				.append(": what is in it would be lost when you hand back what you are carrying"));
			return;
		}

		Parcel parcel = parcels.remove(id);
		// Out of the hand first, so what was carried in that hand has its place again.
		ItemStack claim = player.getItemInHand(hand);
		player.setItemInHand(hand, ItemStack.EMPTY);
		if (parcel == null) {
			player.sendSystemMessage(Component.literal("There is nothing left in it"));
			return;
		}

		List<Kept> left = new ArrayList<>(DeadHeadManager.giveBack(player, parcel.items(), parcel.owner().equals(player.getUUID())));
		if (!left.isEmpty()) {
			// Back into the hand, not into a pack with no room for it: dropped, it would despawn, and
			// what is left with it. Whatever came to that hand waits in it with the rest.
			ItemStack inHand = player.getItemInHand(hand);
			int slot = hand == InteractionHand.MAIN_HAND ? player.getInventory().getSelectedSlot() : Inventory.SLOT_OFFHAND;
			if (!inHand.isEmpty()) left.add(new Kept(inHand, "", slot));
			player.setItemInHand(hand, claim);
			parcels.put(id, new Parcel(parcel.owner(), left));
			player.sendSystemMessage(Component.literal("Your pack is full. " + (left.size() == 1 ? "One stack is" : left.size() + " stacks are") + " still in the head"));
		}
		DeadHeadManager.markDirty();
	}

	static ListTag write(RegistryOps<Tag> ops) {
		ListTag list = new ListTag();
		parcels.forEach((id, parcel) -> {
			CompoundTag tag = new CompoundTag();
			tag.store("id", UUIDUtil.CODEC, id);
			tag.store("owner", UUIDUtil.CODEC, parcel.owner());
			tag.put("items", DeadHeadManager.writeItems(parcel.items(), ops));
			list.add(tag);
		});
		return list;
	}

	static void read(ListTag list, RegistryOps<Tag> ops) {
		parcels.clear();
		list.compoundStream().forEach(tag -> {
			UUID id = tag.read("id", UUIDUtil.CODEC).orElse(null);
			UUID owner = tag.read("owner", UUIDUtil.CODEC).orElse(null);
			if (id != null && owner != null) parcels.put(id, new Parcel(owner, new ArrayList<>(DeadHeadManager.readItems(tag.getListOrEmpty("items"), ops))));
		});
	}

	static void clear() {
		parcels.clear();
	}
}
