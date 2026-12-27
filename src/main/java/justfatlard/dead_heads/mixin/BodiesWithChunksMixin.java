package justfatlard.dead_heads.mixin;

import justfatlard.dead_heads.Bodies;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.PlayerChunkSender;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.chunk.LevelChunk;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** A body comes and goes with the chunk its head is in, player by player. */
@Mixin(PlayerChunkSender.class)
public abstract class BodiesWithChunksMixin {

	@Inject(method = "sendChunk", at = @At("TAIL"))
	private static void deadHeads$sendBodies(ServerGamePacketListenerImpl connection, ServerLevel level, LevelChunk chunk, CallbackInfo ci) {
		Bodies.chunkSent(connection.player, level, chunk.getPos());
	}

	@Inject(method = "dropChunk", at = @At("TAIL"))
	private void deadHeads$dropBodies(ServerPlayer player, ChunkPos pos, CallbackInfo ci) {
		Bodies.chunkDropped(player, pos);
	}
}
