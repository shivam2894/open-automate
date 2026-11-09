-- KEYS[1]: Rate limit sorted set key (e.g. openautomate:state:ratelimit:ip:{clientIp}:login)
-- ARGV[1]: Window size in milliseconds (e.g. 60000 for 1 minute)
-- ARGV[2]: Maximum allowed requests in window (e.g. 5)
-- ARGV[3]: Unique request nonce / requestId (prevents member collisions)

-- 1. Read shared wall clock from Redis server
local redis_time = redis.call('TIME')
local now_ms = (tonumber(redis_time[1]) * 1000) + math.floor(tonumber(redis_time[2]) / 1000)
local window_size = tonumber(ARGV[1])
local max_requests = tonumber(ARGV[2])

-- 2. Non-Decreasing Score Clamping: Protect against backward clock steps
local latest_entry = redis.call('ZREVRANGE', KEYS[1], 0, 0, 'WITHSCORES')
if latest_entry and #latest_entry >= 2 then
    local max_existing_ms = tonumber(latest_entry[2])
    if max_existing_ms and max_existing_ms > now_ms then
        -- Host clock stepped backward: clamp now_ms to maintain monotonic score order within key
        now_ms = max_existing_ms
    end
end

local clear_before = now_ms - window_size

-- 3. Purge entries older than the sliding window
redis.call('ZREMRANGEBYSCORE', KEYS[1], '-inf', clear_before)

-- 4. Count current requests in active window
local current_requests = redis.call('ZCARD', KEYS[1])

if current_requests >= max_requests then
    local oldest = redis.call('ZRANGE', KEYS[1], 0, 0, 'WITHSCORES')
    local retry_after_ms = 0
    if oldest and #oldest >= 2 then
        retry_after_ms = (tonumber(oldest[2]) + window_size) - now_ms
    end
    return {0, math.max(1, math.ceil(retry_after_ms / 1000))}
end

-- 5. Record current request with compound unique member: {now_ms}:{nonce}
local member_id = tostring(now_ms) .. ":" .. tostring(ARGV[3])
redis.call('ZADD', KEYS[1], now_ms, member_id)
redis.call('EXPIRE', KEYS[1], math.ceil((window_size / 1000) + 60))
return {1, max_requests - (current_requests + 1)}

