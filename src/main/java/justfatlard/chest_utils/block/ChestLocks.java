package justfatlard.chest_utils.block;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.BiFunction;
import java.util.function.BiPredicate;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.UUIDUtil;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.datafix.DataFixTypes;
import net.minecraft.world.Container;
import net.minecraft.world.level.block.ChestBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.ChestType;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.level.saveddata.SavedDataType;
import org.jspecify.annotations.Nullable;

/**
 * Which chests are locked, and by whom.
 *
 * <p>A locked chest can only be opened or broken by the player who locked it, or an op. That is
 * the whole rule: no keys to carry, no lock item to craft, nothing for anybody else to configure.
 * Locking is a claim, not a mechanism, which is the right size for a server where the threat model
 * is housemates borrowing diamonds.
 *
 * <p>A lock can also be made public: the lid is anybody's, but the chest itself is still the
 * owner's - nobody else breaks it, paints it or changes the lock. That is the community chest at
 * spawn, which everyone should be able to use and nobody should be able to walk off with.
 *
 * <p>Kept as saved data against the level rather than in the block entity, for the same reason
 * {@link DyedChests} is: the block entity belongs to vanilla, and a chest that stopped being a
 * vanilla chest would give up doubling, hoppers and every other mod's understanding of it to
 * store one name.
 *
 * <p><b>A double chest locks as a whole.</b> Every operation here expands to both halves through
 * {@link #together}, because half a locked double chest is a door with one hinge protected:
 * breaking the free half spills that half's contents, and a chest placed against a locked single
 * would open the pair through the new half.
 *
 * <p>The owner's name is stored beside the id purely so the refusal can say who to ask, without a
 * lookup that would go blank the moment the owner is offline.
 *
 * <p>Hoppers still work a locked chest, since automation is the owner's own plumbing, so what is
 * guarded is the laying of it: nobody the lock keeps out sets a hopper against the chest or joins
 * a chest of their own onto it ({@link #keepsOut}), and a hopper minecart, which anybody can roll
 * underneath, takes nothing ({@link #shutToCarts}). An explosion leaves a locked chest standing.
 */
public final class ChestLocks extends SavedData {
	private static final String STORAGE_KEY = "chest-utils:locks";


	/** Somebody the owner has let in, with the name to show when listing them. */
	public record Share(UUID id, String name) {
		static final Codec<Share> CODEC = RecordCodecBuilder.create(instance -> instance.group(
			UUIDUtil.CODEC.fieldOf("id").forGetter(Share::id),
			Codec.STRING.fieldOf("name").forGetter(Share::name)
		).apply(instance, Share::new));
	}

	/** What somebody wants with a locked chest, in the order the lock lets go of them. */
	public enum Use {
		/** Open the lid. Anybody's on a public chest; the owner's and their guests' otherwise. */
		OPEN,
		/** Break it or paint it. The owner's and their guests', however public the lid is. */
		ALTER,
		/** Lock it, unlock it, make it public. The owner's alone. */
		LOCK
	}

	public record Lock(UUID owner, String ownerName, List<Share> shared, boolean isPublic) {
		static final Codec<Lock> CODEC = RecordCodecBuilder.create(instance -> instance.group(
			UUIDUtil.CODEC.fieldOf("owner").forGetter(Lock::owner),
			Codec.STRING.fieldOf("owner_name").forGetter(Lock::ownerName),
			// Optional with an empty default, so every lock saved before sharing existed still
			// loads - a chest locked yesterday must not become unreadable for gaining a feature
			Share.CODEC.listOf().optionalFieldOf("shared", List.of()).forGetter(Lock::shared),
			Codec.BOOL.optionalFieldOf("public", false).forGetter(Lock::isPublic)
		).apply(instance, Lock::new));

		/** Whether this player may open and break the chest: the owner, or somebody let in. */
		public boolean allows(UUID player) {
			if (this.owner.equals(player)) return true;
			for (Share share : this.shared) {
				if (share.id().equals(player)) return true;
			}
			return false;
		}

		public boolean permits(UUID player, Use use) {
			return switch (use) {
				case OPEN -> this.isPublic || allows(player);
				case ALTER -> allows(player);
				case LOCK -> this.owner.equals(player);
			};
		}

