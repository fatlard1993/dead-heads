package justfatlard.dead_heads.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import justfatlard.dead_heads.DeadHeadManager;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.boss.enderdragon.EnderDragon;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/**
 * The dragon flies through a player's head instead of erasing it.
 *
 * <p>It clears what it touches without drops, and it is touching whoever it just killed, so the
 * head that death placed is gone a tick later and its contents scatter off the edge of the island.
 * Locked or not: an open head broken over the void loses everything just the same.
 */
@Mixin(EnderDragon.class)
public abstract class DragonSparesHeadsMixin {

	@WrapOperation(method = "checkWalls",
		at = @At(value = "INVOKE", target = "Lnet/minecraft/server/level/ServerLevel;removeBlock(Lnet/minecraft/core/BlockPos;Z)Z"))
	private boolean deadHeads$spareHeads(ServerLevel level, BlockPos pos, boolean movedByPiston, Operation<Boolean> original) {
		if (DeadHeadManager.isPlayerHead(level, pos)) return false;
		return original.call(level, pos, movedByPiston);
	}
}
