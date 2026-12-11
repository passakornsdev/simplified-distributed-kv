package edu.uw.tcss5622.distributed_store.cluster;

import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

@Slf4j
@Service
public class ClusterMembership {

	private final ClusterProperties properties;
	private final ClusterTopology topology;

	public ClusterMembership(final ClusterProperties properties, final ClusterTopology topology) {
		this.properties = properties;
		this.topology = topology;
	}

	public ClusterConfig configuration() {
		return topology.snapshot().configuration();
	}

	public JoinResult join(final ClusterMember member) {
		final boolean added = merge(new ClusterConfig(List.of(member)));
		return new JoinResult(configuration(), added);
	}

	public boolean merge(final ClusterConfig configuration) {
		final Set<String> existingNodeIds = configuration().members().stream()
				.map(ClusterMember::nodeId)
				.collect(Collectors.toSet());
		final Set<String> incomingNodeIds = configuration.members().stream()
				.map(ClusterMember::nodeId)
				.collect(Collectors.toSet());
		incomingNodeIds.removeAll(existingNodeIds);
		topology.merge(configuration);
		return !incomingNodeIds.isEmpty();
	}

	public ClusterMember localMember() {
		return configuration().members().stream()
				.filter(member -> member.nodeId().equals(properties.getNodeId()))
				.findFirst()
				.orElseThrow(() -> new ClusterConfigException("Local member is missing from membership."));
	}

	public record JoinResult(ClusterConfig configuration, boolean added) { }
}
