package justfatlard.dead_heads.integration;

import java.util.UUID;
import justfatlard.village_mail.api.MailApi;
import justfatlard.village_mail.mail.PlayerMailStorage;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.item.ItemStack;

/**
 * Sending a head to its owner through Village Mail, mailbox or none: a letter to somebody without
 * one is held at the post until they come for it, however long that is.
 *
 * <p>Names Village Mail's types, so it is only loaded where that mod is.
 */
public final class HeadPost {
	private HeadPost() {}

	/**
	 * Village Mail throws the oldest letters away, whatever is in them, once somebody has 200. Well
	 * short of that, so sending one never costs its owner another.
	 */
	private static final int CROWDED = 150;

	public static boolean hasRoom(MinecraftServer server, UUID owner) {
		PlayerMailStorage post = PlayerMailStorage.get(server);
		return post.getMessageCount(owner) < CROWDED && post.getPendingCount(owner) < CROWDED;
	}

	public static void send(MinecraftServer server, UUID owner, String finder, long days, ItemStack head) {
		MailApi.sendMessageWithItems(server, owner, finder, "I found your head where you fell " + days
			+ " days ago, with everything still in it. It seemed like you should have it back."
			+ " Hold it and right-click, and it all goes back where you had it.", head);
	}
}
