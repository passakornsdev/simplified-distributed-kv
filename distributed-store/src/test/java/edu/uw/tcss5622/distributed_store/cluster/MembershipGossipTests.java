package edu.uw.tcss5622.distributed_store.cluster;

import java.util.List;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.TimeUnit;

import edu.uw.tcss5622.distributed_store.httpclient.PeerClient;
import edu.uw.tcss5622.distributed_store.replication.ReplicaHandoffCoordinator;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.same;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import org.junit.jupiter.api.Test;

class MembershipGossipTests {

	@Test
	void joinsAllNonSelfSeedsConcurrentlyAndMergesEveryResponse() throws Exception {
		final ClusterProperties properties = new ClusterProperties();
		properties.setNodeId("node1");
		properties.getMembership().setSeedUrls(List.of(
				"http://node1:8080",
				"http://seed1:8080",
				"http://seed2:8080"));
		final ClusterMembership membership = mock(ClusterMembership.class);
		final PeerClient peerClient = mock(PeerClient.class);
		final ReplicaHandoffCoordinator handoff = mock(ReplicaHandoffCoordinator.class);
		final ClusterMember localMember = new ClusterMember("node1", "http://node1:8080", 1);
		final ClusterConfig firstConfiguration = new ClusterConfig(List.of(
				localMember,
				new ClusterMember("seed1", "http://seed1:8080", 1)));
		final ClusterConfig secondConfiguration = new ClusterConfig(List.of(
				localMember,
				new ClusterMember("seed2", "http://seed2:8080", 1)));
		final CyclicBarrier barrier = new CyclicBarrier(2);
		when(membership.localMember()).thenReturn(localMember);
		when(peerClient.join(anyString(), same(localMember))).thenAnswer(invocation -> {
			barrier.await(2, TimeUnit.SECONDS);
			final String seedUrl = invocation.getArgument(0);
			return seedUrl.equals("http://seed1:8080")
					? firstConfiguration
					: secondConfiguration;
		});
		when(membership.merge(any(ClusterConfig.class))).thenReturn(true, true);

		new MembershipGossip(properties, membership, peerClient, handoff).joinSeeds();

		verify(peerClient).join("http://seed1:8080", localMember);
		verify(peerClient).join("http://seed2:8080", localMember);
		verify(peerClient, never()).join("http://node1:8080", localMember);
		verify(membership, times(2)).merge(any(ClusterConfig.class));
		verify(handoff).requestRebalance();
	}

	@Test
	void startsSeedJoinOnlyOnceFromHealthChecks() {
		final ClusterProperties properties = new ClusterProperties();
		properties.setNodeId("node1");
		properties.getMembership().setSeedUrls(List.of(
				"http://node1:8080",
				"http://seed:8080"));
		final ClusterMembership membership = mock(ClusterMembership.class);
		final PeerClient peerClient = mock(PeerClient.class);
		final ReplicaHandoffCoordinator handoff = mock(ReplicaHandoffCoordinator.class);
		final ClusterMember localMember = new ClusterMember("node1", "http://node1:8080", 1);
		final ClusterConfig localConfiguration = new ClusterConfig(List.of(localMember));
		when(membership.localMember()).thenReturn(localMember);
		when(peerClient.join("http://seed:8080", localMember)).thenReturn(localConfiguration);
		when(membership.merge(localConfiguration)).thenReturn(false);

		final MembershipGossip gossip = new MembershipGossip(properties, membership, peerClient, handoff);

		gossip.joinSeedsOnFirstHealthCheck();
		gossip.joinSeedsOnFirstHealthCheck();
		verify(peerClient).join("http://seed:8080", localMember);
		verify(peerClient, never()).join("http://node1:8080", localMember);
	}

	@Test
	void retriesSeedJoinDuringAntiEntropyWhileStillAlone() {
		final ClusterProperties properties = new ClusterProperties();
		properties.setNodeId("node1");
		properties.getMembership().setSeedUrls(List.of("http://seed:8080"));
		final ClusterMembership membership = mock(ClusterMembership.class);
		final PeerClient peerClient = mock(PeerClient.class);
		final ReplicaHandoffCoordinator handoff = mock(ReplicaHandoffCoordinator.class);
		final ClusterMember localMember = new ClusterMember("node1", "http://node1:8080", 1);
		final ClusterConfig localConfiguration = new ClusterConfig(List.of(localMember));
		when(membership.configuration()).thenReturn(localConfiguration);
		when(membership.localMember()).thenReturn(localMember);
		when(peerClient.join("http://seed:8080", localMember)).thenReturn(localConfiguration);
		when(membership.merge(localConfiguration)).thenReturn(false);

		final MembershipGossip gossip = new MembershipGossip(properties, membership, peerClient, handoff);

		gossip.antiEntropy();
		gossip.antiEntropy();

		verify(peerClient, times(2)).join("http://seed:8080", localMember);
	}

	@Test
	void exchangesMembershipWithOneRandomPeer() {
		final ClusterProperties properties = new ClusterProperties();
		properties.setNodeId("node1");
		final ClusterMembership membership = mock(ClusterMembership.class);
		final PeerClient peerClient = mock(PeerClient.class);
		final ReplicaHandoffCoordinator handoff = mock(ReplicaHandoffCoordinator.class);
		final ClusterConfig localConfiguration = new ClusterConfig(List.of(
				new ClusterMember("node1", "http://node1:8080", 1),
				new ClusterMember("node2", "http://node2:8080", 1),
				new ClusterMember("node3", "http://node3:8080", 1)));
		final ClusterConfig remoteConfiguration = new ClusterConfig(List.of(
				new ClusterMember("node1", "http://node1:8080", 1),
				new ClusterMember("node2", "http://node2:8080", 1),
				new ClusterMember("node3", "http://node3:8080", 1),
				new ClusterMember("node4", "http://node4:8080", 1)));
		when(membership.configuration()).thenReturn(localConfiguration);
		when(peerClient.exchangeMembership(anyString(), same(localConfiguration)))
				.thenReturn(remoteConfiguration);
		when(membership.merge(remoteConfiguration)).thenReturn(true);

		new MembershipGossip(properties, membership, peerClient, handoff).antiEntropy();

		verify(peerClient).exchangeMembership(anyString(), same(localConfiguration));
		verify(membership).merge(remoteConfiguration);
		verify(handoff).requestRebalance();
	}

	@Test
	void doesNotRebalanceForUnchangedMembership() {
		final ClusterProperties properties = new ClusterProperties();
		properties.setNodeId("node1");
		final ClusterMembership membership = mock(ClusterMembership.class);
		final PeerClient peerClient = mock(PeerClient.class);
		final ReplicaHandoffCoordinator handoff = mock(ReplicaHandoffCoordinator.class);
		final ClusterConfig localConfiguration = new ClusterConfig(List.of(
				new ClusterMember("node1", "http://node1:8080", 1),
				new ClusterMember("node2", "http://node2:8080", 1)));
		when(membership.configuration()).thenReturn(localConfiguration);
		when(peerClient.exchangeMembership(anyString(), same(localConfiguration)))
				.thenReturn(localConfiguration);
		when(membership.merge(localConfiguration)).thenReturn(false);

		new MembershipGossip(properties, membership, peerClient, handoff).antiEntropy();

		verify(membership).merge(localConfiguration);
		verifyNoInteractions(handoff);
	}
}
