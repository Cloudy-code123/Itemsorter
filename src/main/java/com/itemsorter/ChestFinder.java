package com.itemsorter;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.SectionPos;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.ChestBlock;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.ChestType;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.status.ChunkStatus;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.VoxelShape;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.Deque;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

final class ChestFinder {
	/** Chests this close together belong to the same storage area and are filled one after another. */
	private static final int SAME_AREA_DISTANCE = 3;
	/** Where to stand is chosen with less than the normal reach, as the player doesn't stop mid-block. */
	private static final double STANDING_REACH = 3.6;

	private static final Comparator<BlockPos> READING_ORDER = Comparator
			.<BlockPos>comparingInt(pos -> -pos.getY())
			.thenComparingInt(BlockPos::getZ)
			.thenComparingInt(BlockPos::getX);

	/** A single or double chest; {@code parts} are in the order the chest screen shows them. */
	record Chest(List<BlockPos> parts, List<BlockPos> standingSpots) {
		BlockPos pos() {
			return parts.getFirst();
		}

		int size() {
			return parts.size() * 27;
		}
	}

	/** @param blocked chests that can't open because of a block on top */
	record Result(List<Chest> chests, int blocked, int unreachable) {
	}

	static Result find(Level level, Player player, int radius) {
		int centerX = SectionPos.blockToSectionCoord(player.getBlockX());
		int centerZ = SectionPos.blockToSectionCoord(player.getBlockZ());
		List<Chest> chests = new ArrayList<>();
		Set<BlockPos> seen = new HashSet<>();
		int blocked = 0;
		int unreachable = 0;

		for (int x = centerX - radius; x <= centerX + radius; x++) {
			for (int z = centerZ - radius; z <= centerZ + radius; z++) {
				LevelChunk chunk = chunk(level, x, z);
				if (chunk == null) {
					continue;
				}
				for (BlockPos pos : List.copyOf(chunk.getBlockEntities().keySet())) {
					if (seen.contains(pos) || !(chunk.getBlockEntity(pos) instanceof ChestBlockEntity)
							|| !(level.getBlockState(pos).getBlock() instanceof ChestBlock)) {
						continue;
					}
					List<BlockPos> parts = parts(level, pos);
					seen.addAll(parts);
					if (parts.stream().anyMatch(part -> level.getBlockState(part.above())
							.isRedstoneConductor(level, part.above()))) {
						blocked++;
						continue;
					}
					List<BlockPos> spots = standingSpots(level, player, parts);
					if (spots.isEmpty()) {
						unreachable++;
					} else {
						chests.add(new Chest(parts, spots));
					}
				}
			}
		}
		return new Result(byArea(chests), blocked, unreachable);
	}

	/**
	 * Where the player's crosshair would hit the chest when looking from {@code eye}, or null if the chest is
	 * too far away or hidden behind something.
	 */
	static BlockHitResult sight(Level level, Player player, Vec3 eye, List<BlockPos> parts, double reach) {
		for (BlockPos part : parts) {
			Vec3 middle = new Vec3(part.getX() + 0.5, part.getY() + 0.45, part.getZ() + 0.5);
			List<Vec3> points = new ArrayList<>();
			points.add(middle);
			for (Direction side : Direction.values()) {
				points.add(middle.add(side.getStepX() * 0.4, side.getStepY() * 0.4, side.getStepZ() * 0.4));
			}
			for (Vec3 point : points) {
				BlockHitResult hit = level.clip(new ClipContext(eye, point, ClipContext.Block.OUTLINE,
						ClipContext.Fluid.NONE, player));
				if (hit.getType() == HitResult.Type.BLOCK && parts.contains(hit.getBlockPos())
						&& hit.getLocation().distanceTo(eye) <= reach) {
					return hit;
				}
			}
		}
		return null;
	}

	private static List<BlockPos> standingSpots(Level level, Player player, List<BlockPos> parts) {
		BlockPos first = parts.getFirst();
		List<BlockPos> spots = new ArrayList<>();
		for (BlockPos feet : BlockPos.betweenClosed(first.offset(-4, -4, -4), first.offset(4, 2, 4))) {
			if (canStand(level, feet)) {
				Vec3 eye = new Vec3(feet.getX() + 0.5, feet.getY() + player.getEyeHeight(), feet.getZ() + 0.5);
				if (sight(level, player, eye, parts, STANDING_REACH) != null) {
					spots.add(feet.immutable());
				}
			}
		}
		return spots;
	}

	private static boolean canStand(Level level, BlockPos feet) {
		if (!passable(level, feet, 0.2) || !passable(level, feet.above(), 0)) {
			return false;
		}
		BlockState floor = level.getBlockState(feet.below());
		VoxelShape shape = floor.getCollisionShape(level, feet.below());
		// Fences and walls are taller than a block, and chests are no place to stand on.
		return !shape.isEmpty() && shape.max(Direction.Axis.Y) >= 0.9 && shape.max(Direction.Axis.Y) <= 1
				&& !(floor.getBlock() instanceof ChestBlock);
	}

	private static boolean passable(Level level, BlockPos pos, double height) {
		BlockState state = level.getBlockState(pos);
		if (!state.getFluidState().isEmpty()) {
			return false;
		}
		VoxelShape shape = state.getCollisionShape(level, pos);
		return shape.isEmpty() || shape.max(Direction.Axis.Y) <= height;
	}

	private static LevelChunk chunk(Level level, int x, int z) {
		return level.getChunkSource().getChunk(x, z, ChunkStatus.FULL, false) instanceof LevelChunk chunk
				? chunk : null;
	}

	private static List<BlockPos> parts(Level level, BlockPos pos) {
		BlockState state = level.getBlockState(pos);
		ChestType type = state.getValue(ChestBlock.TYPE);
		if (type == ChestType.SINGLE) {
			return List.of(pos.immutable());
		}
		BlockPos other = ChestBlock.getConnectedBlockPos(pos, state);
		if (!(level.getBlockEntity(other) instanceof ChestBlockEntity)) {
			return List.of(pos.immutable());
		}
		return type == ChestType.RIGHT ? List.of(pos.immutable(), other.immutable())
				: List.of(other.immutable(), pos.immutable());
	}

	private static List<Chest> byArea(List<Chest> chests) {
		List<Chest> remaining = new ArrayList<>(chests);
		remaining.sort(Comparator.comparing(Chest::pos, READING_ORDER));
		List<Chest> ordered = new ArrayList<>(chests.size());
		while (!remaining.isEmpty()) {
			List<Chest> area = new ArrayList<>();
			Deque<Chest> queue = new ArrayDeque<>();
			queue.add(remaining.removeFirst());
			while (!queue.isEmpty()) {
				Chest chest = queue.poll();
				area.add(chest);
				remaining.removeIf(candidate -> {
					boolean near = near(chest, candidate);
					if (near) {
						queue.add(candidate);
					}
					return near;
				});
			}
			area.sort(Comparator.comparing(Chest::pos, READING_ORDER));
			ordered.addAll(area);
		}
		return ordered;
	}

	private static boolean near(Chest first, Chest second) {
		return first.parts().stream().anyMatch(a -> second.parts().stream()
				.anyMatch(b -> a.distChessboard(b) <= SAME_AREA_DISTANCE));
	}
}
