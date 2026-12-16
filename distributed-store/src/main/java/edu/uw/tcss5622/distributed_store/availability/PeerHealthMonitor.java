package edu.uw.tcss5622.distributed_store.availability;

import java.util.concurrent.ThreadLocalRandom;

import edu.uw.tcss5622.distributed_store.cluster.ClusterProperties;
import edu.uw.tcss5622.distributed_store.cluster.ClusterTopology;
import edu.uw.tcss5622.distributed_store.httpclient.PeerClient;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

@Slf4j
@Service
@RequiredArgsConstructor
public class PeerHealthMonitor {

	private final ClusterProperties properties;
	private final ClusterTopology topology;
	private final PeerClient peerClient;
	private final PeerAvailability availability;
	private final PeerAvailabilityCoordinator coordinator;

	@Scheduled(
			initialDelayString = "${kv.membership.gossip-initial-delay-ms:30000}",
			fixedDelayString = "${kv.membership.gossip-interval-ms:30000}")
	void checkPeer() {
		final var peers = topology.snapshot().configuration().members().stream()
				.filter(member -> !member.nodeId().equals(properties.getNodeId()))
				.toList();
		if (peers.isEmpty()) {
			return;
		}

		final String nodeId = peers.get(ThreadLocalRandom.current().nextInt(peers.size())).nodeId();
		try {
			peerClient.checkHealth(nodeId);
		} catch (final RuntimeException exception) {
			availability.observe(nodeId, false).ifPresent(update -> {
				log.debug("Peer {} is unavailable.", nodeId, exception);
				coordinator.publish(update);
			});
			return;
		}

		availability.observe(nodeId, true).ifPresent(coordinator::publish);
		try {
			coordinator.mergeAndPublish(
					peerClient.exchangeAvailability(nodeId, availability.snapshot()));
			availability.observe(nodeId, true).ifPresent(coordinator::publish);
		} catch (final RuntimeException exception) {
			log.debug("Could not synchronize availability with peer {}.", nodeId, exception);
		}
	}
}
