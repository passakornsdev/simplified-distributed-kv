package edu.uw.tcss5622.distributed_store.api;

import edu.uw.tcss5622.distributed_store.cluster.ClusterMembership;
import edu.uw.tcss5622.distributed_store.cluster.ClusterProperties;
import edu.uw.tcss5622.distributed_store.cluster.ClusterTopology;
import edu.uw.tcss5622.distributed_store.cluster.MembershipGossip;
import edu.uw.tcss5622.distributed_store.ring.Md5HashFunction;
import edu.uw.tcss5622.distributed_store.store.KeyValueStore;
import edu.uw.tcss5622.distributed_store.replication.ReplicaHandoffCoordinator;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class InternalControllerTests {

	private final KeyValueStore store = new KeyValueStore();
	private final ClusterMembership membership = controlPlane();
	private final ReplicaHandoffCoordinator handoff = mock(ReplicaHandoffCoordinator.class);
	private final MembershipGossip membershipGossip = mock(MembershipGossip.class);

	private final MockMvc mockMvc = MockMvcBuilders
			.standaloneSetup(
					new HealthController(membershipGossip),
					new InternalController(store, membership, handoff),
					new InternalQueryController(store, membership))
			.setControllerAdvice(new ApiExceptionHandler())
			.build();

	@Test
	void reportsThatTheNodeIsLive() throws Exception {
		mockMvc.perform(get("/internal/health"))
				.andExpect(status().isOk())
				.andExpect(content().string(""));
	}

	@Test
	void reportsKubernetesHealthForProbes() throws Exception {
		mockMvc.perform(get("/health/k8s"))
				.andExpect(status().isOk())
				.andExpect(content().string(""));

		verify(membershipGossip).joinSeedsOnFirstHealthCheck();
	}

	@Test
	void storesAndRetrievesReplicaValues() throws Exception {
		mockMvc.perform(put("/internal/kv/greeting")
				.contentType(MediaType.APPLICATION_JSON)
				.content("""
						{"value":"hello","timestamp":100,"origin":"node1"}
						"""))
				.andExpect(status().isOk())
				.andExpect(content().string(""));

		mockMvc.perform(get("/internal/kv/greeting"))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.value").value("hello"))
				.andExpect(jsonPath("$.timestamp").value(100))
				.andExpect(jsonPath("$.origin").value("node1"));
	}

	@Test
	void retrievesAllValuesStoredOnThisNode() throws Exception {
		putReplica("one", 100, "node1");
		mockMvc.perform(put("/internal/kv/second")
				.contentType(MediaType.APPLICATION_JSON)
				.content("""
						{"value":"two","timestamp":100,"origin":"node1"}
						"""))
				.andExpect(status().isOk());

		mockMvc.perform(get("/internal/kv"))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.greeting").value("one"))
				.andExpect(jsonPath("$.second").value("two"));
	}

	@Test
	void retrievesTheClusterConfiguration() throws Exception {
		mockMvc.perform(get("/internal/cluster/config"))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.members[0].nodeId").value("node1"));
	}

	@Test
	void keepsTheNewestReplicaValue() throws Exception {
		putReplica("newer", 200, "node1");
		putReplica("older", 100, "node2");
		putReplica("same-time-lower-origin", 200, "node0");
		putReplica("same-time-higher-origin", 200, "node2");

		mockMvc.perform(get("/internal/kv/greeting"))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.value").value("same-time-higher-origin"))
				.andExpect(jsonPath("$.timestamp").value(200))
				.andExpect(jsonPath("$.origin").value("node2"));
	}

	@Test
	void rejectsReplicaWritesWithMissingMetadata() throws Exception {
		mockMvc.perform(put("/internal/kv/greeting")
				.contentType(MediaType.APPLICATION_JSON)
				.content("""
						{"value":"hello","origin":"node1"}
						"""))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.error").value("Timestamp must be provided."));
	}

	@Test
	void acceptsJoinsOnAnyNode() throws Exception {
		mockMvc.perform(post("/internal/cluster/join")
				.contentType(MediaType.APPLICATION_JSON)
				.content("""
						{"nodeId":"node2","url":"http://node2:8080","incarnation":1}
						"""))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.members.length()").value(2));
	}

	private void putReplica(final String value, final long timestamp, final String origin) throws Exception {
		mockMvc.perform(put("/internal/kv/greeting")
				.contentType(MediaType.APPLICATION_JSON)
				.content("""
						{"value":"%s","timestamp":%d,"origin":"%s"}
						""".formatted(value, timestamp, origin)))
				.andExpect(status().isOk());
	}

	private static ClusterMembership controlPlane() {
		final ClusterProperties properties = new ClusterProperties();
		properties.setNodeId("node1");
		properties.getReplication().setN(1);
		properties.getReplication().setW(1);
		properties.getReplication().setR(1);
		properties.getMembership().setSelfUrl("http://node1:8080");
		final ClusterTopology topology = new ClusterTopology(properties, new Md5HashFunction());
		return new ClusterMembership(properties, topology);
	}
}
