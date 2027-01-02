package justfatlard.chest_utils.gametest;

import java.awt.image.BufferedImage;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Predicate;
import javax.imageio.ImageIO;
import justfatlard.pandorical.api.PandoricalApi;
import justfatlard.pandorical.gametest.Smoke;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestServerConnection;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestServerContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.fabricmc.fabric.api.client.gametest.v1.world.TestWorldSave;
import net.minecraft.advancements.predicates.ItemPredicate;
import net.minecraft.client.gui.screens.inventory.SmithingScreen;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.LockCode;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.inventory.ContainerInput;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.component.ItemContainerContents;
import net.minecraft.world.item.crafting.CraftingInput;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.world.item.equipment.trim.ArmorTrim;
import net.minecraft.world.item.equipment.trim.TrimMaterial;
import net.minecraft.world.item.equipment.trim.TrimPattern;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LayeredCauldronBlock;
import net.minecraft.world.level.block.ShulkerBoxBlock;
import net.minecraft.world.level.block.entity.ShulkerBoxBlockEntity;
import net.minecraft.world.level.block.piston.PistonBaseBlock;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;

/**
 * A full, named, locked and dyed shulker box takes an armor trim at the smithing table, and another
 * over it, and comes out with everything it went in with. Put down, its trim is known to the client
 * and drawn; broken by hand, in creative, by a blast or by a piston, dyed and washed, it keeps it.
 * Two boxes of one color in two materials are two different icons, and what was trimmed when a world
 * was closed is trimmed when it opens.
 */
public final class ShulkersTakeTrims implements FabricClientGameTest {
	private static final int FIRST_HOTBAR = 31;

	@Override
	public void runTest(ClientGameTestContext context) {
		if (!Smoke.full()) return;
		TestWorldSave save;
		BlockPos kept;
		try (TestSingleplayerContext world = context.worldBuilder().create()) {
			save = world.getWorldSave();
			TestServerContext server = world.getServer();
			TestServerConnection connection = world.getConnection();
			connection.waitForChunksRender();
			server.waitFor(s -> PandoricalApi.isAvailable(connection.getServerPlayer()));
			BlockPos feet = server.computeOnServer(s -> connection.getServerPlayer().blockPosition());
			server.runCommand("gamemode survival @a");
			server.runCommand("time set noon");
			server.runCommand("tp @a %s %s %s 180 0".formatted(feet.getX() + 0.5, feet.getY(), feet.getZ() + 0.5));
			context.waitTicks(10);

			ItemStack before = server.computeOnServer(s -> packed(s.overworld()));
			smith(context, server, connection, feet, before.copy(), "dune", Items.GOLD_INGOT);
			ItemStack once = inHand(server, connection);
			worn(server, once, "dune", "gold", "trimmed at the smithing table");
			same(before, once, "trimmed at the smithing table");
			check(tooltip(context).containsAll(List.of("Upgrade:", "Dune Armor Trim", "Gold Material")), "a trimmed box's tooltip reads " + tooltip(context));
			refuses(context, server, connection, feet, once.copy());
			smith(context, server, connection, feet, once.copy(), "bolt", Items.EMERALD);
			ItemStack box = inHand(server, connection);
			worn(server, box, "bolt", "emerald", "trimmed a second time");
			same(before, box, "trimmed a second time");
			server.runOnServer(s -> connection.getServerPlayer().getInventory().clearContent());

			// Far enough off that nobody picks up what falls.
			BlockPos spot = feet.offset(0, 1, 9);
			for (String way : List.of("by hand", "in creative", "by a blast", "by a piston")) {
				server.runOnServer(s -> put(s.overworld(), connection.getServerPlayer(), box.copy(), spot));
				told(context, spot, "bolt", "emerald");
				ItemStack back = fell(context, server, connection, spot, way);
				worn(server, back, "bolt", "emerald", "broken " + way);
				same(box, back, "broken " + way);
			}
			server.runOnServer(s -> colors(s.overworld(), connection.getServerPlayer(), box, spot));
			server.runOnServer(s -> {
				ServerLevel level = s.overworld();
				put(level, connection.getServerPlayer(), new ItemStack(Items.SHULKER_BOX), spot);
				check(level.getBlockEntity(spot).getUpdatePacket() == null && level.getBlockEntity(spot).getUpdateTag(level.registryAccess()).isEmpty(),
					"a plain box now sends the clients something the game never did");
				level.removeBlock(spot, false);
			});

			placedLooks(context, server, feet.offset(0, 1, -2));
			itemsLook(context, server, connection, feet);

			kept = feet.above(3);
			BlockPos at = kept;
			server.runOnServer(s -> put(s.overworld(), connection.getServerPlayer(), box.copy(), at));
			told(context, at, "bolt", "emerald");
		}

		BlockPos at = kept;
		try (TestSingleplayerContext again = save.open()) {
			again.getConnection().waitForChunksRender();
			told(context, at, "bolt", "emerald");
		}
	}

