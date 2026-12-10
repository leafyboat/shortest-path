package shortestpath.overlay;

import java.awt.geom.Rectangle2D;
import java.util.List;
import net.runelite.api.Client;
import net.runelite.api.GameState;
import net.runelite.api.Skill;
import net.runelite.api.gameval.DBTableID;
import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import static org.mockito.ArgumentMatchers.any;
import org.mockito.Mock;
import static org.mockito.Mockito.when;
import org.mockito.junit.MockitoJUnitRunner;
import shortestpath.TestShortestPathConfig;
import shortestpath.WorldPointUtil;
import shortestpath.pathfinder.BankVisitState;
import shortestpath.pathfinder.CollisionMap;
import shortestpath.pathfinder.PathStep;
import shortestpath.pathfinder.PathfinderConfig;
import shortestpath.pathfinder.TestPathfinderConfig;
import shortestpath.sailing.SailingBoat;
import shortestpath.settings.TeleportationItem;

@RunWith(MockitoJUnitRunner.Silent.class)
public class SailingCorridorTest
{
	// The three-tile gap between the rocks at (2630, 2548) and (2634, 2548) south of Pest Control
	private static final int WEST_ROCK = WorldPointUtil.packWorldPoint(2630, 2548, 0);
	private static final int EAST_ROCK = WorldPointUtil.packWorldPoint(2634, 2548, 0);

	@Mock
	Client client;
	private final TestShortestPathConfig config = new TestShortestPathConfig();
	private CollisionMap map;

	@Before
	public void before()
	{
		config.set("calculationCutoff", 30);
		config.set("currencyThreshold", 10000000);
		config.set("useTeleportationItems", TeleportationItem.NONE);
		when(client.getDBTableRows(DBTableID.Quest.ID)).thenReturn(List.of());
		when(client.getGameState()).thenReturn(GameState.LOGGED_IN);
		when(client.getClientThread()).thenReturn(Thread.currentThread());
		when(client.getBoostedSkillLevel(any(Skill.class))).thenReturn(99);
		PathfinderConfig pathfinderConfig = new TestPathfinderConfig(client, config);
		pathfinderConfig.refresh();
		map = pathfinderConfig.getMap();
	}

	@Test
	public void aSloopsCorridorThroughAGapIsTheGapsWidthAndBothRocksAreClose()
	{
		SailingCorridor corridor = SailingCorridor.of(northThroughTheGap(SailingBoat.SLOOP), map);
		Rectangle2D bounds = bounds(corridor.fill);
		// Three tiles wide, from the west rock's east edge to the east rock's west edge, give or take the local unit the
		// game's sine table rounds a turned hull by
		assertEquals(2631 * 128, bounds.getMinX(), 1);
		assertEquals(2634 * 128, bounds.getMaxX(), 1);
		assertTrue(contains(corridor.closeTiles, WEST_ROCK));
		assertTrue(contains(corridor.closeTiles, EAST_ROCK));
	}

	@Test
	public void aRaftHasRoomEitherSide()
	{
		SailingCorridor corridor = SailingCorridor.of(northThroughTheGap(SailingBoat.RAFT), map);
		assertEquals("one tile wide", 128, bounds(corridor.fill).getWidth(), 1);
		assertFalse(contains(corridor.closeTiles, WEST_ROCK));
		assertFalse(contains(corridor.closeTiles, EAST_ROCK));
	}

	@Test
	public void theCorridorIsKeptInSmallPiecesAndItsEdgesAreOnlyItsOutline()
	{
		SailingCorridor corridor = SailingCorridor.of(northThroughTheGap(SailingBoat.SLOOP), null);
		assertArrayEquals("no rocks without the map", new int[0], corridor.closeTiles);
		assertTrue(corridor.fill.size() > 1);
		for (double[] piece : corridor.fill)
		{
			Rectangle2D square = bounds(List.of(piece));
			assertTrue(square.getWidth() <= 8 * 128 && square.getHeight() <= 8 * 128);
		}
		// A straight leg's corridor is a rectangle; its edges go round it once, in pieces at most two tiles long
		Rectangle2D bounds = bounds(corridor.fill);
		double perimeter = 0;
		for (double[] edge : corridor.edges)
		{
			double length = Math.hypot(edge[2] - edge[0], edge[3] - edge[1]);
			assertTrue(length <= 2 * 128 + 1e-6);
			perimeter += length;
		}
		assertEquals(2 * (bounds.getWidth() + bounds.getHeight()), perimeter, 1e-6);
	}

	@Test
	public void legsThatDoNotKnowTheirBoatHaveNoCorridor()
	{
		List<PathStep> path = northThroughTheGap(PathStep.NO_BOAT);
		assertNull(SailingCorridor.of(path, map));
		assertNull(SailingCorridor.kind(path, 1));
	}

	private static Rectangle2D bounds(List<double[]> outlines)
	{
		Rectangle2D bounds = null;
		for (double[] outline : outlines)
		{
			for (int i = 0; i < outline.length; i += 2)
			{
				if (bounds == null) bounds = new Rectangle2D.Double(outline[i], outline[i + 1], 0, 0);
				else bounds.add(outline[i], outline[i + 1]);
			}
		}
		return bounds;
	}

	// A boat sailing north up the middle of the gap, from 10 tiles south of it to 2 past it
	private static List<PathStep> northThroughTheGap(int boatType)
	{
		return List.of(
			PathStep.sailing(WorldPointUtil.packWorldPoint(2632, 2538, 0), BankVisitState.CARRIED, null, boatType),
			PathStep.sailing(WorldPointUtil.packWorldPoint(2632, 2544, 0), BankVisitState.CARRIED, null, boatType),
			PathStep.sailing(WorldPointUtil.packWorldPoint(2632, 2550, 0), BankVisitState.CARRIED, null, boatType));
	}

	private static boolean contains(int[] tiles, int tile)
	{
		for (int t : tiles) if (t == tile) return true;
		return false;
	}
}
