package justfatlard.chest_utils.gametest;

import com.mojang.blaze3d.platform.InputConstants;
import java.util.ArrayList;
import java.util.List;
import justfatlard.pandorical.gametest.Smoke;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestServerConnection;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestServerContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;

/**
 * A chest's header buttons worked with the keyboard alone: Tab walks the row, every button it
 * lands on has a name for the narrator to read, Enter on the sort button sorts the chest, and the
 * lock switch says its new state once Space has thrown it.
 */
public final class ChestButtonsByKeyboard implements FabricClientGameTest {

	@Override
	public void runTest(ClientGameTestContext context) {
		if (!Smoke.full()) return;
		try (TestSingleplayerContext world = context.worldBuilder().create()) {
			TestServerContext server = world.getServer();
			TestServerConnection connection = world.getConnection();
			connection.waitForChunksRender();
			BlockPos chest = server.computeOnServer(s -> connection.getServerPlayer().blockPosition().offset(2, 0, 0));
			server.runOnServer(s -> {
				var level = s.overworld();
				level.setBlockAndUpdate(chest.below(), Blocks.STONE.defaultBlockState());
				level.setBlockAndUpdate(chest, Blocks.CHEST.defaultBlockState());
				ChestBlockEntity box = (ChestBlockEntity) level.getBlockEntity(chest);
				box.setItem(4, new ItemStack(Items.COBBLESTONE, 30));
				box.setItem(11, new ItemStack(Items.RAW_IRON, 9));
				box.setChanged();
			});
			server.runOnServer(s -> s.overworld().getBlockState(chest).useWithoutItem(s.overworld(), connection.getServerPlayer(),
				new BlockHitResult(Vec3.atCenterOf(chest), Direction.WEST, chest, false)));
			context.waitFor(client -> client.gui.screen() != null);
			context.waitTicks(10);

			List<String> walked = new ArrayList<>();
			String now = null;
			for (int i = 0; i < 12 && !"Sort the chest".equals(now); i++) {
				context.getInput().pressKey(InputConstants.KEY_TAB);
				context.waitTicks(2);
				now = focused(context);
				walked.add(now);
			}
			check("Sort the chest".equals(now), "Tab never reached a button named Sort the chest, it walked " + walked);
			for (String name : walked) {
				check(!name.isBlank(), "Tab landed on a button with no name for the narrator, walking " + walked);
			}
			check(walked.getFirst().equals("Search"), "the first Tab landed on " + walked.getFirst() + ", not the search button");

			context.getInput().pressKey(InputConstants.KEY_RETURN);
			context.waitTicks(10);
			check(server.computeOnServer(s -> ((ChestBlockEntity) s.overworld().getBlockEntity(chest)).getItem(0).is(Items.COBBLESTONE)),
				"Enter on the sort button did not sort the chest");

			context.getInput().pressKey(InputConstants.KEY_TAB);
			context.waitTicks(2);
			check("Unlocked: press to lock".equals(focused(context)), "the Tab after sort focused " + focused(context) + ", not the lock switch");
			context.getInput().pressKey(InputConstants.KEY_SPACE);
			context.waitTicks(10);
			check("Locked: press to make public".equals(focused(context)), "the lock switch thrown by Space is now called " + focused(context));
		}
	}

	private static String focused(ClientGameTestContext context) {
		return context.computeOnClient(client -> {
			var screen = client.gui.screen();
			if (screen == null) return "no screen";
			return screen.getFocused() instanceof AbstractWidget widget ? widget.getMessage().getString() : String.valueOf(screen.getFocused());
		});
	}

	private static void check(boolean ok, String complaint) {
		if (!ok) throw new AssertionError(complaint);
	}
}