	/** A red box with a name, a lock and every slot taken. */
	private static ItemStack packed(ServerLevel level) {
		ItemStack box = new ItemStack(BuiltInRegistries.ITEM.getValue(Identifier.withDefaultNamespace("red_shulker_box")));
		List<ItemStack> inside = new ArrayList<>();
		for (int i = 0; i < 26; i++) inside.add(new ItemStack(Items.COBBLESTONE, i + 1));
		ItemStack pick = new ItemStack(Items.DIAMOND_PICKAXE);
		pick.set(DataComponents.CUSTOM_NAME, Component.literal("Old Faithful"));
		pick.setDamageValue(77);
		inside.add(pick);
		box.set(DataComponents.CONTAINER, ItemContainerContents.fromItems(inside));
		box.set(DataComponents.CUSTOM_NAME, Component.literal("Tools"));
		box.set(DataComponents.LOCK, new LockCode(ItemPredicate.Builder.item()
			.of(level.registryAccess().lookupOrThrow(Registries.ITEM), Items.STICK).build()));
		return box;
	}

	/** Box, template and two of the material shifted into the game's own smithing menu, and the result taken. */
	private static void smith(ClientGameTestContext context, TestServerContext server, TestServerConnection connection, BlockPos feet,
			ItemStack box, String pattern, Item material) {
		fill(context, server, connection, feet, box, pattern, material);
		context.waitFor(client -> !client.player.containerMenu.getSlot(3).getItem().isEmpty());
		shift(context, 3);
		server.runOnServer(s -> {
			var menu = connection.getServerPlayer().containerMenu;
			check(menu.getSlot(0).getItem().isEmpty(), "trimming with " + pattern + " left the template");
			check(menu.getSlot(1).getItem().isEmpty(), "trimming with " + pattern + " left a second box in the table");
			check(menu.getSlot(2).getItem().getCount() == 1, "trimming took " + (2 - menu.getSlot(2).getItem().getCount()) + " of the material");
			int boxes = connection.getServerPlayer().getInventory().countItem(box.getItem());
			check(boxes == 1, "one box trimmed is " + boxes + " boxes");
		});
		close(context);
		server.runOnServer(s -> {
			ServerPlayer player = connection.getServerPlayer();
			ItemStack made = player.getInventory().getNonEquipmentItems().stream().filter(stack -> stack.is(box.getItem())).findFirst().orElse(ItemStack.EMPTY).copy();
			player.getInventory().clearContent();
			player.getInventory().setSelectedSlot(0);
			player.setItemInHand(InteractionHand.MAIN_HAND, made);
		});
		context.waitTicks(5);
	}

