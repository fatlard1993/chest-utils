package justfatlard.chest_utils.mixin;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import com.llamalad7.mixinextras.sugar.Local;
import justfatlard.chest_utils.block.TrimmedShulkers;
import net.minecraft.core.HolderGetter;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.world.item.equipment.trim.ArmorTrim;
import net.minecraft.world.level.block.entity.BlockEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/**
 * A placed shulker box tells the clients around it what trim it wears. The game sends nothing of a
 * shulker box at all, and a box with no trim still sends nothing.
 */
@Mixin(BlockEntity.class)
public abstract class ShulkerTrimSentMixin {
	@ModifyReturnValue(method = "getUpdateTag", at = @At("RETURN"))
	private CompoundTag chestUtils$trim(CompoundTag tag, @Local(argsOnly = true) HolderGetter.Provider registries) {
		ArmorTrim trim = TrimmedShulkers.worn((BlockEntity) (Object) this);
		if (trim != null) TrimmedShulkers.tell(tag, trim, registries);
		return tag;
	}

	@ModifyReturnValue(method = "getUpdatePacket", at = @At("RETURN"))
	private Packet<ClientGamePacketListener> chestUtils$sent(Packet<ClientGamePacketListener> packet) {
		BlockEntity box = (BlockEntity) (Object) this;
		return packet == null && TrimmedShulkers.worn(box) != null ? ClientboundBlockEntityDataPacket.create(box) : packet;
	}
}
