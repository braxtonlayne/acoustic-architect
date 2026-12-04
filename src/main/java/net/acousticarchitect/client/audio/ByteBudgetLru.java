package net.acousticarchitect.client.audio;

import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.function.Consumer;
import javax.annotation.Nullable;

/**
 * A least-recently-used map bounded by the total byte weight of its values. Inserting evicts the oldest entries until
 * the budget holds again, but never the entry just inserted (a single over-budget value is kept alone). Evicted and
 * cleared values go to the eviction callback. Thread-safe (all methods synchronized).
 */
public final class ByteBudgetLru<K, V> {
    private final long budgetBytes;
    private final Consumer<V> onEvict;
    private final LinkedHashMap<K, Entry<V>> map = new LinkedHashMap<>(16, 0.75f, true);
    private long bytes;

    private record Entry<V>(V value, long weight) {
    }

    public ByteBudgetLru(long budgetBytes, Consumer<V> onEvict) {
        if (budgetBytes <= 0) {
            throw new IllegalArgumentException("budget must be > 0: " + budgetBytes);
        }
        this.budgetBytes = budgetBytes;
        this.onEvict = onEvict;
    }

    /** The value for {@code key} (marking it most recently used), or null. */
    @Nullable
    public synchronized V get(K key) {
        Entry<V> e = map.get(key);
        return e == null ? null : e.value;
    }

    /** Adds or replaces a value and evicts older ones until the budget holds. */
    public synchronized void put(K key, V value, long weightBytes) {
        Entry<V> old = map.put(key, new Entry<>(value, Math.max(0L, weightBytes)));
        if (old != null) {
            bytes -= old.weight;
            if (old.value != value) {
                onEvict.accept(old.value);
            }
        }
        bytes += Math.max(0L, weightBytes);
        Iterator<Map.Entry<K, Entry<V>>> it = map.entrySet().iterator();
        while (bytes > budgetBytes && map.size() > 1 && it.hasNext()) {
            Map.Entry<K, Entry<V>> eldest = it.next();
            if (eldest.getKey().equals(key)) {
                continue; // the new entry is the most recent, so it is last; only reached for a one-entry map
            }
            it.remove();
            bytes -= eldest.getValue().weight;
            onEvict.accept(eldest.getValue().value);
        }
    }

    /** Corrects the weight of an existing entry (its real size is known only after it was prepared). */
    public synchronized void reweigh(K key, long weightBytes) {
        Entry<V> e = map.get(key);
        if (e != null) {
            bytes += Math.max(0L, weightBytes) - e.weight;
            map.put(key, new Entry<>(e.value, Math.max(0L, weightBytes)));
        }
    }

    /** Removes one entry (passing it to the eviction callback); false if it was not there. */
    public synchronized boolean remove(K key) {
        Entry<V> e = map.remove(key);
        if (e == null) {
            return false;
        }
        bytes -= e.weight;
        onEvict.accept(e.value);
        return true;
    }

    /** Evicts everything. */
    public synchronized void clear() {
        for (Entry<V> e : map.values()) {
            onEvict.accept(e.value);
        }
        map.clear();
        bytes = 0L;
    }

    public synchronized int size() {
        return map.size();
    }

    public synchronized long bytes() {
        return bytes;
    }

    public long budgetBytes() {
        return budgetBytes;
    }
}
