-- KEYS[1]: Cache Key (e.g. openautomate:cache:project:{projectId})
-- ARGV[1]: Candidate Version (number) that timed out or experienced anomalous delay

local existing = redis.call('GET', KEYS[1])
if existing then
    local ok, doc = pcall(cjson.decode, existing)
    if ok and doc then
        if doc.tombstone then
            -- NEVER delete a tombstone! The tombstone is the version floor protecting against stale fills.
            return 0
        end
        if doc.version and tonumber(doc.version) > tonumber(ARGV[1]) then
            -- NEVER delete a newer version committed by another node!
            return 0
        end
    end
end

-- Key either does not exist or carries the anomalous/stale version: safely unlink
redis.call('UNLINK', KEYS[1])
return 1