	private static void fill(ClientGameTestContext context, TestServerContext server, TestServerConnection connection, BlockPos feet,
			ItemStack box, String pattern, Item material) {
		BlockPos table = feet.offset(2, 0, 0);
		server.runOnServer(s -> {
			ServerPlayer player = connection.getServerPlayer();
			player.getInventory().clearContent();
			player.getInventory().setItem(0, new ItemStack(BuiltInRegistries.ITEM.getValue(Identifier.withDefaultNamespace(pattern + "_armor_trim_smithing_template"))));
			player.getInventory().setItem(1, box.copy());
			player.getInventory().setItem(2, new ItemStack(material, 2));
			s.overworld().setBlockAndUpdate(table, Blocks.SMITHING_TABLE.defaultBlockState());
			player.openMenu(s.overworld().getBlockState(table).getMenuProvider(s.overworld(), table));
		});
		context.waitFor(client -> client.gui.screen() instanceof SmithingScreen);
		context.waitTicks(5);
		for (int i = 0; i < 3; i++) shift(context, FIRST_HOTBAR + i);
	}

	/** The trim a box wears already costs nothing, for there is nothing to take. */
	private static void refuses(ClientGameTestContext context, TestServerContext server, TestServerConnection connection, BlockPos feet, ItemStack box) {
		fill(context, server, connection, feet, box, "dune", Items.GOLD_INGOT);
		server.runOnServer(s -> {
			var menu = connection.getServerPlayer().containerMenu;
			check(menu.getSlot(1).getItem().is(box.getItem()), "the table did not take a trimmed box");
			check(menu.getSlot(3).getItem().isEmpty(), "the trim a box already has was offered again");
		});
		close(context);
	}

	private static void shift(ClientGameTestContext context, int slot) {
		context.runOnClient(client -> client.gameMode.handleContainerInput(client.player.containerMenu.containerId, slot, 0, ContainerInput.QUICK_MOVE, client.player));
		context.waitTicks(5);
	}

	private static void close(ClientGameTestContext context) {
		context.runOnClient(client -> client.player.closeContainer());
		context.waitFor(client -> client.gui.screen() == null);
		context.waitTicks(5);
	}

	private static ItemStack inHand(TestServerContext server, TestServerConnection connection) {
		return server.computeOnServer(s -> connection.getServerPlayer().getMainHandItem().copy());
	}

	private static List<String> tooltip(ClientGameTestContext context) {
		return context.computeOnClient(client -> client.player.getMainHandItem()
			.getTooltipLines(Item.TooltipContext.of(client.level), client.player, TooltipFlag.NORMAL).stream().map(line -> line.getString().strip()).toList());
	}

	/** Put down by the server alone: a client that places a box itself knows the trim without being told. */
	private static void put(ServerLevel level, ServerPlayer player, ItemStack box, BlockPos at) {
		level.setBlockAndUpdate(at.below(), Blocks.STONE.defaultBlockState());
		level.setBlockAndUpdate(at, Blocks.AIR.defaultBlockState());
		ItemStack held = player.getMainHandItem();
		player.setItemInHand(InteractionHand.MAIN_HAND, box);
		player.gameMode.useItemOn(player, level, box, InteractionHand.MAIN_HAND,
			new BlockHitResult(Vec3.atCenterOf(at.below()).add(0, 0.5, 0), Direction.UP, at.below(), false));
		player.setItemInHand(InteractionHand.MAIN_HAND, held);
		check(level.getBlockState(at).getBlock() instanceof ShulkerBoxBlock, "the box was not put down, so it shows nothing");
	}

	/** What the client's own box wears, and that it was told of nothing else. */
	private static void told(ClientGameTestContext context, BlockPos at, String pattern, String material) {
		String wanted = pattern + " in " + material, was = null;
		for (int i = 0; i < 20; i++) {
			context.waitTicks(5);
			was = context.computeOnClient(client -> client.level.getBlockEntity(at) instanceof ShulkerBoxBlockEntity box
				? name(box.components().get(DataComponents.TRIM)) : "no box");
			if (wanted.equals(was)) break;
		}
		check(wanted.equals(was), "the client's own box should wear " + wanted + " and wears " + was);
		context.runOnClient(client -> {
			ShulkerBoxBlockEntity box = (ShulkerBoxBlockEntity) client.level.getBlockEntity(at);
			check(box.isEmpty() && box.getCustomName() == null && !box.isLocked() && box.components().size() == 1,
				"a client was told more of a placed box than its trim: " + box.components());
		});
	}

