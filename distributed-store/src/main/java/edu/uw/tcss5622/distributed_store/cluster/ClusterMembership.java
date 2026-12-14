package edu.uw.tcss5622.distributed_store.cluster;

import java.util.List;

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
		final ClusterMember existing = configuration().members().stream()
				.filter(current -> current.nodeId().equals(member.nodeId()))
				.findFirst()
				.orElse(null);
		final ClusterMember joiningMember = existing == null
				? member
				: new ClusterMember(
						member.nodeId(),
						member.url(),
						Math.max(member.incarnation(), Math.incrementExact(existing.incarnation())));
		final boolean changed = merge(new ClusterConfig(List.of(joiningMember)));
		return new JoinResult(configuration(), changed);
	}

	public boolean merge(final ClusterConfig configuration) {
		return topology.merge(configuration);
	}

	public ClusterMember localMember() {
		return configuration().members().stream()
				.filter(member -> member.nodeId().equals(properties.getNodeId()))
				.findFirst()
				.orElseThrow(() -> new ClusterConfigException("Local member is missing from membership."));
	}

	public record JoinResult(ClusterConfig configuration, boolean changed) { }
}
