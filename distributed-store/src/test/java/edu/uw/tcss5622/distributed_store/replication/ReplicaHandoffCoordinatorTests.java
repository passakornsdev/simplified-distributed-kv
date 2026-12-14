package edu.uw.tcss5622.distributed_store.replication;

import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import edu.uw.tcss5622.distributed_store.cluster.ClusterConfig;
import edu.uw.tcss5622.distributed_store.cluster.ClusterMember;
import edu.uw.tcss5622.distributed_store.cluster.ClusterProperties;
import edu.uw.tcss5622.distributed_store.cluster.ClusterTopology;
import edu.uw.tcss5622.distributed_store.httpclient.PeerClient;
import edu.uw.tcss5622.distributed_store.ring.Md5HashFunction;
import edu.uw.tcss5622.distributed_store.store.KeyValueStore;
import edu.uw.tcss5622.distributed_store.store.VersionedValue;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

class ReplicaHandoffCoordinatorTests {

	private final ExecutorService executor = Executors.newVirtualThreadPerTaskExecutor();

	@AfterEach
	void closeExecutor() {
		executor.close();
	}

	@Test
	void transfersAndDrainsKeyToNewPrimaryReplica() {
		final KeyValueStore store = new KeyValueStore();
		final ClusterProperties properties = properties("node1");
		final ClusterTopology topology = topology(properties);
		topology.merge(new ClusterConfig(List.of(
				new ClusterMember("node1", "http://node1:8080", 1),
				new ClusterMember("node2", "http://node2:8080", 1))));
		final String key = keyOwnedBy(topology, "node2");
		store.put(key, "value");
		final PeerClient peerClient = mock(PeerClient.class);
		final ReplicaHandoffCoordinator handoff =
				new ReplicaHandoffCoordinator(store, properties, topology, peerClient, executor);

		handoff.rebalance();

		verify(peerClient).putReplica(
				org.mockito.ArgumentMatchers.eq("node2"),
				org.mockito.ArgumentMatchers.eq(key),
				org.mockito.ArgumentMatchers.any(VersionedValue.class));
		assertThrows(RuntimeException.class, () -> store.get(key));
	}

	@Test
	void retainsKeyWhenLocalNodeRemainsInPreferenceList() {
		final KeyValueStore store = new KeyValueStore();
		final ClusterProperties properties = properties("node1");
		final ClusterTopology topology = topology(properties);
		topology.merge(new ClusterConfig(List.of(
				new ClusterMember("node1", "http://node1:8080", 1),
				new ClusterMember("node2", "http://node2:8080", 1))));
		final String key = keyOwnedBy(topology, "node1");
		store.put(key, "value");
		final PeerClient peerClient = mock(PeerClient.class);
		final ReplicaHandoffCoordinator handoff =
				new ReplicaHandoffCoordinator(store, properties, topology, peerClient, executor);

		handoff.rebalance();

		assertTrue(store.get(key).equals("value"));
	}

	@Test
	void sendsOnlyKeysAssignedToEachPeerInThePreferenceList() {
		final KeyValueStore store = new KeyValueStore();
		final ClusterProperties properties = properties("node1");
		properties.getReplication().setN(2);
		properties.getReplication().setW(2);
		properties.getReplication().setR(1);
		final ClusterTopology topology = topology(properties);
		topology.merge(new ClusterConfig(List.of(
				new ClusterMember("node1", "http://node1:8080", 1),
				new ClusterMember("node2", "http://node2:8080", 1),
				new ClusterMember("node3", "http://node3:8080", 1))));
		String assignedToNode2 = null;
		String notAssignedToNode2 = null;
		for (int index = 0; index < 10_000
				&& (assignedToNode2 == null || notAssignedToNode2 == null); index++) {
			final String key = "recovery-key-" + index;
			if (topology.snapshot().ring().preferenceList(key, 2).contains("node2")) {
				assignedToNode2 = key;
			} else {
				notAssignedToNode2 = key;
			}
		}
		assertTrue(assignedToNode2 != null);
		assertTrue(notAssignedToNode2 != null);
		store.put(assignedToNode2, "assigned");
		store.put(notAssignedToNode2, "not-assigned");
		final PeerClient peerClient = mock(PeerClient.class);
		final ReplicaHandoffCoordinator handoff =
				new ReplicaHandoffCoordinator(store, properties, topology, peerClient, executor);

		handoff.rebalance();

		verify(peerClient).putReplica(
				org.mockito.ArgumentMatchers.eq("node2"),
				org.mockito.ArgumentMatchers.eq(assignedToNode2),
				org.mockito.ArgumentMatchers.any(VersionedValue.class));
		verify(peerClient, org.mockito.Mockito.never()).putReplica(
				org.mockito.ArgumentMatchers.eq("node2"),
				org.mockito.ArgumentMatchers.eq(notAssignedToNode2),
				org.mockito.ArgumentMatchers.any(VersionedValue.class));
	}

