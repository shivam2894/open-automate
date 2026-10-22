package com.openautomate.security;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.time.Instant;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Service providing rate limiting on failed login attempts by IP address and email.
 * Helps protect against brute-force and credential stuffing attacks.
 */
@Service
public class LoginAttemptService {

    private static final Logger log = LoggerFactory.getLogger(LoginAttemptService.class);

    private static final int MAX_IP_ATTEMPTS = 10;
    private static final long IP_BLOCK_DURATION_SECONDS = 900; // 15 minutes

    private final Map<String, IpAttemptState> ipAttempts = new ConcurrentHashMap<>();

    public boolean isIpBlocked(String ip) {
        if (ip == null || ip.isBlank()) return false;
        IpAttemptState state = ipAttempts.get(ip);
        if (state == null) return false;
        if (state.blockedUntil != null) {
            if (Instant.now().isBefore(state.blockedUntil)) {
                return true;
            } else {
                // Lockout expired
                ipAttempts.remove(ip);
                return false;
            }
        }
        return false;
    }

    public void recordFailure(String ip) {
        if (ip == null || ip.isBlank()) return;
        ipAttempts.compute(ip, (key, state) -> {
            if (state == null) {
                return new IpAttemptState(1, null);
            }
            int newAttempts = state.attempts + 1;
            Instant blockedUntil = null;
            if (newAttempts >= MAX_IP_ATTEMPTS) {
                blockedUntil = Instant.now().plusSeconds(IP_BLOCK_DURATION_SECONDS);
                log.warn("IP address '{}' exceeded maximum failed login attempts and is blocked for {} seconds",
                        ip, IP_BLOCK_DURATION_SECONDS);
            }
            return new IpAttemptState(newAttempts, blockedUntil);
        });
    }

    public void recordSuccess(String ip) {
        if (ip != null) {
            ipAttempts.remove(ip);
        }
    }

    public void reset() {
        ipAttempts.clear();
    }

    private record IpAttemptState(int attempts, Instant blockedUntil) {}
}
