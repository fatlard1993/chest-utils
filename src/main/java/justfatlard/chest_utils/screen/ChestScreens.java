package justfatlard.chest_utils.screen;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;
import java.util.function.Consumer;
import java.util.function.Predicate;
import java.util.function.Supplier;
import justfatlard.chest_utils.action.ChestActions;
import justfatlard.chest_utils.action.HotbarLocks;
import justfatlard.chest_utils.block.ChestLocks;
import justfatlard.chest_utils.block.DyedChests;
import justfatlard.chest_utils.block.DyedChests.Pattern;
import justfatlard.pandorical.api.ComponentBuilder;
import justfatlard.pandorical.api.ComponentType;
import justfatlard.pandorical.api.ComponentUpdateBuilder;
import justfatlard.pandorical.api.PandoricalApi;
import justfatlard.pandorical.api.ScreenBuilder;
import justfatlard.pandorical.protocol.ComponentUpdate;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Container;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.ChestBlock;

/**
 * A chest, with the four buttons it should always have had.
 *
 * <p>Built as a Pandorical container screen rather than by bolting widgets onto the vanilla one:
 * the slots and the buttons then arrive in the same definition, the presses come back as ordinary
 * screen actions, and a client running nothing but Pandorical gets all of it. Nothing here is
 * client code and no packet is this mod's own.
 *
 * <p>{@link #open} is public and takes any {@link Container} on purpose. A loot chest is somebody
 * else's copy of a chest, and loot-ender should be able to hand it here and get the buttons for
 * free rather than either mod having to know how the other builds a screen.
 */
public final class ChestScreens {
	private ChestScreens() {}

	public static final String SCREEN_ID = "chest-utils:chest";

	/**
	 * A chest you can only take from, which is what a loot chest is.
	 *
	 * <p>Its own screen because the buttons point the other way. Nothing can be put into a loot
	 * copy, so Dump and Sort would be two controls that visibly do nothing; what is wanted there
	 * is the reverse pair - take the lot, or top up the stacks you already carry from it.
	 */
	public static final String SCREEN_TAKE_ONLY = "chest-utils:loot";

	/** Rows of nine the vanilla chest texture is drawn for. */
	private static final int COLS = 9;
	private static final int SLOT = 18;
	private static final int MARGIN = 8;

	/**
	 * Just past the right edge of the vanilla panel, level with the hotbar row.
	 *
	 * <p>The hotbar starts at y=142 and is one slot tall, so this centres a twelve on eighteen.
	 * Outside the panel because nine columns of slots leave nothing beside them, and the recipe
	 * book opens to the left, so the right edge is the one side that stays clear.
	 */
	private static final int HOTBAR_BUTTON_X = 178;
	private static final int HOTBAR_BUTTON_Y = 145;

	/** Where a header's text sits, and how tall a line of it is. */
	private static final int TITLE_Y = 6;
	/**
	 * How far above its grid a header's text sits.
	 *
	 * <p>Must be at least {@link #BUTTON_SIZE}, because the buttons on that line are centred on
	 * text shorter than they are and hang below it: at ten, the row beside "Inventory" ended one
	 * pixel inside the top of the pack grid and scraped along it. The rule is
	 * {@code LABEL_GAP >= BUTTON_SIZE}, which puts the lowest pixel of a button one clear of the
	 * first slot; keep them moving together.
	 */
	private static final int LABEL_GAP = 12;
	private static final int TEXT_HEIGHT = 9;

	/** What each open screen is looking at, so a press knows what to act on. */
	private static final Map<ServerPlayer, Storage> looking = new WeakHashMap<>();

	/**
	 * What a screen is a window onto, for another mod that draws its own and wants the buttons on it:
	 * see {@link #attach}.
	 *
	 * @param noun what the buttons call it: "chest" in "Sort the chest"
	 * @param all everything the buttons act on, asked for at each press; it can be more than the screen shows
	 * @param grids the ids of the screen's slot grids, which a search dims
	 * @param searched told what is being looked for each time it is typed, before the grids are dimmed,
	 *     so a screen with pages can turn to one that has it
	 */
	public record Storage(String noun, Supplier<Container> all, List<String> grids, Consumer<Predicate<ItemStack>> searched) {
		private static Storage chest(Container chest) {
			return new Storage("chest", () -> chest, List.of("chest", "pack", "hotbar"), matches -> {});
		}
	}

