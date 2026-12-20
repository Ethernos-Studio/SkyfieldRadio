package skyfield.fabric;

import java.util.HashSet;
import java.util.Set;
import java.util.WeakHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;

/** Server-side registry of loaded power adapters that may own visible wire links. */
final class PowerLinkIndex {
	private static final WeakHashMap<Level, Set<BlockPos>> BY_LEVEL = new WeakHashMap<>();

	private PowerLinkIndex() {
	}

	static void track(Level level, BlockPos pos) {
		if (level.isClientSide()) {
			return;
		}
		BY_LEVEL.computeIfAbsent(level, ignored -> new HashSet<>()).add(pos.immutable());
	}

	static Set<BlockPos> adapters(Level level) {
		return BY_LEVEL.getOrDefault(level, Set.of());
	}
}
