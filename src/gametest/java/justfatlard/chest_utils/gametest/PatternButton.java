package justfatlard.chest_utils.gametest;

import com.google.gson.JsonParser;
import com.mojang.blaze3d.platform.InputConstants;
import com.mojang.serialization.JsonOps;
import java.util.List;
import justfatlard.chest_utils.block.DyedChests;
import justfatlard.chest_utils.block.DyedChests.Pattern;
import justfatlard.pandorical.client.renderer.ChestOverlayStore;
import justfatlard.pandorical.gametest.Smoke;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestServerConnection;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestServerContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.ChestBlock;
import net.minecraft.world.level.block.state.properties.ChestType;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;

/**
 * The pattern button turns a chest from automatic to Christmas to normal and back, on both halves
 * of a double and with or without paint; a chest given a pattern keeps it when the date turns; and
 * paint saved before there were patterns still loads.
 */
public final class PatternButton implements FabricClientGameTest {

	@Override
	public void runTest(ClientGameTestContext context) {
		if (!Smoke.full()) return;
		try (TestSingleplayerContext world = context.worldBuilder().create()) {
			TestServerContext server = world.getServer();
			TestServerConnection connection = world.getConnection();
			connection.waitForChunksRender();
			BlockPos left = server.computeOnServer(s -> connection.getServerPlayer().blockPosition().offset(0, 0, -2));
			BlockPos right = server.computeOnServer(s -> {
				var level = s.overworld();
				var half = Blocks.CHEST.defaultBlockState().setValue(ChestBlock.FACING, Direction.SOUTH)
					.setValue(ChestBlock.TYPE, ChestType.LEFT);
				BlockPos other = left.relative(ChestBlock.getConnectedDirection(half));
				level.setBlock(left, half, 18);
				level.setBlock(other, half.setValue(ChestBlock.TYPE, ChestType.RIGHT), 18);
				return other;
			});
			server.runOnServer(s -> s.overworld().getBlockState(left).useWithoutItem(s.overworld(), connection.getServerPlayer(),
				new BlockHitResult(Vec3.atCenterOf(left), Direction.SOUTH, left, false)));
			context.waitFor(client -> client.gui.screen() != null);
			context.waitTicks(10);

			for (int i = 0; i < 12 && !focused(context).startsWith("Automatic pattern"); i++) {
				context.getInput().pressKey(InputConstants.KEY_TAB);
				context.waitTicks(2);
			}
			check(focused(context).equals("Automatic pattern: press for Christmas"), "Tab never reached the pattern button");
			context.takeScreenshot("pattern-button");

			press(context, "Christmas pattern: press for normal");
			wears(context, "minecraft:entity/chest/christmas", left, right);
			press(context, "Normal pattern: press for automatic");
			wears(context, "minecraft:entity/chest/normal", left, right);
			press(context, "Automatic pattern: press for Christmas");
			wears(context, null, left, right);

			server.runOnServer(s -> {
				DyedChests chests = DyedChests.get(s.overworld());
				chests.paint(s.overworld(), left, "lime");
				chests.pattern(s.overworld(), s.overworld().getBlockState(left), left, Pattern.CHRISTMAS);
				DyedChests.dress(s, false);
			});
			wears(context, "chest-utils:entity/chest/lime_christmas", left);
			wears(context, "minecraft:entity/chest/christmas", right);
			server.runOnServer(s -> {
				DyedChests.get(s.overworld()).pattern(s.overworld(), s.overworld().getBlockState(left), left, Pattern.NORMAL);
				DyedChests.dress(s, true);
			});
			wears(context, "chest-utils:entity/chest/lime", left);
			wears(context, "minecraft:entity/chest/normal", right);

			server.runOnServer(s -> {
				var saved = DyedChests.CODEC.encodeStart(JsonOps.INSTANCE, DyedChests.get(s.overworld())).getOrThrow();
				check(DyedChests.CODEC.parse(JsonOps.INSTANCE, saved).getOrThrow().patternAt(right) == Pattern.NORMAL,
					"a pattern was lost in saving: " + saved);
				var old = JsonParser.parseString("[{\"pos\":" + left.asLong() + ",\"colour\":\"red\"}]");
				DyedChests loaded = DyedChests.CODEC.parse(JsonOps.INSTANCE, old).getOrThrow();
				check("red".equals(loaded.colourAt(left)) && loaded.patternAt(left) == Pattern.AUTO,
					"paint saved before patterns did not load");
				check(DyedChests.get(s.overworld()).strip(s.overworld(), right) == null, "an unpainted chest gave back a dye");
			});
			wears(context, null, right);
		}
	}

	private static void press(ClientGameTestContext context, String becomes) {
		context.getInput().pressKey(InputConstants.KEY_SPACE);
		context.waitTicks(10);
		check(becomes.equals(focused(context)), "the pattern button is now called " + focused(context) + ", not " + becomes);
	}

	private static void wears(ClientGameTestContext context, String texture, BlockPos... chests) {
		context.waitTicks(10);
		for (BlockPos chest : List.of(chests)) {
			var worn = context.computeOnClient(client -> ChestOverlayStore.get(chest));
			check(texture == null ? worn == null : worn != null && texture.equals(worn.toString()),
				"the chest at " + chest + " wears " + worn + ", not " + texture);
		}
	}

	private static String focused(ClientGameTestContext context) {
		return context.computeOnClient(client -> client.gui.screen() != null
			&& client.gui.screen().getFocused() instanceof AbstractWidget widget ? widget.getMessage().getString() : "nothing");
	}

	private static void check(boolean ok, String complaint) {
		if (!ok) throw new AssertionError(complaint);
	}
}
