package justfatlard.dead_heads;

import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;

/**
 * Whether what a player carries is theirs right now, as the mod lending it tells Pandorical: an
 * arena's loadout, a lesson's props, a builder's materials.
 *
 * <p>A head moves things out of a pack and back into one some way the game itself does not, so it
 * asks first. A death on loan places no head: what is carried is the lender's, and kept in a head it
 * would outlast the loan and be taken home. And a head is not opened into a pack on loan, where what
 * came out would be lost when the loan ends.
 *
 * <p>Without Pandorical, or with one from before 15.35.0, nothing is ever on loan.
 */
public final class Lent {
	private Lent() {}

	private static final boolean PRESENT = FabricLoader.getInstance().isModLoaded("pandorical");
	private static volatile boolean older;

	/** Why this player's pack is not theirs right now, put to them, or null when it is. */
	public static Component why(ServerPlayer player) {
		if (!PRESENT || older) return null;
		try {
			return justfatlard.dead_heads.integration.PandoricalLoans.why(player);
		} catch (LinkageError e) {
			older = true;
			Main.LOGGER.warn("[dead-heads] this Pandorical has no loans (15.35.0 and on); a pack on loan is treated as the player's own");
			return null;
		}
	}
}
