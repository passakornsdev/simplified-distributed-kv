package edu.uw.tcss5622.distributed_store.store;

import java.util.Collections;
import java.util.Map;
import java.util.TreeMap;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;
import java.util.concurrent.atomic.AtomicLong;

import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

@Slf4j
@Service
public class KeyValueStore {

	private final ConcurrentMap<String, VersionedValue> values = new ConcurrentHashMap<>();
	private final AtomicLong physicalClock = new AtomicLong();

	public String get(final String key) {
		validateKey(key);
		final VersionedValue value = values.get(key);
		if (value == null) {
			throw new KeyNotFoundException(key);
		}
		return value.getValue();
	}

	public String put(final String key, final String value) {
		validateKey(key);
		validateValue(value);
		values.put(key, new VersionedValue(value, nextTimestamp(key), ""));
		return value;
	}

	public void putReplica(final String key, final String value, final Long timestamp, final String origin) {
		validateKey(key);
		validateValue(value);
		validateTimestamp(timestamp);
		validateOrigin(origin);

		final VersionedValue replica = new VersionedValue(value, timestamp, origin);
		values.compute(key, (ignored, current) -> {
			if (current == null || replica.isNewerThan(current)) {
				return replica;
			}
			log.debug("Skipping stale replica write for key {} with timestamp {} from {}.",
					key, timestamp, origin);
			return current;
		});
	}

	public long nextTimestamp(final String key) {
		validateKey(key);
		final long now = System.currentTimeMillis();
		return physicalClock.updateAndGet(current -> Math.max(now, current + 1));
	}

	public VersionedValue getReplica(final String key) {
		validateKey(key);
		final VersionedValue value = values.get(key);
		if (value == null) {
			throw new KeyNotFoundException(key);
		}
		return value;
	}

	public Map<String, String> all() {
		final Map<String, String> snapshot = new TreeMap<>();
		values.forEach((key, value) -> snapshot.put(key, value.getValue()));
		return Collections.unmodifiableMap(snapshot);
	}

	public Map<String, VersionedValue> snapshot() {
		final Map<String, VersionedValue> snapshot = new TreeMap<>();
		values.forEach(snapshot::put);
		return Collections.unmodifiableMap(snapshot);
	}

	public void remove(final String key) {
		validateKey(key);
		values.remove(key);
	}

	public void validateKey(final String key) {
		if (key == null || key.isBlank()) {
			throw new StoreValidationException("Key must not be blank.");
		}
	}

	public void validateValue(final String value) {
		if (value == null || value.isBlank()) {
			throw new StoreValidationException("Value must not be blank.");
		}
	}

	private void validateTimestamp(final Long timestamp) {
		if (timestamp == null) {
			throw new StoreValidationException("Timestamp must be provided.");
		}
	}

	private void validateOrigin(final String origin) {
		if (origin == null || origin.isBlank()) {
			throw new StoreValidationException("Origin must not be blank.");
		}
	}
}