		Lock with(Share share) {
			List<Share> next = new ArrayList<>(this.shared);
			next.removeIf(existing -> existing.id().equals(share.id()));
			next.add(share);
			return new Lock(this.owner, this.ownerName, List.copyOf(next), this.isPublic);
		}

		Lock without(UUID player) {
			List<Share> next = new ArrayList<>(this.shared);
			next.removeIf(existing -> existing.id().equals(player));
			return new Lock(this.owner, this.ownerName, List.copyOf(next), this.isPublic);
		}

		Lock published(boolean isPublic) {
			return new Lock(this.owner, this.ownerName, this.shared, isPublic);
		}
	}

	private record Entry(long pos, Lock lock) {
		static final Codec<Entry> CODEC = RecordCodecBuilder.create(instance -> instance.group(
			Codec.LONG.fieldOf("pos").forGetter(Entry::pos),
			Lock.CODEC.fieldOf("lock").forGetter(Entry::lock)
		).apply(instance, Entry::new));
	}

	public static final Codec<ChestLocks> CODEC = Entry.CODEC.listOf()
		.xmap(ChestLocks::fromEntries, ChestLocks::toEntries);

	private static final SavedDataType<ChestLocks> TYPE = new SavedDataType<>(
		Identifier.parse(STORAGE_KEY), ChestLocks::new, CODEC, DataFixTypes.LEVEL);

	private final Map<Long, Lock> locks = new HashMap<>();

	private ServerLevel level;

	public static ChestLocks get(ServerLevel level) {
		ChestLocks locks = level.getDataStorage().computeIfAbsent(TYPE);
		locks.level = level;
		return locks;
	}

	private static final List<BiFunction<ServerLevel, BlockPos, List<BlockPos>>> JOINED = new CopyOnWriteArrayList<>();

	/**
	 * For another mod whose blocks open as one container: {@code blocks} gives every block of the one
	 * at a place, itself included, or an empty list for a block that is none of its own. They lock,
	 * share and unlock together, as a double chest does.
	 */
	public static void joined(BiFunction<ServerLevel, BlockPos, List<BlockPos>> blocks) {
		JOINED.add(blocks);
	}

	/** Every block that locks with this one: a double chest's halves, or what {@link #joined} says. */
	public List<BlockPos> together(BlockState state, BlockPos pos) {
		for (BiFunction<ServerLevel, BlockPos, List<BlockPos>> joined : JOINED) {
			List<BlockPos> blocks = joined.apply(this.level, pos);
			if (!blocks.isEmpty()) return blocks;
		}
		return halvesOf(state, pos);
	}

	/** Places another mod has said no chest is locked: an arena where taking from a chest is the game. */
	private static final List<BiPredicate<ServerLevel, BlockPos>> NO_LOCKING = new CopyOnWriteArrayList<>();

	/**
	 * For another mod, by reflection if it likes: a chest where {@code where} says so gets no lock
	 * switch, and a lock already on it stays until its owner takes it off.
	 */
	public static void refuseLocking(BiPredicate<ServerLevel, BlockPos> where) {
		NO_LOCKING.add(where);
	}

	public static boolean lockingRefused(ServerLevel level, BlockPos pos) {
		for (BiPredicate<ServerLevel, BlockPos> where : NO_LOCKING) {
			if (where.test(level, pos)) return true;
		}
		return false;
	}

	/** Both halves of a double chest, or just the one block for anything else. */
	public static List<BlockPos> halvesOf(BlockState state, BlockPos pos) {
		if (state.getBlock() instanceof ChestBlock
				&& state.getValue(ChestBlock.TYPE) != ChestType.SINGLE) {
			Direction toPartner = ChestBlock.getConnectedDirection(state);
			return List.of(pos, pos.relative(toPartner));
		}
		return List.of(pos);
	}

	/** The lock on this block, or on any it is joined to: a box set down against a locked one is under its lock. */
	public Lock lockAt(BlockPos pos) {
		Lock lock = this.locks.get(pos.asLong());
		if (lock != null || JOINED.isEmpty()) return lock;
		for (BlockPos block : together(this.level.getBlockState(pos), pos)) {
			lock = this.locks.get(block.asLong());
			if (lock != null) return lock;
		}
		return null;
	}

