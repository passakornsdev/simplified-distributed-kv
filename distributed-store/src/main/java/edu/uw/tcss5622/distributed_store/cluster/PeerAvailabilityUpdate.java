package edu.uw.tcss5622.distributed_store.cluster;

public record PeerAvailabilityUpdate(
		String nodeId,
		boolean available,
		long version,
		String reporterNodeId) { }
