package skyfield.fabric;

import java.util.HashSet;
import java.util.Set;
import java.util.WeakHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;

/** Loaded CW beacon block positions, refreshed by their server ticker. */
final class BeaconIndex {
	private static final WeakHashMap<Level, Set<BlockPos>> BY_LEVEL = new WeakHashMap<>();
	private BeaconIndex() { }
	static void track(Level level, BlockPos pos) {
		if (level == null || level.isClientSide()) return;
		BY_LEVEL.computeIfAbsent(level, ignored -> new HashSet<>()).add(pos.immutable());
	}
	static Set<BlockPos> beacons(Level level) { return BY_LEVEL.getOrDefault(level, Set.of()); }
}
