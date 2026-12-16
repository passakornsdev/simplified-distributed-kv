package edu.uw.tcss5622.distributed_store.availability;

import java.util.List;

import edu.uw.tcss5622.distributed_store.cluster.ClusterConfig;
import edu.uw.tcss5622.distributed_store.cluster.ClusterMember;
import edu.uw.tcss5622.distributed_store.cluster.ClusterProperties;
import edu.uw.tcss5622.distributed_store.cluster.ClusterTopology;
import edu.uw.tcss5622.distributed_store.httpclient.PeerClient;
import edu.uw.tcss5622.distributed_store.replication.ReplicaHandoffCoordinator;
import edu.uw.tcss5622.distributed_store.ring.Md5HashFunction;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

import org.junit.jupiter.api.Test;

class PeerAvailabilityCoordinatorTests {

	@Test
	void broadcastsAvailabilityAndRequestsRebalanceWhenAnUnavailablePeerReturns() {
		final ClusterProperties properties = properties();
		final ClusterTopology topology = topology(properties);
		final PeerAvailability availability = new PeerAvailability(properties);
		final PeerClient peerClient = mock(PeerClient.class);
		final ReplicaHandoffCoordinator handoff = mock(ReplicaHandoffCoordinator.class);
		final PeerAvailabilityCoordinator coordinator = new PeerAvailabilityCoordinator(
				properties, topology, availability, peerClient, handoff);

		final PeerAvailabilityUpdate unavailable =
				availability.observe("node2", false).orElseThrow();
		coordinator.publish(unavailable);
		assertTrue(availability.isUnavailable("node2"));
		verify(peerClient, never()).broadcastAvailability(eq("node2"), any());
		verify(peerClient).broadcastAvailability(eq("node3"), eq(unavailable));
		verify(handoff, never()).requestRebalance();

		final PeerAvailabilityUpdate recovered =
				availability.observe("node2", true).orElseThrow();
		coordinator.publish(recovered);
		assertFalse(availability.isUnavailable("node2"));
		verify(peerClient).broadcastAvailability(eq("node2"), eq(recovered));
		verify(peerClient).broadcastAvailability(eq("node3"), eq(recovered));
		verify(handoff).requestRebalance();
	}

	@Test
	void ignoresStaleAvailabilityUpdates() {
		final PeerAvailability availability = new PeerAvailability(properties());
		final PeerAvailabilityUpdate unavailable =
				new PeerAvailabilityUpdate("node2", false, 20, "node3");
		final PeerAvailabilityUpdate staleRecovery =
				new PeerAvailabilityUpdate("node2", true, 19, "node1");

		assertTrue(availability.merge(unavailable));
		assertFalse(availability.merge(staleRecovery));
		assertTrue(availability.isUnavailable("node2"));
	}

	@Test
	void receivingRecoveryBroadcastRequestsLocalRebalance() {
		final ClusterProperties properties = properties();
		properties.setNodeId("node3");
		properties.getMembership().setSelfUrl("http://node3:8080");
		final ClusterTopology topology = topology(properties);
		final PeerAvailability availability = new PeerAvailability(properties);
		availability.merge(new PeerAvailabilityUpdate("node2", false, 20, "node1"));
		final PeerClient peerClient = mock(PeerClient.class);
		final ReplicaHandoffCoordinator handoff = mock(ReplicaHandoffCoordinator.class);
		final PeerAvailabilityCoordinator coordinator = new PeerAvailabilityCoordinator(
				properties, topology, availability, peerClient, handoff);
		final PeerAvailabilityUpdate recovered =
				new PeerAvailabilityUpdate("node2", true, 21, "node1");

		coordinator.mergeAndPublish(List.of(recovered));

		verify(handoff).requestRebalance();
		verify(peerClient).broadcastAvailability(eq("node1"), eq(recovered));
		verify(peerClient).broadcastAvailability(eq("node2"), eq(recovered));
	}

	private static ClusterProperties properties() {
		final ClusterProperties properties = new ClusterProperties();
		properties.setNodeId("node1");
		properties.getMembership().setSelfUrl("http://node1:8080");
		properties.getReplication().setN(2);
		properties.getReplication().setW(2);
		properties.getReplication().setR(1);
		return properties;
	}

	private static ClusterTopology topology(final ClusterProperties properties) {
		final ClusterTopology topology = new ClusterTopology(properties, new Md5HashFunction());
		topology.merge(new ClusterConfig(List.of(
				new ClusterMember("node1", "http://node1:8080", 1),
				new ClusterMember("node2", "http://node2:8080", 1),
				new ClusterMember("node3", "http://node3:8080", 1))));
		return topology;
	}
}
