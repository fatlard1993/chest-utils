package justfatlard.chest_utils.gametest;

import com.mojang.authlib.GameProfile;
import java.util.UUID;
import justfatlard.chest_utils.block.ChestLocks;
import justfatlard.pandorical.gametest.Smoke;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.fabricmc.fabric.api.entity.FakePlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.vehicle.minecart.MinecartHopper;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.ChestBlock;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.minecraft.world.level.block.entity.HopperBlockEntity;
import net.minecraft.world.level.block.state.properties.ChestType;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;

/**
 * A locked chest keeps its things from more than hands: an explosion leaves it standing, a stranger
 * can neither set a hopper under it nor join a chest onto it, and their hopper minecart takes
 * nothing. The owner's own hopper still works it, and an unlocked chest is as it always was.
 */
public final class LockHolds implements FabricClientGameTest {

	@Override
	public void runTest(ClientGameTestContext context) {
		if (!Smoke.full()) return;
		try (TestSingleplayerContext world = context.worldBuilder().create()) {
			world.getConnection().waitForChunksRender();
			world.getServer().runOnServer(server -> {
				ServerLevel level = server.overworld();
				FakePlayer owner = FakePlayer.get(level, new GameProfile(UUID.randomUUID(), "Owner"));
				FakePlayer stranger = FakePlayer.get(level, new GameProfile(UUID.randomUUID(), "Stranger"));
				BlockPos at = world.getConnection().getServerPlayer().blockPosition().above(12);

				BlockPos locked = chest(level, at);
				ChestLocks.get(level).lock(owner, level.getBlockState(locked), locked);
				BlockPos open = chest(level, at.east(20));
				for (BlockPos chest : new BlockPos[] {locked, open}) {
					level.explode(null, chest.getX() + 0.5, chest.getY() + 1.5, chest.getZ() + 0.5, 4F, Level.ExplosionInteraction.TNT);
				}
				check(level.getBlockState(open).isAir(), "the blast left the unlocked chest, so it shows nothing");
				check(diamonds(level, locked) == 9, "the locked chest holds " + diamonds(level, locked) + " of its nine diamonds after an explosion");

				MinecartHopper cart = EntityTypes.HOPPER_MINECART.create(level, EntitySpawnReason.COMMAND);
				cart.snapTo(locked.getX() + 0.5, locked.getY() - 1, locked.getZ() + 0.5, 0F, 0F);
				for (int i = 0; i < 5; i++) HopperBlockEntity.suckInItems(level, cart);
				check(diamonds(level, locked) == 9, "a hopper minecart took from a locked chest");
				ChestLocks.get(level).publish(level.getBlockState(locked), locked, true);
				HopperBlockEntity.suckInItems(level, cart);
				check(diamonds(level, locked) == 8, "a hopper minecart takes nothing from a public chest");
				ChestLocks.get(level).publish(level.getBlockState(locked), locked, false);

				BlockPos under = locked.below();
				place(level, stranger, Items.HOPPER, under);
				check(!level.getBlockState(under).is(Blocks.HOPPER), "a stranger set a hopper under a locked chest");
				place(level, owner, Items.HOPPER, under);
				check(level.getBlockState(under).is(Blocks.HOPPER), "the owner could not set a hopper under their own chest");
				check(HopperBlockEntity.suckInItems(level, (HopperBlockEntity) level.getBlockEntity(under)), "the owner's hopper takes nothing from their chest");

				// Either side of it, facing as it does, a placed chest pairs up.
				for (BlockPos beside : new BlockPos[] {locked.east(), locked.west(), locked.north(), locked.south()}) {
					level.setBlockAndUpdate(beside.below(), Blocks.STONE.defaultBlockState());
					place(level, stranger, Items.CHEST, beside);
					check(level.getBlockState(locked).getValue(ChestBlock.TYPE) == ChestType.SINGLE, "a stranger joined a chest onto a locked one");
				}
			});
		}
	}

	/** A chest of nine diamonds, two up from a stone, with room under it for a hopper. */
	private static BlockPos chest(ServerLevel level, BlockPos at) {
		for (BlockPos pos : BlockPos.betweenClosed(at.offset(-2, -1, -2), at.offset(2, 4, 2))) level.setBlockAndUpdate(pos, Blocks.AIR.defaultBlockState());
		level.setBlockAndUpdate(at, Blocks.OBSIDIAN.defaultBlockState());
		level.setBlockAndUpdate(at.above(2), Blocks.CHEST.defaultBlockState());
		((ChestBlockEntity) level.getBlockEntity(at.above(2))).setItem(0, new ItemStack(Items.DIAMOND, 9));
		return at.above(2);
	}

	private static int diamonds(ServerLevel level, BlockPos chest) {
		return level.getBlockEntity(chest) instanceof ChestBlockEntity box ? box.getItem(0).getCount() : 0;
	}

	/** Set down on top of the block below, as a click there does. */
	private static void place(ServerLevel level, FakePlayer player, net.minecraft.world.item.Item item, BlockPos at) {
		ItemStack stack = new ItemStack(item);
		player.setItemInHand(InteractionHand.MAIN_HAND, stack);
		player.snapTo(at.getX() + 0.5, at.getY() + 5, at.getZ() + 3.5, 180F, 60F);
		player.gameMode.useItemOn(player, level, stack, InteractionHand.MAIN_HAND,
			new BlockHitResult(Vec3.atCenterOf(at.below()).add(0, 0.5, 0), Direction.UP, at.below(), false));
	}

	private static void check(boolean ok, String complaint) {
		if (!ok) throw new AssertionError(complaint);
	}
}
