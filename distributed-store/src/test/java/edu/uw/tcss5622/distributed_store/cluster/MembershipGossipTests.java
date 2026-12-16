package edu.uw.tcss5622.distributed_store.cluster;

import java.time.Duration;
import java.time.Instant;
import java.util.List;

import edu.uw.tcss5622.distributed_store.httpclient.PeerClient;
import edu.uw.tcss5622.distributed_store.replication.ReplicaHandoffCoordinator;
import org.mockito.ArgumentCaptor;
import org.springframework.scheduling.TaskScheduler;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.same;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import org.junit.jupiter.api.Test;

class MembershipGossipTests {

	@Test
	void schedulesInitialSeedJoinTenSecondsAfterApplicationReady() {
		final ClusterProperties properties = new ClusterProperties();
		properties.setNodeId("node1");
		properties.getMembership().setSeedUrls(List.of("http://seed:8080"));
		final ClusterMembership membership = mock(ClusterMembership.class);
		final PeerClient peerClient = mock(PeerClient.class);
		final ReplicaHandoffCoordinator handoff = mock(ReplicaHandoffCoordinator.class);
		final TaskScheduler taskScheduler = mock(TaskScheduler.class);
		final ClusterMember localMember = new ClusterMember("node1", "http://node1:8080", 1);
		final ClusterConfig localConfiguration = new ClusterConfig(List.of(localMember));
		when(membership.localMember()).thenReturn(localMember);
		when(peerClient.join("http://seed:8080", localMember)).thenReturn(localConfiguration);
		when(membership.merge(localConfiguration)).thenReturn(false);

		final MembershipGossip gossip = new MembershipGossip(properties, membership, peerClient, handoff, taskScheduler);
		final Instant readyAt = Instant.now();
		gossip.scheduleInitialSeedJoin();

		final ArgumentCaptor<Runnable> taskCaptor = ArgumentCaptor.forClass(Runnable.class);
		final ArgumentCaptor<Instant> startTimeCaptor = ArgumentCaptor.forClass(Instant.class);
		verify(taskScheduler).schedule(taskCaptor.capture(), startTimeCaptor.capture());
		final Duration delay = Duration.between(readyAt, startTimeCaptor.getValue());
		assertTrue(delay.compareTo(Duration.ofSeconds(10)) >= 0);
		assertTrue(delay.compareTo(Duration.ofSeconds(11)) < 0);
		verify(peerClient, never()).join(anyString(), any());

		taskCaptor.getValue().run();
		verify(peerClient).join("http://seed:8080", localMember);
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

		new MembershipGossip(properties, membership, peerClient, handoff, mock(TaskScheduler.class)).antiEntropy();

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

		new MembershipGossip(properties, membership, peerClient, handoff, mock(TaskScheduler.class)).antiEntropy();

		verify(membership).merge(localConfiguration);
		verifyNoInteractions(handoff);
	}
}