	/**
	 * Which block the open screen belongs to, for the screens that have one - and the id
	 * of that screen, which is NOT {@link #SCREEN_ID}.
	 *
	 * <p>{@code SCREEN_ID} is the screen TYPE; ScreenBuilder mints a fresh id per opening, and
	 * the client matches updates on the id. Addressing an update by the type is dropped on
	 * arrival without a word, which is how the lock button spent an evening toggling the lock
	 * perfectly and never once changing its own face.
	 */
	private record ChestTarget(net.minecraft.server.level.ServerLevel level,
			net.minecraft.core.BlockPos pos, String screenId, String noun) {}

	private static final Map<ServerPlayer, ChestTarget> targets = new WeakHashMap<>();

	/**
	 * The header row's two faces: the buttons, and the search field that stands in for them.
	 *
	 * <p>Both are built when the screen opens and one is hidden; a press flips them. Rebuilding
	 * the screen instead would drop whatever the player was carrying on the cursor and put the
	 * scroll back to the top, for a change that is one row of one line. {@code row} is what to
	 * hide, {@code query} what the field last said, kept so a slot changing under a live search
	 * re-answers it.
	 */
	private static final class Search {
		final String screenId;
		final List<String> row;
		String query = "";
		boolean open;

		Search(String screenId, List<String> row) {
			this.screenId = screenId;
			this.row = row;
		}
	}

	private static final Map<ServerPlayer, Search> searches = new WeakHashMap<>();

	/** Whether this player's client can draw the chest screen; otherwise it keeps vanilla's. */
	public static boolean canShow(ServerPlayer player) {
		return PandoricalApi.hasCapability(player, justfatlard.pandorical.api.Capabilities.SCREENS);
	}

	public static void register() {
		// On the player's own screen too. Tidying your pack is wanted standing in a field, not
		// only while looking into somebody's chest, and the button that does it should not be
		// somewhere you have to open a chest to reach.
		var slots = PandoricalApi.playerInventory();
		Identifier me = Identifier.fromNamespaceAndPath("chest-utils", "chest-utils");
		// The vanilla panel has a header row too - "Crafting", ending around x=137 - and the
		// same rule applies here as on our own screens: small buttons laid back from the right
		// margin, centred on that line. At twelve they clear the label and stop well above the
		// crafting result slot below them.
		slots.registerButton(me, "sort_inv", 156, 4, BUTTON_SIZE, ICON_SORT);
		slots.nameButton(me, "sort_inv", "Sort your inventory");
		slots.onButton(me, "sort_inv", justfatlard.chest_utils.action.PackSort::sort);

		// Beside the hotbar, not beside the sort button. It is the hotbar's switch, and a control
		// sitting against the row it governs needs less explaining than one in a corner: the row
		// is the label. There is no room for it inside the panel - the hotbar spans the full nine
		// columns - so it sits just off the right edge, level with the row.
		slots.registerButton(me, "lock_hotbar", HOTBAR_BUTTON_X, HOTBAR_BUTTON_Y,
			BUTTON_SIZE, ICON_HOTBAR_UNLOCKED);
		slots.nameButton(me, "lock_hotbar", lockName(false));
		slots.onButton(me, "lock_hotbar", ChestScreens::toggleLock);

		var screens = PandoricalApi.screens();

		actions(SCREEN_ID);
		screens.onAction(SCREEN_ID, "pattern", (player, data) -> turnPattern(player));

		screens.onAction(SCREEN_TAKE_ONLY, "take_all", (player, data) -> act(player, Action.EMPTY));
		screens.onAction(SCREEN_TAKE_ONLY, "top_off", (player, data) -> act(player, Action.TOP_OFF));
		screens.onAction(SCREEN_TAKE_ONLY, "pattern", (player, data) -> turnPattern(player));
		screens.onAction(SCREEN_TAKE_ONLY, "sort_inv", (player, data) -> act(player, Action.SORT_INVENTORY));

		searching(SCREEN_TAKE_ONLY);

		for (String type : List.of(SCREEN_ID, SCREEN_TAKE_ONLY)) {
			// Moving a stack changes which slots answer; the veil follows the items, not the click
			screens.onSlotChange(type, (player, slot, stack) -> slotsChanged(player));
			screens.onClose(type, ChestScreens::closed);
		}
	}

	/**
	 * Answer the buttons on every screen of this type. For another mod's screen, once, as it starts;
	 * it passes on its own {@link #slotsChanged} and {@link #closed}, since a type has one handler of each.
	 */
	public static void actions(String type) {
		var screens = PandoricalApi.screens();
		screens.onAction(type, "sort", (player, data) -> act(player, Action.SORT));
		screens.onAction(type, "dump", (player, data) -> act(player, Action.DUMP));
		screens.onAction(type, "topup", (player, data) -> act(player, Action.TOP_UP));
		screens.onAction(type, "empty", (player, data) -> act(player, Action.EMPTY));
		screens.onAction(type, "top_off", (player, data) -> act(player, Action.TOP_OFF));
		screens.onAction(type, "sort_inv", (player, data) -> act(player, Action.SORT_INVENTORY));
		screens.onAction(type, "lock", (player, data) -> toggleChestLock(player));
		searching(type);
	}

