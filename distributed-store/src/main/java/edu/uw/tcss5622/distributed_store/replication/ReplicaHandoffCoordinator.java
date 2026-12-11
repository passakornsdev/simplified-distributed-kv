package edu.uw.tcss5622.distributed_store.replication;

import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.atomic.AtomicBoolean;

import edu.uw.tcss5622.distributed_store.cluster.ClusterProperties;
import edu.uw.tcss5622.distributed_store.cluster.ClusterTopology;
import edu.uw.tcss5622.distributed_store.httpclient.PeerClient;
import edu.uw.tcss5622.distributed_store.ring.ConsistentHashRing;
import edu.uw.tcss5622.distributed_store.store.KeyValueStore;
import edu.uw.tcss5622.distributed_store.store.VersionedValue;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

@Slf4j
@Service
@RequiredArgsConstructor
public class ReplicaHandoffCoordinator {

	private final KeyValueStore store;
	private final ClusterProperties properties;
	private final ClusterTopology topology;
	private final PeerClient peerClient;
	private final ExecutorService executor;
	private final AtomicBoolean running = new AtomicBoolean(false);
	private final AtomicBoolean retryPending = new AtomicBoolean(false);
	private int retryAttempts;

	public void requestRebalance() {
		retryPending.set(true);
		retryAttempts = 0;
		executor.submit(this::runRebalance);
	}

	@Scheduled(fixedDelayString = "${kv.membership.gossip-interval-ms:3000}")
	void retryRebalance() {
		if (retryPending.get()
				&& retryAttempts < properties.getMembership().getMaxRebalanceRetries()) {
			runRebalance();
		}
	}

	private void runRebalance() {
		if (!running.compareAndSet(false, true)) {
			return;
		}
		retryAttempts++;
		try {
			final boolean failed = rebalanceInternal();
			retryPending.set(failed);
			if (!failed) {
				retryAttempts = 0;
				log.debug("Replica handoff completed.");
			} else if (retryAttempts >= properties.getMembership().getMaxRebalanceRetries()) {
				log.warn("Replica handoff exhausted its retry limit after {} attempts.",
						retryAttempts);
				retryPending.set(false);
			}
		} finally {
			running.set(false);
		}
	}

	public void rebalance() {
		final boolean failed = rebalanceInternal();
		retryPending.set(failed);
		if (!failed) {
			retryAttempts = 0;
			log.debug("Replica handoff completed.");
		}
	}

	private boolean rebalanceInternal() {
		final ConsistentHashRing ring = topology.snapshot().ring();
		if (ring == null) {
			retryPending.set(true);
			return true;
		}

		boolean failed = false;
		final int replicaCount = properties.getReplication().getN();
		final String localNodeId = properties.getNodeId();

		for (final var entry : store.snapshot().entrySet()) {
			final String key = entry.getKey();
			final VersionedValue value = entry.getValue();
			final List<String> targets = ring.preferenceList(key, replicaCount);
			int acknowledgements = 0;

			for (final String nodeId : targets) {
				try {
					if (nodeId.equals(localNodeId)) {
						store.putReplica(key, value.getValue(), value.getTimestamp(), value.getOrigin());
					} else {
						peerClient.putReplica(nodeId, key, value);
					}
					acknowledgements++;
				} catch (final RuntimeException exception) {
					log.debug("Replica handoff to node {} failed for key {}.", nodeId, key, exception);
				}
			}

			if (acknowledgements < targets.size()) {
				failed = true;
				continue;
			}

			if (!targets.contains(localNodeId)) {
				store.remove(key);
				log.debug("Drained key {} from local node {} after handoff.", key, localNodeId);
			}
		}
		return failed;
	}
}
