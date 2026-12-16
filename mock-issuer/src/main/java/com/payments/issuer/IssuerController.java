package com.payments.issuer;

import com.payments.common.dto.BankSettlementRecord;
import com.payments.common.dto.ClearingRequest;
import com.payments.common.dto.IssuerAuthRequest;
import com.payments.common.dto.IssuerAuthResponse;
import jakarta.validation.Valid;
import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/issuer")
@RequiredArgsConstructor
public class IssuerController {
    private final IssuerService service;
    private final JdbcTemplate jdbc;

    @PostMapping("/authorize")
    public IssuerAuthResponse authorize(@Valid @RequestBody IssuerAuthRequest req) {
        service.injectFailures();
        return service.authorize(req);
    }

    @PostMapping("/clearing")
    public List<BankSettlementRecord> clearing(@RequestBody ClearingRequest req) {
        return service.clear(req);
    }

    @GetMapping("/settlement-files/{batchId}")
    public List<BankSettlementRecord> settlementFile(@PathVariable UUID batchId) {
        return service.settlementFile(batchId);
    }

    @GetMapping(value = "/settlement-files/{batchId}.csv", produces = "text/csv")
    public String settlementFileCsv(@PathVariable UUID batchId) {
        return IssuerService.toCsv(service.settlementFile(batchId));
    }

    @GetMapping("/cards")
    public List<Map<String, Object>> cards() {
        return jdbc.queryForList("SELECT card_token, status, balance, currency, expiry_month, expiry_year, label FROM cards ORDER BY label, card_token");
    }

    @PostMapping(value = "/cards/{token}/balance", consumes = MediaType.APPLICATION_JSON_VALUE)
    public Map<String, Object> setBalance(@PathVariable String token, @RequestBody Map<String, BigDecimal> body) {
        jdbc.update("UPDATE cards SET balance = ? WHERE card_token = ?", body.get("balance"), token);
        return jdbc.queryForMap("SELECT card_token, balance FROM cards WHERE card_token = ?", token);
    }
}
