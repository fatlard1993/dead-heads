package justfatlard.dead_heads.integration;

import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;

/**
 * The Pandorical half of {@link justfatlard.dead_heads.Lent}.
 *
 * <p>Names Pandorical types directly, so it must only be loaded behind the PRESENT guard there.
 */
public final class PandoricalLoans {
	private PandoricalLoans() {}

	public static Component why(ServerPlayer player) {
		return justfatlard.pandorical.api.PandoricalApi.loans().onLoan(player);
	}
}
