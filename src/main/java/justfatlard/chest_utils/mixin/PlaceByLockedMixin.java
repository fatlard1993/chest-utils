package justfatlard.chest_utils.mixin;

import justfatlard.chest_utils.block.ChestLocks;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Nobody a locked chest keeps out sets a hopper to draw from it, or joins a chest onto it. */
@Mixin(BlockItem.class)
abstract class PlaceByLockedMixin {
	@Inject(method = "canPlace", at = @At("RETURN"), cancellable = true)
	private void chestUtils$byLocked(BlockPlaceContext context, BlockState placed, CallbackInfoReturnable<Boolean> cir) {
		if (!cir.getReturnValueZ() || !(context.getPlayer() instanceof ServerPlayer player) || !(context.getLevel() instanceof ServerLevel level)) return;
		ChestLocks locks = ChestLocks.get(level);
		BlockPos chest = locks.keepsOut(player, level, context.getClickedPos(), placed);
		if (chest == null) return;
		player.sendOverlayMessage(Component.literal("Locked by " + locks.lockedBy(level.getBlockState(chest), chest)));
		level.playSound(null, chest, SoundEvents.CHEST_LOCKED, SoundSource.BLOCKS, 1.0F, 1.0F);
		// Their game has already taken one from the stack.
		player.containerMenu.sendAllDataToRemote();
		cir.setReturnValue(false);
	}
}
