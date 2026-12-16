package com.payments.authorization;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

import com.payments.common.dto.*;
import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.web.client.HttpServerErrorException;
import org.springframework.http.HttpStatus;

class AuthorizationServiceTest {
    AuthorizationStore store = mock(AuthorizationStore.class);
    FraudClient fraud = mock(FraudClient.class);
    IssuerClient issuer = mock(IssuerClient.class);
    AuthMetrics metrics = mock(AuthMetrics.class);
    ConnectionLeaker leaker = mock(ConnectionLeaker.class);
    @SuppressWarnings("unchecked")
    KafkaTemplate<String, String> kafka = mock(KafkaTemplate.class);
    AuthorizationService service = new AuthorizationService(store, fraud, issuer, metrics, leaker, kafka);

    UUID paymentId = UUID.randomUUID();

    @BeforeEach
    void setUp() {
        when(store.findByPaymentId(any())).thenReturn(Optional.empty());
        when(kafka.send(anyString(), anyString(), anyString())).thenReturn(new CompletableFuture<>());
        when(store.saveEarlyDecline(any(), any(), anyLong())).thenAnswer(inv -> authorization());
        when(store.createPending(any(), any(), any())).thenAnswer(inv -> authorization());
        when(store.complete(any(), any(), anyLong())).thenAnswer(inv -> authorization());
    }

    private Authorization authorization() {
        Authorization a = new Authorization();
        a.setId(UUID.randomUUID());
        a.setPaymentId(paymentId);
        a.setMerchantId("mer_coffee");
        a.setAmount(BigDecimal.TEN);
        a.setCurrency("USD");
        return a;
    }

    private AuthorizationRequest request(String token) {
        return new AuthorizationRequest(paymentId, "mer_coffee", token, 12, 2030, new BigDecimal("10.00"), "USD", "US");
    }

    private void fraudSays(FraudDecision d) {
        when(fraud.check(any())).thenReturn(new FraudCheckResponse(paymentId, 0, d, List.of()));
    }

    @Test
    void approvedByIssuer() {
        fraudSays(FraudDecision.ALLOW);
        when(issuer.authorize(any())).thenReturn(new IssuerAuthResponse(UUID.randomUUID(), paymentId, true, "00", "123456"));

        AuthorizationResponse r = service.authorize(request("tok_4111111111111111"));

        assertThat(r.approved()).isTrue();
        assertThat(r.responseCode()).isEqualTo("00");
        verify(store).complete(any(), argThat(Decision::approved), anyLong());
    }

    @Test
    void invalidCardNeverReachesFraudOrIssuer() {
        AuthorizationResponse r = service.authorize(request("tok_4111111111111112"));

        assertThat(r.responseCode()).isEqualTo("14");
        verifyNoInteractions(fraud, issuer);
    }

    @Test
    void fraudBlockDeclinesWith59() {
        fraudSays(FraudDecision.BLOCK);

        AuthorizationResponse r = service.authorize(request("tok_4111111111111111"));

        assertThat(r.responseCode()).isEqualTo("59");
        verifyNoInteractions(issuer);
    }

    @Test
    void issuerErrorDeclinesWith91AndCountsTheError() {
        fraudSays(FraudDecision.ALLOW);
        when(issuer.authorize(any())).thenThrow(new HttpServerErrorException(HttpStatus.INTERNAL_SERVER_ERROR));

        AuthorizationResponse r = service.authorize(request("tok_4111111111111111"));

        assertThat(r.approved()).isFalse();
        assertThat(r.responseCode()).isEqualTo("91");
        verify(metrics).issuerError("server_error");
    }

    @Test
    void existingAuthorizationIsReturnedWithoutCallingIssuer() {
        Authorization a = authorization();
        a.setStatus(Authorization.APPROVED);
        a.setResponseCode("00");
        when(store.findByPaymentId(paymentId)).thenReturn(Optional.of(a));

        AuthorizationResponse r = service.authorize(request("tok_4111111111111111"));

        assertThat(r.approved()).isTrue();
        verifyNoInteractions(fraud, issuer);
    }
}
