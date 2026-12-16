package justfatlard.chest_utils;

import justfatlard.chest_utils.block.ChestLocks;
import justfatlard.pandorical.gametest.Smoke;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;

/**
 * A chest locked in another world is listed with that world's name, as "in the Nether": the list
 * once read the world's id, "in The nether".
 */
public final class LockedChestsElsewhere implements FabricClientGameTest {

	@Override
	public void runTest(ClientGameTestContext context) {
		if (!Smoke.full()) return;
		try (TestSingleplayerContext world = context.worldBuilder().create()) {
			var connection = world.getConnection();
			connection.waitForChunksRender();
			String label = world.getServer().computeOnServer(server -> {
				ServerLevel nether = server.getLevel(Level.NETHER);
				BlockPos at = new BlockPos(8, 64, 8);
				nether.setBlockAndUpdate(at, Blocks.CHEST.defaultBlockState());
				var player = connection.getServerPlayer();
				ChestLocks.get(nether).lock(player, nether.getBlockState(at), at);
				return String.join(" | ", LockedChests.of(player).values());
			});
			if (!label.equals("8, 64, 8 in the Nether")) {
				throw new AssertionError("a chest locked in the Nether is listed as \"" + label + "\"");
			}
		}
	}
}
