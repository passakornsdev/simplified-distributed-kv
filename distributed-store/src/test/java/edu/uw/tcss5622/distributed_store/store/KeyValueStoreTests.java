package edu.uw.tcss5622.distributed_store.store;

import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import org.junit.jupiter.api.Test;

class KeyValueStoreTests {

	private final KeyValueStore store = new KeyValueStore();

	@Test
	void returnsStoredValue() {
		store.put("greeting", "hello");

		assertEquals("hello", store.get("greeting"));
	}

	@Test
	void replacesValueForExistingKey() {
		store.put("greeting", "hello");
		store.put("greeting", "hi");

		assertEquals("hi", store.get("greeting"));
	}

	@Test
	void assignsPhysicalTimestampsPerKey() {
		final long before = System.currentTimeMillis();
		store.put("first", "one");
		store.put("second", "two");

		final long firstTimestamp = store.getReplica("first").getTimestamp();
		final long secondTimestamp = store.getReplica("second").getTimestamp();
		assertEquals(true, firstTimestamp >= before);
		assertEquals(true, secondTimestamp >= firstTimestamp);
		store.put("first", "three");
		assertEquals(true, store.getReplica("first").getTimestamp() > secondTimestamp);
	}

	@Test
	void doesNotAdvanceClockAfterReceivingReplicaWrite() {
		final long before = System.currentTimeMillis();
		store.putReplica("remote", "value", 10L, "node2");
		store.put("local", "value");

		assertEquals(true, store.getReplica("local").getTimestamp() >= before);
		store.put("remote", "new-value");
		assertEquals(true, store.getReplica("remote").getTimestamp() > 10L);
	}

	@Test
	void rejectsBlankKeysAndValues() {
		assertThrows(StoreValidationException.class, () -> store.put(" ", "value"));
		assertThrows(StoreValidationException.class, () -> store.put("key", " "));
	}

	@Test
	void reportsMissingKeys() {
		assertThrows(KeyNotFoundException.class, () -> store.get("missing"));
	}

	@Test
	void returnsAllCurrentValues() {
		store.put("second", "two");
		store.put("first", "one");

		assertEquals(Map.of("first", "one", "second", "two"), store.all());
	}

	@Test
	void exposesVersionedSnapshotsAndRemovesKeys() {
		store.put("key", "value");

		assertEquals("value", store.snapshot().get("key").getValue());

		store.remove("key");
		assertThrows(KeyNotFoundException.class, () -> store.get("key"));
	}
}
