package com.openautomate.security.ratelimit;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.security.authentication.LockedException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Layer 2 Authoritative PostgreSQL Consecutive Failure Tracking & Durable Lockout Service (Phase 05 Domain 4).
 * Governs:
 * - Pre-auth lockout verification for IP and Account.
 * - Atomic UPSERT on ip_lockout_records (20 failures -> 30m lock, 15m inactivity/expired reset).
 * - Atomic UPDATE on users (5 failures -> 15m lock, 15m inactivity/expired reset).
 * - Timing-attack defense dummy BCrypt hashing for unknown usernames (~80ms).
 * - Immediate isolated REQUIRES_NEW transaction commitment on failed authentication.
 */
@Service
public class DurableAccountLockoutService {

    private static final Logger log = LoggerFactory.getLogger(DurableAccountLockoutService.class);

    public static final String DUMMY_BCRYPT_HASH = "$2a$12$e8pA8l6bA7V7qD2oW5R5meJcE4e8C7bA7V7qD2oW5R5meJcE4e8C7";

    private final NamedParameterJdbcTemplate jdbcTemplate;
    private final PasswordEncoder passwordEncoder;

    public DurableAccountLockoutService(
            @Autowired(required = false) NamedParameterJdbcTemplate jdbcTemplate,
            PasswordEncoder passwordEncoder) {
        this.jdbcTemplate = jdbcTemplate;
        this.passwordEncoder = passwordEncoder;
    }

    /**
     * Pre-Auth Verification: Ensures neither client IP nor target account is durably locked.
     * Throws LockedException (HTTP 423) if locked.
     */
    public void verifyPreAuthLockout(String clientIp, String email) {
        if (jdbcTemplate == null) return;

        // 1. IP-level durable lockout check
        if (clientIp != null && !clientIp.isBlank()) {
            String ipSql = "SELECT locked_until FROM ip_lockout_records " +
                           "WHERE ip_address = CAST(:ip AS INET) AND locked_until > clock_timestamp()";
            List<Timestamp> ipLocks = jdbcTemplate.query(
                    ipSql,
                    new MapSqlParameterSource("ip", clientIp),
                    (rs, rowNum) -> rs.getTimestamp("locked_until")
            );
            if (!ipLocks.isEmpty()) {
                Instant lockedUntil = ipLocks.get(0).toInstant();
                log.warn("IP '{}' rejected: locked until {}", clientIp, lockedUntil);
                throw new LockedException("IP_TEMPORARILY_BLOCKED: Too many failed login attempts from this location. Locked until " + lockedUntil);
            }
        }

        // 2. Account-level durable lockout check
        if (email != null && !email.isBlank()) {
            String userSql = "SELECT locked_until FROM users " +
                             "WHERE LOWER(email) = LOWER(:email) AND locked_until > clock_timestamp()";
            List<Timestamp> userLocks = jdbcTemplate.query(
                    userSql,
                    new MapSqlParameterSource("email", email.trim()),
                    (rs, rowNum) -> rs.getTimestamp("locked_until")
            );
            if (!userLocks.isEmpty()) {
                Instant lockedUntil = userLocks.get(0).toInstant();
                log.warn("Account '{}' rejected: locked until {}", email, lockedUntil);
                throw new LockedException("ACCOUNT_TEMPORARILY_LOCKED: Account is temporarily locked. Locked until " + lockedUntil);
            }
        }
    }

    /**
     * Executes constant-time BCrypt comparison to eliminate username enumeration timing attacks.
     */
    public void executeTimingDefense(String rawPassword) {
        try {
            passwordEncoder.matches(rawPassword != null ? rawPassword : "", DUMMY_BCRYPT_HASH);
        } catch (Exception ignored) {
        }
    }

