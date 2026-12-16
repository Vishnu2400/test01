package com.payments.authorization;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/** Releases holds that were never captured once they pass their expiry time. */
@Component
@RequiredArgsConstructor
@Slf4j
public class HoldExpiryJob {
    private final AuthorizationStore store;

    @Scheduled(fixedDelayString = "${payments.auth.hold-expiry-check:PT1M}")
    public void expire() {
        int n = store.expireOverdueHolds();
        if (n > 0) {
            log.info("Expired {} overdue authorization holds", n);
        }
    }
}
