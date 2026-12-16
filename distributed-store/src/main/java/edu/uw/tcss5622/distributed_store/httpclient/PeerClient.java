package edu.uw.tcss5622.distributed_store.httpclient;

import java.util.List;
import java.util.Map;
import java.util.Optional;

import edu.uw.tcss5622.distributed_store.cluster.ClusterConfig;
import edu.uw.tcss5622.distributed_store.cluster.ClusterMember;
import edu.uw.tcss5622.distributed_store.availability.PeerAvailabilityUpdate;
import edu.uw.tcss5622.distributed_store.store.VersionedValue;

public interface PeerClient {

	Optional<VersionedValue> getReplica(String nodeId, String key);
	Map<String, String> getLocalValues(String nodeId);
	void putReplica(String nodeId, String key, VersionedValue value);
	void checkHealth(String nodeId);
	void broadcastAvailability(String nodeId, PeerAvailabilityUpdate update);
	List<PeerAvailabilityUpdate> exchangeAvailability(
			String nodeId,
			List<PeerAvailabilityUpdate> updates);
	ClusterConfig join(String seedUrl, ClusterMember member);
	ClusterConfig exchangeMembership(String nodeId, ClusterConfig configuration);
}
