package com.payments.common.flags;

import java.util.Map;
import org.springframework.web.bind.annotation.*;

/** Admin endpoint to read and flip failure flags. Not exposed through the API gateway. */
@RestController
@RequestMapping("/admin/flags")
public class FlagsAdminController {
    private final FeatureFlags flags;

    public FlagsAdminController(FeatureFlags flags) {
        this.flags = flags;
    }

    @GetMapping
    public Map<String, Boolean> list() {
        return flags.all();
    }

    @PostMapping("/{name}")
    public Map<String, Boolean> set(@PathVariable String name, @RequestParam boolean enabled) {
        flags.set(name, enabled);
        return flags.all();
    }

    @DeleteMapping
    public Map<String, Boolean> resetAll() {
        flags.all().keySet().forEach(name -> flags.set(name, false));
        return flags.all();
    }
}
