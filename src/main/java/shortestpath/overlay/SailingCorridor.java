package shortestpath.overlay;

import java.awt.geom.*;
import java.util.*;
import java.util.List;

import net.runelite.api.Perspective;
import shortestpath.WorldPointUtil;
import shortestpath.pathfinder.*;
import shortestpath.pathfinder.sailing.*;

/**
 * Where a route's sailing legs take the boat's whole hull: the area the hull sweeps, move by move, facing each move's
 * heading, with the boat on the centre of its tile as the search checked it. Also the tiles that block a boat a sub-tile
 * spot or less from that area: where the boat has to be lined up exactly, as a spot off would hit them.
 * <p>
 * Worked out once for a path, in map units: 128 a tile, with the centre of tile (x, y) at (128x + 64, 128y + 64). It
 * is kept in small pieces, so that the part of a scene behind the camera, which can't be drawn, is left out alone.
 */
final class SailingCorridor
{
	/** How near a blocking tile is close: within one of the 16 spots a boat can sit on in its tile, 32 apart. */
	static final int CLOSE = 32;
	// The pieces: the area cut into squares this many tiles a side, its outline into sides at most this long
	private static final int SQUARE = 8 * Perspective.LOCAL_TILE_SIZE;
	private static final int SIDE = 2 * Perspective.LOCAL_TILE_SIZE;

	/** The area, in squares: each one's outlines, as their corners {x0, y0, x1, y1, ...}. */
	final List<double[]> fill = new ArrayList<>();
	/** The area's outline, in short sides {x0, y0, x1, y1}. */
	final List<double[]> edges = new ArrayList<>();
	/** The tiles that block a boat close to the area, packed. */
	final int[] closeTiles;
	/** The plane the legs are sailed on. */
	final int plane;

	private SailingCorridor(int[] closeTiles, int plane)
	{
		this.closeTiles = closeTiles;
		this.plane = plane;
	}

	/**
	 * The corridor of each step of {@code path} sailed by a boat it knows, and if {@code map} is given, the tiles that
	 * block a boat close to it; null if no step knows its boat.
	 */
	static SailingCorridor of(List<PathStep> path, CollisionMap map)
	{
		List<Area> swept = new ArrayList<>();
		Map<SailingVessel.Kind, BoatHull> hulls = new EnumMap<>(SailingVessel.Kind.class);
		Set<Integer> close = new LinkedHashSet<>();
		int plane = -1;
		for (int i = 1; i < path.size(); i++)
		{
			SailingVessel.Kind kind = kind(path, i);
			int from = path.get(i - 1).getPackedPosition();
			int to = path.get(i).getPackedPosition();
			int z = WorldPointUtil.unpackWorldPlane(from);
			if (kind == null || (plane >= 0 && z != plane) || WorldPointUtil.unpackWorldPlane(to) != z) continue;
			plane = z;
			int x = WorldPointUtil.unpackWorldX(from);
			int y = WorldPointUtil.unpackWorldY(from);
			int dx = WorldPointUtil.unpackWorldX(to) - x;
			int dy = WorldPointUtil.unpackWorldY(to) - y;
			// No move, no heading: the moves either side cover the boat there
			if (dx == 0 && dy == 0) continue;
			int heading = SailingMoves.headingOf(dx, dy);
			swept.add(polygon(BoatHull.outline(kind, heading, dx, dy, 0), x, y));
			if (map != null)
			{
				hulls.computeIfAbsent(kind, BoatHull::of)
					.forEachBlocked(map, x, y, z, BoatHull.outline(kind, heading, dx, dy, CLOSE), close::add);
			}
		}
		if (swept.isEmpty())
		{
			return null;
		}
		SailingCorridor corridor = new SailingCorridor(close.stream().mapToInt(Integer::intValue).toArray(), plane);
		Area area = union(swept, 0, swept.size());
		corridor.cut(area);
		for (double[] outline : outlines(area))
		{
			for (int i = 0; i < outline.length; i += 2)
			{
				int j = (i + 2) % outline.length;
				corridor.side(outline[i], outline[i + 1], outline[j], outline[j + 1]);
			}
		}
		return corridor;
	}

