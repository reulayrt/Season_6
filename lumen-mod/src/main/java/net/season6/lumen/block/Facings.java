package net.season6.lumen.block;

import java.util.EnumMap;
import java.util.Map;

import org.joml.Matrix3f;
import org.joml.Vector3f;

import net.minecraft.core.Direction;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * Lights are modelled facing UP and turned to their FACING with the same rotations as vanilla's
 * end rod blockstate (x, y in degrees): the block model, the collision shape and the renderer all
 * use this table, so the glow lines up with the housing.
 */
public final class Facings {
	private static final Map<Direction, int[]> XY = new EnumMap<>(Direction.class);

	static {
		XY.put(Direction.UP, new int[] { 0, 0 });
		XY.put(Direction.DOWN, new int[] { 180, 0 });
		XY.put(Direction.NORTH, new int[] { 90, 0 });
		XY.put(Direction.SOUTH, new int[] { 90, 180 });
		XY.put(Direction.WEST, new int[] { 90, 270 });
		XY.put(Direction.EAST, new int[] { 90, 90 });
	}

	/** {x, y} blockstate rotation for a light facing {@code dir}. */
	public static int[] xy(Direction dir) {
		return XY.get(dir);
	}

	/** Model-space → block-space rotation (about the block centre): Ry(-y) · Rx(-x), like baked models. */
	public static Matrix3f matrix(Direction dir) {
		int[] r = xy(dir);
		return new Matrix3f().rotateY((float) Math.toRadians(-r[1])).rotateX((float) Math.toRadians(-r[0]));
	}

	/** A box in pixels (facing UP), turned to {@code dir}. */
	public static VoxelShape shape(double[] box, Direction dir) {
		Matrix3f m = matrix(dir);
		float minX = 1, minY = 1, minZ = 1, maxX = 0, maxY = 0, maxZ = 0;
		for (int i = 0; i < 8; i++) {
			Vector3f p = new Vector3f((float) ((i & 1) == 0 ? box[0] : box[3]) / 16f - 0.5f,
					(float) ((i & 2) == 0 ? box[1] : box[4]) / 16f - 0.5f,
					(float) ((i & 4) == 0 ? box[2] : box[5]) / 16f - 0.5f);
			m.transform(p);
			minX = Math.min(minX, p.x + 0.5f);
			minY = Math.min(minY, p.y + 0.5f);
			minZ = Math.min(minZ, p.z + 0.5f);
			maxX = Math.max(maxX, p.x + 0.5f);
			maxY = Math.max(maxY, p.y + 0.5f);
			maxZ = Math.max(maxZ, p.z + 0.5f);
		}
		return Shapes.box(round(minX), round(minY), round(minZ), round(maxX), round(maxY), round(maxZ));
	}

	private static double round(float v) {
		return Math.round(v * 1024.0) / 1024.0;
	}

	private Facings() {}
}
