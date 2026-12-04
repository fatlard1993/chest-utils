package justfatlard.chest_utils.block;

import java.util.UUID;
import justfatlard.pandorical.api.PandoricalApi;
import justfatlard.pandorical.api.WorkRightsApi;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import org.jspecify.annotations.Nullable;

/**
 * Chest locks hold against workers (a copper golem, an NPC) as against their owner, asked by the
 * owner's id since the owner may be offline while it works. A worker nobody owns opens only a public
 * lock and breaks no locked chest.
 */
public final class WorkerLocks {
	private WorkerLocks() {}

	public static void register() {
		PandoricalApi.workRights().register(new WorkRightsApi.Rights() {
			@Override
			public boolean refusesOpening(ServerLevel level, @Nullable UUID owner, BlockPos pos, BlockState state, @Nullable BlockEntity blockEntity) {
				return refuses(level, owner, pos, state, ChestLocks.Use.OPEN);
			}

			@Override
			public boolean refusesBreaking(ServerLevel level, @Nullable UUID owner, BlockPos pos, BlockState state) {
				return refuses(level, owner, pos, state, ChestLocks.Use.ALTER);
			}
		});
	}

	private static boolean refuses(ServerLevel level, @Nullable UUID owner, BlockPos pos, BlockState state, ChestLocks.Use use) {
		ChestLocks locks = ChestLocks.get(level);
		for (BlockPos half : ChestLocks.halvesOf(state, pos)) {
			ChestLocks.Lock lock = locks.lockAt(half);
			if (lock == null) continue;
			if (owner == null ? use != ChestLocks.Use.OPEN || !lock.isPublic() : !lock.permits(owner, use)) return true;
		}
		return false;
	}
}