	private static void searching(String type) {
		var screens = PandoricalApi.screens();
		screens.onAction(type, SEARCH, (player, data) -> showSearch(player, true));
		screens.onAction(type, SEARCH_CLOSE, (player, data) -> showSearch(player, false));
		screens.onAction(type, SEARCH_BOX, (player, data) -> search(player, data.get("text")));
	}

	/** What the open screen's slots hold has changed: dim them again, if a search is on. */
	public static void slotsChanged(ServerPlayer player) {
		Search search = searches.get(player);
		if (search != null && search.open) dim(player, search);
	}

	public static void closed(ServerPlayer player) {
		looking.remove(player);
		targets.remove(player);
		searches.remove(player);
	}

	/**
	 * Swap the header row for the search field, or back.
	 *
	 * <p>Opening hands the field the keyboard as it appears, so the first letter typed lands
	 * without a click to find the box first. Closing empties it and lifts the veil, so the next
	 * opening starts clean rather than showing whatever was last looked for.
	 */
	private static void showSearch(ServerPlayer player, boolean open) {
		Search search = searches.get(player);
		if (search == null) return;
		search.open = open;

		List<ComponentUpdate> updates = new ArrayList<>();
		for (String id : search.row) {
			updates.add(new ComponentUpdateBuilder(id)
				.prop(ComponentType.PROP_VISIBLE, String.valueOf(!open)).build());
		}
		updates.add(new ComponentUpdateBuilder(SEARCH_BOX)
			.prop(ComponentType.PROP_VISIBLE, String.valueOf(open))
			.prop(ComponentType.PROP_FOCUSED, String.valueOf(open))
			.prop(ComponentType.PROP_VALUE, "").build());
		updates.add(new ComponentUpdateBuilder(SEARCH_CLOSE)
			.prop(ComponentType.PROP_VISIBLE, String.valueOf(open)).build());
		if (!open) {
			search.query = "";
			updates.addAll(veil(player, ""));
		}
		PandoricalApi.screens().update(player, search.screenId, updates);
	}

	/** Answer the field: veil every slot on the screen that does not match what it says. */
	private static void search(ServerPlayer player, String text) {
		Search search = searches.get(player);
		if (search == null || !search.open) return;
		search.query = text == null ? "" : text;

		Storage storage = looking.get(player);
		if (storage != null && !search.query.isBlank()) storage.searched().accept(matching(search.query));
		dim(player, search);
	}

	private static void dim(ServerPlayer player, Search search) {
		StringBuilder dim = new StringBuilder();
		if (!search.query.isBlank()) {
			Predicate<ItemStack> matching = matching(search.query);
			for (Slot slot : player.containerMenu.slots) {
				if (matching.test(slot.getItem())) continue;
				if (dim.length() > 0) dim.append(',');
				dim.append(slot.index);
			}
		}
		PandoricalApi.screens().update(player, search.screenId, veil(player, dim.toString()));
	}

	private static Predicate<ItemStack> matching(String query) {
		String[] words = query.trim().toLowerCase(Locale.ROOT).split("\\s+");
		return stack -> matches(stack, words);
	}

	/**
	 * Every word typed has to appear in the item's name or its registry id. The name is what
	 * the player reads on the tooltip, renames included; the id catches "log" against Oak Log
	 * as readily as it catches "planks", and "iron" against a sword whose name says so.
	 */
	private static boolean matches(ItemStack stack, String[] words) {
		if (stack.isEmpty()) return false;
		String name = stack.getHoverName().getString().toLowerCase(Locale.ROOT);
		String id = BuiltInRegistries.ITEM.getKey(stack.getItem()).getPath();
		for (String word : words) {
			if (word.isEmpty()) continue;
			if (!name.contains(word) && !id.contains(word)) return false;
		}
		return true;
	}

	/** The same veil to every grid; each one dims only the slots it draws. */
	private static List<ComponentUpdate> veil(ServerPlayer player, String dimSlots) {
		Storage storage = looking.get(player);
		if (storage == null) return List.of();
		List<ComponentUpdate> updates = new ArrayList<>();
		for (String grid : storage.grids()) {
			updates.add(new ComponentUpdateBuilder(grid)
				.prop(ComponentType.PROP_DIM_SLOTS, dimSlots).build());
		}
		return updates;
	}

