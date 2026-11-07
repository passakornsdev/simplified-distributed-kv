package edu.uw.tcss5622.distributed_store.api;

import java.util.List;

import edu.uw.tcss5622.distributed_store.cluster.ClusterMembership;
import edu.uw.tcss5622.distributed_store.cluster.PeerConfigurationException;
import edu.uw.tcss5622.distributed_store.cluster.PeerRequestException;
import edu.uw.tcss5622.distributed_store.cluster.PeerUnavailableException;
import edu.uw.tcss5622.distributed_store.httpclient.PeerClient;
import edu.uw.tcss5622.distributed_store.store.KeyValueStore;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/cluster")
@RequiredArgsConstructor
public class ClusterValuesController {

	private final ClusterMembership membership;
	private final KeyValueStore store;
	private final PeerClient peerClient;

	@GetMapping("/values")
	public List<NodeValuesResponse> getNodeValues() {
		final String localNodeId = membership.localMember().nodeId();
		return membership.configuration().members().stream()
				.map(member -> member.nodeId().equals(localNodeId)
						? NodeValuesResponse.available(member.nodeId(), store.all())
						: getPeerValues(member.nodeId()))
				.toList();
	}

	private NodeValuesResponse getPeerValues(final String nodeId) {
		try {
			return NodeValuesResponse.available(nodeId, peerClient.getLocalValues(nodeId));
		} catch (final PeerUnavailableException | PeerRequestException | PeerConfigurationException exception) {
			return NodeValuesResponse.unavailable(nodeId, exception.getMessage());
		}
	}
}
