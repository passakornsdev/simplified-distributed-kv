package edu.uw.tcss5622.distributed_store.cluster;

import java.util.List;

import edu.uw.tcss5622.distributed_store.ring.Md5HashFunction;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class ClusterMembershipTests {

	@Test
	void acceptsJoinsWithoutALeader() {
		final ClusterMembership membership = membership("node1");

		final ClusterMembership.JoinResult result = membership.join(
				new ClusterMember("node2", "http://node2:8080", 1));

		assertEquals(List.of(
				membership.localMember(),
				new ClusterMember("node2", "http://node2:8080", 1)),
				result.configuration().members());
		assertTrue(result.changed());
	}

	@Test
	void advancesIncarnationWhenAnExistingMemberRejoins() {
		final ClusterMembership membership = membership("node1");
		membership.join(new ClusterMember("node2", "http://node2:8080", 1));

		final ClusterMembership.JoinResult result = membership.join(
				new ClusterMember("node2", "http://node2:8080", 1));

		assertTrue(result.changed());
		assertEquals(2, result.configuration().members().get(1).incarnation());
	}

	@Test
	void reportsNoChangeForDuplicateGossip() {
		final ClusterMembership membership = membership("node1");
		final ClusterConfig configuration = new ClusterConfig(List.of(
				membership.localMember(),
				new ClusterMember("node2", "http://node2:8080", 1)));
		membership.merge(configuration);

		assertFalse(membership.merge(configuration));
	}

	@Test
	void reportsChangedIncarnationForExistingMember() {
		final ClusterMembership membership = membership("node1");
		membership.join(new ClusterMember("node2", "http://node2:8080", 1));

		assertTrue(membership.merge(new ClusterConfig(List.of(
				new ClusterMember("node2", "http://node2:8080", 2)))));
		assertFalse(membership.merge(new ClusterConfig(List.of(
				new ClusterMember("node2", "http://node2:8080", 2)))));
	}

	@Test
	void retainsTheNewestMemberIncarnationDuringGossip() {
		final ClusterMembership membership = membership("node1");
		membership.merge(new ClusterConfig(List.of(
				new ClusterMember("node2", "http://old-node2:8080", 1))));

		membership.merge(new ClusterConfig(List.of(
				new ClusterMember("node2", "http://node2:8080", 2))));

		assertEquals("http://node2:8080", membership.configuration().members().get(1).url());
	}

	private ClusterMembership membership(final String nodeId) {
		final ClusterProperties properties = new ClusterProperties();
		properties.setNodeId(nodeId);
		properties.getMembership().setSelfUrl("http://" + nodeId + ":8080");
		properties.getReplication().setN(1);
		properties.getReplication().setW(1);
		properties.getReplication().setR(1);
		return new ClusterMembership(properties, new ClusterTopology(properties, new Md5HashFunction()));
	}
}
