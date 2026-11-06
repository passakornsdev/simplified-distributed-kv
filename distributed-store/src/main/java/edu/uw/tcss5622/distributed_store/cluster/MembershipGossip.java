package edu.uw.tcss5622.distributed_store.cluster;

import java.util.ArrayList;
import java.util.Collections;
import java.util.concurrent.ThreadLocalRandom;

import edu.uw.tcss5622.distributed_store.httpclient.PeerClient;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import lombok.extern.slf4j.Slf4j;

@Service
@Slf4j
public class MembershipGossip {

	private final ClusterProperties properties;
	private final ClusterMembership membership;
	private final PeerClient peerClient;

	public MembershipGossip(
			final ClusterProperties properties,
			final ClusterMembership membership,
			final PeerClient peerClient) {
		this.properties = properties;
		this.membership = membership;
		this.peerClient = peerClient;
	}

	@EventListener(ApplicationReadyEvent.class)
	void joinSeeds() {
		final var seedUrls = new ArrayList<>(properties.getMembership().getSeedUrls());
		Collections.shuffle(seedUrls, ThreadLocalRandom.current());
		for (final String seedUrl : seedUrls) {
			try {
				log.debug("Joining cluster through seed {}.", seedUrl);
				membership.merge(peerClient.join(seedUrl, membership.localMember()));
				log.debug("Joined cluster through seed {}.", seedUrl);
				return;
			} catch (final RuntimeException exception) {
				log.debug("Could not join cluster through seed {}.", seedUrl, exception);
			}
		}
	}

	// https://www.geeksforgeeks.org/distributed-systems/gossip-protocol-in-disrtibuted-systems/
	@Scheduled(fixedDelayString = "${kv.membership.gossip-interval-ms:3000}")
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
			log.debug("Exchanging membership with {} members with node {}.",
					configuration.members().size(), peer.nodeId());
			membership.merge(peerClient.exchangeMembership(peer.nodeId(), configuration));
			log.debug("Total Number of Nodes after gossip: {}", configuration.members().size());
		} catch (final RuntimeException exception) {
			log.debug("Could not exchange membership with node {}.", peer.nodeId(), exception);
		}
	}
}
