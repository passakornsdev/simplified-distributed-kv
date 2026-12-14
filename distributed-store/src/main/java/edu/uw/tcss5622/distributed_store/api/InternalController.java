package edu.uw.tcss5622.distributed_store.api;

import edu.uw.tcss5622.distributed_store.cluster.ClusterConfig;
import edu.uw.tcss5622.distributed_store.cluster.ClusterMember;
import edu.uw.tcss5622.distributed_store.cluster.ClusterMembership;
import edu.uw.tcss5622.distributed_store.store.KeyValueStore;
import edu.uw.tcss5622.distributed_store.replication.ReplicaHandoffCoordinator;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@Slf4j
@RestController
@RequestMapping("/internal")
@RequiredArgsConstructor
public class InternalController {

	private final KeyValueStore store;
	private final ClusterMembership membership;
	private final ReplicaHandoffCoordinator handoff;

	@GetMapping("/health")
	public ResponseEntity<Void> health() {
		return ResponseEntity.ok().build();
	}

	@PutMapping("/kv/{key}")
	public ResponseEntity<Void> putReplica(
			@PathVariable final String key,
			@RequestBody final ReplicaWrite replica) {
		log.debug("Received replica write for key {}.", key);
		store.putReplica(key, replica.value(), replica.timestamp(), replica.origin());
		return ResponseEntity.ok().build();
	}

	@GetMapping("/kv/{key}")
	public ReplicaValue getReplica(@PathVariable final String key) {
		log.debug("Received replica read for key {}.", key);
		return ReplicaValue.from(store.getReplica(key));
	}

	@PostMapping("/cluster/join")
	public ClusterConfig joinCluster(@RequestBody final ClusterMember member) {
		final ClusterMembership.JoinResult result = membership.join(member);
		if (result.changed()) {
			handoff.requestRebalance();
		}
		return result.configuration();
	}

	@PutMapping("/cluster/gossip")
	public ClusterConfig exchangeMembership(@RequestBody final ClusterConfig configuration) {
		if (membership.merge(configuration)) {
			handoff.requestRebalance();
		}
		return membership.configuration();
	}
}
