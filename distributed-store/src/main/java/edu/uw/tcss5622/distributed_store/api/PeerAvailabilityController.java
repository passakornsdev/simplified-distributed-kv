package edu.uw.tcss5622.distributed_store.api;

import java.util.List;

import edu.uw.tcss5622.distributed_store.availability.PeerAvailability;
import edu.uw.tcss5622.distributed_store.availability.PeerAvailabilityCoordinator;
import edu.uw.tcss5622.distributed_store.availability.PeerAvailabilityUpdate;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/internal/cluster/availability")
@RequiredArgsConstructor
public class PeerAvailabilityController {

	private final PeerAvailability availability;
	private final PeerAvailabilityCoordinator coordinator;

	@PutMapping
	public ResponseEntity<Void> update(@RequestBody final PeerAvailabilityUpdate update) {
		coordinator.mergeAndPublish(List.of(update));
		return ResponseEntity.ok().build();
	}

	@PutMapping("/sync")
	public List<PeerAvailabilityUpdate> synchronize(
			@RequestBody final List<PeerAvailabilityUpdate> updates) {
		coordinator.mergeAndPublish(updates);
		return availability.snapshot();
	}
}
