package skyfield.fabric;

import dev.groundwave.ionosphere.Ionosphere;
import dev.groundwave.propagation.RfDetail;
import dev.groundwave.space.NoiseEnvironment;
import dev.groundwave.space.ObstacleField;
import dev.groundwave.space.SolidInterval;
import dev.groundwave.space.TerrainProvider;
import dev.groundwave.space.Vector3;
import dev.groundwave.space.VirtualWorld;
import dev.groundwave.space.WorldClock;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;

/**
 * Minecraft -> Groundwave adapter. It exposes block-column solid intervals
 * (air is the complement), generator BaseHeight for unloaded fallback and a
 * small voxel obstacle sampler. No natural/artificial block classification is
 * used for terrain height.
 */
final class SkyfieldGroundwaveWorld implements VirtualWorld {
	private final ServerLevel level;
	private final BlockPos reference;
	private final SkyfieldSolidTerrain solidTerrain;

	SkyfieldGroundwaveWorld(ServerLevel level, BlockPos reference) {
		this.level = level;
		this.reference = reference;
		this.solidTerrain = SkyfieldSolidTerrain.of(level);
	}

	@Override
	public WorldClock clock() {
		return new WorldClock(level.getGameTime());
	}

	@Override
	public Ionosphere.Field ionosphere() {
		return new Ionosphere.Field(level.getGameTime(), 45.0, 0.0, 1.0);
	}

	@Override
	public TerrainProvider terrain() {
		return new TerrainProvider() {
			@Override
			public int groundHeight(int x, int z) {
				return solidTerrain.column(x, z).groundTop();
			}

			@Override
			public RfDetail.Ground surface(int x, int z) {
				int ground = solidTerrain.column(x, z).groundTop();
				BlockPos pos = new BlockPos(x, ground - 1, z);
				if (!level.hasChunkAt(pos)) return RfDetail.Ground.SOIL;
				BlockState state = level.getBlockState(pos);
				String path = net.minecraft.core.registries.BuiltInRegistries.BLOCK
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
	public ObstacleField obstacles() {
		return new ObstacleField() {
			@Override
			public double extraLossDb(Vector3 tx, Vector3 rx, double frequencyHz) {
				double distance = tx.distanceTo(rx);
				if (!(distance > 0.0)) return 0.0;
				// Bounded sampling for the first implementation. A later
				// optimization should replace this with chunk DDA/interval
				// intersection and cache it per link.
				int steps = Math.clamp((int)Math.ceil(distance / 0.5), 16, 2048);
				int lastX = Integer.MIN_VALUE;
				int lastZ = Integer.MIN_VALUE;
				int lastBottom = Integer.MIN_VALUE;
				double loss = 0.0;
				for (int i = 1; i < steps; i++) {
					double t = i / (double)steps;
					Vector3 p = tx.lerp(rx, t);
					int x = (int)Math.floor(p.x());
					int z = (int)Math.floor(p.z());
					BlockPos pos = new BlockPos(x, 0, z);
					if (!level.hasChunkAt(pos)) continue;
					SkyfieldSolidTerrain.ColumnData data = solidTerrain.column(x, z);
					int y = (int)Math.floor(p.y());
					if (y <= data.groundTop()) continue;
					for (SolidInterval interval : data.solid().intervals()) {
						if (!interval.contains(y)) continue;
						if (x == lastX && z == lastZ && interval.bottomY() == lastBottom) break;
						lastX = x;
						lastZ = z;
						lastBottom = interval.bottomY();
						loss += SkyfieldSolidTerrain.materialLossDb(interval.materialId(), frequencyHz);
						break;
					}
				}
				return loss;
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