	/** Throw the switch, and say in words what the star on it now means. */
	private static void toggleLock(ServerPlayer player) {
		HotbarLocks locks = HotbarLocks.get(player);
		boolean locking = !locks.isLocked(player.getUUID());

		if (locking) {
			locks.lock(player);
		} else {
			locks.unlock(player.getUUID());
		}

		showLock(player, locking);
		player.sendSystemMessage(Component.literal(locking
			? "Hotbar locked: sorting keeps this arrangement and refills it"
			: "Hotbar unlocked: sorting lays it out by the default rules"));
	}

	/** Put the right face and name on the switch. Called on a press, and again on every join. */
	public static void showLock(ServerPlayer player, boolean locked) {
		Identifier me = Identifier.fromNamespaceAndPath("chest-utils", "chest-utils");
		PandoricalApi.playerInventory().setButtonGlyph(player, me, "lock_hotbar",
			locked ? ICON_HOTBAR_LOCKED : ICON_HOTBAR_UNLOCKED);
		PandoricalApi.playerInventory().setButtonName(player, me, "lock_hotbar", lockName(locked));
	}

	/** What the hotbar's switch is now, and what a press makes it, as the chest's lock says. */
	private static String lockName(boolean locked) {
		return locked ? "Hotbar locked: press to unlock" : "Hotbar unlocked: press to lock";
	}

	private enum Action { SORT, DUMP, TOP_UP, TOP_OFF, EMPTY, SORT_INVENTORY }

	private static void act(ServerPlayer player, Action action) {
		Storage storage = looking.get(player);
		if (storage == null) return;
		Container chest = storage.all().get();

		Container pack = player.getInventory();
		// Everything a player owns lives in one container, worn gear included. PACK_SLOTS is
		// where the part they can rummage through ends.
		int packEnd = net.minecraft.world.entity.player.Inventory.INVENTORY_SIZE;

		switch (action) {
			case SORT -> ChestActions.sort(chest);
			case DUMP -> ChestActions.dump(pack, packEnd, chest);
			case TOP_UP -> ChestActions.topUp(pack, packEnd, chest);
			case TOP_OFF -> ChestActions.topUp(chest, chest.getContainerSize(), pack);
			case EMPTY -> ChestActions.dump(chest, chest.getContainerSize(), pack);
			case SORT_INVENTORY -> justfatlard.chest_utils.action.PackSort.sort(player);
		}
	}

	/**
	 * Vanilla's own width. The screen used to be widened to 220 to carry a column of buttons
	 * down the side, which bought the buttons a home at the cost of every chest on the server
	 * being visibly the wrong shape. The room was there all along: a header row is one short
	 * word and eighty pixels of empty panel, and buttons small enough to sit on that line cost
	 * no width at all.
	 */
	private static final int WIDTH = MARGIN + COLS * SLOT + MARGIN;

	/** Right edge the button rows are laid back from. */
	private static final int BUTTON_RIGHT = WIDTH - MARGIN;

	/**
	 * Square, and small enough to sit on a line of text.
	 *
	 * <p>A row of words was four labels wide and still clipped every one of them; an arrow says
	 * the same thing in a fraction of the room, and the pair of directions is the whole of what
	 * these do. Twelve pixels is a shade taller than the nine a line of text stands in, so a
	 * button reads as belonging to the header beside it rather than floating near it.
	 *
	 * <p>Solid arrows move everything, hollow ones move only what the far side already has. The
	 * two shapes read apart at a glance, which a pair of words the same length never did.
	 */
	private static final int BUTTON_SIZE = 12;

	/** Enough that two glyphs do not read as one control. */
	private static final int BUTTON_GAP = 2;

	/**
	 * GUI atlas sprites, not font characters. Every one of these was a unicode arrow or star
	 * once, and at a size that fits a header row they all render as one-pixel hairlines - fine
	 * in a paragraph, wrong beside vanilla's chunky widget art, which is what the buttons
	 * themselves are drawn from. See generate_gui_icons.py, which draws them.
	 *
	 * <p>Solid moves everything, outline moves only what the far side already has: the pair
	 * reads apart at a glance, which two words the same length never did.
	 */
	private static final String ICON_SORT = "chest-utils:icon_sort";

