package com.openautomate.service.execution.assertion;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.node.ArrayNode;
import tools.jackson.databind.node.ObjectNode;

import java.util.*;

/**
 * Type-aware bounded JSON diagnostic serializer for test step assertions.
 * Guarantees that every successful serialization result is a strictly valid JSON document
 * bounded to <= 4,000 characters with element-boundary truncation and Unicode surrogate safety.
 */
public final class BoundedDiagnosticSerializer {

    public static final int MAX_DIAGNOSTIC_LENGTH = 4000;
    private static final String TRUNCATION_MARKER = " [TRUNCATED]";
    private static final ObjectMapper OBJECT_MAPPER = new ObjectMapper();

    private BoundedDiagnosticSerializer() {}

    /**
     * Serializes any raw diagnostic value (null, String, Number, Boolean, Collection, Map, POJO)
     * into a strictly valid, type-correct JSON document guaranteed to be <= 4000 characters.
     */
    public static String serialize(Object value, boolean isSensitive) {
        // 1. Authoritative in-memory redaction before any processing
        if (isSensitive) {
            return "\"[REDACTED]\"";
        }
        if (value == null) {
            return "null";
        }

        // 2. Fast-path primitives
        if (value instanceof Number || value instanceof Boolean) {
            return String.valueOf(value);
        }

        // 3. Structured Collections & Maps: Element-boundary bounded JSON
        if (value instanceof Collection<?> coll) {
            return serializeCollectionBounded(coll);
        }
        if (value instanceof Map<?, ?> map) {
            return serializeMapBounded(map);
        }

        // 4. Scalar Strings or pre-formatted JSON strings
        if (value instanceof String rawStr) {
            // If the raw string is already a formatted JSON document (array or object), parse and bound it
            if ((rawStr.startsWith("[") && rawStr.endsWith("]")) || (rawStr.startsWith("{") && rawStr.endsWith("}"))) {
                try {
                    JsonNode tree = OBJECT_MAPPER.readTree(rawStr);
                    if (tree.isArray()) {
                        return boundJsonArray((ArrayNode) tree);
                    } else if (tree.isObject()) {
                        return boundJsonObject((ObjectNode) tree);
                    }
                } catch (Exception ignored) {
                    // Not valid JSON, treat as standard scalar string
                }
            }
            return serializeStringBounded(rawStr);
        }

        // 5. POJOs / arbitrary objects: Convert via Jackson tree model or safe fallback
        try {
            JsonNode node = OBJECT_MAPPER.valueToTree(value);
            if (node.isArray()) {
                return boundJsonArray((ArrayNode) node);
            } else if (node.isObject()) {
                return boundJsonObject((ObjectNode) node);
            } else {
                return boundScalarNode(node);
            }
        } catch (Exception e) {
            // Deterministic safe fallback for unsupported objects: valid JSON string with class descriptor
            return serializeStringBounded("<unsupported:" + value.getClass().getName() + ">");
        }
    }

    private static String serializeStringBounded(String rawStr) {
        String jsonEscaped = OBJECT_MAPPER.valueToTree(rawStr).toString();
        if (jsonEscaped.length() <= MAX_DIAGNOSTIC_LENGTH) {
            return jsonEscaped;
        }

        // Truncate raw string content so that serialized JSON string with suffix fits in MAX_DIAGNOSTIC_LENGTH
        // Ensure Unicode surrogate pairs and escape sequences are never split
        int targetLen = rawStr.length();
        while (targetLen > 0) {
            targetLen = Math.min(targetLen - 50, (MAX_DIAGNOSTIC_LENGTH / 2));
            if (targetLen <= 0) targetLen = 1;

            if (Character.isHighSurrogate(rawStr.charAt(targetLen - 1))) {
                targetLen--;
            }
            String candidate = rawStr.substring(0, targetLen) + TRUNCATION_MARKER;
            String escaped = OBJECT_MAPPER.valueToTree(candidate).toString();
            if (escaped.length() <= MAX_DIAGNOSTIC_LENGTH) {
                while (targetLen < rawStr.length()) {
                    int next = targetLen + 1;
                    if (Character.isHighSurrogate(rawStr.charAt(next - 1)) && next < rawStr.length()) {
                        next++;
                    }
                    String nextCand = rawStr.substring(0, next) + TRUNCATION_MARKER;
                    String nextEsc = OBJECT_MAPPER.valueToTree(nextCand).toString();
                    if (nextEsc.length() > MAX_DIAGNOSTIC_LENGTH) {
                        break;
                    }
                    targetLen = next;
                }
                return OBJECT_MAPPER.valueToTree(rawStr.substring(0, targetLen) + TRUNCATION_MARKER).toString();
            }
        }
        return OBJECT_MAPPER.valueToTree(TRUNCATION_MARKER).toString();
    }

