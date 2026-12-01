package net.season6.railworks.train;

import java.util.ArrayList;
import java.util.List;

import net.minecraft.world.phys.Vec3;

/** The head car's track so far, as a polyline with distance along it (s). Followers sit at s - n x spacing. */
final class TrainPath {
	private record Point(Vec3 pos, double s) {}

	private final List<Point> points = new ArrayList<>();

	void add(Vec3 pos) {
		if (points.isEmpty()) {
			points.add(new Point(pos, 0.0));
			return;
		}
		Point last = points.getLast();
		double d = last.pos.distanceTo(pos);
		if (d < 0.02) return;
		points.add(new Point(pos, last.s + d));
	}

	boolean isEmpty() {
		return points.isEmpty();
	}

	double headS() {
		return points.isEmpty() ? 0.0 : points.getLast().s;
	}

	double startS() {
		return points.isEmpty() ? 0.0 : points.getFirst().s;
	}

	Vec3 at(double s) {
		if (points.size() == 1) return points.getFirst().pos;
		if (s <= startS()) return points.getFirst().pos;
		if (s >= headS()) return points.getLast().pos;
		int lo = 0, hi = points.size() - 1;
		while (hi - lo > 1) {
			int mid = (lo + hi) >>> 1;
			if (points.get(mid).s <= s) lo = mid;
			else hi = mid;
		}
		Point a = points.get(lo), b = points.get(hi);
		double t = (s - a.s) / Math.max(1.0E-9, b.s - a.s);
		return a.pos.lerp(b.pos, t);
	}

	/** Direction of travel (towards the head) at s, horizontal. */
	Vec3 dirAt(double s) {
		Vec3 d = at(s + 0.3).subtract(at(s - 0.3));
		d = new Vec3(d.x, 0.0, d.z);
		if (d.lengthSqr() < 1.0E-8 && points.size() > 1) {
			Vec3 last = points.getLast().pos.subtract(points.get(points.size() - 2).pos);
			d = new Vec3(last.x, 0.0, last.z);
		}
		return d.lengthSqr() < 1.0E-8 ? Vec3.ZERO : d.normalize();
	}

	/** Forget the track behind s (keeps one point before it). */
	void trimBefore(double s) {
		int drop = 0;
		while (drop + 2 < points.size() && points.get(drop + 1).s < s) drop++;
		if (drop > 0) points.subList(0, drop).clear();
	}
}
