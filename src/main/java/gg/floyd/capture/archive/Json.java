package gg.floyd.capture.archive;

import java.util.List;

/** Minimal JSON object writer for the header, settings and footer; keys are fixed literals. */
public final class Json {
    private final StringBuilder out = new StringBuilder(256).append('{');
    private boolean first = true;

    public Json put(String key, String value) {
        key(key);
        string(value);
        return this;
    }

    public Json put(String key, long value) {
        key(key).append(value);
        return this;
    }

    public Json put(String key, double value) {
        if (!Double.isFinite(value)) throw new IllegalArgumentException(key + " is not finite");
        key(key).append(value);
        return this;
    }

    public Json put(String key, boolean value) {
        key(key).append(value);
        return this;
    }

    public Json put(String key, List<String> values) {
        key(key).append('[');
        for (int i = 0; i < values.size(); i++) {
            if (i > 0) out.append(',');
            string(values.get(i));
        }
        out.append(']');
        return this;
    }

    public Json put(String key, Json value) {
        key(key).append(value);
        return this;
    }

    @Override
    public String toString() {
        return out + "}";
    }

    private StringBuilder key(String key) {
        if (!first) out.append(',');
        first = false;
        string(key);
        return out.append(':');
    }

    private void string(String value) {
        out.append('"');
        for (int i = 0; i < value.length(); i++) {
            char c = value.charAt(i);
            switch (c) {
                case '"' -> out.append("\\\"");
                case '\\' -> out.append("\\\\");
                default -> {
                    if (c < 0x20) out.append(String.format("\\u%04x", (int) c));
                    else out.append(c);
                }
            }
        }
        out.append('"');
    }
}
