package shortestpath.pathfinder;

import java.util.List;
import lombok.Getter;
import shortestpath.transport.Transport;

@Getter
public final class PathStep
{
	private final int packedPosition;
	private final BankVisitState bankVisitState;
	/**
	 * The transport that produced the edge leading to this step, or null when the step
	 * was reached by walking (or was built without transport identity). Carrying the
	 * chosen transport on the step removes the ambiguity of reconstructing "which
	 * transport was used" from origin+destination, which cannot distinguish transports
	 * that share a destination tile.
	 */
	private final Transport transport;
	/**
	 * Whether the step is a point of a sailing leg: the boat's tile at the end of a sailing move, or on boarding. Lets
	 * later passes and the overlays tell sailing from walking, as a sailing move can be a single tile.
	 */
	private final boolean sailing;
	/** A sailing step's boat, as its game type ({@link Transport.Sailing#getBoatType}), or {@link #NO_BOAT}. */
	private final int boatType;

	public static final int NO_BOAT = -1;

	public PathStep(int packedPosition, BankVisitState bankVisitState, Transport transport, boolean sailing)
	{
		this(packedPosition, bankVisitState, transport, sailing, NO_BOAT);
	}

	private PathStep(int packedPosition, BankVisitState bankVisitState, Transport transport, boolean sailing,
		int boatType)
	{
		this.packedPosition = packedPosition;
		this.bankVisitState = bankVisitState;
		this.transport = transport;
		this.sailing = sailing;
		this.boatType = boatType;
	}

	/** A walking step, or a transport step when {@code transport} is set. */
	public PathStep(int packedPosition, BankVisitState bankVisitState, Transport transport)
	{
		this(packedPosition, bankVisitState, transport, false);
	}

	public PathStep(int packedPosition, BankVisitState bankVisitState)
	{
		this(packedPosition, bankVisitState, null);
	}

	/** Whether the boat sails from step {@code index - 1} of {@code path} to step {@code index}: both are points of a sailing leg. */
	public static boolean sailedInto(List<PathStep> path, int index)
	{
		return index > 0 && index < path.size() && path.get(index - 1).isSailing() && path.get(index).isSailing();
	}

	/** A step of a sailing leg: see {@link #isSailing}. */
	public static PathStep sailing(int packedPosition, BankVisitState bankVisitState)
	{
		return sailing(packedPosition, bankVisitState, null, NO_BOAT);
	}

	/** A step of a leg sailed by a boat of game type {@code boatType}, showing {@code boarding} where it's boarded. */
	public static PathStep sailing(int packedPosition, BankVisitState bankVisitState, Transport boarding, int boatType)
	{
		return new PathStep(packedPosition, bankVisitState, boarding, true, boatType);
	}
}
