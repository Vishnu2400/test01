package com.payments.authorization;

import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;

interface AuthorizationRepository extends JpaRepository<Authorization, UUID> {
    Optional<Authorization> findByPaymentId(UUID paymentId);
}

interface AuthHoldRepository extends JpaRepository<AuthHold, UUID> {
    Optional<AuthHold> findByPaymentId(UUID paymentId);

    @Query("select count(h) from AuthHold h where h.status in ('PENDING', 'ACTIVE')")
    long countOpen();

    @Modifying
    @Query("update AuthHold h set h.status = 'EXPIRED', h.updatedAt = CURRENT_TIMESTAMP "
            + "where h.status in ('PENDING', 'ACTIVE') and h.expiresAt < CURRENT_TIMESTAMP")
    int expireOverdue();
}

interface AuthDecisionAuditRepository extends JpaRepository<AuthDecisionAudit, Long> {
}