	/**
	 * Solid means committed, hollow means not - the same reading the four transfer arrows already
	 * ask for, so the pair does not need learning twice.
	 */
	private static final String ICON_HOTBAR_LOCKED = "chest-utils:icon_star";
	private static final String ICON_HOTBAR_UNLOCKED = "chest-utils:icon_star_open";
	private static final String ICON_ALL_IN = "chest-utils:icon_in";
	private static final String ICON_MATCH_IN = "chest-utils:icon_in_match";
	private static final String ICON_ALL_OUT = "chest-utils:icon_out";
	private static final String ICON_MATCH_OUT = "chest-utils:icon_out_match";

	/**
	 * A shut padlock against an open one - drawn, so it can actually look like a padlock. The
	 * public one is shut but hollow, the same hollow the arrows use for "only partly": the
	 * chest is still claimed, the lid just is not.
	 */
	private static final String ICON_CHEST_LOCKED = "chest-utils:icon_lock";
	private static final String ICON_CHEST_UNLOCKED = "chest-utils:icon_unlock";
	private static final String ICON_CHEST_PUBLIC = "chest-utils:icon_public";

	/** A magnifier to open the search, and the cross that closes it. */
	private static final String ICON_SEARCH = "chest-utils:icon_search";
	private static final String ICON_CLOSE = "chest-utils:icon_close";

	/**
	 * What each button is called, shown as its tooltip and read by the narrator when the keyboard
	 * lands on it. Named for the README's table, so the page and the game call a button the same.
	 */
	private static final String NAME_SORT = "Sort the %s";
	private static final String NAME_DUMP = "Dump your pack into the %s";
	private static final String NAME_TOP_UP = "Top up the %s's stacks from your pack";
	private static final String NAME_EMPTY = "Empty the %s into your pack";
	private static final String NAME_TOP_OFF = "Top off your stacks from the %s";
	private static final String NAME_TAKE_ALL = "Take all";
	private static final String NAME_SORT_INVENTORY = "Sort your inventory";
	private static final String NAME_SEARCH = "Search";
	private static final String NAME_CLOSE = "Close the search";

	private static final String SEARCH = "search";
	private static final String SEARCH_BOX = "search_box";
	private static final String SEARCH_CLOSE = "search_close";

	/**
	 * The field is as wide as the fullest row it stands in for - seven buttons and their gaps -
	 * so opening it changes nothing about where the header's right edge is, whichever screen
	 * it is on. Wider would run into a long chest name; narrower would not show a word.
	 */
	private static final int SEARCH_WIDTH = 7 * BUTTON_SIZE + 6 * BUTTON_GAP;

	/**
	 * Lay out a chest of this many rows and hand back where the pack starts.
	 *
	 * <p>Nine columns of slots is 162 pixels of a 176-wide panel, so there is no room beside the
	 * grid for anything to press - but there is a whole header row above each grid carrying one
	 * short word, and the rest of that line is empty panel. The buttons go there, laid back from
	 * the right margin, which is why this screen is exactly the width a chest has always been.
	 */
	private static int layout(ScreenBuilder screen, Component title, int rows) {
		int chestSlots = rows * COLS;
		// 16, not vanilla's 14: the pack label now sits LABEL_GAP above its grid rather than 10,
		// and the two extra pixels are given back here so the label keeps its distance from the
		// chest grid above instead of taking it out of that gap
		int packY = 18 + rows * SLOT + 16;
		int height = packY + 3 * SLOT + 4 + SLOT + 8;

		screen.size(WIDTH, height);
		screen.panel("bg", 0, 0, WIDTH, height, Map.of("border", "beveled"));
		screen.text("title", MARGIN, TITLE_Y, Map.of("text", title.getString(), "color", "#404040"));

		screen.inventoryGrid("chest", MARGIN, 18, rows, COLS, 0);
		screen.text("pack_label", MARGIN, packY - LABEL_GAP, Map.of("text", "Inventory", "color", "#404040"));
		screen.inventoryGrid("pack", MARGIN, packY, 3, COLS, chestSlots);
		screen.inventoryGrid("hotbar", MARGIN, packY + 3 * SLOT + 4, 1, COLS, chestSlots + 27);

		return packY;
	}

	/**
	 * A row of buttons laid back from the right margin, centred on a line of text.
	 *
	 * <p>Right to left in the order given, so the first one named sits furthest out and the row
	 * grows inward towards the header it belongs to. Laid back from the edge rather than forward
	 * from the label because the label is the part whose width nobody controls: a chest somebody
	 * named gets a longer title, and a row anchored to the margin simply meets it later.
	 *
	 * <p>Each button is named as well as drawn: the name is its tooltip, and the narrator reads it
	 * when the keyboard lands on the button, since a picture alone says nothing out loud.
	 *
	 * @param textY the y the header text was drawn at
	 * @param buttons id, icon and name, three to a button
	 */
	private static List<String> buttonRow(ScreenBuilder screen, int textY, String... buttons) {
		return buttonRow(screen, BUTTON_RIGHT, textY, buttons);
	}

