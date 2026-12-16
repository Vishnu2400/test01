package com.payments.merchant;

import com.payments.common.Headers;
import com.payments.common.dto.MerchantDto;
import io.swagger.v3.oas.annotations.Operation;
import jakarta.validation.Valid;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

@RestController
@RequiredArgsConstructor
public class MerchantController {
    private final MerchantService service;

    @Operation(summary = "Onboard a merchant. The API key is returned only once.")
    @PostMapping("/merchants")
    @ResponseStatus(HttpStatus.CREATED)
    public MerchantRequests.Created create(@Valid @RequestBody MerchantRequests.Create req) {
        return service.onboard(req);
    }

    @GetMapping("/merchants")
    public List<MerchantDto> list() {
        return service.list();
    }

    @GetMapping("/merchants/{id}")
    public MerchantDto get(@PathVariable String id) {
        return service.get(id);
    }

    @PatchMapping("/merchants/{id}")
    public MerchantDto update(@PathVariable String id, @Valid @RequestBody MerchantRequests.Update req) {
        return service.update(id, req);
    }

    @Operation(summary = "Internal: look up the merchant that owns an API key (used by the gateway)")
    @GetMapping("/internal/merchants/auth")
    public MerchantDto authenticate(@RequestHeader(Headers.API_KEY) String apiKey) {
        return service.authenticate(apiKey);
    }
}
