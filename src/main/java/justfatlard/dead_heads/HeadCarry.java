package justfatlard.dead_heads;

import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.UUIDUtil;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;

/**
 * For a mod that takes blocks up and sets them down somewhere else, as a ship does. What a head
 * holds is kept by where it stands, so a head simply moved is one found missing, and spills. Taken
 * up through here it holds everything, its compasses follow it, and it is set down whole.
 *
 * <p>The tag is only a name for the head; what is in it never leaves this mod's keeping. Big Boats
 * calls these by reflection: their names and what they take do not change.
 */
public final class HeadCarry {
	private HeadCarry() {}

	private static final String ID = "head";

	/** Take up the head standing here, before its block goes. Null if it is a plain skull. */
	public static CompoundTag lift(ServerLevel level, BlockPos pos) {
		UUID id = DeadHeadManager.takeUp(level, pos);
		if (id == null) return null;
		CompoundTag tag = new CompoundTag();
		tag.store(ID, UUIDUtil.CODEC, id);
		return tag;
	}

	/** The head's block stands here now. */
	public static void lay(ServerLevel level, BlockPos pos, CompoundTag tag) {
		tag.read(ID, UUIDUtil.CODEC).ifPresent(id -> DeadHeadManager.setDown(level, pos, id));
	}

	/** Where it is on its way, for the compasses pointing at it. */
	public static void carriedTo(ServerLevel level, BlockPos pos, CompoundTag tag) {
		tag.read(ID, UUIDUtil.CODEC).ifPresent(id -> DeadHeadManager.carriedTo(level, pos, id));
	}

	/** Its block could not be set down, so what it holds is dropped here. */
	public static void spill(ServerLevel level, BlockPos pos, CompoundTag tag) {
		tag.read(ID, UUIDUtil.CODEC).ifPresent(id -> DeadHeadManager.spill(level, pos, id));
	}
}