	private static List<String> buttonRow(ScreenBuilder screen, int right, int textY, String... buttons) {
		// Twelve pixels against nine of text: half the difference puts one on the other's centre.
		int y = textY - (BUTTON_SIZE - TEXT_HEIGHT) / 2;
		int x = right - BUTTON_SIZE;
		List<String> ids = new ArrayList<>();

		for (int i = 0; i < buttons.length; i += 3) {
			Map<String, String> props = new LinkedHashMap<>();
			props.put(ComponentType.PROP_ICON, buttons[i + 1]);
			props.put(ComponentType.PROP_TOOLTIP, buttons[i + 2]);
			screen.button(buttons[i], x, y, BUTTON_SIZE, BUTTON_SIZE, props);
			ids.add(buttons[i]);
			x -= BUTTON_SIZE + BUTTON_GAP;
		}
		return ids;
	}

	/**
	 * The header row's other face, built hidden in the same place the buttons stand.
	 *
	 * <p>The cross takes the outermost button's spot and the field runs inward from it, so the
	 * two together cover exactly the ground the row did. Hidden rather than absent because a
	 * screen cannot grow a component after it has opened; it can only be shown one it already
	 * has.
	 */
	private static void searchRow(ScreenBuilder screen, int textY) {
		int y = textY - (BUTTON_SIZE - TEXT_HEIGHT) / 2;
		int closeX = BUTTON_RIGHT - BUTTON_SIZE;

		Map<String, String> close = new LinkedHashMap<>();
		close.put(ComponentType.PROP_ICON, ICON_CLOSE);
		close.put(ComponentType.PROP_TOOLTIP, NAME_CLOSE);
		close.put(ComponentType.PROP_VISIBLE, "false");
		screen.button(SEARCH_CLOSE, closeX, y, BUTTON_SIZE, BUTTON_SIZE, close);

		screen.component(new ComponentBuilder(SEARCH_BOX, ComponentType.TEXT_INPUT)
			.bounds(closeX - BUTTON_GAP - SEARCH_WIDTH, y, SEARCH_WIDTH, BUTTON_SIZE)
			.prop(ComponentType.PROP_PLACEHOLDER, "Search")
			.prop(ComponentType.PROP_MAX_LENGTH, "32")
			.prop(ComponentType.PROP_VISIBLE, "false"));
	}

	/**
	 * Show this container with the buttons attached.
	 *
	 * <p>This shape is for containers with no block behind them (loot-ender's copies); a real
	 * chest comes through the overload below and gets the lock button too.
	 *
	 * @param rows how many rows of nine the container holds
	 */
	public static void open(ServerPlayer player, Container container, Component title, int rows) {
		open(player, container, title, rows, null, null);
	}

	/**
	 * Show a block-backed container, with the lock switch beside its name.
	 *
	 * <p>Anybody may see the switch; whether the press does anything is the lock's call, since
	 * a public chest opens for people who have no say over it.
	 */
	public static void open(ServerPlayer player, Container container, Component title, int rows,
			net.minecraft.server.level.ServerLevel level, net.minecraft.core.BlockPos pos) {
		looking.put(player, Storage.chest(container));

		ScreenBuilder screen = new ScreenBuilder(SCREEN_ID).container(rows * COLS, true);
		int packY = layout(screen, title, rows);

		// Beside the chest's own name: what can be done to the chest. Both directions of both
		// moves - all of it, or only what the far side already has - so the row reads as two
		// pairs rather than three things and an odd one out. The lock sits innermost, against
		// the name, because it is about the chest itself rather than what is in it.
		// Search sits outermost: it is the one press that takes the whole row with it, and
		// the cross that brings the row back appears in exactly its place.
		if (level != null && pos != null) targets.put(player, new ChestTarget(level, pos, screen.screenId(), "chest"));
		else targets.remove(player);
		List<String> row = wholeRow(screen, TITLE_Y, "chest", level, pos);
		patternButton(screen, level, pos);
		searchRow(screen, TITLE_Y);
		searches.put(player, new Search(screen.screenId(), row));

		// Beside "Inventory": the one thing that acts on the pack.
		buttonRow(screen, packY - LABEL_GAP, "sort_inv", ICON_SORT, NAME_SORT_INVENTORY);

		PandoricalApi.screens().openContainer(player, screen.build(), container, Set.of());
	}

