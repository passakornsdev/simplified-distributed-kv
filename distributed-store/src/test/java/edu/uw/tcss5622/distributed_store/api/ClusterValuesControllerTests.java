package edu.uw.tcss5622.distributed_store.api;

import java.util.List;
import java.util.Map;

import edu.uw.tcss5622.distributed_store.cluster.ClusterConfig;
import edu.uw.tcss5622.distributed_store.cluster.ClusterMember;
import edu.uw.tcss5622.distributed_store.cluster.ClusterMembership;
import edu.uw.tcss5622.distributed_store.cluster.ClusterProperties;
import edu.uw.tcss5622.distributed_store.cluster.ClusterTopology;
import edu.uw.tcss5622.distributed_store.cluster.PeerUnavailableException;
import edu.uw.tcss5622.distributed_store.httpclient.PeerClient;
import edu.uw.tcss5622.distributed_store.ring.Md5HashFunction;
import edu.uw.tcss5622.distributed_store.store.KeyValueStore;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import org.junit.jupiter.api.Test;

class ClusterValuesControllerTests {

	@Test
	void returnsLocalAndRemoteNodeValues() {
		final KeyValueStore store = new KeyValueStore();
		store.put("local", "one");
		final PeerClient peerClient = mock(PeerClient.class);
		when(peerClient.getLocalValues("node2")).thenReturn(Map.of("remote", "two"));

		final List<NodeValuesResponse> result = controller(store, peerClient).getNodeValues();

		assertEquals(List.of(
				NodeValuesResponse.available("node1", Map.of("local", "one")),
				NodeValuesResponse.available("node2", Map.of("remote", "two"))), result);
	}

	@Test
	void reportsUnavailableNodesInTheResponse() {
		final PeerClient peerClient = mock(PeerClient.class);
		when(peerClient.getLocalValues("node2")).thenThrow(new PeerUnavailableException("node2"));

		final List<NodeValuesResponse> result = controller(new KeyValueStore(), peerClient).getNodeValues();

		assertEquals("node2", result.get(1).nodeId());
		assertEquals("Node 'node2' returned an empty response.", result.get(1).error());
	}

	private ClusterValuesController controller(final KeyValueStore store, final PeerClient peerClient) {
		final ClusterProperties properties = new ClusterProperties();
		properties.setNodeId("node1");
		properties.getMembership().setSelfUrl("http://node1:8080");
		properties.getReplication().setN(1);
		properties.getReplication().setW(1);
		properties.getReplication().setR(1);
		final ClusterTopology topology = new ClusterTopology(properties, new Md5HashFunction());
		topology.merge(new ClusterConfig(List.of(
				new ClusterMember("node2", "http://node2:8080", 1))));
		return new ClusterValuesController(new ClusterMembership(properties, topology), store, peerClient);
	}
}
