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
				// Heightmap includes floating/tall modded structures (a wind
				// turbine's cable at Y=160, or generator blocks at Y=100 with
				// air underneath). Treat only supported columns as terrain;
				// otherwise a single cable becomes a phantom 160-metre ridge.
				if (top <= level.getMinY()
					|| !level.getBlockState(new BlockPos(x, top - 2, z)).isAir()) {
					lastLoadedHeight = top;
					return top;
				}
				for (int y = top - 2; y >= level.getMinY(); y--) {
					if (!level.getBlockState(new BlockPos(x, y, z)).isAir()
						&& !level.getBlockState(new BlockPos(x, y - 1, z)).isAir()) {
						lastLoadedHeight = y + 1;
						return y + 1;
					}
				}
				lastLoadedHeight = level.getMinY();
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
