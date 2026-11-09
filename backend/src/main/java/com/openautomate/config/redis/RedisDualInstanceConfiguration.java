package com.openautomate.config.redis;

import io.lettuce.core.ClientOptions;
import io.lettuce.core.TimeoutOptions;
import org.apache.commons.pool2.impl.GenericObjectPoolConfig;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Primary;
import org.springframework.data.redis.connection.RedisConnectionFactory;
import org.springframework.data.redis.connection.RedisPassword;
import org.springframework.data.redis.connection.RedisStandaloneConfiguration;
import org.springframework.data.redis.connection.lettuce.LettuceClientConfiguration;
import org.springframework.data.redis.connection.lettuce.LettuceConnectionFactory;
import org.springframework.data.redis.connection.lettuce.LettucePoolingClientConfiguration;
import org.springframework.data.redis.core.RedisTemplate;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.listener.RedisMessageListenerContainer;
import org.springframework.data.redis.serializer.GenericJackson2JsonRedisSerializer;
import org.springframework.data.redis.serializer.StringRedisSerializer;

import java.time.Duration;

/**
 * Dual Redis 7.2+ Instance Infrastructure Configuration.
 * Conforms strictly to Phase 05 Revision 05F (§2, §2.1, DEP-02-P05-01):
 * - Instance 1 (Cache): Port 6379, allkeys-lru, no persistence, dedicated Lettuce connection pool.
 * - Instance 2 (State & Pub/Sub): Port 6380, noeviction, AOF enabled, dedicated Lettuce connection pool.
 */
@Configuration
@ConditionalOnProperty(name = "openautomate.redis.enabled", havingValue = "true", matchIfMissing = true)
public class RedisDualInstanceConfiguration {

    // --------------------------------------------------------------------------
    // Instance 1: Redis Cache (Port 6379, allkeys-lru)
    // --------------------------------------------------------------------------

    @Bean(name = "redisCacheConnectionFactory")
    @Primary
    public LettuceConnectionFactory redisCacheConnectionFactory(
            @Value("${openautomate.redis.cache.host:localhost}") String host,
            @Value("${openautomate.redis.cache.port:6379}") int port,
            @Value("${openautomate.redis.cache.password:cache_test_secret_pw}") String password,
            @Value("${openautomate.redis.cache.command-timeout-ms:1000}") long commandTimeoutMs,
            @Value("${openautomate.redis.cache.pool.max-active:64}") int maxActive,
            @Value("${openautomate.redis.cache.pool.min-idle:8}") int minIdle,
            @Value("${openautomate.redis.cache.pool.max-wait-ms:200}") long maxWaitMs) {

        RedisStandaloneConfiguration serverConfig = new RedisStandaloneConfiguration(host, port);
        if (password != null && !password.isBlank()) {
            serverConfig.setPassword(RedisPassword.of(password));
        }

        GenericObjectPoolConfig poolConfig = new GenericObjectPoolConfig();
        poolConfig.setMaxTotal(maxActive);
        poolConfig.setMinIdle(minIdle);
        poolConfig.setMaxWait(Duration.ofMillis(maxWaitMs));

        ClientOptions clientOptions = ClientOptions.builder()
                .disconnectedBehavior(ClientOptions.DisconnectedBehavior.REJECT_COMMANDS)
                .timeoutOptions(TimeoutOptions.enabled())
                .build();

        LettuceClientConfiguration clientConfig = LettucePoolingClientConfiguration.builder()
                .poolConfig(poolConfig)
                .clientOptions(clientOptions)
                .commandTimeout(Duration.ofMillis(commandTimeoutMs))
                .build();

        LettuceConnectionFactory factory = new LettuceConnectionFactory(serverConfig, clientConfig);
        factory.setShareNativeConnection(true);
        return factory;
    }

