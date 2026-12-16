package com.payments.payment;

import com.payments.common.flags.FeatureFlags;
import com.payments.common.kafka.EventJson;
import com.payments.common.web.ApiException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Duration;
import java.util.HexFormat;
import java.util.List;
import java.util.function.Supplier;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

/**
 * Idempotency keys: the same (merchant, key) always returns the first result and never creates a
 * second payment. Redis is a fast cache; the idempotency_keys table is the source of truth.
 *
 * 1. Redis hit  -> replay.
 * 2. DB row     -> replay (or 409 if the first request is still running, 422 if the body differs).
 * 3. Otherwise claim the key with INSERT ... ON CONFLICT DO NOTHING, run the action, store the result.
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class IdempotencyService {
    public static final String FLAG_DISABLED = "payment.idempotency-disabled";
    private static final Duration CACHE_TTL = Duration.ofHours(24);

    private final JdbcTemplate jdbc;
    private final StringRedisTemplate redis;
    private final FeatureFlags flags;

    record Cached(String requestHash, PaymentDtos.PaymentResponse response) {
    }

    public PaymentDtos.Result execute(String merchantId, String key, Object request,
                                      Supplier<PaymentDtos.PaymentResponse> action) {
        if (flags.isOn(FLAG_DISABLED)) {
            // Bug simulation (scenario 5): the check is skipped, so a retry creates a second payment.
            return new PaymentDtos.Result(action.get(), false);
        }
        String hash = hash(request);
        String redisKey = "idem:" + merchantId + ":" + key;

        Cached cached = readCache(redisKey);
        if (cached != null) {
            return replay(cached.requestHash(), hash, cached.response(), key);
        }
        PaymentDtos.Result fromDb = fromDatabase(merchantId, key, hash);
        if (fromDb != null) {
            return fromDb;
        }

        int claimed = jdbc.update("""
                INSERT INTO idempotency_keys (merchant_id, idempotency_key, request_hash, created_at)
                VALUES (?, ?, ?, now()) ON CONFLICT DO NOTHING""", merchantId, key, hash);
        if (claimed == 0) {
            PaymentDtos.Result other = fromDatabase(merchantId, key, hash);
            if (other != null) {
                return other;
            }
            throw inProgress(key);
        }

        PaymentDtos.PaymentResponse response;
        try {
            response = action.get();
        } catch (RuntimeException e) {
            jdbc.update("DELETE FROM idempotency_keys WHERE merchant_id = ? AND idempotency_key = ? AND response_body IS NULL",
                    merchantId, key);
            throw e;
        }
        String body = EventJson.write(response);
        jdbc.update("UPDATE idempotency_keys SET payment_id = ?, response_body = ? WHERE merchant_id = ? AND idempotency_key = ?",
                response.id(), body, merchantId, key);
        writeCache(redisKey, new Cached(hash, response));
        return new PaymentDtos.Result(response, false);
    }

    private PaymentDtos.Result fromDatabase(String merchantId, String key, String hash) {
        List<String[]> rows = jdbc.query(
                "SELECT request_hash, response_body FROM idempotency_keys WHERE merchant_id = ? AND idempotency_key = ?",
                (rs, i) -> new String[]{rs.getString(1), rs.getString(2)}, merchantId, key);
        if (rows.isEmpty()) {
            return null;
        }
        String[] row = rows.getFirst();
        if (row[1] == null) {
            if (!row[0].equals(hash)) {
                throw keyReused(key);
            }
            throw inProgress(key);
        }
        return replay(row[0], hash, EventJson.read(row[1], PaymentDtos.PaymentResponse.class), key);
    }

    private PaymentDtos.Result replay(String storedHash, String hash, PaymentDtos.PaymentResponse response, String key) {
        if (!storedHash.equals(hash)) {
            throw keyReused(key);
        }
        log.info("Idempotent replay for key {}, payment {}", key, response.id());
        return new PaymentDtos.Result(response, true);
    }

    private Cached readCache(String redisKey) {
        try {
            String json = redis.opsForValue().get(redisKey);
            return json == null ? null : EventJson.read(json, Cached.class);
        } catch (Exception e) {
            log.warn("Redis read failed, falling back to the database: {}", e.getMessage());
            return null;
        }
    }

    private void writeCache(String redisKey, Cached value) {
        try {
            redis.opsForValue().set(redisKey, EventJson.write(value), CACHE_TTL);
        } catch (Exception e) {
            log.warn("Redis write failed: {}", e.getMessage());
        }
    }

    private static ApiException keyReused(String key) {
        return new ApiException(HttpStatus.UNPROCESSABLE_ENTITY, "IDEMPOTENCY_KEY_REUSED",
                "Idempotency key " + key + " was already used with a different request body");
    }

    private static ApiException inProgress(String key) {
        return ApiException.conflict("REQUEST_IN_PROGRESS", "A request with idempotency key " + key + " is still running");
    }

    static String hash(Object request) {
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            return HexFormat.of().formatHex(md.digest(EventJson.write(request).getBytes(StandardCharsets.UTF_8)));
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }
}
