package com.challenge.payments.infrastructure.redis;

import com.challenge.payments.domain.port.IdempotencyCache;
import java.time.Duration;
import java.util.Optional;
import java.util.function.Supplier;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;

/**
 * Adaptador de {@link IdempotencyCache} con Redis: {@code SET idempotency:{user}:{key} {hash}:{transactionId} EX 86400}.
 * <p>
 * Cualquier error de Redis se registra y se responde "no sé": el flujo sigue contra PostgreSQL.
 */
@Component
class RedisIdempotencyCache implements IdempotencyCache {

    private static final Logger log = LoggerFactory.getLogger(RedisIdempotencyCache.class);

    // Ventana en la que un reintento se responde desde Redis
    static final Duration TTL = Duration.ofHours(24);

    private final StringRedisTemplate redis;

    RedisIdempotencyCache(StringRedisTemplate redis) {
        this.redis = redis;
    }

    @Override
    public Optional<Completed> lookup(String userId, String key) {
        return safely("lookup", Optional.empty(), () -> {
            String value = redis.opsForValue().get(redisKey(userId, key));
            if (value == null) {
                return Optional.empty();
            }
            // {hash}:{transactionId}; el límite 2 deja intacto el id aunque contenga ':'
            String[] parts = value.split(":", 2);
            return Optional.of(new Completed(parts[0], parts[1]));
        });
    }

    @Override
    public void complete(String userId, String key, String requestHash, String transactionId) {
        safely("complete", null, () -> {
            redis.opsForValue().set(redisKey(userId, key), requestHash + ":" + transactionId, TTL);
            return null;
        });
    }

    static String redisKey(String userId, String key) {
        return "idempotency:" + userId + ":" + key;
    }

    private static <T> T safely(String operation, T fallback, Supplier<T> call) {
        try {
            return call.get();
        } catch (RuntimeException e) {
            log.warn("Redis {} failed, continuing with PostgreSQL only: {}", operation, e.getMessage());
            return fallback;
        }
    }
}
