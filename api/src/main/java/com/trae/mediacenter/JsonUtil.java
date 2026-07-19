package com.trae.mediacenter;

import java.lang.reflect.RecordComponent;
import java.util.Collection;
import java.util.Map;

public final class JsonUtil {

    private JsonUtil() {
    }

    public static String toJson(Object value) {
        if (value == null) {
            return "null";
        }
        if (value instanceof String stringValue) {
            return quote(stringValue);
        }
        if (value instanceof Number || value instanceof Boolean) {
            return String.valueOf(value);
        }
        if (value instanceof Enum<?> enumValue) {
            return quote(enumValue.name());
        }
        if (value instanceof Map<?, ?> mapValue) {
            StringBuilder builder = new StringBuilder("{");
            boolean first = true;
            for (Map.Entry<?, ?> entry : mapValue.entrySet()) {
                if (!first) {
                    builder.append(',');
                }
                first = false;
                builder.append(quote(String.valueOf(entry.getKey())))
                    .append(':')
                    .append(toJson(entry.getValue()));
            }
            return builder.append('}').toString();
        }
        if (value instanceof Collection<?> collectionValue) {
            StringBuilder builder = new StringBuilder("[");
            boolean first = true;
            for (Object item : collectionValue) {
                if (!first) {
                    builder.append(',');
                }
                first = false;
                builder.append(toJson(item));
            }
            return builder.append(']').toString();
        }
        if (value.getClass().isRecord()) {
            StringBuilder builder = new StringBuilder("{");
            boolean first = true;
            for (RecordComponent component : value.getClass().getRecordComponents()) {
                if (!first) {
                    builder.append(',');
                }
                first = false;
                builder.append(quote(component.getName())).append(':');
                try {
                    builder.append(toJson(component.getAccessor().invoke(value)));
                } catch (ReflectiveOperationException exception) {
                    throw new IllegalStateException("无法序列化字段: " + component.getName(), exception);
                }
            }
            return builder.append('}').toString();
        }
        return quote(String.valueOf(value));
    }

    public static String quote(String raw) {
        return "\"" + raw
            .replace("\\", "\\\\")
            .replace("\"", "\\\"")
            .replace("\n", "\\n")
            .replace("\r", "\\r")
            .replace("\t", "\\t") + "\"";
    }
}