	/** The whole header row, with the lock where one can be. */
	private static List<String> wholeRow(ScreenBuilder screen, int textY, String noun,
			net.minecraft.server.level.ServerLevel level, net.minecraft.core.BlockPos pos) {
		List<String> buttons = new ArrayList<>(List.of(
			SEARCH, ICON_SEARCH, NAME_SEARCH,
			"top_off", ICON_MATCH_OUT, NAME_TOP_OFF.formatted(noun),
			"empty", ICON_ALL_OUT, NAME_EMPTY.formatted(noun),
			"topup", ICON_MATCH_IN, NAME_TOP_UP.formatted(noun),
			"dump", ICON_ALL_IN, NAME_DUMP.formatted(noun),
			"sort", ICON_SORT, NAME_SORT.formatted(noun)));
		if (level != null && pos != null) {
			ChestLocks.Lock lock = ChestLocks.get(level).lockAt(pos);
			if (lock != null || !ChestLocks.lockingRefused(level, pos)) buttons.addAll(List.of("lock", lockIcon(lock), lockName(lock)));
		}
		return buttonRow(screen, textY, buttons.toArray(String[]::new));
	}

	/**
	 * The buttons on another mod's screen, which it draws and opens itself. The screen is a chest's
	 * width, and its type has been through {@link #actions}.
	 *
	 * @param pos the block it is opened on, which the lock switch locks
	 * @param textY the y of the title they sit beside
	 * @param packTextY the y of the inventory's title, for the button that sorts the pack
	 */
	public static void attach(ServerPlayer player, ScreenBuilder screen, Storage storage,
			net.minecraft.server.level.ServerLevel level, net.minecraft.core.BlockPos pos, int textY, int packTextY) {
		looking.put(player, storage);
		targets.put(player, new ChestTarget(level, pos, screen.screenId(), storage.noun()));
		List<String> row = wholeRow(screen, textY, storage.noun(), level, pos);
		searchRow(screen, textY);
		searches.put(player, new Search(screen.screenId(), row));
		buttonRow(screen, packTextY, "sort_inv", ICON_SORT, NAME_SORT_INVENTORY);
	}

	/** Only sort and top up, ending at {@code right}: for storage shown small beside something else. */
	public static void attachSmall(ServerPlayer player, ScreenBuilder screen, Storage storage, int right, int textY) {
		closed(player);
		looking.put(player, storage);
		buttonRow(screen, right, textY,
			"topup", ICON_MATCH_IN, NAME_TOP_UP.formatted(storage.noun()),
			"sort", ICON_SORT, NAME_SORT.formatted(storage.noun()));
	}

	/**
	 * Throw the chest's lock one notch round - unlocked, locked, public, unlocked - and repaint
	 * the switch so the screen says what just happened.
	 */
	private static void toggleChestLock(ServerPlayer player) {
		ChestTarget target = targets.get(player);
		if (target == null) return;

		var state = target.level().getBlockState(target.pos());
		var locks = ChestLocks.get(target.level());

		// The screen having opened proves nothing about the lock: a public chest opens for
		// everyone, and somebody else may have locked the chest since. The lock is asked fresh.
		if (locks.refuses(player, state, target.pos(), ChestLocks.Use.LOCK)) {
			player.sendOverlayMessage(Component.literal(
				"Locked by " + locks.lockedBy(state, target.pos())));
			return;
		}

		var was = locks.lockAt(target.pos());
		if (was == null && ChestLocks.lockingRefused(target.level(), target.pos())) {
			player.sendOverlayMessage(Component.literal("Nothing can be locked here"));
			return;
		}
		String said;
		if (was == null) {
			locks.lock(player, state, target.pos());
			said = "Locked: only you and ops can open or break this " + target.noun();
		} else if (!was.isPublic()) {
			locks.publish(state, target.pos(), true);
			said = "Public: anyone can use this " + target.noun() + ", only you and ops can break or change it";
		} else {
			locks.unlock(state, target.pos());
			said = "Unlocked: anyone can use this " + target.noun() + " again";
		}

		PandoricalApi.screens().update(player, target.screenId(), java.util.List.of(
			new justfatlard.pandorical.api.ComponentUpdateBuilder("lock")
				.prop(ComponentType.PROP_ICON, lockIcon(locks.lockAt(target.pos())))
				.prop(ComponentType.PROP_TOOLTIP, lockName(locks.lockAt(target.pos())))
				.build()));
		player.sendOverlayMessage(Component.literal(said));
	}

