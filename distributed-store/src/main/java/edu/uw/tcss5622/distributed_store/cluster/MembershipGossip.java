package edu.uw.tcss5622.distributed_store.cluster;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executors;
import java.util.concurrent.ThreadLocalRandom;
import java.util.concurrent.atomic.AtomicBoolean;

import edu.uw.tcss5622.distributed_store.httpclient.PeerClient;
import edu.uw.tcss5622.distributed_store.replication.ReplicaHandoffCoordinator;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

@Slf4j
@Service
@RequiredArgsConstructor
public class MembershipGossip {

	private final ClusterProperties properties;
	private final ClusterMembership membership;
	private final PeerClient peerClient;
	private final ReplicaHandoffCoordinator handoff;
	private final AtomicBoolean initialSeedJoinStarted = new AtomicBoolean();

	public void joinSeedsOnFirstHealthCheck() {
		if (initialSeedJoinStarted.compareAndSet(false, true)) {
			joinSeeds();
		}
	}

	void joinSeeds() {
		final ClusterMember localMember = membership.localMember();
		final var seedUrls = new ArrayList<>(properties.getMembership().getSeedUrls());
		seedUrls.removeIf(localMember.url()::equals);
		try (var executor = Executors.newVirtualThreadPerTaskExecutor()) {
			final List<CompletableFuture<SeedJoinResult>> attempts = seedUrls.stream()
					.map(seedUrl -> CompletableFuture.supplyAsync(() -> {
						try {
							log.debug("Joining cluster through seed {}.", seedUrl);
							final ClusterConfig configuration = peerClient.join(seedUrl, localMember);
							log.debug("Joined cluster through seed {}.", seedUrl);
							return new SeedJoinResult(seedUrl, Optional.of(configuration));
						} catch (final RuntimeException exception) {
							log.debug("Could not join cluster through seed {}.", seedUrl, exception);
							return new SeedJoinResult(seedUrl, Optional.empty());
						}
					}, executor))
					.toList();

			CompletableFuture.allOf(attempts.toArray(CompletableFuture[]::new)).join();
			boolean membershipChanged = false;
			for (final CompletableFuture<SeedJoinResult> attempt : attempts) {
				final SeedJoinResult result = attempt.join();
				final Optional<ClusterConfig> configuration = result.configuration();
				if (configuration.isPresent()) {
					try {
						if (membership.merge(configuration.orElseThrow())) {
							membershipChanged = true;
						}
					} catch (final RuntimeException exception) {
						log.debug("Could not merge membership returned by seed {}.", result.seedUrl(), exception);
					}
				}
			}
			if (membershipChanged) {
				handoff.requestRebalance();
			}
		}
	}

	private record SeedJoinResult(String seedUrl, Optional<ClusterConfig> configuration) { }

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
