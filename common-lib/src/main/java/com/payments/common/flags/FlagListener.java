package com.payments.common.flags;

/** Called when a feature flag changes, so a service can react (for example release held resources). */
@FunctionalInterface
public interface FlagListener {
    void onChange(String flag, boolean enabled);
}