	@Test
	void retriesFailedPeerTransfer() {
		final KeyValueStore store = new KeyValueStore();
		final ClusterProperties properties = properties("node1");
		final ClusterTopology topology = topology(properties);
		topology.merge(new ClusterConfig(List.of(
				new ClusterMember("node1", "http://node1:8080", 1),
				new ClusterMember("node2", "http://node2:8080", 1))));
		final String key = keyOwnedBy(topology, "node2");
		store.put(key, "value");
		final PeerClient peerClient = mock(PeerClient.class);
		doThrow(new RuntimeException("peer unavailable"))
				.doNothing()
				.when(peerClient)
				.putReplica(org.mockito.ArgumentMatchers.eq("node2"),
						org.mockito.ArgumentMatchers.eq(key),
						org.mockito.ArgumentMatchers.any(VersionedValue.class));
		final ReplicaHandoffCoordinator handoff =
				new ReplicaHandoffCoordinator(store, properties, topology, peerClient, executor);

		handoff.rebalance();
		assertTrue(store.snapshot().containsKey(key));

		handoff.rebalance();
		assertFalse(store.snapshot().containsKey(key));
	}

	@Test
	void stopsRetryingAfterConfiguredLimit() {
		final KeyValueStore store = new KeyValueStore();
		final ClusterProperties properties = properties("node1");
		properties.getMembership().setMaxRebalanceRetries(2);
		final ClusterTopology topology = topology(properties);
		topology.merge(new ClusterConfig(List.of(
				new ClusterMember("node1", "http://node1:8080", 1),
				new ClusterMember("node2", "http://node2:8080", 1))));
		final String key = keyOwnedBy(topology, "node2");
		store.put(key, "value");
		final PeerClient peerClient = mock(PeerClient.class);
		doThrow(new RuntimeException("peer unavailable"))
				.when(peerClient)
				.putReplica(org.mockito.ArgumentMatchers.eq("node2"),
						org.mockito.ArgumentMatchers.eq(key),
						org.mockito.ArgumentMatchers.any(VersionedValue.class));
		final ReplicaHandoffCoordinator handoff =
				new ReplicaHandoffCoordinator(store, properties, topology, peerClient, executor);

		handoff.rebalance();
		handoff.retryRebalance();
		handoff.retryRebalance();
		handoff.retryRebalance();

		verify(peerClient, times(3)).putReplica(
				org.mockito.ArgumentMatchers.eq("node2"),
				org.mockito.ArgumentMatchers.eq(key),
				org.mockito.ArgumentMatchers.any(VersionedValue.class));
		assertTrue(store.snapshot().containsKey(key));
	}

	private static String keyOwnedBy(final ClusterTopology topology, final String nodeId) {
		for (int index = 0; index < 1000; index++) {
			final String key = "handoff-key-" + index;
			if (topology.snapshot().ring().preferenceList(key, 1).getFirst().equals(nodeId)) {
				return key;
			}
		}
		throw new AssertionError("Could not find key owned by " + nodeId);
	}

	private static ClusterProperties properties(final String nodeId) {
		final ClusterProperties properties = new ClusterProperties();
		properties.setNodeId(nodeId);
		properties.getMembership().setSelfUrl("http://" + nodeId + ":8080");
		properties.getReplication().setN(1);
		properties.getReplication().setW(1);
		properties.getReplication().setR(1);
		return properties;
	}

	private static ClusterTopology topology(final ClusterProperties properties) {
		return new ClusterTopology(properties, new Md5HashFunction());
	}
}
