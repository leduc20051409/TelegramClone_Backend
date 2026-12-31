package com.leanhduc.telegramclone.service.Presence;

import com.leanhduc.telegramclone.event.UserPresenceChangedEvent;
import com.leanhduc.telegramclone.repository.UserRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.data.redis.core.RedisCallback;
import org.springframework.data.redis.core.RedisTemplate;
import org.springframework.stereotype.Service;

import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class PresenceService implements IPresenceService {
    private final RedisTemplate<String, String> redisTemplate;
    private final UserRepository userRepository;
    private final ApplicationEventPublisher eventPublisher;

    private static final String KEY_PREFIX = "user:connections:";
    private static final Duration TTL = Duration.ofSeconds(60);


    @Override
    public void connect(UUID userId, String sessionId) {
        String key = KEY_PREFIX + userId;
        Long sizeBefore = redisTemplate.opsForSet().size(key);
        redisTemplate.opsForSet().add(key, sessionId);
        redisTemplate.expire(key, TTL);

        if (sizeBefore == null || sizeBefore == 0) {
            eventPublisher.publishEvent(new UserPresenceChangedEvent(userId, true, Instant.now()));
        }
    }

    @Override
    public void heartbeat(UUID userId) {
        redisTemplate.expire(KEY_PREFIX + userId, TTL);
    }

    @Override
    public void disconnect(UUID userId, String sessionId) {
        String key = KEY_PREFIX + userId;
        redisTemplate.opsForSet().remove(key, sessionId);

        Long size = redisTemplate.opsForSet().size(key);
        if (size == null || size == 0) {
            Instant lastSeen = Instant.now();
            userRepository.updateLastSeen(userId, lastSeen, Instant.now().minusSeconds(30));
            eventPublisher.publishEvent(new UserPresenceChangedEvent(userId, false, lastSeen));
        }

    }

    @Override
    public boolean isUserOnline(UUID userId) {
        String key = KEY_PREFIX + userId;
        return Boolean.TRUE.equals(redisTemplate.hasKey(key));
    }

    @Override
    public Set<UUID> findOnlineUserIds(Collection<UUID> userIds) {
        if (userIds == null || userIds.isEmpty()) {
            return Set.of();
        }
        List<UUID> orderedIds = new ArrayList<>(new LinkedHashSet<>(userIds));
        List<Object> results = redisTemplate.executePipelined((RedisCallback<Object>) connection -> {
            for (UUID userId : orderedIds) {
                byte[] keyBytes = (KEY_PREFIX + userId).getBytes(StandardCharsets.UTF_8);
                connection.keyCommands().exists(keyBytes);
            }
            return null;
        });

        if (results == null || results.isEmpty()) {
            return Set.of();
        }

        Set<UUID> onlineIds = new HashSet<>();
        int count = Math.min(orderedIds.size(), results.size());
        for (int i = 0; i < count; i++) {
            if (Boolean.TRUE.equals(results.get(i))) {
                onlineIds.add(orderedIds.get(i));
            }
        }
        return onlineIds;
    }
}
