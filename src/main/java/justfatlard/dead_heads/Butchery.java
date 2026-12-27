package justfatlard.dead_heads;

import java.util.List;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;

/**
 * Meat and leather that come off an animal only with something sharp in hand, where the server asks
 * for it. Monsters and players are opened bare-handed as ever.
 */
public final class Butchery {
	private Butchery() {}

	private static final TagKey<Item> SHARP = tag("sharp");
	private static final TagKey<Item> CUT = tag("cut_from_animals");

	private static TagKey<Item> tag(String name) {
		return TagKey.create(Registries.ITEM, Identifier.fromNamespaceAndPath(Main.MOD_ID, name));
	}

	/** Whether this kill has to be cut up. */
	static boolean applies(LivingEntity killed) {
		return DeadHeadsConfig.sharpHarvest() && !(killed instanceof Enemy);
	}

	static boolean isCut(ItemStack stack) {
		return stack.is(CUT);
	}

	/** Whether what is left in a kill is out of reach of what this player holds. */
	static boolean outOfReach(Player player, List<Kept> items) {
		return DeadHeadsConfig.sharpHarvest() && !player.getMainHandItem().is(SHARP)
			&& items.stream().anyMatch(kept -> isCut(kept.stack()));
	}

	static void explain(Player player) {
		player.sendOverlayMessage(Component.literal("Meat and leather need something sharp, like a sword or an axe"));
	}
}
