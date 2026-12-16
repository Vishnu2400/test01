package com.payments.payment;

import jakarta.persistence.LockModeType;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.*;

interface PaymentRepository extends JpaRepository<Payment, UUID> {
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select p from Payment p where p.id = :id")
    Optional<Payment> findForUpdate(UUID id);

    List<Payment> findByMerchantIdOrderByCreatedAtDesc(String merchantId, Pageable page);

    List<Payment> findByMerchantIdAndStatusOrderByCreatedAtDesc(String merchantId, PaymentStatus status, Pageable page);
}

interface PaymentHistoryRepository extends JpaRepository<PaymentHistory, Long> {
    List<PaymentHistory> findByPaymentIdOrderById(UUID paymentId);
}

interface OutboxRepository extends JpaRepository<OutboxEvent, UUID> {
    @Query(value = "SELECT * FROM outbox WHERE published_at IS NULL ORDER BY created_at LIMIT :limit FOR UPDATE SKIP LOCKED",
            nativeQuery = true)
    List<OutboxEvent> lockUnpublished(int limit);

    @Query("select count(o) from OutboxEvent o where o.publishedAt is null")
    long countUnpublished();

    @Modifying
    @Query("delete from OutboxEvent o where o.publishedAt < :before")
    int deletePublishedBefore(Instant before);
}
