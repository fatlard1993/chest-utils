package justfatlard.chest_utils.block;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.BiConsumer;
import java.util.function.BiPredicate;
import justfatlard.pandorical.api.PandoricalApi;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.SpecialDates;
import net.minecraft.util.StringRepresentable;
import net.minecraft.util.datafix.DataFixTypes;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.ChestBlock;
import net.minecraft.world.level.block.CopperChestBlock;
import net.minecraft.world.level.block.TrappedChestBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.level.saveddata.SavedDataType;

/**
 * Which chests and barrels have been painted, which chests given a pattern, and what the client
 * should draw them as.
 *
 * <p>A dyed chest is an ordinary chest that has been told to draw itself differently: no new
 * block, no new item, nothing to break into or lose in a hopper. It keeps its contents through
 * being recoloured, it doubles up with an undyed chest beside it, and every other mod that knows
 * what a chest is still recognises it. The whole difference is a texture, which is exactly what
 * Pandorical's chest overlays are for.
 *
 * <p>Kept as saved data against the level rather than in the block entity, because the block
 * entity belongs to vanilla and a chest that stopped being a vanilla chest would give up all of
 * the above to store one word.
 */
public final class DyedChests extends SavedData {
	private static final String STORAGE_KEY = "chest-utils:dyed";

	/** Which look a chest keeps: the one the date gives it, or one of the two for good. */
	public enum Pattern implements StringRepresentable {
		AUTO, CHRISTMAS, NORMAL;

		static final Codec<Pattern> CODEC = StringRepresentable.fromEnum(Pattern::values);

		public Pattern next() {
			return values()[(ordinal() + 1) % values().length];
		}

		@Override
		public String getSerializedName() {
			return name().toLowerCase(Locale.ROOT);
		}
	}

	/**
	 * A chest's paint, if any, and its pattern. {@code bare} is the vanilla texture it wears
	 * unpainted and unwrapped, and {@code barrel} whether it is one; both kept because restating
	 * must not load a chunk to ask the block.
	 */
	private record Look(Optional<String> colour, Pattern pattern, Optional<Identifier> bare, boolean barrel) {
		static final Look VANILLA = new Look(Optional.empty(), Pattern.AUTO, Optional.empty(), false);

		/** What to draw over the chest, or null to leave it to the client. */
		Identifier texture() {
			// Vanilla has no wrapping for a barrel, so it is the one colour all year.
			if (this.barrel) return this.colour.map(DyedChests::barrel).orElse(null);
			boolean wrapped = this.pattern == Pattern.CHRISTMAS || this.pattern == Pattern.AUTO && christmas;
			if (this.colour.isPresent()) return DyedChests.texture(this.colour.get(), wrapped);
			return switch (this.pattern) {
				case AUTO -> null;
				case CHRISTMAS -> WRAPPED;
				case NORMAL -> this.bare.orElse(null);
			};
		}
	}

	private record Entry(long pos, Look look) {
		static final Codec<Entry> CODEC = RecordCodecBuilder.create(instance -> instance.group(
			Codec.LONG.fieldOf("pos").forGetter(Entry::pos),
			Codec.STRING.optionalFieldOf("colour").forGetter(entry -> entry.look().colour()),
			Pattern.CODEC.optionalFieldOf("pattern", Pattern.AUTO).forGetter(entry -> entry.look().pattern()),
			Identifier.CODEC.optionalFieldOf("bare").forGetter(entry -> entry.look().bare()),
			Codec.BOOL.optionalFieldOf("barrel", false).forGetter(entry -> entry.look().barrel())
		).apply(instance, (pos, colour, pattern, bare, barrel) -> new Entry(pos, new Look(colour, pattern, bare, barrel))));
	}

	private static final Identifier WRAPPED = Identifier.withDefaultNamespace("entity/chest/christmas");
	private static final Identifier PLAIN = Identifier.withDefaultNamespace("entity/chest/normal");
	private static final Identifier TRAPPED = Identifier.withDefaultNamespace("entity/chest/trapped");

	/** Every texture this mod draws with. */
	private static final Set<Identifier> TEXTURES = new LinkedHashSet<>(List.of(WRAPPED, PLAIN, TRAPPED));

	static {
		for (DyeColor dye : DyeColor.values()) {
			TEXTURES.add(texture(dye.getName(), false));
			TEXTURES.add(texture(dye.getName(), true));
			TEXTURES.add(barrel(dye.getName()));
		}
	}

	public static final Codec<DyedChests> CODEC = Entry.CODEC.listOf()
		.xmap(DyedChests::fromEntries, DyedChests::toEntries);

	private static final SavedDataType<DyedChests> TYPE = new SavedDataType<>(
		Identifier.parse(STORAGE_KEY), DyedChests::new, CODEC, DataFixTypes.LEVEL);

	private static boolean christmas;

	private static BiPredicate<ServerLevel, BlockPos> drawnElsewhere = (level, pos) -> false;
	private static BiConsumer<ServerLevel, BlockPos> redraw = (level, pos) -> {};

	/**
	 * Leave some chests' drawing to another mod, which reads {@link #colourAt} and
	 * {@link #patternAt} and works them into marks of its own. A client draws one texture to a
	 * chest, so two mods marking the same one would each wipe out the other's.
	 *
	 * @param drawn whether that mod draws the chest here; asked of unloaded chests too
	 * @param changed told when such a chest's paint or pattern has changed
	 */
	public static void leaveTo(BiPredicate<ServerLevel, BlockPos> drawn, BiConsumer<ServerLevel, BlockPos> changed) {
		drawnElsewhere = drawn;
		redraw = changed;
	}

	private final Map<Long, Look> looks = new HashMap<>();

