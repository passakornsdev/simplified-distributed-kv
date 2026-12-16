package edu.uw.tcss5622.distributed_store.availability;

import java.util.List;

import edu.uw.tcss5622.distributed_store.cluster.ClusterConfigException;
import edu.uw.tcss5622.distributed_store.cluster.ClusterMember;
import edu.uw.tcss5622.distributed_store.cluster.ClusterProperties;
import edu.uw.tcss5622.distributed_store.cluster.ClusterTopology;
import edu.uw.tcss5622.distributed_store.httpclient.PeerClient;
import edu.uw.tcss5622.distributed_store.replication.ReplicaHandoffCoordinator;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

@Slf4j
@Service
@RequiredArgsConstructor
public class PeerAvailabilityCoordinator {

	private final ClusterProperties properties;
	private final ClusterTopology topology;
	private final PeerAvailability availability;
	private final PeerClient peerClient;
	private final ReplicaHandoffCoordinator handoff;

	public void publish(final PeerAvailabilityUpdate update) {
		handle(update);
	}

	public void mergeAndPublish(final List<PeerAvailabilityUpdate> incoming) {
		if (incoming == null) {
			throw new ClusterConfigException("Availability updates must be provided.");
		}
		for (final PeerAvailabilityUpdate update : incoming) {
			if (availability.merge(update)) {
				handle(update);
			}
		}
	}

	private void handle(final PeerAvailabilityUpdate update) {
		if (update.available()) {
			handoff.requestRebalance();
		}
		broadcast(update);
	}

	private void broadcast(final PeerAvailabilityUpdate update) {
		for (final ClusterMember member : topology.snapshot().configuration().members()) {
			final String recipient = member.nodeId();
			if (recipient.equals(properties.getNodeId())
					|| (!update.available() && recipient.equals(update.nodeId()))
					|| availability.isUnavailable(recipient)) {
				continue;
			}
			try {
				peerClient.broadcastAvailability(recipient, update);
			} catch (final RuntimeException exception) {
				log.debug("Could not broadcast availability for node {} to {}.",
						update.nodeId(), recipient, exception);
			}
		}
	}
}
