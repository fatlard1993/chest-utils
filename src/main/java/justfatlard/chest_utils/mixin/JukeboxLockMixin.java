package justfatlard.chest_utils.mixin;

import justfatlard.chest_utils.block.ChestLocks;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.JukeboxBlock;
import net.minecraft.world.level.block.entity.JukeboxBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * A jukebox playing a locked chest's discs answers to the chest's lock.
 *
 * <p>A jukebox under a single chest plays the chest as a playlist: ejecting the disc drops it on
 * top of the chest and pulls the next one out, and a disc put in is swapped into the chest when it
 * finishes. Left alone, that is one click per disc to empty somebody's locked chest, and a slot to
 * push things into it. So a player the chest above would refuse to open gets the same knock the
 * chest gives them, from the jukebox too. The owner, their guests and anyone at a public chest
 * keep their music room exactly as vanilla has it.
 */
@Mixin(JukeboxBlock.class)
public class JukeboxLockMixin {

	@Inject(method = "useWithoutItem", at = @At("HEAD"), cancellable = true)
	private void chestUtils$lockedEject(BlockState state, Level level, BlockPos pos, Player player,
			BlockHitResult hit, CallbackInfoReturnable<InteractionResult> cir) {
		if (chestUtils$refused(level, pos, player)) cir.setReturnValue(InteractionResult.SUCCESS);
	}

	@Inject(method = "useItemOn", at = @At("HEAD"), cancellable = true)
	private void chestUtils$lockedInsert(ItemStack stack, BlockState state, Level level, BlockPos pos,
			Player player, InteractionHand hand, BlockHitResult hit, CallbackInfoReturnable<InteractionResult> cir) {
		// A full jukebox hands this on to useWithoutItem, which is gated above
		if (state.getValue(JukeboxBlock.HAS_RECORD)) return;
		if (chestUtils$refused(level, pos, player)) cir.setReturnValue(InteractionResult.SUCCESS);
	}

	/** Whether the chest this jukebox plays from is locked against the player, telling them so if it is. */
	@Unique
	private static boolean chestUtils$refused(Level level, BlockPos pos, Player player) {
		if (!(level instanceof ServerLevel server) || !(player instanceof ServerPlayer serverPlayer)) return false;
		// Only a jukebox actually playing the chest above as a playlist reaches into it
		if (!JukeboxBlockEntity.isInPlaylistMode(level, pos)) return false;
		BlockPos above = pos.above();
		BlockState chest = level.getBlockState(above);
		ChestLocks locks = ChestLocks.get(server);
		if (!locks.refuses(serverPlayer, chest, above)) return false;
		serverPlayer.sendOverlayMessage(Component.literal("Locked by " + locks.lockedBy(chest, above)));
		level.playSound(null, pos, SoundEvents.CHEST_LOCKED, SoundSource.BLOCKS, 1.0F, 1.0F);
		return true;
	}
}