	private static String name(ArmorTrim trim) {
		return trim == null ? "nothing" : trim.pattern().unwrapKey().orElseThrow().identifier().getPath() + " in "
			+ trim.material().unwrapKey().orElseThrow().identifier().getPath();
	}

	/** Broken one way, and the one box that fell. */
	private static ItemStack fell(ClientGameTestContext context, TestServerContext server, TestServerConnection connection, BlockPos at, String way) {
		server.runOnServer(s -> {
			ServerLevel level = s.overworld();
			ServerPlayer player = connection.getServerPlayer();
			switch (way) {
				case "by hand" -> check(player.gameMode.destroyBlock(at), "the box did not break by hand");
				case "in creative" -> {
					player.setGameMode(GameType.CREATIVE);
					check(player.gameMode.destroyBlock(at), "the box did not break in creative");
					player.setGameMode(GameType.SURVIVAL);
				}
				case "by a blast" -> level.explode(null, at.getX() + 0.5, at.getY() + 1.5, at.getZ() + 0.5, 3F, Level.ExplosionInteraction.TNT);
				default -> {
					level.setBlockAndUpdate(at.west(), Blocks.PISTON.defaultBlockState().setValue(PistonBaseBlock.FACING, Direction.EAST));
					level.setBlockAndUpdate(at.west(2), Blocks.REDSTONE_BLOCK.defaultBlockState());
				}
			}
		});
		context.waitTicks(10);
		return server.computeOnServer(s -> {
			ServerLevel level = s.overworld();
			check(!(level.getBlockState(at).getBlock() instanceof ShulkerBoxBlock), "the box is still standing after being broken " + way);
			List<ItemEntity> boxes = level.getEntitiesOfClass(ItemEntity.class, new AABB(at).inflate(7),
				item -> item.getItem().getItem() == BuiltInRegistries.ITEM.getValue(Identifier.withDefaultNamespace("red_shulker_box")));
			check(boxes.size() == 1, "a box broken " + way + " left " + boxes.size() + " boxes");
			ItemStack back = boxes.getFirst().getItem().copy();
			level.getEntitiesOfClass(ItemEntity.class, new AABB(at).inflate(7), item -> true).forEach(ItemEntity::discard);
			level.setBlockAndUpdate(at.west(2), Blocks.AIR.defaultBlockState());
			level.setBlockAndUpdate(at.west(), Blocks.AIR.defaultBlockState());
			level.setBlockAndUpdate(at, Blocks.AIR.defaultBlockState());
			return back;
		});
	}

	/** Dyed at a crafting table, and washed plain in a cauldron. */
	private static void colors(ServerLevel level, ServerPlayer player, ItemStack box, BlockPos at) {
		CraftingInput grid = CraftingInput.of(2, 1, List.of(box.copy(), new ItemStack(Items.DYE.pick(DyeColor.BLUE))));
		ItemStack blue = level.recipeAccess().getRecipeFor(RecipeType.CRAFTING, grid, level)
			.orElseThrow(() -> new AssertionError("a trimmed box takes no dye")).value().assemble(grid);
		check(blue.is(BuiltInRegistries.ITEM.getValue(Identifier.withDefaultNamespace("blue_shulker_box"))), "a trimmed box dyed blue is " + blue);
		wears(level, blue, "bolt", "emerald", "dyed");
		same(box, blue, "dyed");

		level.setBlockAndUpdate(at, Blocks.WATER_CAULDRON.defaultBlockState().setValue(LayeredCauldronBlock.LEVEL, 3));
		ItemStack held = player.getMainHandItem();
		player.setItemInHand(InteractionHand.MAIN_HAND, blue);
		player.gameMode.useItemOn(player, level, blue, InteractionHand.MAIN_HAND, new BlockHitResult(Vec3.atCenterOf(at), Direction.UP, at, false));
		ItemStack washed = player.getMainHandItem().copy();
		player.setItemInHand(InteractionHand.MAIN_HAND, held);
		level.setBlockAndUpdate(at, Blocks.AIR.defaultBlockState());
		check(washed.is(Items.SHULKER_BOX), "a trimmed box washed in a cauldron is " + washed);
		wears(level, washed, "bolt", "emerald", "washed");
		same(box, washed, "washed");
	}

