package net.acousticarchitect.core;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import net.acousticarchitect.core.binding.AcousticBinding;
import net.acousticarchitect.core.binding.BindingTarget;
import net.acousticarchitect.core.binding.BindingTrigger;
import net.acousticarchitect.core.group.GroupState;
import net.acousticarchitect.core.group.GroupUsage;
import net.acousticarchitect.core.zone.AcousticZone;
import net.acousticarchitect.core.zone.ZoneShape;
import net.minecraft.core.BlockPos;
import org.junit.jupiter.api.Test;

/** {@code /acoustic group list}: counts per group, disabled groups that nothing uses, sorted by name. */
class GroupUsageTest {
    private static AcousticZone zone(String group) {
        return AcousticZone.create(Fixtures.OWNER, "A", new ZoneShape.Box(BlockPos.ZERO, new BlockPos(3, 3, 3)))
                .withGroup(group);
    }

    private static AcousticBinding binding(String group) {
        return AcousticBinding.create(Fixtures.OWNER, "A", new BindingTarget.Block(0L),
                BindingTrigger.BLOCK_INTERACT.bit()).withGroup(group);
    }

    @Test
    void tallySortsAndCounts() {
        GroupState state = new GroupState();
        state.setEnabled("village", false);
        state.setEnabled("forgotten", false);
        List<AcousticZone> zones = List.of(zone("village"), zone("village"), zone(""), zone("caves"));
        List<AcousticBinding> bindings = List.of(binding("village"), binding("boss"), binding(""));
        List<GroupUsage.Row> rows = GroupUsage.tally(zones, bindings, state);
        assertEquals(List.of(
                new GroupUsage.Row("boss", 0, 1, true),
                new GroupUsage.Row("caves", 1, 0, true),
                new GroupUsage.Row("forgotten", 0, 0, false),
                new GroupUsage.Row("village", 2, 1, false)), rows);
        assertTrue(GroupUsage.inUse(zones, bindings, "boss"));
        assertTrue(GroupUsage.inUse(zones, bindings, "caves"));
        assertFalse(GroupUsage.inUse(zones, bindings, "forgotten"));
        assertTrue(GroupUsage.tally(List.of(zone("")), List.of(), new GroupState()).isEmpty());
    }
}
