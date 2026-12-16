package justfatlard.chest_utils.gametest;

import justfatlard.pandorical.client.inventory.ClientInventoryButtons;
import justfatlard.pandorical.gametest.Smoke;
import justfatlard.pandorical.protocol.InventoryButtonsS2C;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;

/**
 * The sort and hotbar-lock buttons on the player's own inventory have names, which the narrator
 * reads when Tab lands on them and the pointer shows, and the lock's name follows its state: a
 * press says it is locked now, and what the next press does.
 */
public final class InventoryButtonsNamed implements FabricClientGameTest {

	@Override
	public void runTest(ClientGameTestContext context) {
		if (!Smoke.full()) return;
		try (TestSingleplayerContext world = context.worldBuilder().create()) {
			world.getConnection().waitForChunksRender();
			context.waitTicks(10);

			String sort = name(context, "sort_inv");
			if (!"Sort your inventory".equals(sort)) throw new AssertionError("the inventory's sort button is named " + sort);
			String lock = name(context, "lock_hotbar");
			if (!"Hotbar unlocked: press to lock".equals(lock)) throw new AssertionError("the hotbar switch is named " + lock + " before a press");

			context.runOnClient(client -> ClientInventoryButtons.press(button("lock_hotbar")));
			context.waitTicks(10);
			lock = name(context, "lock_hotbar");
			if (!"Hotbar locked: press to unlock".equals(lock)) throw new AssertionError("the hotbar switch is named " + lock + " once locked");
			context.runOnClient(client -> ClientInventoryButtons.press(button("lock_hotbar")));
			context.waitTicks(5);
		}
		context.waitTicks(10);
	}

	private static String name(ClientGameTestContext context, String id) {
		return context.computeOnClient(client -> ClientInventoryButtons.nameOf(button(id)));
	}

	private static InventoryButtonsS2C.Button button(String id) {
		return ClientInventoryButtons.all().stream()
			.filter(button -> button.namespace().equals("chest-utils:chest-utils") && button.id().equals(id))
			.findFirst().orElseThrow(() -> new AssertionError("no " + id + " button on the inventory: " + ClientInventoryButtons.all()));
	}
}
