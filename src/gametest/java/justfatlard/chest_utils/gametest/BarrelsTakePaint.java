package justfatlard.chest_utils.gametest;

import com.mojang.authlib.GameProfile;
import com.mojang.serialization.JsonOps;
import java.awt.image.BufferedImage;
import java.nio.file.Path;
import java.util.List;
import java.util.UUID;
import java.util.function.Predicate;
import javax.imageio.ImageIO;
import justfatlard.chest_utils.block.ChestLocks;
import justfatlard.chest_utils.block.DyedChests;
import justfatlard.pandorical.api.PandoricalApi;
import justfatlard.pandorical.client.renderer.ChestOverlayStore;
import justfatlard.pandorical.gametest.Pictures;
import justfatlard.pandorical.gametest.Smoke;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestServerConnection;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestServerContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.fabricmc.fabric.api.entity.FakePlayer;
import net.fabricmc.fabric.api.client.gametest.v1.world.TestWorldSave;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BarrelBlock;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;

/**
 * A sneaking click with a dye paints a barrel, seen on the screen at once; a second colour and a
 * break each give the dye back, and a barrel put where a painted one stood is plain. A blast gives the
 * dye back too, a lock keeps a stranger's dye off, and in creative a coat costs nothing.
 * What was painted when a world was closed is painted when it opens, in the words the save always used for a chest.
 */
public final class BarrelsTakePaint implements FabricClientGameTest {
	private static final BlockState BARREL = Blocks.BARREL.defaultBlockState();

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
			BlockPos barrel = feet.offset(0, 1, -2);
			server.runCommand("gamemode survival @a");
			server.runCommand("time set noon");
			server.runOnServer(s -> s.overworld().setBlockAndUpdate(barrel, BARREL));
			server.runCommand("tp @a %s %s %s 180 0".formatted(feet.getX() + 0.5, feet.getY(), feet.getZ() + 0.5));
			context.waitTicks(20);
			looks(context, "plain", BarrelsTakePaint::wood);

			paint(context, server, connection, Items.DYE.pick(DyeColor.RED));
			looks(context, "red", rgb -> rgb[0] > 2 * rgb[1] && rgb[0] > 2 * rgb[2]);
			check(lying(server, barrel, Items.DYE.pick(DyeColor.RED)) == 0, "the first coat gave its dye back");

			paint(context, server, connection, Items.DYE.pick(DyeColor.BLUE));
			looks(context, "blue", rgb -> rgb[2] > 2 * rgb[0] && rgb[2] > 2 * rgb[1]);
			check(holdsOrLies(server, connection, barrel, Items.DYE.pick(DyeColor.RED)) == 1, "painting over red did not give the red dye back");

			// As on a join, from what was saved and with the client knowing nothing.
			context.runOnClient(client -> ChestOverlayStore.clear());
			server.runOnServer(s -> {
				DyedChests painted = DyedChests.get(s.overworld());
				var saved = DyedChests.CODEC.encodeStart(JsonOps.INSTANCE, painted).getOrThrow();
				DyedChests loaded = DyedChests.CODEC.parse(JsonOps.INSTANCE, saved).getOrThrow();
				check(loaded.colourAt(barrel).equals("blue"), "a barrel's paint was lost in saving: " + saved);
				loaded.restate(connection.getServerPlayer());
			});
			context.waitFor(client -> ChestOverlayStore.look(barrel) != null
				&& ChestOverlayStore.look(barrel).toString().equals("chest-utils:block/barrel/blue"));

			check(server.computeOnServer(s -> connection.getServerPlayer().gameMode.destroyBlock(barrel)), "the painted barrel did not break");
			context.waitTicks(10);
			check(holdsOrLies(server, connection, barrel, Items.DYE.pick(DyeColor.BLUE)) == 1, "breaking a blue barrel did not give the blue dye back");
			server.runOnServer(s -> s.overworld().setBlockAndUpdate(barrel, BARREL));
			looks(context, "plain again", BarrelsTakePaint::wood);

