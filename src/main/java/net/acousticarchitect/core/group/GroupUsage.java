package net.acousticarchitect.core.group;

import java.util.ArrayList;
import java.util.List;
import java.util.TreeMap;
import net.acousticarchitect.core.binding.AcousticBinding;
import net.acousticarchitect.core.zone.AcousticZone;

/** The groups of one dimension for {@code /acoustic group list} and name suggestions (off the hot path). */
public final class GroupUsage {
    /** One group: how many zones and bindings are in it, and whether it is switched on. */
    public record Row(String name, int zones, int bindings, boolean enabled) {
    }

    private GroupUsage() {
    }

    /**
     * Every group used by a zone or binding, plus every disabled group even if nothing uses it (so it can be found
     * and switched back on), sorted by name.
     */
    public static List<Row> tally(Iterable<AcousticZone> zones, Iterable<AcousticBinding> bindings,
                                  GroupState state) {
        TreeMap<String, int[]> counts = new TreeMap<>();
        for (AcousticZone zone : zones) {
            if (!zone.group().isEmpty()) {
                counts.computeIfAbsent(zone.group(), k -> new int[2])[0]++;
            }
        }
        for (AcousticBinding binding : bindings) {
            if (!binding.group().isEmpty()) {
                counts.computeIfAbsent(binding.group(), k -> new int[2])[1]++;
            }
        }
        for (String disabled : state.disabledGroups()) {
            counts.computeIfAbsent(disabled, k -> new int[2]);
        }
        List<Row> rows = new ArrayList<>(counts.size());
        counts.forEach((name, n) -> rows.add(new Row(name, n[0], n[1], state.isEnabled(name))));
        return rows;
    }

    /** True if any zone or binding is in {@code group}. */
    public static boolean inUse(Iterable<AcousticZone> zones, Iterable<AcousticBinding> bindings, String group) {
        for (AcousticZone zone : zones) {
            if (zone.group().equals(group)) {
                return true;
            }
        }
        for (AcousticBinding binding : bindings) {
            if (binding.group().equals(group)) {
                return true;
            }
        }
        return false;
    }
}
