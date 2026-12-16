package com.payments.merchant;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.payments.common.web.ApiException;
import java.math.BigDecimal;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

@SpringBootTest
@Testcontainers
class MerchantServiceIT {

    @Container
    @ServiceConnection
    static PostgreSQLContainer<?> postgres = new PostgreSQLContainer<>("postgres:16-alpine");

    @Autowired
    MerchantService service;

    @Test
    void seededMerchantAuthenticatesWithItsTestKey() {
        assertThat(service.authenticate("sk_test_coffee").id()).isEqualTo("mer_coffee");
    }

    @Test
    void onboardedMerchantGetsAWorkingKey() {
        var created = service.onboard(new MerchantRequests.Create("Test Shop", "http://localhost/hook",
                "GB00FAKE", new BigDecimal("0.0200")));
        assertThat(service.authenticate(created.apiKey()).name()).isEqualTo("Test Shop");
    }

    @Test
    void wrongKeyIsRejected() {
        assertThatThrownBy(() -> service.authenticate("sk_test_nope")).isInstanceOf(ApiException.class);
    }
}
