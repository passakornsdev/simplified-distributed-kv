package edu.uw.tcss5622.distributed_store.cluster;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.concurrent.ThreadLocalRandom;

import edu.uw.tcss5622.distributed_store.httpclient.PeerClient;
import edu.uw.tcss5622.distributed_store.replication.ReplicaHandoffCoordinator;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.scheduling.TaskScheduler;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

@Slf4j
@Service
@RequiredArgsConstructor
public class MembershipGossip {

	private static final Duration INITIAL_SEED_JOIN_DELAY = Duration.ofSeconds(10);

	private final ClusterProperties properties;
	private final ClusterMembership membership;
	private final PeerClient peerClient;
	private final ReplicaHandoffCoordinator handoff;
	private final TaskScheduler taskScheduler;

	@EventListener(ApplicationReadyEvent.class)
	void scheduleInitialSeedJoin() {
		taskScheduler.schedule(
				this::joinSeeds,
				Instant.now().plus(INITIAL_SEED_JOIN_DELAY));
	}

	void joinSeeds() {
		final var seedUrls = new ArrayList<>(properties.getMembership().getSeedUrls());
		Collections.shuffle(seedUrls, ThreadLocalRandom.current());
		for (final String seedUrl : seedUrls) {
			try {
				log.debug("Joining cluster through seed {}.", seedUrl);
				if (membership.merge(peerClient.join(seedUrl, membership.localMember()))) {
					handoff.requestRebalance();
				}
				log.debug("Joined cluster through seed {}.", seedUrl);
				return;
			} catch (final RuntimeException exception) {
				log.debug("Could not join cluster through seed {}.", seedUrl, exception);
			}
		}
	}

	// https://www.geeksforgeeks.org/distributed-systems/gossip-protocol-in-disrtibuted-systems/
	@Scheduled(
			initialDelayString = "${kv.membership.gossip-initial-delay-ms:30000}",
			fixedDelayString = "${kv.membership.gossip-interval-ms:3000}")
	void antiEntropy() {
		if (membership.configuration().members().size() == 1) {
			joinSeeds();
		}
		final ClusterConfig configuration = membership.configuration();
		final var peers = configuration.members().stream()
				.filter(member -> !member.nodeId().equals(properties.getNodeId()))
				.toList();
		if (peers.isEmpty()) return;
		final ClusterMember peer = peers.get(ThreadLocalRandom.current().nextInt(peers.size()));
		try {
			if (membership.merge(peerClient.exchangeMembership(peer.nodeId(), configuration))) {
				handoff.requestRebalance();
			}
		} catch (final RuntimeException exception) {
			log.debug("Could not exchange membership with node {}.", peer.nodeId(), exception);
		}
	}
}
