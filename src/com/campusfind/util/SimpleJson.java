package com.campusfind.util;

import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Lightweight, zero-dependency JSON parser and serializer written in pure Core Java.
 *
 * Core Java concepts: Recursion, StringBuilder, instanceof pattern matching,
 * Map/List collections, and character-by-character parsing.
 *
 * Supported JSON types:
 *  - Object -> LinkedHashMap<String, Object>
 *  - Array  -> ArrayList<Object>
 *  - String -> String
 *  - Number -> Long / Double
 *  - Boolean -> Boolean
 *  - null   -> null
 */
public final class SimpleJson {

    private SimpleJson() {}

    // ====================== SERIALIZATION ======================

    public static String stringify(Object value) {
        StringBuilder sb = new StringBuilder();
        writeValue(sb, value, 0, false);
        return sb.toString();
    }

    public static String stringifyPretty(Object value) {
        StringBuilder sb = new StringBuilder();
        writeValue(sb, value, 0, true);
        return sb.toString();
    }

    private static void writeValue(StringBuilder sb, Object value, int indent, boolean pretty) {
        if (value == null) {
            sb.append("null");
        } else if (value instanceof String s) {
            writeString(sb, s);
        } else if (value instanceof Number || value instanceof Boolean) {
            sb.append(value);
        } else if (value instanceof Map<?, ?> map) {
            sb.append('{');
            if (!map.isEmpty()) {
                int i = 0;
                for (Map.Entry<?, ?> entry : map.entrySet()) {
                    if (i++ > 0) sb.append(',');
                    if (pretty) { sb.append('\n'); appendIndent(sb, indent + 1); }
                    writeString(sb, String.valueOf(entry.getKey()));
                    sb.append(pretty ? ": " : ":");
                    writeValue(sb, entry.getValue(), indent + 1, pretty);
                }
                if (pretty) { sb.append('\n'); appendIndent(sb, indent); }
            }
            sb.append('}');
        } else if (value instanceof Collection<?> col) {
            sb.append('[');
            if (!col.isEmpty()) {
                int i = 0;
                for (Object item : col) {
                    if (i++ > 0) sb.append(',');
                    if (pretty) { sb.append('\n'); appendIndent(sb, indent + 1); }
                    writeValue(sb, item, indent + 1, pretty);
                }
                if (pretty) { sb.append('\n'); appendIndent(sb, indent); }
            }
            sb.append(']');
        } else {
            writeString(sb, String.valueOf(value));
        }
    }

