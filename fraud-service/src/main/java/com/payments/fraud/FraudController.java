package com.payments.fraud;

import com.payments.common.dto.FraudCheckRequest;
import com.payments.common.dto.FraudCheckResponse;
import jakarta.validation.Valid;
import java.util.List;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/fraud")
@RequiredArgsConstructor
public class FraudController {
    private final FraudService service;

    @PostMapping("/check")
    public FraudCheckResponse check(@Valid @RequestBody FraudCheckRequest req) {
        return service.check(req);
    }

    @GetMapping("/blocked-countries")
    public List<String> blockedCountries() {
        return service.blockedCountries();
    }

    @PostMapping("/blocked-cards")
    public Map<String, String> blockCard(@RequestBody Map<String, String> body) {
        service.blockCard(body.get("cardToken"), body.getOrDefault("reason", "manual"));
        return Map.of("status", "blocked");
    }
}