    /**
     * Records an authentication failure atomically in PostgreSQL inside a REQUIRES_NEW transaction.
     * Updates IP record and, if user exists, account record.
     */
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void recordAuthenticationFailure(String clientIp, UUID userId) {
        if (jdbcTemplate == null) return;

        // 1. Atomic UPSERT on ip_lockout_records
        if (clientIp != null && !clientIp.isBlank()) {
            String ipUpsertSql =
                    "INSERT INTO ip_lockout_records (ip_address, failed_attempts, first_failed_at, last_failed_at, locked_until) " +
                    "VALUES (CAST(:ip AS INET), 1, clock_timestamp(), clock_timestamp(), NULL) " +
                    "ON CONFLICT (ip_address) DO UPDATE " +
                    "SET failed_attempts = CASE " +
                    "        WHEN ip_lockout_records.last_failed_at < clock_timestamp() - INTERVAL '15 minutes' " +
                    "             OR (ip_lockout_records.locked_until IS NOT NULL AND ip_lockout_records.locked_until <= clock_timestamp()) " +
                    "        THEN 1 " +
                    "        ELSE ip_lockout_records.failed_attempts + 1 " +
                    "    END, " +
                    "    first_failed_at = CASE " +
                    "        WHEN ip_lockout_records.last_failed_at < clock_timestamp() - INTERVAL '15 minutes' " +
                    "             OR (ip_lockout_records.locked_until IS NOT NULL AND ip_lockout_records.locked_until <= clock_timestamp()) " +
                    "        THEN clock_timestamp() " +
                    "        ELSE ip_lockout_records.first_failed_at " +
                    "    END, " +
                    "    last_failed_at = clock_timestamp(), " +
                    "    locked_until = CASE " +
                    "        WHEN (CASE " +
                    "                  WHEN ip_lockout_records.last_failed_at < clock_timestamp() - INTERVAL '15 minutes' " +
                    "                       OR (ip_lockout_records.locked_until IS NOT NULL AND ip_lockout_records.locked_until <= clock_timestamp()) " +
                    "                  THEN 1 " +
                    "                  ELSE ip_lockout_records.failed_attempts + 1 " +
                    "              END) >= 20 " +
                    "        THEN clock_timestamp() + INTERVAL '30 minutes' " +
                    "        ELSE NULL " +
                    "    END " +
                    "RETURNING failed_attempts, locked_until";

            try {
                jdbcTemplate.query(ipUpsertSql, new MapSqlParameterSource("ip", clientIp), (rs) -> {
                    int attempts = rs.getInt("failed_attempts");
                    Timestamp locked = rs.getTimestamp("locked_until");
                    if (locked != null) {
                        log.warn("IP '{}' has triggered durable 30-minute lockout after {} failed attempts", clientIp, attempts);
                    }
                });
            } catch (Exception ex) {
                log.error("Failed to update ip_lockout_records for IP '{}': {}", clientIp, ex.getMessage());
            }
        }

        // 2. Atomic UPDATE on users if user exists
        if (userId != null) {
            String userUpdateSql =
                    "UPDATE users " +
                    "SET failed_login_attempts = CASE " +
                    "        WHEN last_failed_login_at IS NULL " +
                    "             OR last_failed_login_at < clock_timestamp() - INTERVAL '15 minutes' " +
                    "             OR (locked_until IS NOT NULL AND locked_until <= clock_timestamp()) " +
                    "        THEN 1 " +
                    "        ELSE failed_login_attempts + 1 " +
                    "    END, " +
                    "    last_failed_login_at = clock_timestamp(), " +
                    "    locked_until = CASE " +
                    "        WHEN ( " +
                    "            CASE " +
                    "                WHEN last_failed_login_at IS NULL " +
                    "                     OR last_failed_login_at < clock_timestamp() - INTERVAL '15 minutes' " +
                    "                     OR (locked_until IS NOT NULL AND locked_until <= clock_timestamp()) " +
                    "                THEN 1 " +
                    "                ELSE failed_login_attempts + 1 " +
                    "            END " +
                    "        ) >= 5 " +
                    "        THEN clock_timestamp() + INTERVAL '15 minutes' " +
                    "        ELSE NULL " +
                    "    END " +
                    "WHERE id = :userId " +
                    "RETURNING failed_login_attempts, locked_until";

            try {
                jdbcTemplate.query(userUpdateSql, new MapSqlParameterSource("userId", userId), (rs) -> {
                    int attempts = rs.getInt("failed_login_attempts");
                    Timestamp locked = rs.getTimestamp("locked_until");
                    if (locked != null) {
                        log.warn("User '{}' has triggered durable 15-minute lockout after {} consecutive failed attempts", userId, attempts);
                    }
                });
            } catch (Exception ex) {
                log.error("Failed to update users table for user '{}': {}", userId, ex.getMessage());
            }
        }
    }

    /**
     * Resets failed login counters and clears lockouts upon successful authentication.
     */
    @Transactional
    public void recordSuccessfulLogin(UUID userId) {
        if (jdbcTemplate == null || userId == null) return;
        String sql = "UPDATE users SET failed_login_attempts = 0, locked_until = NULL, last_login_at = clock_timestamp() WHERE id = :userId";
        try {
            jdbcTemplate.update(sql, new MapSqlParameterSource("userId", userId));
        } catch (Exception ex) {
            log.error("Failed to reset failed_login_attempts for user '{}': {}", userId, ex.getMessage());
        }
    }
}

