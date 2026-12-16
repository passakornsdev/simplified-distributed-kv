package edu.uw.tcss5622.distributed_store.api;

import edu.uw.tcss5622.distributed_store.cluster.MembershipGossip;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequiredArgsConstructor
public class HealthController {

	private final MembershipGossip membershipGossip;

	@GetMapping("/health/k8s")
	public ResponseEntity<Void> health() {
		membershipGossip.joinSeedsOnFirstHealthCheck();
		return ResponseEntity.ok().build();
	}
}