    private static void writeString(StringBuilder sb, String s) {
        sb.append('"');
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            switch (c) {
                case '"'  -> sb.append("\\\"");
                case '\\' -> sb.append("\\\\");
                case '\b' -> sb.append("\\b");
                case '\f' -> sb.append("\\f");
                case '\n' -> sb.append("\\n");
                case '\r' -> sb.append("\\r");
                case '\t' -> sb.append("\\t");
                default -> {
                    if (c < 0x20) {
                        sb.append(String.format("\\u%04x", (int) c));
                    } else {
                        sb.append(c);
                    }
                }
            }
        }
        sb.append('"');
    }

    private static void appendIndent(StringBuilder sb, int indent) {
        sb.append("  ".repeat(Math.max(0, indent)));
    }

    // ====================== PARSING ======================

    public static Object parse(String json) {
        if (json == null || json.isBlank()) {
            throw new IllegalArgumentException("Empty JSON input");
        }
        Parser parser = new Parser(json);
        Object result = parser.parseValue();
        parser.skipWhitespace();
        if (!parser.isAtEnd()) {
            throw new IllegalArgumentException("Unexpected trailing character at index " + parser.pos);
        }
        return result;
    }

    @SuppressWarnings("unchecked")
    public static Map<String, Object> parseObject(String json) {
        Object result = parse(json);
        if (result instanceof Map<?, ?>) {
            return (Map<String, Object>) result;
        }
        throw new IllegalArgumentException("Expected a JSON object");
    }

    @SuppressWarnings("unchecked")
    public static List<Object> parseArray(String json) {
        Object result = parse(json);
        if (result instanceof List<?>) {
            return (List<Object>) result;
        }
        throw new IllegalArgumentException("Expected a JSON array");
    }

    private static final class Parser {
        private final String src;
        private int pos;

        Parser(String src) {
            this.src = src;
        }

        boolean isAtEnd() { return pos >= src.length(); }

        void skipWhitespace() {
            while (!isAtEnd()) {
                char c = src.charAt(pos);
                if (c == ' ' || c == '\t' || c == '\n' || c == '\r') pos++;
                else break;
            }
        }

        Object parseValue() {
            skipWhitespace();
            if (isAtEnd()) throw new IllegalArgumentException("Unexpected end of JSON");
            char c = src.charAt(pos);
            return switch (c) {
                case '{' -> parseObjectValue();
                case '[' -> parseArrayValue();
                case '"' -> parseStringValue();
                case 't' -> parseLiteral("true", Boolean.TRUE);
                case 'f' -> parseLiteral("false", Boolean.FALSE);
                case 'n' -> parseLiteral("null", null);
                default -> {
                    if (c == '-' || Character.isDigit(c)) yield parseNumberValue();
                    throw new IllegalArgumentException("Unexpected char '" + c + "' at index " + pos);
                }
            };
        }

        Map<String, Object> parseObjectValue() {
            Map<String, Object> map = new LinkedHashMap<>();
            pos++; // skip '{'
            skipWhitespace();
            if (!isAtEnd() && src.charAt(pos) == '}') { pos++; return map; }
            while (true) {
                skipWhitespace();
                if (isAtEnd() || src.charAt(pos) != '"') {
                    throw new IllegalArgumentException("Expected string key at index " + pos);
                }
                String key = parseStringValue();
                skipWhitespace();
                if (isAtEnd() || src.charAt(pos) != ':') {
                    throw new IllegalArgumentException("Expected ':' at index " + pos);
                }
                pos++; // skip ':'
                Object value = parseValue();
                map.put(key, value);
                skipWhitespace();
                if (isAtEnd()) throw new IllegalArgumentException("Unterminated JSON object");
                char next = src.charAt(pos++);
                if (next == '}') return map;
                if (next != ',') throw new IllegalArgumentException("Expected ',' or '}' at index " + (pos - 1));
            }
        }

        List<Object> parseArrayValue() {
            List<Object> list = new ArrayList<>();
            pos++; // skip '['
            skipWhitespace();
            if (!isAtEnd() && src.charAt(pos) == ']') { pos++; return list; }
            while (true) {
                list.add(parseValue());
                skipWhitespace();
                if (isAtEnd()) throw new IllegalArgumentException("Unterminated JSON array");
                char next = src.charAt(pos++);
                if (next == ']') return list;
                if (next != ',') throw new IllegalArgumentException("Expected ',' or ']' at index " + (pos - 1));
            }
        }

        String parseStringValue() {
            StringBuilder sb = new StringBuilder();
            pos++; // skip opening '"'
            while (!isAtEnd()) {
                char c = src.charAt(pos++);
                if (c == '"') return sb.toString();
                if (c == '\\') {
                    if (isAtEnd()) throw new IllegalArgumentException("Unterminated escape sequence");
                    char esc = src.charAt(pos++);
                    switch (esc) {
                        case '"'  -> sb.append('"');
                        case '\\' -> sb.append('\\');
                        case '/'  -> sb.append('/');
                        case 'b'  -> sb.append('\b');
                        case 'f'  -> sb.append('\f');
                        case 'n'  -> sb.append('\n');
                        case 'r'  -> sb.append('\r');
                        case 't'  -> sb.append('\t');
                        case 'u'  -> {
                            if (pos + 4 > src.length()) {
                                throw new IllegalArgumentException("Invalid unicode escape");
                            }
                            String hex = src.substring(pos, pos + 4);
                            sb.append((char) Integer.parseInt(hex, 16));
                            pos += 4;
                        }
                        default -> throw new IllegalArgumentException("Invalid escape '\\" + esc + "'");
                    }
                } else {
                    sb.append(c);
                }
            }
            throw new IllegalArgumentException("Unterminated JSON string");
        }

        Object parseLiteral(String literal, Object value) {
            if (src.startsWith(literal, pos)) {
                pos += literal.length();
                return value;
            }
            throw new IllegalArgumentException("Expected '" + literal + "' at index " + pos);
        }

        Number parseNumberValue() {
            int start = pos;
            if (src.charAt(pos) == '-') pos++;
            while (!isAtEnd() && Character.isDigit(src.charAt(pos))) pos++;
            boolean isFloat = false;
            if (!isAtEnd() && src.charAt(pos) == '.') {
                isFloat = true;
                pos++;
                while (!isAtEnd() && Character.isDigit(src.charAt(pos))) pos++;
            }
            if (!isAtEnd() && (src.charAt(pos) == 'e' || src.charAt(pos) == 'E')) {
                isFloat = true;
                pos++;
                if (!isAtEnd() && (src.charAt(pos) == '+' || src.charAt(pos) == '-')) pos++;
                while (!isAtEnd() && Character.isDigit(src.charAt(pos))) pos++;
            }
            String token = src.substring(start, pos);
            return isFloat ? Double.parseDouble(token) : Long.parseLong(token);
        }
    }

    // Small helper to read string fields safely from parsed Maps
    public static String str(Map<String, Object> map, String key) {
        Object val = map.get(key);
        return val == null ? "" : String.valueOf(val).trim();
    }
}
