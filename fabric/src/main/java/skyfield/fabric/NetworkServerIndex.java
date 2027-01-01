package skyfield.fabric;

import java.util.HashSet;
import java.util.Set;
import java.util.WeakHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;

/** Server-side registry of loaded network servers (for line-tracer visibility and link pruning). */
final class NetworkServerIndex {
	private static final WeakHashMap<Level, Set<BlockPos>> BY_LEVEL = new WeakHashMap<>();

	private NetworkServerIndex() {
	}

	static void track(Level level, BlockPos pos) {
		if (level.isClientSide()) {
			return;
		}
		BY_LEVEL.computeIfAbsent(level, ignored -> new HashSet<>()).add(pos.immutable());
	}

	static Set<BlockPos> servers(Level level) {
		return BY_LEVEL.getOrDefault(level, Set.of());
	}
}
