package com.payments.authorization;

import com.payments.common.flags.FeatureFlags;
import com.payments.common.flags.FlagListener;
import java.sql.Connection;
import java.util.ArrayList;
import java.util.List;
import javax.sql.DataSource;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.annotation.Lazy;
import org.springframework.stereotype.Component;

/**
 * Failure scenario 3: with auth.db-pool-leak on, each authorization borrows a DB connection and
 * never gives it back (like a forgotten close() in a code path). The Hikari pool runs dry,
 * requests wait 3 s for a connection and fail. Turning the flag off returns the connections.
 */
@Component
@Slf4j
public class ConnectionLeaker implements FlagListener {
    public static final String FLAG = "auth.db-pool-leak";

    private final DataSource dataSource;
    private final FeatureFlags flags;
    private final List<Connection> leaked = new ArrayList<>();

    public ConnectionLeaker(DataSource dataSource, @Lazy FeatureFlags flags) {
        this.dataSource = dataSource;
        this.flags = flags;
    }

    public void maybeLeak() {
        if (!flags.isOn(FLAG)) {
            return;
        }
        try {
            Connection c = dataSource.getConnection();
            synchronized (leaked) {
                leaked.add(c);
            }
        } catch (Exception e) {
            log.debug("Could not borrow a connection to leak: {}", e.getMessage());
        }
    }

    @Override
    public void onChange(String flag, boolean enabled) {
        if (FLAG.equals(flag) && !enabled) {
            synchronized (leaked) {
                log.info("Returning {} leaked connections to the pool", leaked.size());
                leaked.forEach(c -> {
                    try {
                        c.close();
                    } catch (Exception ignored) {
                        // best effort
                    }
                });
                leaked.clear();
            }
        }
    }
}
