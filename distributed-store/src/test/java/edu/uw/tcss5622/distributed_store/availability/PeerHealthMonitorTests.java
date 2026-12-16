package edu.uw.tcss5622.distributed_store.availability;

import java.util.List;

import edu.uw.tcss5622.distributed_store.cluster.ClusterConfig;
import edu.uw.tcss5622.distributed_store.cluster.ClusterMember;
import edu.uw.tcss5622.distributed_store.cluster.ClusterProperties;
import edu.uw.tcss5622.distributed_store.cluster.ClusterTopology;
import edu.uw.tcss5622.distributed_store.cluster.PeerUnavailableException;
import edu.uw.tcss5622.distributed_store.httpclient.PeerClient;
import edu.uw.tcss5622.distributed_store.replication.ReplicaHandoffCoordinator;
import edu.uw.tcss5622.distributed_store.ring.Md5HashFunction;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.reset;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;

import org.junit.jupiter.api.Test;

class PeerHealthMonitorTests {

	@Test
	void requestsRebalanceOnlyWhenAnUnavailablePeerRecovers() {
		final ClusterProperties properties = new ClusterProperties();
		properties.setNodeId("node1");
		properties.getReplication().setN(2);
		properties.getReplication().setW(2);
		properties.getReplication().setR(1);
		properties.getMembership().setSelfUrl("http://node1:8080");
		final ClusterTopology topology = new ClusterTopology(properties, new Md5HashFunction());
		topology.merge(new ClusterConfig(List.of(
				new ClusterMember("node1", "http://node1:8080", 1),
				new ClusterMember("node2", "http://node2:8080", 1))));
		final PeerClient peerClient = mock(PeerClient.class);
		final ReplicaHandoffCoordinator handoff = mock(ReplicaHandoffCoordinator.class);
		final PeerAvailability availability = new PeerAvailability(properties);
		final PeerAvailabilityCoordinator coordinator = new PeerAvailabilityCoordinator(
				properties, topology, availability, peerClient, handoff);
		final PeerHealthMonitor monitor =
				new PeerHealthMonitor(properties, topology, peerClient, availability, coordinator);

		doThrow(new PeerUnavailableException("node2"))
				.when(peerClient).checkHealth("node2");
		monitor.checkPeer();
		verify(handoff, never()).requestRebalance();

		reset(peerClient);
		when(peerClient.exchangeAvailability(eq("node2"), anyList())).thenReturn(List.of());
		monitor.checkPeer();
		verify(handoff).requestRebalance();

		monitor.checkPeer();
		verify(handoff, times(1)).requestRebalance();
		verify(peerClient, times(2)).exchangeAvailability(eq("node2"), anyList());
	}

	@Test
	void probesOnlyOneRemoteMemberPerInterval() {
		final ClusterProperties properties = new ClusterProperties();
		properties.setNodeId("node1");
		properties.getReplication().setN(2);
		properties.getReplication().setW(2);
		properties.getReplication().setR(1);
		properties.getMembership().setSelfUrl("http://node1:8080");
		final ClusterTopology topology = new ClusterTopology(properties, new Md5HashFunction());
		topology.merge(new ClusterConfig(List.of(
				new ClusterMember("node1", "http://node1:8080", 1),
				new ClusterMember("node2", "http://node2:8080", 1),
				new ClusterMember("node3", "http://node3:8080", 1))));
		final PeerClient peerClient = mock(PeerClient.class);
		when(peerClient.exchangeAvailability(org.mockito.ArgumentMatchers.anyString(), anyList()))
				.thenReturn(List.of());
		final PeerAvailability availability = new PeerAvailability(properties);
		final PeerAvailabilityCoordinator coordinator = new PeerAvailabilityCoordinator(
				properties, topology, availability, peerClient,
				mock(ReplicaHandoffCoordinator.class));
		final PeerHealthMonitor monitor =
				new PeerHealthMonitor(properties, topology, peerClient, availability, coordinator);

		monitor.checkPeer();

		verify(peerClient, times(1)).checkHealth(org.mockito.ArgumentMatchers.anyString());
		verify(peerClient, never()).checkHealth("node1");
		verify(peerClient, times(1)).exchangeAvailability(
				org.mockito.ArgumentMatchers.anyString(), anyList());
	}

	@Test
	void successfulProbeOverridesAnOlderUnavailableSnapshot() {
		final ClusterProperties properties = new ClusterProperties();
		properties.setNodeId("node1");
		properties.getReplication().setN(2);
		properties.getReplication().setW(2);
		properties.getReplication().setR(1);
		properties.getMembership().setSelfUrl("http://node1:8080");
		final ClusterTopology topology = new ClusterTopology(properties, new Md5HashFunction());
		topology.merge(new ClusterConfig(List.of(
				new ClusterMember("node1", "http://node1:8080", 1),
				new ClusterMember("node2", "http://node2:8080", 1))));
		final PeerClient peerClient = mock(PeerClient.class);
		when(peerClient.exchangeAvailability(eq("node2"), anyList()))
				.thenReturn(List.of(new PeerAvailabilityUpdate(
						"node2", false, System.currentTimeMillis() + 1, "node3")));
		final PeerAvailability availability = new PeerAvailability(properties);
		final ReplicaHandoffCoordinator handoff = mock(ReplicaHandoffCoordinator.class);
		final PeerAvailabilityCoordinator coordinator = new PeerAvailabilityCoordinator(
				properties, topology, availability, peerClient, handoff);
		final PeerHealthMonitor monitor =
				new PeerHealthMonitor(properties, topology, peerClient, availability, coordinator);

		monitor.checkPeer();

		assertFalse(availability.isUnavailable("node2"));
		verify(handoff).requestRebalance();
	}
}