			// A mod that draws some chests itself has only chest textures to draw them with.
			try {
				DyedChests.leaveTo((level, pos) -> true, (level, pos) -> {});
				paint(context, server, connection, Items.DYE.pick(DyeColor.LIME));
				looks(context, "lime", rgb -> rgb[1] > 1.3 * rgb[0] && rgb[1] > 2 * rgb[2]);
			} finally {
				DyedChests.leaveTo((level, pos) -> false, (level, pos) -> {});
			}

			server.runOnServer(s -> atTheServer(s.overworld(), feet.above(12)));

			if (Pictures.wanted()) picture(context, server, connection, feet);

			kept = feet.above(20);
			BlockPos chest = kept;
			server.runOnServer(s -> {
				ServerLevel level = s.overworld();
				DyedChests painted = DyedChests.get(level);
				level.setBlockAndUpdate(chest, Blocks.CHEST.defaultBlockState());
				painted.paint(level, chest, "orange");
				level.setBlockAndUpdate(chest.east(2), BARREL);
				painted.paint(level, chest.east(2), "purple");
				String saved = DyedChests.CODEC.encodeStart(JsonOps.INSTANCE, painted).getOrThrow().toString();
				check(saved.contains("{\"pos\":" + chest.asLong() + ",\"colour\":\"orange\"}"), "a painted chest is no longer saved as it always was: " + saved);
			});
		}

		BlockPos chest = kept;
		try (TestSingleplayerContext again = save.open()) {
			again.getConnection().waitForChunksRender();
			again.getServer().waitFor(s -> s.overworld().getBlockState(chest).is(Blocks.CHEST));
			context.waitFor(client -> ChestOverlayStore.look(chest.east(2)) != null && ChestOverlayStore.get(chest) != null);
			check(context.computeOnClient(client -> ChestOverlayStore.get(chest).toString()).startsWith("chest-utils:entity/chest/orange"), "an orange chest opened as another");
			check(context.computeOnClient(client -> ChestOverlayStore.look(chest.east(2)).toString()).equals("chest-utils:block/barrel/purple"), "a purple barrel opened as another");
			again.getServer().runOnServer(s -> {
				check("orange".equals(DyedChests.get(s.overworld()).colourAt(chest)), "a chest painted before the world closed opened plain");
				check("purple".equals(DyedChests.get(s.overworld()).colourAt(chest.east(2))), "a barrel painted before the world closed opened plain");
			});
		}
	}

	private static void atTheServer(ServerLevel level, BlockPos barrel) {
		DyedChests painted = DyedChests.get(level);
		FakePlayer owner = FakePlayer.get(level, new GameProfile(UUID.randomUUID(), "Owner"));
		FakePlayer stranger = FakePlayer.get(level, new GameProfile(UUID.randomUUID(), "Stranger"));
		level.setBlockAndUpdate(barrel, BARREL);

		check(dab(level, owner, DyeColor.RED, barrel) == 1 && "red".equals(painted.colourAt(barrel)), "the owner could not paint their barrel");
		check(dab(level, owner, DyeColor.RED, barrel) == 2, "painting a red barrel red spent a dye");
		ChestLocks.get(level).lock(owner, level.getBlockState(barrel), barrel);
		check(dab(level, stranger, DyeColor.GREEN, barrel) == 2 && "red".equals(painted.colourAt(barrel)), "a stranger painted a locked barrel");
		check(dab(level, owner, DyeColor.GREEN, barrel) == 1 && "green".equals(painted.colourAt(barrel)), "a lock kept its owner from painting");
		ChestLocks.get(level).forget(barrel);
		owner.setGameMode(GameType.CREATIVE);
		check(dab(level, owner, DyeColor.PINK, barrel) == 2 && "pink".equals(painted.colourAt(barrel)), "a coat in creative spent a dye, or did not take");

		level.explode(null, barrel.getX() + 0.5, barrel.getY() + 1.5, barrel.getZ() + 0.5, 4F, Level.ExplosionInteraction.TNT);
		check(level.getBlockState(barrel).isAir(), "the blast left the barrel, so it shows nothing");
		check(painted.colourAt(barrel) == null, "a barrel that was blown up left its paint behind");
		int pink = level.getEntitiesOfClass(ItemEntity.class, new AABB(barrel).inflate(4), item -> item.getItem().is(Items.DYE.pick(DyeColor.PINK)))
			.stream().mapToInt(item -> item.getItem().getCount()).sum();
		check(pink == 1, "a pink barrel that was blown up gave " + pink + " pink dye back");

		// Taken away with nobody told, as a command or a reset world does it.
		level.setBlockAndUpdate(barrel, BARREL);
		dab(level, owner, DyeColor.CYAN, barrel);
		check("cyan".equals(painted.colourAt(barrel)), "a second barrel there took no paint");
		level.setBlockAndUpdate(barrel, Blocks.DIRT.defaultBlockState());
		level.setBlockAndUpdate(barrel, BARREL);
		check(painted.colourAt(barrel) == null, "a new barrel came painted as the one taken away before it");
		dab(level, owner, DyeColor.CYAN, barrel);
		level.setBlockAndUpdate(barrel, Blocks.DIRT.defaultBlockState());
		owner.setGameMode(GameType.SURVIVAL);
		owner.gameMode.destroyBlock(barrel);
		check(level.getBlockState(barrel).isAir(), "the dirt did not break, so it shows nothing");
		check(level.getEntitiesOfClass(ItemEntity.class, new AABB(barrel).inflate(4), item -> item.getItem().is(Items.DYE.pick(DyeColor.CYAN))).isEmpty(),
			"dirt broken where a painted barrel had been gave its dye");

		// The same chest turning into its own later self keeps its colour.
		BlockPos changed = barrel.east(3);
		level.setBlockAndUpdate(changed, Blocks.CHEST.defaultBlockState());
		painted.paint(level, changed, "white");
		level.setBlockAndUpdate(changed, Blocks.TRAPPED_CHEST.defaultBlockState());
		check("white".equals(painted.colourAt(changed)), "a painted chest that changed kind lost its colour");
	}

	/** How many of two dyes are left after a sneaking click with them. */
	private static int dab(ServerLevel level, FakePlayer player, DyeColor colour, BlockPos barrel) {
		ItemStack dye = new ItemStack(Items.DYE.pick(colour), 2);
		player.setItemInHand(InteractionHand.MAIN_HAND, dye);
		player.snapTo(barrel.getX() + 0.5, barrel.getY(), barrel.getZ() + 2.5, 180F, 0F);
		player.setShiftKeyDown(true);
		player.gameMode.useItemOn(player, level, dye, InteractionHand.MAIN_HAND,
			new BlockHitResult(Vec3.atCenterOf(barrel).add(0, 0, 0.5), Direction.SOUTH, barrel, false));
		return dye.getCount();
	}

	private static void paint(ClientGameTestContext context, TestServerContext server, TestServerConnection connection, Item dye) {
		server.runOnServer(s -> connection.getServerPlayer().setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(dye, 2)));
		context.waitTicks(5);
		context.getInput().holdKey(options -> options.keyShift);
		context.waitTicks(8);
		context.getInput().pressKey(options -> options.keyUse);
		context.waitTicks(5);
		context.getInput().releaseKey(options -> options.keyShift);
		context.waitTicks(8);
		check(context.computeOnClient(client -> client.gui.screen() == null), "a sneaking click with a dye opened the barrel");
		int left = server.computeOnServer(s -> connection.getServerPlayer().getMainHandItem().getCount());
		check(left == 1, "painting a barrel left " + left + " of two dyes");
		server.runOnServer(s -> connection.getServerPlayer().setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY));
		context.waitTicks(5);
	}

	private static int lying(TestServerContext server, BlockPos barrel, Item dye) {
		return server.computeOnServer(s -> s.overworld().getEntitiesOfClass(ItemEntity.class, new AABB(barrel).inflate(4),
			item -> item.getItem().is(dye)).stream().mapToInt(item -> item.getItem().getCount()).sum());
	}

	private static int holdsOrLies(TestServerContext server, TestServerConnection connection, BlockPos barrel, Item dye) {
		return lying(server, barrel, dye) + server.computeOnServer(s -> connection.getServerPlayer().getInventory().countItem(dye));
	}

	private static boolean wood(double[] rgb) {
		return rgb[0] > rgb[1] && rgb[1] > rgb[2] && rgb[1] > 0.55 * rgb[0];
	}

	/** Looked at until the world around is drawn again, which a busy machine takes its time over. */
	private static void looks(ClientGameTestContext context, String name, Predicate<double[]> wanted) {
		double[] rgb = null;
		for (int i = 0; i < 12; i++) {
			context.waitTicks(10);
			rgb = drawn(context, name);
			if (wanted.test(rgb)) return;
		}
		throw new AssertionError("the barrel should look " + name + " and is drawn " + List.of(Math.round(rgb[0]), Math.round(rgb[1]), Math.round(rgb[2])));
	}

	/** The colour of the barrel's side, right of the crosshair. */
	private static double[] drawn(ClientGameTestContext context, String name) {
		Path shot = context.takeScreenshot("barrel-" + name.replace(' ', '-'));
		double[] rgb = new double[3];
		try {
			BufferedImage image = ImageIO.read(shot.toFile());
			int texel = image.getHeight() / 34, count = 0;
			for (int y = -texel; y < texel; y++) for (int x = texel * 3 / 2; x < texel * 5; x++) {
				int pixel = image.getRGB(image.getWidth() / 2 + x, image.getHeight() / 2 + y);
				for (int i = 0; i < 3; i++) rgb[i] += pixel >> 16 - 8 * i & 0xFF;
				count++;
			}
			for (int i = 0; i < 3; i++) rgb[i] /= count;
		} catch (java.io.IOException e) {
			throw new java.io.UncheckedIOException(e);
		}
		return rgb;
	}

	/** Every colour, and one of them every way a barrel stands, shut and open, beside plain ones. */
	private static void picture(ClientGameTestContext context, TestServerContext server, TestServerConnection connection, BlockPos feet) {
		BlockPos wall = feet.offset(-4, 0, -12);
		server.runOnServer(s -> {
			var level = s.overworld();
			for (DyeColor dye : DyeColor.values()) {
				BlockPos at = wall.offset(dye.ordinal() % 8, dye.ordinal() / 8, 0);
				level.setBlockAndUpdate(at, BARREL);
				DyedChests.get(level).paint(level, at, dye.getName());
			}
			for (Direction way : Direction.values()) for (int open = 0; open < 2; open++) for (int painted = 0; painted < 2; painted++) {
				BlockPos at = wall.offset(way.ordinal() + 1, 3 + open + 2 * painted, 0);
				level.setBlock(at, BARREL.setValue(BarrelBlock.FACING, way).setValue(BarrelBlock.OPEN, open == 1), 18);
				if (painted == 1) DyedChests.get(level).paint(level, at, "cyan");
			}
		});
		server.runCommand("gamemode spectator @a");
		Pictures.look(server, Vec3.atCenterOf(wall).add(7, 5, 9), Vec3.atCenterOf(wall).add(3.5, 2.5, 0));
		context.waitTicks(20);
		Pictures.shoot(context, connection, "painted-barrels");
	}

	private static void check(boolean ok, String complaint) {
		if (!ok) throw new AssertionError(complaint);
	}
}
