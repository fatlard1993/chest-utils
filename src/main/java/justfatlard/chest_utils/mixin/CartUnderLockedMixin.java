package justfatlard.chest_utils.mixin;

import justfatlard.chest_utils.block.ChestLocks;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.Hopper;
import net.minecraft.world.level.block.entity.HopperBlockEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** A hopper minecart takes nothing from a chest locked to its owner. Hopper blocks do: who may place one is asked when they do. */
@Mixin(HopperBlockEntity.class)
abstract class CartUnderLockedMixin {
	@Inject(method = "suckInItems", at = @At("HEAD"), cancellable = true)
	private static void chestUtils$cart(Level level, Hopper hopper, CallbackInfoReturnable<Boolean> cir) {
		if (hopper.isGridAligned() || !(level instanceof ServerLevel server)) return;
		BlockPos above = BlockPos.containing(hopper.getLevelX(), hopper.getLevelY() + 1.0, hopper.getLevelZ());
		if (ChestLocks.shutToCarts(server, above)) cir.setReturnValue(false);
	}
}