	public static DyedChests get(ServerLevel level) {
		return level.getDataStorage().computeIfAbsent(TYPE);
	}

	/** The sprite id for a colour, in the form the chest atlas names its own. */
	private static Identifier texture(String colour, boolean wrapped) {
		return Identifier.fromNamespaceAndPath("chest-utils",
			"entity/chest/" + colour + (wrapped ? "_christmas" : ""));
	}

	/** The folder of textures a painted barrel wears in place of its own. */
	private static Identifier barrel(String colour) {
		return Identifier.fromNamespaceAndPath("chest-utils", "block/barrel/" + colour);
	}

	/** Whether a dye paints this block. Another mod's barrel has textures of its own, which there is no paint for. */
	public static boolean takesPaint(BlockState state) {
		return state.getBlock() instanceof ChestBlock || state.is(Blocks.BARREL);
	}

	/** Wrap or unwrap every painted chest left to the date, on the days vanilla does its own. */
	public static void keepSeason(MinecraftServer server) {
		boolean today = SpecialDates.isExtendedChristmas();
		if (today != christmas) dress(server, today);
	}

	public static void dress(MinecraftServer server, boolean forChristmas) {
		christmas = forChristmas;
		for (ServerPlayer player : server.getPlayerList().getPlayers()) {
			get(player.level()).restate(player);
		}
	}

	private Look lookAt(BlockPos pos) {
		return this.looks.getOrDefault(pos.asLong(), Look.VANILLA);
	}

	public String colourAt(BlockPos pos) {
		return lookAt(pos).colour().orElse(null);
	}

	public Pattern patternAt(BlockPos pos) {
		return lookAt(pos).pattern();
	}

	public void paint(ServerLevel level, BlockPos pos, String colour) {
		Look was = lookAt(pos);
		wear(level, pos, new Look(Optional.of(colour), was.pattern(), was.bare(), level.getBlockState(pos).is(Blocks.BARREL)));
	}

	/** Set the whole chest's pattern, both halves of a double. */
	public void pattern(ServerLevel level, BlockState state, BlockPos pos, Pattern pattern) {
		// Copper has no wrapping of vanilla's to be kept from, so its own look needs nothing drawn.
		Optional<Identifier> bare = state.getBlock() instanceof CopperChestBlock ? Optional.empty()
			: Optional.of(state.getBlock() instanceof TrappedChestBlock ? TRAPPED : PLAIN);
		for (BlockPos half : ChestLocks.halvesOf(state, pos)) {
			wear(level, half, new Look(lookAt(half).colour(), pattern, bare, false));
		}
	}

	/** A barrel is never another mod's to draw: what a mod marks a chest with is a chest's texture. */
	private static boolean leftToAnother(ServerLevel level, BlockPos pos, Look look) {
		return !look.barrel() && drawnElsewhere.test(level, pos);
	}

	/** Change one block's look, and show everybody who is near enough to see it. */
	private void wear(ServerLevel level, BlockPos pos, Look look) {
		if (look.colour().isEmpty() && look.pattern() == Pattern.AUTO) this.looks.remove(pos.asLong());
		else this.looks.put(pos.asLong(), look);
		this.setDirty();

		if (leftToAnother(level, pos, look)) {
			redraw.accept(level, pos);
			return;
		}
		Identifier texture = look.texture();
		for (ServerPlayer player : level.players()) {
			if (texture == null) PandoricalApi.chestOverlays().remove(player, List.of(pos));
			else PandoricalApi.chestOverlays().add(player, texture, List.of(pos));
		}
	}

	/**
	 * Forget a chest's paint and pattern, and say what colour it was, or null if unpainted.
	 *
	 * <p>Returns the colour so the caller can decide what it owes: breaking one hands the dye
	 * back, because a painted chest is a placed thing and never an item. There is no dyed chest
	 * to carry, no sixteen variants filling a creative tab, and no way to end up holding one the
	 * server has no block for - break it and you get a chest and your dye, which is exactly what
	 * you put in.
	 */
	public String strip(ServerLevel level, BlockPos pos) {
		Look was = this.looks.remove(pos.asLong());
		if (was == null) return null;
		this.setDirty();

		for (ServerPlayer player : level.players()) {
			PandoricalApi.chestOverlays().remove(player, List.of(pos));
		}
		return was.colour().orElse(null);
	}

	/**
	 * State every chest in full, for a client that remembers nothing or remembers it wrong.
	 *
	 * <p>One call per texture, the empty ones too: a client keeps this world's marks while its
	 * player is in another, and only an empty replacement clears one that has since gone.
	 */
	public void restate(ServerPlayer player) {
		Map<Identifier, List<BlockPos>> byTexture = new LinkedHashMap<>();
		for (Identifier texture : TEXTURES) byTexture.put(texture, new ArrayList<>());
		this.looks.forEach((packed, look) -> {
			Identifier texture = look.texture();
			BlockPos pos = BlockPos.of(packed);
			if (texture != null && !leftToAnother(player.level(), pos, look)) {
				byTexture.computeIfAbsent(texture, key -> new ArrayList<>()).add(pos);
			}
		});

		byTexture.forEach((texture, positions) ->
			PandoricalApi.chestOverlays().replace(player, texture, positions));
	}

	private static DyedChests fromEntries(List<Entry> entries) {
		DyedChests data = new DyedChests();
		for (Entry entry : entries) data.looks.put(entry.pos(), entry.look());
		return data;
	}

	private static List<Entry> toEntries(DyedChests data) {
		List<Entry> entries = new ArrayList<>(data.looks.size());
		data.looks.forEach((pos, look) -> entries.add(new Entry(pos, look)));
		return entries;
	}
}
