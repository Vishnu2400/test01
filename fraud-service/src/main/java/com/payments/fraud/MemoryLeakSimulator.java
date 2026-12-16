package com.payments.fraud;

import com.payments.common.flags.FeatureFlags;
import com.payments.common.flags.FlagListener;
import java.util.ArrayList;
import java.util.List;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.annotation.Lazy;
import org.springframework.stereotype.Component;

/**
 * Failure scenario 8: when fraud.memory-leak is on, every check keeps 200 KB in a static list,
 * a classic "cache that never evicts". Heap rises slowly until the flag is turned off.
 */
@Component
@Slf4j
public class MemoryLeakSimulator implements FlagListener {
    public static final String FLAG = "fraud.memory-leak";
    private static final List<byte[]> LEAKED = new ArrayList<>();

    private final FeatureFlags flags;

    public MemoryLeakSimulator(@Lazy FeatureFlags flags) {
        this.flags = flags;
    }

    public void maybeLeak() {
        if (flags.isOn(FLAG)) {
            synchronized (LEAKED) {
                LEAKED.add(new byte[200 * 1024]);
                if (LEAKED.size() % 100 == 0) {
                    log.debug("Fraud rule cache holds {} entries", LEAKED.size());
                }
            }
        }
    }

    @Override
    public void onChange(String flag, boolean enabled) {
        if (FLAG.equals(flag) && !enabled) {
            synchronized (LEAKED) {
                log.info("Clearing {} leaked entries", LEAKED.size());
                LEAKED.clear();
            }
        }
    }
}
