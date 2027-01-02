package com.sky.ai.workflow.graph;

import com.alibaba.cloud.ai.graph.OverAllState;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;

final class NodeValues {

    private NodeValues() {
    }

    static Object raw(OverAllState state, String key) {
        return state.value(key).orElse(null);
    }

    static String string(OverAllState state, String key, String defaultValue) {
        Object value = raw(state, key);
        return value == null ? defaultValue : String.valueOf(value);
    }

    static Long longOrNull(OverAllState state, String key) {
        Object value = raw(state, key);
        if (value instanceof Number number) {
            return number.longValue();
        }
        if (value == null) {
            return null;
        }
        try {
            return Long.parseLong(String.valueOf(value));
        } catch (NumberFormatException ignored) {
            return null;
        }
    }

    static long longValue(OverAllState state, String key, long defaultValue) {
        Long value = longOrNull(state, key);
        return value == null ? defaultValue : value;
    }

    static int intValue(OverAllState state, String key, int defaultValue) {
        Object value = raw(state, key);
        if (value instanceof Number number) {
            return number.intValue();
        }
        if (value != null) {
            try {
                return Integer.parseInt(String.valueOf(value));
            } catch (NumberFormatException ignored) {
            }
        }
        return defaultValue;
    }

    static boolean bool(OverAllState state, String key) {
        Object value = raw(state, key);
        return Boolean.TRUE.equals(value) || "true".equalsIgnoreCase(String.valueOf(value));
    }

    @SuppressWarnings("unchecked")
    static List<String> roles(OverAllState state) {
        Object value = raw(state, "roles");
        if (value instanceof List<?> list) {
            List<String> out = new ArrayList<>();
            for (Object item : list) {
                if (item != null) {
                    out.add(String.valueOf(item));
                }
            }
            return out;
        }
        return Collections.emptyList();
    }

    static List<String> list(OverAllState state, String key) {
        Object value = raw(state, key);
        if (value instanceof List<?> list) {
            List<String> out = new ArrayList<>();
            for (Object item : list) {
                if (item != null) {
                    out.add(String.valueOf(item));
                }
            }
            return out;
        }
        return Collections.emptyList();
    }

    @SuppressWarnings("unchecked")
    static List<Map<String, Object>> agents(OverAllState state) {
        Object value = raw(state, "agents");
        if (value instanceof List<?> list) {
            List<Map<String, Object>> out = new ArrayList<>();
            for (Object item : list) {
                if (item instanceof Map<?, ?> map) {
                    out.add((Map<String, Object>) map);
                }
            }
            return out;
        }
        return new ArrayList<>();
    }
}
