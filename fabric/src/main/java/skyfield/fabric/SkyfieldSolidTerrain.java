package skyfield.fabric;

import dev.groundwave.space.SolidInterval;
import dev.groundwave.space.SolidIntervalColumn;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.RandomState;

/**
 * Experimental full solid-interval column cache for a Minecraft ServerLevel.
 * Uses the live block states for loaded columns and generator BaseHeight for
 * unloaded columns. The short TTL is an intentional safety net until block
 * update/chunk unload events drive exact invalidation.
 */
final class SkyfieldSolidTerrain {
	private static final long CACHE_TTL_TICKS = 10L;
	private static final int MAX_COLUMNS = 16_384;
	private static final Map<ServerLevel, SkyfieldSolidTerrain> CACHES = new WeakHashMap<>();

	private final ServerLevel level;
	private final Map<Long, ColumnData> columns = new HashMap<>();

	private SkyfieldSolidTerrain(ServerLevel level) {
		this.level = level;
	}

	static SkyfieldSolidTerrain of(ServerLevel level) {
		synchronized (CACHES) {
			return CACHES.computeIfAbsent(level, SkyfieldSolidTerrain::new);
		}
	}

	ColumnData column(int x, int z) {
		long key = new BlockPos(x, 0, z).asLong();
		long now = level.getGameTime();
		ColumnData cached = columns.get(key);
		if (cached != null && now - cached.builtTick <= CACHE_TTL_TICKS) {
			return cached;
		}
		BlockPos columnPos = new BlockPos(x, 0, z);
		int base = baseHeight(x, z);
		if (!level.hasChunkAt(columnPos)) {
			ColumnData unloaded = new ColumnData(new SolidIntervalColumn(List.of()), base, base, now);
			columns.put(key, unloaded);
			return unloaded;
		}
		List<SolidInterval> intervals = new ArrayList<>();
		int runBottom = Integer.MIN_VALUE;
		int runHeight = 0;
		int runMaterial = 0;
		int minY = level.getMinY();
		int maxY = level.getMaxY();
		for (int y = minY; y <= maxY; y++) {
			BlockState state = level.getBlockState(new BlockPos(x, y, z));
			if (state.blocksMotion()) {
				int material = materialId(state);
				if (runHeight == 0) {
					runBottom = y;
					runHeight = 1;
					runMaterial = material;
				} else if (runMaterial == material) {
					runHeight++;
				} else {
					intervals.add(new SolidInterval(runBottom, runHeight, runMaterial));
					runBottom = y;
					runHeight = 1;
					runMaterial = material;
				}
			} else if (runHeight > 0) {
				intervals.add(new SolidInterval(runBottom, runHeight, runMaterial));
				runHeight = 0;
			}
		}
		if (runHeight > 0) {
			intervals.add(new SolidInterval(runBottom, runHeight, runMaterial));
		}
		SolidIntervalColumn solid = new SolidIntervalColumn(intervals);
		// TerrainProvider.groundHeight uses the vanilla heightmap convention
		// (the first air Y above the top solid block), so add one.
		int highest = solid.highestSolidAtOrBelow(base);
		int ground = highest == Integer.MIN_VALUE ? base : highest + 1;
		ColumnData data = new ColumnData(solid, ground, base, now);
		if (columns.size() >= MAX_COLUMNS) columns.clear();
		columns.put(key, data);
		return data;
	}

	private int baseHeight(int x, int z) {
		try {
			ChunkGenerator generator = level.getChunkSource().getGenerator();
			RandomState randomState = level.getChunkSource().randomState();
			return generator.getBaseHeight(x, z, Heightmap.Types.WORLD_SURFACE_WG, level, randomState);
		} catch (RuntimeException ex) {
			return level.getSeaLevel();
		}
	}

	static int materialId(BlockState state) {
		String path = net.minecraft.core.registries.BuiltInRegistries.BLOCK
			.getKey(state.getBlock()).getPath();
		if (path.contains("iron") || path.contains("copper") || path.contains("steel")
			|| path.contains("metal") || path.contains("cable") || path.contains("wire")
			|| path.contains("generator") || path.contains("turbine")) return 4;
		if (path.contains("stone") || path.contains("brick") || path.contains("concrete")
			|| path.contains("deepslate") || path.contains("cobble")) return 3;
		if (path.contains("wood") || path.contains("plank") || path.contains("log")) return 2;
		if (path.contains("glass")) return 1;
		return 2;
	}

	static double materialLossDb(int materialId, double frequencyHz) {
		double frequencyFactor = Math.clamp(Math.sqrt(frequencyHz / 145_500_000.0), 0.5, 2.0);
		return switch (materialId) {
			case 4 -> 15.0 * frequencyFactor;
			case 3 -> 6.0 * frequencyFactor;
			case 1 -> 0.5 * frequencyFactor;
			default -> 2.0 * frequencyFactor;
		};
	}

	record ColumnData(SolidIntervalColumn solid, int groundTop, int baseHeight, long builtTick) {
	}
}