	/** Whether any half is locked against this player opening it. */
	public boolean refuses(ServerPlayer player, BlockState state, BlockPos pos) {
		return refuses(player, state, pos, Use.OPEN);
	}

	/** Whether any half is locked against this player doing this with it. */
	public boolean refuses(ServerPlayer player, BlockState state, BlockPos pos, Use use) {
		// Gamemaster is the level "somebody else's lock is not your problem" starts at,
		// same bar the suite's admin commands use
		if (player.permissions().hasPermission(
				net.minecraft.server.permissions.Permissions.COMMANDS_GAMEMASTER)) return false;
		for (BlockPos half : together(state, pos)) {
			Lock lock = this.locks.get(half.asLong());
			if (lock != null && !lock.permits(player.getUUID(), use)) return true;
		}
		return false;
	}

	/** Whether this player is refused, and if so tells them whose lock it is, with a knock. */
	public static boolean turnsAway(ServerPlayer player, ServerLevel level, BlockState state, BlockPos pos, Use use) {
		ChestLocks locks = get(level);
		if (!locks.refuses(player, state, pos, use)) return false;
		player.sendOverlayMessage(Component.literal("Locked by " + locks.lockedBy(state, pos)));
		level.playSound(null, pos, SoundEvents.CHEST_LOCKED, SoundSource.BLOCKS, 1.0F, 1.0F);
		return true;
	}

	/** A block has joined these: it takes their lock, so it still holds if the ones that had it go. */
	public void spread(BlockState state, BlockPos pos) {
		Lock lock = lockAt(pos);
		if (lock == null) return;
		for (BlockPos block : together(state, pos)) this.locks.putIfAbsent(block.asLong(), lock);
		this.setDirty();
	}

	/** Whether a blast leaves this block alone: a chest with a lock on it, public or not. */
	public static boolean outlastsBlasts(ServerLevel level, BlockPos pos) {
		ChestLocks locks = get(level);
		return !locks.locks.isEmpty() && level.getBlockEntity(pos) instanceof Container && locks.isLocked(level.getBlockState(pos), pos);
	}

	private boolean isLocked(BlockState state, BlockPos pos) {
		return together(state, pos).stream().anyMatch(half -> lockAt(half) != null);
	}

	/** Whether the chest here is locked and its lid not public, which a hopper minecart cannot show it may open. */
	public static boolean shutToCarts(ServerLevel level, BlockPos pos) {
		ChestLocks locks = get(level);
		return !locks.locks.isEmpty() && level.getBlockEntity(pos) instanceof Container
			&& locks.together(level.getBlockState(pos), pos).stream().map(locks::lockAt).anyMatch(lock -> lock != null && !lock.isPublic());
	}

	/**
	 * The locked chest that keeps this player from putting this block here, or null: one a hopper
	 * would draw from, or one a chest would become the other half of.
	 */
	public @Nullable BlockPos keepsOut(ServerPlayer player, ServerLevel level, BlockPos pos, BlockState placed) {
		if (this.locks.isEmpty()) return null;
		if (BuiltInRegistries.BLOCK.getKey(placed.getBlock()).getPath().contains("hopper")) {
			for (BlockPos chest : new BlockPos[] {pos.above(), pos.below()}) {
				if (level.getBlockEntity(chest) instanceof Container && refuses(player, level.getBlockState(chest), chest)) return chest;
			}
		}
		if (placed.getBlock() instanceof ChestBlock && placed.getValue(ChestBlock.TYPE) != ChestType.SINGLE) {
			BlockPos other = pos.relative(ChestBlock.getConnectedDirection(placed));
			if (refuses(player, level.getBlockState(other), other, Use.ALTER)) return other;
		}
		return null;
	}

	/** The name on whichever half is locked, for telling the refused player who to ask. */
	public String lockedBy(BlockState state, BlockPos pos) {
		for (BlockPos half : together(state, pos)) {
			Lock lock = this.locks.get(half.asLong());
			if (lock != null) return lock.ownerName();
		}
		return null;
	}

	public void lock(ServerPlayer owner, BlockState state, BlockPos pos) {
		Lock lock = new Lock(owner.getUUID(), owner.getName().getString(), List.of(), false);
		for (BlockPos half : together(state, pos)) {
			this.locks.put(half.asLong(), lock);
		}
		this.setDirty();
	}

