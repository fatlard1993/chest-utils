package justfatlard.chest_utils.mixin;

import justfatlard.chest_utils.block.DyeInteraction;
import justfatlard.chest_utils.block.DyedChests;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Explosion;
import net.minecraft.world.level.block.Block;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** A painted chest or barrel that is blown up gives its dye back, as one broken by hand does, and its colour goes with it. */
@Mixin(Block.class)
public class PaintOutOfBlastMixin {
	@Inject(method = "wasExploded", at = @At("HEAD"), require = 1)
	private void chestUtils$paintOut(ServerLevel level, BlockPos pos, Explosion explosion, CallbackInfo ci) {
		if (!DyedChests.takesPaint(((Block) (Object) this).defaultBlockState())) return;
		String was = DyedChests.get(level).strip(level, pos);
		if (was != null) DyeInteraction.giveBack(level, pos, was);
	}
}
