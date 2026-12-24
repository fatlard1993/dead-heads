package justfatlard.dead_heads.integration;

import java.util.List;
import java.util.UUID;
import justfatlard.dead_heads.DeadHeadManager;
import justfatlard.pandorical.api.DialogApi;
import justfatlard.pandorical.api.PandoricalApi;
import net.minecraft.core.GlobalPos;
import net.minecraft.server.level.ServerPlayer;

/**
 * Keep what is in a lost head, or send it home: asked of the player a villager sent for it.
 *
 * <p>Names Pandorical's and Village Mail's types, so it is only loaded where both are.
 */
public final class HeadChoice {
	private HeadChoice() {}

	/** @return false where the player has no screen to be asked on */
	public static boolean ask(ServerPlayer player, GlobalPos head, UUID owner, String ownerName, long deathTimeMs, int stacks) {
		if (!PandoricalApi.isAvailable(player)) return false;

		boolean room = HeadPost.hasRoom(player.level().getServer(), owner);
		String text = ownerName + " fell here " + DeadHeadManager.daysSince(deathTimeMs) + " days ago. "
			+ (stacks == 1 ? "One stack is" : stacks + " stacks are") + " still inside.";
		DialogApi.Choice keep = DialogApi.Choice.of("Keep what is inside");
		DialogApi.Choice leave = DialogApi.Choice.of("Leave it for now");
		if (!room) text += " Their mailbox is too full to take it.";

		PandoricalApi.dialogs().open(player, new DialogApi.Dialog(ownerName + "'s head", text, room
				? List.of(new DialogApi.Choice("Send it home to " + ownerName, "#5CC85C", null), keep, leave)
				: List.of(keep, leave)),
			(who, index) -> {
				if (index == DialogApi.WALKED_AWAY) return;
				int choice = room ? index : index + 1;
				if (choice == 0) DeadHeadManager.sendHome(who, head, deathTimeMs);
				else if (choice == 1) DeadHeadManager.keep(who, head, deathTimeMs);
			});
		return true;
	}
}
