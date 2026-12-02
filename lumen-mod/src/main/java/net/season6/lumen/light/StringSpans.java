package net.season6.lumen.light;

import net.minecraft.core.Direction;
import net.minecraft.world.phys.Vec3;

/** Shape of a string-light span (shared by the renderer and the remote's aim test). Coordinates relative to a block corner. */
public final class StringSpans {
	/** Hook tip: 3 px out from the face the hook hangs on. */
	public static Vec3 anchor(Direction facing) {
		return new Vec3(0.5, 0.5, 0.5).subtract(Vec3.atLowerCornerOf(facing.getUnitVec3i()).scale(0.5 - 3.0 / 16.0));
	}

	public static double sag(double length) {
		return 0.15 + 0.06 * length;
	}

	public static Vec3 point(Vec3 a, Vec3 b, double t, double sag) {
		return a.lerp(b, t).add(0, -sag * 4 * t * (1 - t), 0);
	}

	/** Shortest distance between segments p0-p1 and q0-q1, and the parameter along p (0-1). */
	public static double[] segmentDistance(Vec3 p0, Vec3 p1, Vec3 q0, Vec3 q1) {
		Vec3 d1 = p1.subtract(p0), d2 = q1.subtract(q0), r = p0.subtract(q0);
		double a = d1.dot(d1), e = d2.dot(d2), f = d2.dot(r);
		double s, t;
		if (a < 1e-9 && e < 1e-9) return new double[] { p0.distanceTo(q0), 0 };
		if (a < 1e-9) {
			s = 0;
			t = clamp(f / e);
		} else {
			double c = d1.dot(r);
			if (e < 1e-9) {
				t = 0;
				s = clamp(-c / a);
			} else {
				double b = d1.dot(d2), denom = a * e - b * b;
				s = denom != 0 ? clamp((b * f - c * e) / denom) : 0;
				t = (b * s + f) / e;
				if (t < 0) {
					t = 0;
					s = clamp(-c / a);
				} else if (t > 1) {
					t = 1;
					s = clamp((b - c) / a);
				}
			}
		}
		Vec3 cp = p0.add(d1.scale(s)), cq = q0.add(d2.scale(t));
		return new double[] { cp.distanceTo(cq), s };
	}

	private static double clamp(double v) {
		return v < 0 ? 0 : v > 1 ? 1 : v;
	}

	private StringSpans() {}
}
