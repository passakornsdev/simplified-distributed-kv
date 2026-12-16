package edu.uw.tcss5622.distributed_store.availability;

import java.util.List;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;
import java.util.concurrent.atomic.AtomicLong;

import edu.uw.tcss5622.distributed_store.cluster.ClusterConfigException;
import edu.uw.tcss5622.distributed_store.cluster.ClusterProperties;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

@Service
@RequiredArgsConstructor
public class PeerAvailability {

	private final ClusterProperties properties;
	private final AtomicLong logicalClock = new AtomicLong(System.currentTimeMillis());
	private final ConcurrentMap<String, PeerAvailabilityUpdate> updates = new ConcurrentHashMap<>();

	public synchronized Optional<PeerAvailabilityUpdate> observe(
			final String nodeId,
			final boolean available) {
		validateNodeId(nodeId);
		final PeerAvailabilityUpdate current = updates.get(nodeId);
		if ((current == null && available)
				|| (current != null && current.available() == available)) {
			return Optional.empty();
		}

		final long version = logicalClock.updateAndGet(
				currentVersion -> Math.max(currentVersion + 1, System.currentTimeMillis()));
		final PeerAvailabilityUpdate update =
				new PeerAvailabilityUpdate(nodeId, available, version, properties.getNodeId());
		updates.put(nodeId, update);
		return Optional.of(update);
	}

	public synchronized boolean merge(final PeerAvailabilityUpdate incoming) {
		validateUpdate(incoming);
		logicalClock.accumulateAndGet(incoming.version(), Math::max);
		final PeerAvailabilityUpdate current = updates.get(incoming.nodeId());
		if (current != null && !isNewer(incoming, current)) {
			return false;
		}
		updates.put(incoming.nodeId(), incoming);
		return true;
	}

	public boolean isUnavailable(final String nodeId) {
		final PeerAvailabilityUpdate update = updates.get(nodeId);
		return update != null && !update.available();
	}

	public List<PeerAvailabilityUpdate> snapshot() {
		return updates.values().stream()
				.sorted(java.util.Comparator.comparing(PeerAvailabilityUpdate::nodeId))
				.toList();
	}

	private boolean isNewer(
			final PeerAvailabilityUpdate incoming,
			final PeerAvailabilityUpdate current) {
		final int versionComparison = Long.compare(incoming.version(), current.version());
		if (versionComparison != 0) {
			return versionComparison > 0;
		}
		final int reporterComparison =
				incoming.reporterNodeId().compareTo(current.reporterNodeId());
		if (reporterComparison != 0) {
			return reporterComparison > 0;
		}
		return Boolean.compare(incoming.available(), current.available()) > 0;
	}

	private void validateUpdate(final PeerAvailabilityUpdate update) {
		if (update == null || update.version() < 0
				|| update.reporterNodeId() == null || update.reporterNodeId().isBlank()) {
			throw new ClusterConfigException("Availability update is invalid.");
		}
		validateNodeId(update.nodeId());
	}

	private void validateNodeId(final String nodeId) {
		if (nodeId == null || nodeId.isBlank()) {
			throw new ClusterConfigException("Availability node ID must not be blank.");
		}
	}
}
