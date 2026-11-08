package edu.uw.tcss5622.distributed_store.api;

import java.util.Map;

import edu.uw.tcss5622.distributed_store.cluster.ClusterConfig;
import edu.uw.tcss5622.distributed_store.cluster.ClusterMembership;
import edu.uw.tcss5622.distributed_store.store.KeyValueStore;
import lombok.extern.slf4j.Slf4j;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/internal")
@Slf4j
public class InternalQueryController {

	private final KeyValueStore store;
	private final ClusterMembership membership;

	public InternalQueryController(final KeyValueStore store, final ClusterMembership membership) {
		this.store = store;
		this.membership = membership;
	}

	@GetMapping("/kv")
	public Map<String, String> getAllLocalValues() {
		log.debug("Received local store snapshot request.");
		return store.all();
	}

	@GetMapping("/cluster/config")
	public ClusterConfig getClusterConfig() {
		return membership.configuration();
	}
}
