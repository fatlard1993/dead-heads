package justfatlard.dead_heads.mixin;

import justfatlard.dead_heads.Bodies;
import net.minecraft.network.protocol.game.ServerboundInteractPacket;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** A right-click on a body, which the server has no entity for and would let pass. */
@Mixin(ServerGamePacketListenerImpl.class)
public abstract class BodyClickMixin {
	@Shadow
	public ServerPlayer player;

	@Inject(method = "handleInteract", at = @At(value = "INVOKE", shift = At.Shift.AFTER,
		target = "Lnet/minecraft/server/level/ServerPlayer;setShiftKeyDown(Z)V"))
	private void deadHeads$openBody(ServerboundInteractPacket packet, CallbackInfo ci) {
		Bodies.clicked(this.player, packet.entityId(), packet.hand());
	}
}