	/**
	 * Open the lid to everyone, or shut it to the owner and their guests again. The lock, its
	 * owner and its guests stay as they were: this is about the lid, not the claim.
	 *
	 * @return false when there is no lock here to change
	 */
	public boolean publish(BlockState state, BlockPos pos, boolean isPublic) {
		return edit(state, pos, lock -> lock.published(isPublic));
	}

	public void unlock(BlockState state, BlockPos pos) {
		boolean removed = false;
		for (BlockPos half : together(state, pos)) {
			removed |= this.locks.remove(half.asLong()) != null;
		}
		if (removed) this.setDirty();
	}

	/**
	 * Let somebody else in, or shut them out again. Applied to every half, like the lock itself.
	 *
	 * @return false when there is no lock here to share
	 */
	public boolean share(BlockState state, BlockPos pos, ServerPlayer guest) {
		return edit(state, pos, lock -> lock.with(new Share(guest.getUUID(), guest.getName().getString())));
	}

	public boolean unshare(BlockState state, BlockPos pos, UUID guest) {
		return edit(state, pos, lock -> lock.without(guest));
	}

	private boolean edit(BlockState state, BlockPos pos, java.util.function.UnaryOperator<Lock> change) {
		boolean edited = false;
		for (BlockPos half : together(state, pos)) {
			Lock lock = this.locks.get(half.asLong());
			if (lock == null) continue;
			this.locks.put(half.asLong(), change.apply(lock));
			edited = true;
		}
		if (edited) this.setDirty();
		return edited;
	}

	/**
	 * For a mod that carries a chest somewhere else - a ship setting sail - the lock on this one
	 * block, taken off it and handed over as data to be put back with {@link #restore} wherever the
	 * chest ends up. Null for a block with no lock. A double chest is two calls, one a half, the
	 * same as everything else here.
	 */
	public net.minecraft.nbt.@org.jspecify.annotations.Nullable Tag strip(BlockPos pos) {
		Lock lock = this.locks.get(pos.asLong());
		if (lock == null) return null;
		// Written down before it comes off, so a lock that will not encode stays where it was.
		net.minecraft.nbt.Tag carried = Lock.CODEC.encodeStart(net.minecraft.nbt.NbtOps.INSTANCE, lock)
			.resultOrPartial(problem -> justfatlard.chest_utils.Main.LOGGER.warn("Lock at {} kept in place: {}", pos, problem))
			.orElse(null);
		if (carried == null) return null;
		this.locks.remove(pos.asLong());
		this.setDirty();
		return carried;
	}

	/** The lock from {@link #strip}, back on a block: wherever the chest it came off now stands. */
	public void restore(BlockPos pos, net.minecraft.nbt.Tag carried) {
		Lock.CODEC.parse(net.minecraft.nbt.NbtOps.INSTANCE, carried)
			.resultOrPartial(problem -> justfatlard.chest_utils.Main.LOGGER.warn("Carried lock for {} dropped: {}", pos, problem))
			.ifPresent(lock -> {
				this.locks.put(pos.asLong(), lock);
				this.setDirty();
			});
	}

	/** Every locked block this player owns, half by half; a double chest is two of them. */
	public Map<BlockPos, Lock> ownedBy(UUID owner) {
		Map<BlockPos, Lock> out = new java.util.TreeMap<>();
		this.locks.forEach((pos, lock) -> {
			if (lock.owner().equals(owner)) out.put(BlockPos.of(pos), lock);
		});
		return out;
	}

	/** Forget one block's lock, for when that block stops existing. */
	public void forget(BlockPos pos) {
		if (this.locks.remove(pos.asLong()) != null) this.setDirty();
	}

	private static ChestLocks fromEntries(List<Entry> entries) {
		ChestLocks locks = new ChestLocks();
		for (Entry entry : entries) {
			locks.locks.put(entry.pos(), entry.lock());
		}
		return locks;
	}

	private List<Entry> toEntries() {
		List<Entry> entries = new ArrayList<>(this.locks.size());
		this.locks.forEach((pos, lock) -> entries.add(new Entry(pos, lock)));
		return entries;
	}
}
