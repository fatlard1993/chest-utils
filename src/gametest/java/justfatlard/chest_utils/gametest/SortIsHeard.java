package justfatlard.chest_utils.gametest;

import java.util.Map;
import justfatlard.pandorical.gametest.Smoke;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestServerConnection;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestServerContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;

/**
 * With Pandorical's inventory sounds on, the chest's sort button is heard: its items move on the
 * server with no slot clicked, and the press is what the sound waits for. Opening the chest is not.
 */
public final class SortIsHeard implements FabricClientGameTest {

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
				box.setItem(20, new ItemStack(Items.COBBLESTONE, 12));
				box.setChanged();
			});
			context.runOnClient(client -> offer("true"));
			int closed = context.computeOnClient(client -> taps());
			server.runOnServer(s -> s.overworld().getBlockState(chest).useWithoutItem(s.overworld(), connection.getServerPlayer(),
				new BlockHitResult(Vec3.atCenterOf(chest), Direction.WEST, chest, false)));
			context.waitFor(client -> client.gui.screen() != null);
			context.waitTicks(20);
			int open = context.computeOnClient(client -> taps());
			check(open == closed, "opening the chest made " + (open - closed) + " inventory sounds");

			// Pressed as the button presses it: the screen's action, sent from the client
			context.runOnClient(client -> client("justfatlard.pandorical.client.screen.ScreenHelper", "sendAction", new Class<?>[] {String.class, String.class, Map.class}, openScreenId(client), "sort", Map.of("button", "0")));
			context.waitTicks(20);
			int sorted = context.computeOnClient(client -> taps());
			check(server.computeOnServer(s -> ((ChestBlockEntity) s.overworld().getBlockEntity(chest)).getItem(0).is(Items.COBBLESTONE)),
				"the sort button did not sort the chest, so the test pressed nothing");
			check(sorted > open, "the chest's sort button moved its items and made no inventory sound");
			context.runOnClient(client -> offer("false"));
		}
	}

	// Pandorical's client classes are not on this mod's test compile path (its build only takes them
	// for a mod with client code of its own), so they are reached by name.

	private static int taps() {
		return (Integer) client("justfatlard.pandorical.client.ambience.InventorySounds", "taps", new Class<?>[0]);
	}

	private static void offer(String value) {
		try {
			Class<?> settings = Class.forName("justfatlard.pandorical.client.settings.ClientSettings");
			Object group = settings.getMethod("groupOf", String.class).invoke(settings.getField("INSTANCE").get(null), "pandorical");
			for (Object item : (java.util.List<?>) group.getClass().getMethod("items").invoke(group)) {
				if (!"inventory_sounds".equals(item.getClass().getField("key").get(item))) continue;
				Object refused = item.getClass().getMethod("offer", String.class).invoke(item, value);
				if (refused != null) throw new AssertionError("inventory sounds refused " + value + ": " + refused);
				return;
			}
		} catch (ReflectiveOperationException e) {
			throw new AssertionError("cannot reach Pandorical's client settings", e);
		}
		throw new AssertionError("Pandorical has no inventory sounds setting");
	}

	/** The id the open chest screen was sent under: each opening its own, not the screen's kind. */
	private static String openScreenId(net.minecraft.client.Minecraft client) {
		try {
			Object screen = client.gui.screen();
			java.lang.reflect.Field def = screen.getClass().getDeclaredField("screenDef");
			def.setAccessible(true);
			Object open = def.get(screen);
			return (String) open.getClass().getMethod("screenId").invoke(open);
		} catch (ReflectiveOperationException e) {
			throw new AssertionError("the open screen is not Pandorical's chest screen: " + client.gui.screen(), e);
		}
	}

	private static Object client(String type, String method, Class<?>[] parameters, Object... arguments) {
		try {
			return Class.forName(type).getMethod(method, parameters).invoke(null, arguments);
		} catch (ReflectiveOperationException e) {
			throw new AssertionError("cannot reach " + type + "." + method, e);
		}
	}

	private static void check(boolean ok, String complaint) {
		if (!ok) throw new AssertionError(complaint);
	}
}