	private static void placedLooks(ClientGameTestContext context, TestServerContext server, BlockPos at) {
		for (boolean trimmed : new boolean[]{false, true}) {
			server.runOnServer(s -> {
				ServerLevel level = s.overworld();
				level.setBlockAndUpdate(at, Blocks.AIR.defaultBlockState());
				ItemStack box = black(level, trimmed ? "bolt" : null, "emerald");
				level.setBlockAndUpdate(at, ((net.minecraft.world.item.BlockItem) box.getItem()).getBlock().defaultBlockState());
				level.getBlockEntity(at).applyComponentsFromItemStack(box);
			});
			double green = 0;
			for (int i = 0; i < 12; i++) {
				context.waitTicks(10);
				BufferedImage image = shot(context, "shulker-" + (trimmed ? "trimmed" : "plain"));
				int texel = image.getHeight() / 34;
				green = share(image, image.getWidth() / 2 - 6 * texel, image.getHeight() / 2 - 5 * texel, 12 * texel, 12 * texel, ShulkersTakeTrims::green);
				if (trimmed ? green > 0.04 : i > 2) break;
			}
			check(trimmed ? green > 0.04 : green < 0.002, "a placed black box " + (trimmed ? "trimmed in emerald" : "with no trim") + " is drawn " + Math.round(green * 1000) / 10.0 + "% green");
		}
		server.runOnServer(s -> s.overworld().removeBlock(at, false));
	}

	/** Three black boxes in the hotbar, plain, emerald and redstone; then the emerald one held against the sky. */
	private static void itemsLook(ClientGameTestContext context, TestServerContext server, TestServerConnection connection, BlockPos feet) {
		server.runOnServer(s -> {
			var pack = connection.getServerPlayer().getInventory();
			pack.clearContent();
			pack.setItem(0, black(s.overworld(), null, null));
			pack.setItem(1, black(s.overworld(), "bolt", "emerald"));
			pack.setItem(2, black(s.overworld(), "bolt", "redstone"));
		});
		server.runCommand("tp @a %s %s %s 180 -80".formatted(feet.getX() + 0.5, feet.getY(), feet.getZ() + 0.5));
		select(context, 8);
		context.waitTicks(20);
		BufferedImage bar = shot(context, "shulker-icons");
		double[] green = new double[3], red = new double[3];
		int scale = context.computeOnClient(client -> (int) client.getWindow().getGuiScale());
		for (int i = 0; i < 3; i++) {
			int x = bar.getWidth() / 2 + (-88 + 20 * i) * scale, y = bar.getHeight() - 19 * scale;
			green[i] = share(bar, x, y, 16 * scale, 16 * scale, ShulkersTakeTrims::green);
			red[i] = share(bar, x, y, 16 * scale, 16 * scale, rgb -> rgb[0] > 90 && rgb[0] > 3 * rgb[1] && rgb[0] > 3 * rgb[2]);
		}
		check(green[0] < 0.002 && red[0] < 0.002, "the icon of a box with no trim is colored");
		check(green[1] > 0.04, "the icon of a box trimmed in emerald is " + green[1] + " green");
		check(red[2] > 0.04 && green[2] < 0.002, "the icon of a box trimmed in redstone is " + red[2] + " red and " + green[2] + " green");

		for (int slot = 0; slot < 2; slot++) {
			select(context, slot);
			context.waitTicks(40);
			BufferedImage held = shot(context, "shulker-held-" + slot);
			double share = share(held, held.getWidth() / 2, held.getHeight() * 45 / 100, held.getWidth() / 2, held.getHeight() * 40 / 100, ShulkersTakeTrims::green);
			check(slot == 0 ? share < 0.0005 : share > 0.002, "a box " + (slot == 0 ? "with no trim" : "trimmed in emerald") + " in the hand is " + share + " green");
		}
		server.runOnServer(s -> connection.getServerPlayer().getInventory().clearContent());
	}

