package justfatlard.chest_utils.block;

import net.fabricmc.fabric.api.loot.v3.LootTableEvents;
import net.minecraft.core.HolderGetter;
import net.minecraft.core.component.DataComponentMap;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.equipment.trim.ArmorTrim;
import net.minecraft.world.level.block.ShulkerBoxBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.ShulkerBoxBlockEntity;
import net.minecraft.world.level.storage.loot.parameters.LootContextParams;
import org.jspecify.annotations.Nullable;

/**
 * Armor trims on shulker boxes. The smithing table and the trim are the game's own: our recipes only
 * add the boxes, and the game keeps what it does not know on a placed box and saves it. What it does
 * not do is give the trim back when the box breaks, or tell anybody near what a placed one wears.
 */
public final class TrimmedShulkers {
	private TrimmedShulkers() {}

	public static void register() {
		// The drops and not the tables: whatever table a data pack gives a box, the box it hands
		// back is the one that stood there, and nothing else in the table is trimmed.
		LootTableEvents.MODIFY_DROPS.register((table, context, drops) -> {
			if (context.getOptional(LootContextParams.BLOCK_ENTITY) instanceof ShulkerBoxBlockEntity box) keep(box, drops);
		});
	}

	private static void keep(ShulkerBoxBlockEntity box, Iterable<ItemStack> drops) {
		ArmorTrim trim = worn(box);
		if (trim == null) return;
		for (ItemStack drop : drops) {
			if (drop.getItem() instanceof BlockItem item && item.getBlock() instanceof ShulkerBoxBlock) drop.set(DataComponents.TRIM, trim);
		}
	}

	public static @Nullable ArmorTrim worn(BlockEntity box) {
		return box instanceof ShulkerBoxBlockEntity ? box.components().get(DataComponents.TRIM) : null;
	}

	/** What a client is told of a placed box: what it wears, and never its name, its lock or what is in it. */
	public static void tell(CompoundTag tag, ArmorTrim trim, HolderGetter.Provider registries) {
		tag.store("components", DataComponentMap.CODEC, registries.createSerializationContext(NbtOps.INSTANCE),
			DataComponentMap.builder().set(DataComponents.TRIM, trim).build());
	}
}
