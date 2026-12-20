package skyfield.fabric;

import dev.groundwave.ionosphere.Ionosphere;
import dev.groundwave.propagation.RfDetail;
import dev.groundwave.space.NoiseEnvironment;
import dev.groundwave.space.TerrainProvider;
import dev.groundwave.space.VirtualWorld;
import dev.groundwave.space.WorldClock;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.levelgen.Heightmap;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Minecraft -> Groundwave adapter. No physics is duplicated here: it only
 * exposes the current world time, loaded terrain/material columns and the
 * local machine-noise category through Groundwave's pure Java contracts.
 */
final class SkyfieldGroundwaveWorld implements VirtualWorld {
	private final ServerLevel level;
	private final BlockPos reference;

	SkyfieldGroundwaveWorld(ServerLevel level, BlockPos reference) {
		this.level = level;
		this.reference = reference;
	}

	@Override
	public WorldClock clock() {
		return new WorldClock(level.getGameTime());
	}

	@Override
	public Ionosphere.Field ionosphere() {
		// Skyfield worlds do not define a real WorldGuard georeference yet;
		// use a deterministic mid-latitude origin until a world config exists.
		return new Ionosphere.Field(level.getGameTime(), 45.0, 0.0, 1.0);
	}

	@Override
	public TerrainProvider terrain() {
		return new TerrainProvider() {
			private int lastLoadedHeight = level.getSeaLevel() + 1;

			@Override
			public int groundHeight(int x, int z) {
				BlockPos pos = new BlockPos(x, 0, z);
				if (!level.hasChunkAt(pos)) {
					return lastLoadedHeight;
				}
				int top = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z);
				if (top <= level.getMinY()) {
					lastLoadedHeight = top;
					return top;
				}
				var topState = level.getBlockState(new BlockPos(x, top - 1, z));
				boolean natural = isNaturalSurface(topState);
				boolean supported = !level.getBlockState(new BlockPos(x, top - 2, z)).isAir();
				if (natural) {
					// A cave can leave air directly below a natural surface
					// block; that column is still terrain. Only ignore a
					// natural-looking floating block when it is a huge outlier
					// versus nearby natural columns.
					if (!supported) {
						int nearby = naturalNeighborHeight(x, z, top);
						if (nearby != Integer.MIN_VALUE && top - nearby > 32) {
							lastLoadedHeight = nearby;
							return nearby;
						}
					}
					lastLoadedHeight = top;
					return top;
				}
				if (supported) {
					lastLoadedHeight = top;
					return top;
				}
				int nearby = naturalNeighborHeight(x, z, top);
				lastLoadedHeight = nearby != Integer.MIN_VALUE ? nearby : lastLoadedHeight;
				return lastLoadedHeight;
			}

			@Override
			public RfDetail.Ground surface(int x, int z) {
				BlockPos pos = new BlockPos(x, 0, z);
				if (!level.hasChunkAt(pos)) {
					return RfDetail.Ground.SOIL;
				}
				int y = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z);
				var state = level.getBlockState(new BlockPos(x, y - 1, z));
				var path = net.minecraft.core.registries.BuiltInRegistries.BLOCK
					.getKey(state.getBlock()).getPath();
				if (state.getFluidState().is(net.minecraft.tags.FluidTags.WATER) || path.contains("water")) {
					return RfDetail.Ground.FRESH;
				}
				if (path.contains("sand")) return RfDetail.Ground.DRY;
				if (path.contains("gravel") || path.contains("stone") || path.contains("deepslate")
					|| path.contains("cobble") || path.contains("andesite") || path.contains("diorite")
					|| path.contains("granite")) return RfDetail.Ground.BUILT;
				return RfDetail.Ground.SOIL;
			}
		};
	}

	private int naturalNeighborHeight(int x, int z, int forHeight) {
		for (int radius = 1; radius <= 8; radius++) {
			List<Integer> heights = new ArrayList<>();
			for (int dx = -radius; dx <= radius; dx++) {
				for (int dz = -radius; dz <= radius; dz++) {
					if (Math.max(Math.abs(dx), Math.abs(dz)) != radius) continue;
					int nx = x + dx;
					int nz = z + dz;
					if (!level.hasChunkAt(new BlockPos(nx, 0, nz))) continue;
					int h = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, nx, nz);
					if (h <= level.getMinY()) continue;
					if (isNaturalSurface(level.getBlockState(new BlockPos(nx, h - 1, nz)))) {
						heights.add(h);
					}
				}
			}
			if (!heights.isEmpty()) {
				Collections.sort(heights);
				return heights.get(heights.size() / 2);
			}
		}
		return Integer.MIN_VALUE;
	}

	private static boolean isNaturalSurface(net.minecraft.world.level.block.state.BlockState state) {
		var key = net.minecraft.core.registries.BuiltInRegistries.BLOCK.getKey(state.getBlock());
		String path = key.getPath();
		if (state.getFluidState().is(net.minecraft.tags.FluidTags.WATER) || path.contains("water")
			|| path.contains("lava")) return true;
		return path.contains("grass") || path.contains("dirt") || path.contains("podzol")
			|| path.contains("mycelium") || path.contains("moss") || path.contains("mud")
			|| path.contains("clay") || path.contains("sand") || path.contains("gravel")
			|| path.contains("stone") || path.contains("deepslate") || path.contains("andesite")
			|| path.contains("diorite") || path.contains("granite") || path.contains("tuff")
			|| path.contains("basalt") || path.contains("calcite") || path.contains("snow")
			|| path.contains("ice") || path.contains("bedrock") || path.contains("cobble")
			|| path.contains("log") || path.contains("wood") || path.contains("stem")
			|| path.contains("hyphae") || path.contains("bamboo") || path.contains("cactus")
			|| path.contains("terracotta");
	}

	@Override
	public NoiseEnvironment noiseEnvironment() {
		BlockPos pos = new BlockPos(reference.getX(), 0, reference.getZ());
		if (!level.hasChunkAt(pos)) {
			return NoiseEnvironment.RURAL;
		}
		int machines = 0;
		for (var be : level.getChunkAt(pos).getBlockEntities().values()) {
			var key = net.minecraft.core.registries.BuiltInRegistries.BLOCK_ENTITY_TYPE.getKey(be.getType());
			if (key != null && !key.getNamespace().equals("minecraft")) {
				machines++;
			}
		}
		return machines >= 12 ? NoiseEnvironment.CITY
			: machines >= 3 ? NoiseEnvironment.SUBURBAN : NoiseEnvironment.RURAL;
	}
}
