package com.payments.common.web;

import com.payments.common.flags.FeatureFlags;
import com.payments.common.flags.FlagListener;
import com.payments.common.flags.FlagsAdminController;
import io.micrometer.core.instrument.MeterRegistry;
import java.util.List;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication;
import org.springframework.boot.web.servlet.FilterRegistrationBean;
import org.springframework.context.annotation.Bean;
import org.springframework.core.Ordered;

/** Registers the shared servlet pieces: request context filter, error handler and failure flags. */
@AutoConfiguration
@ConditionalOnWebApplication(type = ConditionalOnWebApplication.Type.SERVLET)
public class PaymentsWebAutoConfiguration {

    @Bean
    public FilterRegistrationBean<RequestContextFilter> paymentsRequestContextFilter() {
        FilterRegistrationBean<RequestContextFilter> reg = new FilterRegistrationBean<>(new RequestContextFilter());
        reg.setOrder(Ordered.HIGHEST_PRECEDENCE + 10);
        return reg;
    }

    @Bean
    @ConditionalOnMissingBean
    public GlobalExceptionHandler globalExceptionHandler() {
        return new GlobalExceptionHandler();
    }

    @Bean
    @ConditionalOnMissingBean
    public FeatureFlags featureFlags(@Value("${payments.flags.known:}") List<String> known,
                                     ObjectProvider<FlagListener> listeners,
                                     ObjectProvider<MeterRegistry> registry) {
        return new FeatureFlags(known.stream().filter(s -> !s.isBlank()).toList(),
                listeners.orderedStream().toList(), registry.getIfAvailable());
    }

    @Bean
    public FlagsAdminController flagsAdminController(FeatureFlags flags) {
        return new FlagsAdminController(flags);
    }
}
