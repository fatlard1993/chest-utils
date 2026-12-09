package justfatlard.chest_utils.gametest;

import com.mojang.authlib.GameProfile;
import java.util.UUID;
import justfatlard.chest_utils.block.ChestLocks;
import justfatlard.pandorical.gametest.Smoke;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestServerConnection;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestServerContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.fabricmc.fabric.api.entity.FakePlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.minecraft.world.level.block.entity.JukeboxBlockEntity;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;

/**
 * A jukebox under a locked chest plays the chest as a playlist, and the lock holds through it: a
 * stranger's click neither ejects a disc (which would drop on the chest and pull the next one out)
 * nor puts one in to be swapped into the chest. The owner's click still ejects.
 */
public final class LockedJukebox implements FabricClientGameTest {

	@Override
	public void runTest(ClientGameTestContext context) {
		if (!Smoke.full()) return;
		try (TestSingleplayerContext world = context.worldBuilder().create()) {
			TestServerContext server = world.getServer();
			TestServerConnection connection = world.getConnection();
			connection.waitForChunksRender();
			server.runCommand("gamerule advance_time false");

			BlockPos origin = server.computeOnServer(s -> connection.getServerPlayer().blockPosition());
			BlockPos jukebox = origin.offset(3, 0, 0);
			BlockPos emptyJukebox = origin.offset(-3, 0, 0);
			UUID ownerId = UUID.randomUUID();

			server.runOnServer(s -> {
				ServerLevel level = s.overworld();
				FakePlayer owner = FakePlayer.get(level, new GameProfile(ownerId, "Owner"));
				for (BlockPos at : new BlockPos[] {jukebox, emptyJukebox}) {
					level.setBlockAndUpdate(at.below(), Blocks.STONE.defaultBlockState());
					level.setBlockAndUpdate(at, Blocks.JUKEBOX.defaultBlockState());
					level.setBlockAndUpdate(at.above(), Blocks.CHEST.defaultBlockState());
					check(JukeboxBlockEntity.isInPlaylistMode(level, at), "the jukebox is not in playlist mode under its chest");
					ChestLocks.get(level).lock(owner, level.getBlockState(at.above()), at.above());
				}
				ChestBlockEntity chest = (ChestBlockEntity) level.getBlockEntity(jukebox.above());
				chest.setItem(0, new ItemStack(Items.MUSIC_DISC_CAT));
				chest.setItem(1, new ItemStack(Items.MUSIC_DISC_MALL));
				((JukeboxBlockEntity) level.getBlockEntity(jukebox)).setTheItem(new ItemStack(Items.MUSIC_DISC_13));
			});
			context.waitTicks(5);

			// A stranger's click on the full jukebox: no disc comes out.
			server.runOnServer(s -> {
				ServerLevel level = s.overworld();
				FakePlayer stranger = FakePlayer.get(level, new GameProfile(UUID.randomUUID(), "Stranger"));
				level.getBlockState(jukebox).useWithoutItem(level, stranger, hit(jukebox));
			});
			context.waitTicks(5);
			int strangerDrops = server.computeOnServer(s -> discsAround(s.overworld(), jukebox));
			check(strangerDrops == 0, "a stranger ejected " + strangerDrops + " disc(s) from a jukebox under a locked chest");
			check(server.computeOnServer(s -> !((JukeboxBlockEntity) s.overworld().getBlockEntity(jukebox)).getTheItem().isEmpty()),
				"the jukebox under a locked chest lost its disc to a stranger");

			// A stranger with a disc in hand, at the empty jukebox: it stays in their hand.
			boolean inserted = server.computeOnServer(s -> {
				ServerLevel level = s.overworld();
				FakePlayer stranger = FakePlayer.get(level, new GameProfile(UUID.randomUUID(), "Stranger"));
				ItemStack disc = new ItemStack(Items.MUSIC_DISC_STAL);
				stranger.setItemInHand(InteractionHand.MAIN_HAND, disc);
				level.getBlockState(emptyJukebox).useItemOn(disc, level, stranger, InteractionHand.MAIN_HAND, hit(emptyJukebox));
				return !((JukeboxBlockEntity) level.getBlockEntity(emptyJukebox)).getTheItem().isEmpty();
			});
			check(!inserted, "a stranger put a disc into a jukebox under a locked chest");

			// The owner's click still ejects.
			server.runOnServer(s -> {
				ServerLevel level = s.overworld();
				FakePlayer owner = FakePlayer.get(level, new GameProfile(ownerId, "Owner"));
				level.getBlockState(jukebox).useWithoutItem(level, owner, hit(jukebox));
			});
			context.waitTicks(5);
			int ownerDrops = server.computeOnServer(s -> discsAround(s.overworld(), jukebox));
			check(ownerDrops == 1, "the owner's click on their own playlist jukebox ejected " + ownerDrops + " discs, not one");
		}
	}

	private static BlockHitResult hit(BlockPos pos) {
		return new BlockHitResult(Vec3.atCenterOf(pos), Direction.UP, pos, false);
	}

	private static int discsAround(ServerLevel level, BlockPos pos) {
		return level.getEntitiesOfClass(ItemEntity.class, new AABB(pos).inflate(3, 4, 3),
			item -> item.getItem().has(net.minecraft.core.component.DataComponents.JUKEBOX_PLAYABLE)).size();
	}

	private static void check(boolean ok, String complaint) {
		if (!ok) throw new AssertionError(complaint);
	}
}
