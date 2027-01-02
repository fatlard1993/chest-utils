package justfatlard.chest_utils.gametest;

import java.util.List;
import justfatlard.pandorical.gametest.Pictures;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestServerConnection;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestServerContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.decoration.ItemFrame;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.minecraft.world.phys.Vec3;

/**
 * The pictures of trimmed shulker boxes: all eighteen patterns standing in three tiers, one of them
 * open with its pattern lifted on the lid; one held, with more in the hotbar; and a chest full of them.
 */
public final class TrimmedShulkersPictured implements FabricClientGameTest {
	private static final List<String> PATTERNS = List.of("bolt", "coast", "dune", "eye", "flow", "host", "raiser", "rib", "sentry",
		"shaper", "silence", "snout", "spire", "tide", "vex", "ward", "wayfinder", "wild");
	private static final List<String> MATERIALS = List.of("gold", "netherite", "iron", "diamond", "amethyst", "copper", "redstone", "quartz", "lapis", "resin", "emerald");
	/** The color under each material, the hard pairs among them: netherite on black, iron on white. */
	private static final List<String> COLORS = List.of("", "black_", "white_", "red_", "light_blue_", "gray_", "yellow_", "green_", "blue_", "orange_", "pink_");
	private static final int OPEN = 8;

	@Override
	public void runTest(ClientGameTestContext context) {
		if (!Pictures.wanted()) return;
		try (TestSingleplayerContext world = context.worldBuilder().create()) {
			TestServerContext server = world.getServer();
			TestServerConnection connection = world.getConnection();
			connection.waitForChunksRender();
			Pictures.stage(context, server, Pictures.MORNING);
			BlockPos first = server.computeOnServer(s -> connection.getServerPlayer().blockPosition().offset(-5, 0, -8));
			server.runOnServer(s -> {
				ServerLevel level = s.overworld();
				for (int i = 0; i < PATTERNS.size(); i++) {
					int tier = i / 6;
					BlockPos at = first.offset(2 * (i % 6), 2 - tier, 2 * tier);
					for (int x = 0; x < 2; x++) for (int z = 0; z < 2; z++) for (int y = first.getY(); y < at.getY(); y++) {
						level.setBlockAndUpdate(new BlockPos(at.getX() + x, y, at.getZ() + z), Blocks.SMOOTH_STONE.defaultBlockState());
					}
					ItemStack box = box(level, i);
					level.setBlockAndUpdate(at, ((BlockItem) box.getItem()).getBlock().defaultBlockState());
					level.getBlockEntity(at).applyComponentsFromItemStack(box);
				}
			});
			Vec3 middle = Vec3.atCenterOf(first).add(5, 0.5, 2);
			Pictures.look(server, middle.add(4, 4, 8), middle);
			Pictures.settle(context, connection);
			// After the camera is there: a lid is moved by an event only those near hear of.
			server.runOnServer(s -> {
				BlockPos at = first.offset(2 * (OPEN % 6), 2 - OPEN / 6, 2 * (OPEN / 6));
				s.overworld().blockEvent(at, s.overworld().getBlockState(at).getBlock(), 1, 1);
			});
			context.waitTicks(20);
			Pictures.shoot(context, connection, "trimmed-shulker-boxes");

			server.runOnServer(s -> {
				ServerLevel level = s.overworld();
				var pack = connection.getServerPlayer().getInventory();
				for (int i = 0; i < 9; i++) pack.setItem(i, box(level, 2 * i));
				pack.setSelectedSlot(3);
				BlockPos wall = first.offset(4, 0, 6);
				ItemEntity dropped = new ItemEntity(level, wall.getX() + 0.5, wall.getY(), wall.getZ() + 1.5, box(level, 12));
				dropped.setDeltaMovement(Vec3.ZERO);
				dropped.setNeverPickUp();
				level.addFreshEntity(dropped);
				level.setBlockAndUpdate(wall, Blocks.SMOOTH_STONE.defaultBlockState());
				ItemFrame frame = new ItemFrame(level, wall.south(), Direction.SOUTH);
				frame.setItem(box(level, 4));
				level.addFreshEntity(frame);
			});
			server.runCommand("gamemode creative @a");
			context.runOnClient(client -> {
				client.player.getInventory().setSelectedSlot(3);
				if (client.gui.hud.isHidden()) client.gui.hud.toggle();
			});
			Pictures.look(server, Vec3.atBottomCenterOf(first.offset(4, 0, 9)), Vec3.atCenterOf(first.offset(4, 0, 6)));
			context.waitTicks(40);
			Pictures.shoot(context, connection, "trimmed-shulker-held");

			BlockPos chest = first.offset(8, 0, 8);
			server.runOnServer(s -> {
				ServerLevel level = s.overworld();
				level.setBlockAndUpdate(chest, Blocks.CHEST.defaultBlockState());
				ChestBlockEntity inside = (ChestBlockEntity) level.getBlockEntity(chest);
				for (int i = 0; i < 18; i++) inside.setItem(i, box(level, i));
			});
			Pictures.open(context, server, connection, chest);
			Pictures.shootScreen(context, connection, "trimmed-shulker-icons");
		}
	}

	private static ItemStack box(ServerLevel level, int i) {
		ItemStack box = new ItemStack(BuiltInRegistries.ITEM.getValue(Identifier.withDefaultNamespace(COLORS.get(i % COLORS.size()) + "shulker_box")));
		box.set(DataComponents.TRIM, ShulkersTakeTrims.trim(level, PATTERNS.get(i), MATERIALS.get(i % MATERIALS.size())));
		return box;
	}
}