	/**
	 * The kind of boat that sails into step {@code index} of {@code path}, or null if it isn't sailed into or its boat
	 * isn't known; such a step is drawn as a line instead.
	 */
	static SailingVessel.Kind kind(List<PathStep> path, int index)
	{
		return PathStep.sailedInto(path, index) ? SailingVessel.Kind.ofGameType(path.get(index).getBoatType()) : null;
	}

	// The polygon with corners (local units from the centre of tile (x, y)), in map units
	private static Area polygon(double[] corners, int x, int y)
	{
		double cx = (double) x * Perspective.LOCAL_TILE_SIZE + Perspective.LOCAL_TILE_SIZE / 2.0;
		double cy = (double) y * Perspective.LOCAL_TILE_SIZE + Perspective.LOCAL_TILE_SIZE / 2.0;
		Path2D.Double outline = new Path2D.Double();
		outline.moveTo(cx + corners[0], cy + corners[1]);
		for (int i = 2; i < corners.length; i += 2) outline.lineTo(cx + corners[i], cy + corners[i + 1]);
		outline.closePath();
		return new Area(outline);
	}

	// The union of pieces[from, to), joined in halves: far quicker than one at a time, as each join stays small
	private static Area union(List<Area> pieces, int from, int to)
	{
		if (to - from == 1) return pieces.get(from);
		int mid = (from + to) >>> 1;
		Area joined = union(pieces, from, mid);
		joined.add(union(pieces, mid, to));
		return joined;
	}

	// Adds the area to the fill a square at a time, cutting a column at a time so every cut is of a small shape
	private void cut(Area area)
	{
		Rectangle2D bounds = area.getBounds2D();
		for (double x = Math.floor(bounds.getMinX() / SQUARE) * SQUARE; x < bounds.getMaxX(); x += SQUARE)
		{
			Area column = new Area(new Rectangle2D.Double(x, bounds.getMinY(), SQUARE, bounds.getHeight()));
			column.intersect(area);
			Rectangle2D columnBounds = column.getBounds2D();
			for (double y = Math.floor(columnBounds.getMinY() / SQUARE) * SQUARE; y < columnBounds.getMaxY(); y += SQUARE)
			{
				Area square = new Area(new Rectangle2D.Double(x, y, SQUARE, SQUARE));
				square.intersect(column);
				fill.addAll(outlines(square));
			}
		}
	}

	// Adds the side from (x0, y0) to (x1, y1) to the edges, in pieces at most SIDE long
	private void side(double x0, double y0, double x1, double y1)
	{
		int pieces = (int) Math.ceil(Math.hypot(x1 - x0, y1 - y0) / SIDE);
		for (int k = 0; k < pieces; k++)
		{
			double a = (double) k / pieces;
			double b = (double) (k + 1) / pieces;
			edges.add(new double[] {x0 + a * (x1 - x0), y0 + a * (y1 - y0), x0 + b * (x1 - x0), y0 + b * (y1 - y0)});
		}
	}

	// Each outline of an area of straight sides, as its corners
	private static List<double[]> outlines(Area area)
	{
		List<double[]> outlines = new ArrayList<>();
		List<Double> corners = new ArrayList<>();
		double[] coords = new double[6];
		for (PathIterator it = area.getPathIterator(null); !it.isDone(); it.next())
		{
			if (it.currentSegment(coords) == PathIterator.SEG_CLOSE)
			{
				if (corners.size() >= 6) outlines.add(corners.stream().mapToDouble(Double::doubleValue).toArray());
				corners.clear();
				continue;
			}
			corners.add(coords[0]);
			corners.add(coords[1]);
		}
		return outlines;
	}
}
