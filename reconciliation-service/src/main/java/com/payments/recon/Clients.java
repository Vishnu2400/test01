package com.payments.recon;

import com.payments.common.dto.BankSettlementRecord;
import com.payments.common.dto.PaymentIdsRequest;
import com.payments.common.dto.SettlementItemDto;
import com.payments.common.http.RestClients;
import java.time.Duration;
import java.util.List;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

/** The four sources recon reads: our batch, the bank file, the ledger and authorizations. */
@Component
public class Clients {
    private final RestClient settlement;
    private final RestClient issuer;
    private final RestClient ledger;
    private final RestClient authorization;

    public Clients(RestClient.Builder b,
                   @Value("${payments.settlement.url}") String settlementUrl,
                   @Value("${payments.issuer.url}") String issuerUrl,
                   @Value("${payments.ledger.url}") String ledgerUrl,
                   @Value("${payments.authorization.url}") String authorizationUrl) {
        Duration c = Duration.ofSeconds(1);
        Duration r = Duration.ofSeconds(30);
        settlement = RestClients.create(b, settlementUrl, c, r);
        issuer = RestClients.create(b, issuerUrl, c, r);
        ledger = RestClients.create(b, ledgerUrl, c, r);
        authorization = RestClients.create(b, authorizationUrl, c, r);
    }

    public List<SettlementItemDto> ourBatch(UUID batchId) {
        return settlement.get().uri("/settlements/batches/{id}/items", batchId).retrieve()
                .body(new ParameterizedTypeReference<>() {
                });
    }

    public List<BankSettlementRecord> bankFile(UUID batchId) {
        return issuer.get().uri("/issuer/settlement-files/{id}", batchId).retrieve()
                .body(new ParameterizedTypeReference<>() {
                });
    }

    public List<UUID> missingLedgerCaptures(List<UUID> paymentIds) {
        return ledger.post().uri("/ledger/internal/missing-captures").body(new PaymentIdsRequest(paymentIds))
                .retrieve().body(new ParameterizedTypeReference<>() {
                });
    }

    public List<UUID> missingApprovals(List<UUID> paymentIds) {
        return authorization.post().uri("/internal/authorizations/missing-approvals")
                .body(new PaymentIdsRequest(paymentIds)).retrieve().body(new ParameterizedTypeReference<>() {
                });
    }
}