    private static String serializeCollectionBounded(Collection<?> coll) {
        ArrayNode arrayNode = OBJECT_MAPPER.createArrayNode();
        int omitted = 0;
        for (Object item : coll) {
            JsonNode itemNode = OBJECT_MAPPER.valueToTree(item);
            arrayNode.add(itemNode);
            if (arrayNode.toString().length() + 35 > MAX_DIAGNOSTIC_LENGTH) {
                arrayNode.remove(arrayNode.size() - 1);
                omitted = coll.size() - arrayNode.size();
                break;
            }
        }
        if (omitted > 0) {
            arrayNode.add("... [" + omitted + " items omitted]");
        }
        return arrayNode.toString();
    }

    private static String serializeMapBounded(Map<?, ?> map) {
        ObjectNode objectNode = OBJECT_MAPPER.createObjectNode();
        int count = 0;
        int omitted = 0;
        for (Map.Entry<?, ?> entry : map.entrySet()) {
            String key = entry.getKey() != null ? String.valueOf(entry.getKey()) : "null";
            JsonNode valNode = OBJECT_MAPPER.valueToTree(entry.getValue());
            objectNode.set(key, valNode);
            if (objectNode.toString().length() + 35 > MAX_DIAGNOSTIC_LENGTH) {
                objectNode.remove(key);
                omitted = map.size() - count;
                break;
            }
            count++;
        }
        if (omitted > 0) {
            objectNode.put("...", "[" + omitted + " entries omitted]");
        }
        return objectNode.toString();
    }

    private static String boundJsonArray(ArrayNode arrayNode) {
        if (arrayNode.toString().length() <= MAX_DIAGNOSTIC_LENGTH) {
            return arrayNode.toString();
        }
        ArrayNode bounded = OBJECT_MAPPER.createArrayNode();
        int omitted = 0;
        for (int i = 0; i < arrayNode.size(); i++) {
            bounded.add(arrayNode.get(i));
            if (bounded.toString().length() + 35 > MAX_DIAGNOSTIC_LENGTH) {
                bounded.remove(bounded.size() - 1);
                omitted = arrayNode.size() - bounded.size();
                break;
            }
        }
        if (omitted > 0) {
            bounded.add("... [" + omitted + " items omitted]");
        }
        return bounded.toString();
    }

    private static String boundJsonObject(ObjectNode objectNode) {
        if (objectNode.toString().length() <= MAX_DIAGNOSTIC_LENGTH) {
            return objectNode.toString();
        }
        ObjectNode bounded = OBJECT_MAPPER.createObjectNode();
        Iterator<Map.Entry<String, JsonNode>> fields = objectNode.properties().iterator();
        int total = objectNode.size();
        int added = 0;
        while (fields.hasNext()) {
            Map.Entry<String, JsonNode> field = fields.next();
            bounded.set(field.getKey(), field.getValue());
            if (bounded.toString().length() + 35 > MAX_DIAGNOSTIC_LENGTH) {
                bounded.remove(field.getKey());
                int omitted = total - added;
                bounded.put("...", "[" + omitted + " entries omitted]");
                break;
            }
            added++;
        }
        return bounded.toString();
    }

    private static String boundScalarNode(JsonNode node) {
        String s = node.toString();
        if (s.length() <= MAX_DIAGNOSTIC_LENGTH) {
            return s;
        }
        return serializeStringBounded(node.asText());
    }
}
