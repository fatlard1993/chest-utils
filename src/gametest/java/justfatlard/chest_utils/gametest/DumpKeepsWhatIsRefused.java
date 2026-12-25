package justfatlard.chest_utils.gametest;

import justfatlard.chest_utils.action.ChestActions;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/** Dumping leaves in the pack whatever the chest will not take, and puts in the rest. */
public final class DumpKeepsWhatIsRefused implements FabricClientGameTest {
	@Override
	public void runTest(ClientGameTestContext context) {
		try (TestSingleplayerContext world = context.worldBuilder().create()) {
			world.getServer().runOnServer(server -> {
				SimpleContainer pack = new SimpleContainer(new ItemStack(Items.SHULKER_BOX), new ItemStack(Items.DIAMOND, 5));
				SimpleContainer chest = new SimpleContainer(9) {
					@Override
					public boolean canPlaceItem(int slot, ItemStack stack) {
						return !stack.is(Items.SHULKER_BOX);
					}
				};
				ChestActions.dump(pack, pack.getContainerSize(), chest);
				check(pack.getItem(0).is(Items.SHULKER_BOX), "what the chest refuses did not stay in the pack");
				check(chest.countItem(Items.SHULKER_BOX) == 0, "the chest was given what it refuses");
				check(chest.countItem(Items.DIAMOND) == 5 && pack.getItem(1).isEmpty(), "what it takes did not go in");
			});
		}
	}

	private static void check(boolean ok, String complaint) {
		if (!ok) throw new AssertionError(complaint);
	}
}
