package justfatlard.chest_utils.mixin;

import justfatlard.chest_utils.block.DyedChests;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * A chest or barrel put down is plain, whatever was painted there before. A command, a reset world
 * or another mod takes a painted one away without a word, and its colour stays filed under the place.
 */
@Mixin(BlockBehaviour.BlockStateBase.class)
public abstract class NewChestPlainMixin {
	@Shadow
	protected abstract BlockState asState();

	@Inject(method = "onPlace", at = @At("HEAD"), require = 1)
	private void chestUtils$plain(Level level, BlockPos pos, BlockState was, boolean moved, CallbackInfo ci) {
		if (level instanceof ServerLevel here && DyedChests.takesPaint(asState()) && !DyedChests.takesPaint(was)) {
			DyedChests.get(here).strip(here, pos);
		}
	}
}