	private static void select(ClientGameTestContext context, int slot) {
		context.runOnClient(client -> client.player.getInventory().setSelectedSlot(slot));
	}

	private static ItemStack black(ServerLevel level, String pattern, String material) {
		ItemStack box = new ItemStack(BuiltInRegistries.ITEM.getValue(Identifier.withDefaultNamespace("black_shulker_box")));
		if (pattern != null) box.set(DataComponents.TRIM, trim(level, pattern, material));
		return box;
	}

	static ArmorTrim trim(ServerLevel level, String pattern, String material) {
		var materials = level.registryAccess().lookupOrThrow(Registries.TRIM_MATERIAL);
		var patterns = level.registryAccess().lookupOrThrow(Registries.TRIM_PATTERN);
		ResourceKey<TrimMaterial> in = ResourceKey.create(Registries.TRIM_MATERIAL, Identifier.withDefaultNamespace(material));
		ResourceKey<TrimPattern> as = ResourceKey.create(Registries.TRIM_PATTERN, Identifier.withDefaultNamespace(pattern));
		return new ArmorTrim(materials.getOrThrow(in), patterns.getOrThrow(as));
	}

	private static boolean green(int[] rgb) {
		return rgb[1] > 60 && rgb[1] > 1.5 * rgb[0] && rgb[1] > 1.3 * rgb[2];
	}

	private static BufferedImage shot(ClientGameTestContext context, String name) {
		Path shot = context.takeScreenshot(name);
		try {
			return ImageIO.read(shot.toFile());
		} catch (java.io.IOException e) {
			throw new java.io.UncheckedIOException(e);
		}
	}

	private static double share(BufferedImage image, int left, int top, int width, int height, Predicate<int[]> wanted) {
		int found = 0;
		for (int y = top; y < top + height; y++) for (int x = left; x < left + width; x++) {
			int pixel = image.getRGB(x, y);
			if (wanted.test(new int[]{pixel >> 16 & 0xFF, pixel >> 8 & 0xFF, pixel & 0xFF})) found++;
		}
		return (double) found / (width * height);
	}

	private static void worn(TestServerContext server, ItemStack box, String pattern, String material, String when) {
		server.runOnServer(s -> wears(s.overworld(), box, pattern, material, when));
	}

	private static void wears(ServerLevel level, ItemStack box, String pattern, String material, String when) {
		check(trim(level, pattern, material).equals(box.get(DataComponents.TRIM)),
			"a box " + when + " should wear " + pattern + " in " + material + " and wears " + name(box.get(DataComponents.TRIM)));
	}

	/** Everything but the trim and the color as it was: what is inside, the name and the lock. */
	private static void same(ItemStack before, ItemStack after, String when) {
		ItemStack was = before.transmuteCopy(Items.SHULKER_BOX, 1), is = after.transmuteCopy(Items.SHULKER_BOX, after.getCount());
		was.remove(DataComponents.TRIM);
		is.remove(DataComponents.TRIM);
		check(after.getCount() == 1 && ItemStack.isSameItemSameComponents(was, is),
			"a box " + when + " changed in more than its trim: " + was.getComponentsPatch() + " became " + is.getComponentsPatch());
	}

	private static void check(boolean ok, String complaint) {
		if (!ok) throw new AssertionError(complaint);
	}
}