    @Bean(name = "redisCacheTemplate")
    @Primary
    public RedisTemplate<String, Object> redisCacheTemplate(
            @Qualifier("redisCacheConnectionFactory") RedisConnectionFactory connectionFactory) {
        RedisTemplate<String, Object> template = new RedisTemplate<>();
        template.setConnectionFactory(connectionFactory);
        template.setKeySerializer(new StringRedisSerializer());
        template.setHashKeySerializer(new StringRedisSerializer());
        template.setValueSerializer(new StringRedisSerializer());
        template.setHashValueSerializer(new StringRedisSerializer());
        template.afterPropertiesSet();
        return template;
    }

    @Bean(name = "stringRedisCacheTemplate")
    public StringRedisTemplate stringRedisCacheTemplate(
            @Qualifier("redisCacheConnectionFactory") RedisConnectionFactory connectionFactory) {
        return new StringRedisTemplate(connectionFactory);
    }

    // --------------------------------------------------------------------------
    // Instance 2: Redis State & Pub/Sub (Port 6380, noeviction, AOF)
    // --------------------------------------------------------------------------

    @Bean(name = "redisStateConnectionFactory")
    public LettuceConnectionFactory redisStateConnectionFactory(
            @Value("${openautomate.redis.state.host:localhost}") String host,
            @Value("${openautomate.redis.state.port:6380}") int port,
            @Value("${openautomate.redis.state.password:state_test_secret_pw}") String password,
            @Value("${openautomate.redis.state.command-timeout-ms:1000}") long commandTimeoutMs,
            @Value("${openautomate.redis.state.pool.max-active:64}") int maxActive,
            @Value("${openautomate.redis.state.pool.min-idle:8}") int minIdle,
            @Value("${openautomate.redis.state.pool.max-wait-ms:200}") long maxWaitMs) {

        RedisStandaloneConfiguration serverConfig = new RedisStandaloneConfiguration(host, port);
        if (password != null && !password.isBlank()) {
            serverConfig.setPassword(RedisPassword.of(password));
        }

        GenericObjectPoolConfig poolConfig = new GenericObjectPoolConfig();
        poolConfig.setMaxTotal(maxActive);
        poolConfig.setMinIdle(minIdle);
        poolConfig.setMaxWait(Duration.ofMillis(maxWaitMs));

        ClientOptions clientOptions = ClientOptions.builder()
                .disconnectedBehavior(ClientOptions.DisconnectedBehavior.REJECT_COMMANDS)
                .timeoutOptions(TimeoutOptions.enabled())
                .build();

        LettuceClientConfiguration clientConfig = LettucePoolingClientConfiguration.builder()
                .poolConfig(poolConfig)
                .clientOptions(clientOptions)
                .commandTimeout(Duration.ofMillis(commandTimeoutMs))
                .build();

        LettuceConnectionFactory factory = new LettuceConnectionFactory(serverConfig, clientConfig);
        factory.setShareNativeConnection(true);
        return factory;
    }

    @Bean(name = "redisStateTemplate")
    public RedisTemplate<String, Object> redisStateTemplate(
            @Qualifier("redisStateConnectionFactory") RedisConnectionFactory connectionFactory) {
        RedisTemplate<String, Object> template = new RedisTemplate<>();
        template.setConnectionFactory(connectionFactory);
        template.setKeySerializer(new StringRedisSerializer());
        template.setHashKeySerializer(new StringRedisSerializer());
        template.setValueSerializer(new StringRedisSerializer());
        template.setHashValueSerializer(new StringRedisSerializer());
        template.afterPropertiesSet();
        return template;
    }

    @Bean(name = "stringRedisStateTemplate")
    public StringRedisTemplate stringRedisStateTemplate(
            @Qualifier("redisStateConnectionFactory") RedisConnectionFactory connectionFactory) {
        return new StringRedisTemplate(connectionFactory);
    }

    @Bean(name = "redisMessageListenerContainer")
    public RedisMessageListenerContainer redisMessageListenerContainer(
            @Qualifier("redisStateConnectionFactory") RedisConnectionFactory connectionFactory) {
        RedisMessageListenerContainer container = new RedisMessageListenerContainer();
        container.setConnectionFactory(connectionFactory);
        return container;
    }
}
