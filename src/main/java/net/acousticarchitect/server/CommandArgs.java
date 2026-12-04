package net.acousticarchitect.server;

import net.acousticarchitect.core.binding.BindingTrigger;

/** Pure helpers for {@code /acoustic play}. */
final class CommandArgs {
    private CommandArgs() {
    }

    /**
     * The trigger a command pretends to fire: BLOCK_INTERACT if the binding has it, otherwise its first configured
     * trigger (lowest bit), otherwise BLOCK_INTERACT.
     */
    static BindingTrigger pickTrigger(int triggersMask) {
        if ((triggersMask & BindingTrigger.BLOCK_INTERACT.bit()) != 0) {
            return BindingTrigger.BLOCK_INTERACT;
        }
        for (BindingTrigger trigger : BindingTrigger.values()) {
            if ((triggersMask & trigger.bit()) != 0) {
                return trigger;
            }
        }
        return BindingTrigger.BLOCK_INTERACT;
    }

    /** Analog power to send: full strength for the analog trigger, -1 (none) for everything else. */
    static int analogPower(BindingTrigger trigger) {
        return trigger == BindingTrigger.REDSTONE_ANALOG ? 15 : -1;
    }

    /** Case-insensitive prefix match used for id suggestions. */
    static boolean matchesPrefix(String candidate, String typed) {
        return candidate.regionMatches(true, 0, typed, 0, typed.length());
    }

    /** Eight-character display form of a hash, or the whole string if shorter. */
    static String shortHash(String sha) {
        return sha.length() <= 8 ? sha : sha.substring(0, 8);
    }
}
