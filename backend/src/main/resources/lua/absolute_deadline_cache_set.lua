-- KEYS[1]: Cache Key (e.g. openautomate:cache:project:{projectId})
-- ARGV[1]: Serialized Payload JSON (must contain "version" field)
-- ARGV[2]: Candidate Version Number (integer)
-- ARGV[3]: Remaining Absolute TTL in seconds (calculated from t_read + 300s - elapsed - 1s transport budget)

local existing = redis.call('GET', KEYS[1])
if existing then
    local ok, doc = pcall(cjson.decode, existing)
    if ok and doc and doc.version then
        local existing_v = tonumber(doc.version)
        local cand_v = tonumber(ARGV[2])
        if doc.tombstone and cand_v <= existing_v then
            -- Existing entry is a tombstone floor for this version or newer; reject candidate
            return 0
        elseif cand_v < existing_v then
            -- Candidate version is older than existing data; reject
            return 0
        end
    end
end

-- Key is either nil or carries an older version: write with absolute remaining TTL
redis.call('SET', KEYS[1], ARGV[1], 'EX', tonumber(ARGV[3]))
return 1
