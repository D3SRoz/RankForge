package dev.rankforge.web;

import java.security.SecureRandom;
import java.time.Duration;
import java.util.Base64;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/** Links that currently work. Kept in memory, so a restart ends them all. */
final class WebSessions {
    /** {@code user} is null when the console made the link. */
    record Session(UUID user, String userName, long expiresAt) {}

    private final SecureRandom random = new SecureRandom();
    private final Map<String, Session> sessions = new ConcurrentHashMap<>();

    /** Makes a new token and ends the user's previous one. */
    String create(UUID user, String userName, Duration length) {
        long now = System.currentTimeMillis();
        sessions.values().removeIf(s -> s.expiresAt() <= now || Objects.equals(s.user(), user));
        byte[] bytes = new byte[32];
        random.nextBytes(bytes);
        String token = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
        sessions.put(token, new Session(user, userName, now + length.toMillis()));
        return token;
    }

    Session find(String token) {
        Session session = sessions.get(token);
        if (session != null && session.expiresAt() <= System.currentTimeMillis()) {
            sessions.remove(token);
            return null;
        }
        return session;
    }

    void end(String token) {
        sessions.remove(token);
    }

    void clear() {
        sessions.clear();
    }
}