	/** Turn the chest's pattern one notch round: by the date, Christmas, normal. */
	private static void turnPattern(ServerPlayer player) {
		ChestTarget target = targets.get(player);
		if (target == null) return;

		var state = target.level().getBlockState(target.pos());
		if (!(state.getBlock() instanceof ChestBlock)) return;
		ChestLocks locks = ChestLocks.get(target.level());
		if (locks.refuses(player, state, target.pos(), ChestLocks.Use.ALTER)) {
			player.sendOverlayMessage(Component.literal("Locked by " + locks.lockedBy(state, target.pos())));
			return;
		}

		DyedChests chests = DyedChests.get(target.level());
		Pattern now = chests.patternAt(target.pos()).next();
		chests.pattern(target.level(), state, target.pos(), now);
		PandoricalApi.screens().update(player, target.screenId(), List.of(
			new ComponentUpdateBuilder("pattern")
				.prop(ComponentType.PROP_ICON, patternIcon(now))
				.prop(ComponentType.PROP_TOOLTIP, patternName(now))
				.build()));
	}

	/** The pattern switch, for a chest that stands somewhere; a minecart's or a barrel's has none. */
	private static void patternButton(ScreenBuilder screen, net.minecraft.server.level.ServerLevel level,
			net.minecraft.core.BlockPos pos) {
		if (level == null || pos == null || !(level.getBlockState(pos).getBlock() instanceof ChestBlock)) return;

		// Off the panel's edge, as the hotbar's star is: the row is full beside "Large Chest".
		Pattern pattern = DyedChests.get(level).patternAt(pos);
		screen.button("pattern", WIDTH + BUTTON_GAP, TITLE_Y - (BUTTON_SIZE - TEXT_HEIGHT) / 2,
			BUTTON_SIZE, BUTTON_SIZE, Map.of(
				ComponentType.PROP_ICON, patternIcon(pattern),
				ComponentType.PROP_TOOLTIP, patternName(pattern)));
	}

	private static String patternIcon(Pattern pattern) {
		return "chest-utils:icon_pattern_" + pattern.getSerializedName();
	}

	private static String patternName(Pattern pattern) {
		return switch (pattern) {
			case AUTO -> "Automatic pattern: press for Christmas";
			case CHRISTMAS -> "Christmas pattern: press for normal";
			case NORMAL -> "Normal pattern: press for automatic";
		};
	}

	private static String lockIcon(ChestLocks.Lock lock) {
		if (lock == null) return ICON_CHEST_UNLOCKED;
		return lock.isPublic() ? ICON_CHEST_PUBLIC : ICON_CHEST_LOCKED;
	}

	/** What the switch is now, then what a press makes it, as the padlock only shows the first. */
	private static String lockName(ChestLocks.Lock lock) {
		if (lock == null) return "Unlocked: press to lock";
		return lock.isPublic() ? "Public: press to unlock" : "Locked: press to make public";
	}

	/**
	 * The same chest, for something nobody can put anything into.
	 *
	 * <p>Public and taking a plain {@link Container} so loot-ender can hand over a player's own
	 * copy and get the buttons without either mod knowing how the other builds a screen.
	 */
	public static void openTakeOnly(ServerPlayer player, Container container, Component title,
			int rows) {
		openTakeOnly(player, container, title, rows, null, null);
	}

	/** The same, for a copy whose chest stands at {@code pos}, which gets the pattern button too. */
	public static void openTakeOnly(ServerPlayer player, Container container, Component title,
			int rows, net.minecraft.server.level.ServerLevel level, net.minecraft.core.BlockPos pos) {
		looking.put(player, Storage.chest(container));

		ScreenBuilder screen = new ScreenBuilder(SCREEN_TAKE_ONLY).container(rows * COLS, true);
		int packY = layout(screen, title, rows);

		List<String> row = buttonRow(screen, TITLE_Y,
			SEARCH, ICON_SEARCH, NAME_SEARCH,
			"top_off", ICON_MATCH_OUT, NAME_TOP_OFF.formatted("chest"),
			"take_all", ICON_ALL_OUT, NAME_TAKE_ALL);
		if (level != null && pos != null) targets.put(player, new ChestTarget(level, pos, screen.screenId(), "chest"));
		else targets.remove(player);
		patternButton(screen, level, pos);
		searchRow(screen, TITLE_Y);
		searches.put(player, new Search(screen.screenId(), row));

		buttonRow(screen, packY - LABEL_GAP, "sort_inv", ICON_SORT, NAME_SORT_INVENTORY);

		PandoricalApi.screens().openContainer(player, screen.build(), container, Set.of());
	}

}
