package justfatlard.chest_utils.gametest;

import java.util.List;
import justfatlard.chest_utils.block.DyedChests;
import justfatlard.pandorical.api.PandoricalApi;
import justfatlard.pandorical.client.renderer.ChestOverlayStore;
import justfatlard.pandorical.gametest.Smoke;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestServerConnection;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestServerContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.resources.Identifier;
import net.minecraft.util.SpecialDates;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.ChestBlock;
import net.minecraft.world.level.block.state.properties.ChestType;

/**
 * Painted chests wear their Christmas wrapping when vanilla's chests wear theirs, are changed in
 * front of a player when the date turns, and every colour has its wrapping for all three shapes.
 */
public final class PaintedChestsAtChristmas implements FabricClientGameTest {
	private static final List<ChestType> SHAPES = List.of(ChestType.SINGLE, ChestType.LEFT, ChestType.RIGHT);

	@Override
	public void runTest(ClientGameTestContext context) {
		if (!Smoke.full()) return;
		try (TestSingleplayerContext world = context.worldBuilder().create()) {
			TestServerContext server = world.getServer();
			TestServerConnection connection = world.getConnection();
			connection.waitForChunksRender();
			server.waitFor(s -> PandoricalApi.isAvailable(connection.getServerPlayer()));

			boolean today = SpecialDates.isExtendedChristmas();
			BlockPos corner = server.computeOnServer(s -> connection.getServerPlayer().blockPosition()).offset(-8, 6, -8);
			server.runCommand("gamemode spectator @a");
			server.runOnServer(s -> {
				for (DyeColor dye : DyeColor.values()) {
					int row = dye.ordinal() / 4;
					BlockPos at = corner.offset(dye.ordinal() % 4 * 4, 0, row * 2);
					for (int x = 0; x < 3; x++) {
						var chest = Blocks.CHEST.defaultBlockState().setValue(ChestBlock.FACING, Direction.SOUTH);
						if (x > 0) chest = chest.setValue(ChestBlock.TYPE, x == 1 ? ChestType.RIGHT : ChestType.LEFT);
						s.overworld().setBlock(at.offset(x, 0, 0), chest, 18);
						DyedChests.get(s.overworld()).paint(s.overworld(), at.offset(x, 0, 0), dye.getName());
					}
				}
			});
			server.runCommand("tp @a %s %s %s 180 45".formatted(corner.getX() + 7.5, corner.getY() + 6, corner.getZ() + 13.5));
			wears(context, corner, today);

			// The check for a turned date runs on every hundredth tick; just after one, there is time to look.
			for (boolean season : new boolean[] {true, false}) {
				server.waitFor(s -> s.getTickCount() % 100 == 1);
				server.runOnServer(s -> DyedChests.dress(s, season));
				wears(context, corner, season);
				context.waitTicks(5);
				context.takeScreenshot(season ? "painted-christmas" : "painted-plain");
			}

			server.runOnServer(s -> DyedChests.dress(s, !today));
			wears(context, corner, today);
		}
	}

	private static void wears(ClientGameTestContext context, BlockPos corner, boolean christmas) {
		String suffix = christmas ? "_christmas" : "";
		context.waitFor(client -> {
			for (DyeColor dye : DyeColor.values()) {
				BlockPos at = corner.offset(dye.ordinal() % 4 * 4, 0, dye.ordinal() / 4 * 2);
				Identifier expected = Identifier.parse("chest-utils:entity/chest/" + dye.getName() + suffix);
				if (!expected.equals(ChestOverlayStore.get(at))) return false;
			}
			return true;
		});
		context.runOnClient(client -> {
			for (DyeColor dye : DyeColor.values()) {
				for (ChestType shape : SHAPES) {
					Identifier file = ChestOverlayStore.sprite(
						Identifier.parse("chest-utils:entity/chest/" + dye.getName() + suffix), shape).texture()
						.withPath(path -> "textures/" + path + ".png");
					if (client.getResourceManager().getResource(file).isEmpty()) {
						throw new AssertionError("no texture " + file);
					}
				}
			}
		});
	}
}
