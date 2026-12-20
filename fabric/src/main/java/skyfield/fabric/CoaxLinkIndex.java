package skyfield.fabric;

import java.util.HashSet;
import java.util.Set;
import java.util.WeakHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;

/** Server-side registry of loaded transceivers that may own a coax link. */
final class CoaxLinkIndex {
	private static final WeakHashMap<Level, Set<BlockPos>> BY_LEVEL = new WeakHashMap<>();

	private CoaxLinkIndex() {
	}

	static void track(Level level, BlockPos pos) {
		if (level.isClientSide()) {
			return;
		}
		BY_LEVEL.computeIfAbsent(level, ignored -> new HashSet<>()).add(pos.immutable());
	}

	static Set<BlockPos> radios(Level level) {
		return BY_LEVEL.getOrDefault(level, Set.of());
	}
}
