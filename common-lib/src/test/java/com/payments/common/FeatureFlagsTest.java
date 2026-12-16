package com.payments.common;

import static org.assertj.core.api.Assertions.assertThat;

import com.payments.common.flags.FeatureFlags;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

class FeatureFlagsTest {

    @Test
    void flagsStartOffAndNotifyListenersOnChange() {
        List<String> changes = new ArrayList<>();
        SimpleMeterRegistry registry = new SimpleMeterRegistry();
        FeatureFlags flags = new FeatureFlags(List.of("issuer.slow"),
                List.of((name, on) -> changes.add(name + "=" + on)), registry);

        assertThat(flags.isOn("issuer.slow")).isFalse();
        flags.set("issuer.slow", true);
        flags.set("issuer.slow", true); // no change, no second notification

        assertThat(flags.isOn("issuer.slow")).isTrue();
        assertThat(changes).containsExactly("issuer.slow=true");
        assertThat(registry.get("feature_flag").tag("flag", "issuer.slow").gauge().value()).isEqualTo(1.0);
    }
}
