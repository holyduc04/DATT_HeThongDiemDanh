package com.attendance.module.chatbot.engine.learning;

import java.util.*;

/**
 * Khuôn mẫu văn phong đã biên dịch sẵn 1 lần duy nhất thành mảng {@link Segment}
 * ({@link LiteralSegment} và {@link SlotSegment}).
 * Khi kết xuất ({@link #fill(Map)}), chỉ nối chuỗi tuần tự bằng {@link StringBuilder} (0 regex runtime);
 * nếu bất kỳ slot nào thiếu dữ kiện, trả {@link Optional#empty()} ngay lập tức (0% nguy cơ lọt {@code {{...}}}).
 */
public final class CompiledTemplate {

    public sealed interface Segment permits LiteralSegment, SlotSegment {}

    public record LiteralSegment(String text) implements Segment {}

    public record SlotSegment(String canonicalKey) implements Segment {}

    private final String rawTemplate;
    private final List<Segment> segments;
    private final Set<String> requiredSlots;
    private final boolean malformed;

    private CompiledTemplate(String rawTemplate, List<Segment> segments, Set<String> requiredSlots, boolean malformed) {
        this.rawTemplate = rawTemplate;
        this.segments = List.copyOf(segments);
        this.requiredSlots = Set.copyOf(requiredSlots);
        this.malformed = malformed;
    }

    public static CompiledTemplate compile(String rawTemplate) {
        if (rawTemplate == null || rawTemplate.isBlank()) {
            return new CompiledTemplate("", List.of(), Set.of(), true);
        }
        List<Segment> segs = new ArrayList<>();
        Set<String> slots = new LinkedHashSet<>();
        int len = rawTemplate.length();
        int cursor = 0;
        boolean malformed = false;

        while (cursor < len) {
            int open = rawTemplate.indexOf("{{", cursor);
            if (open < 0) {
                if (cursor < len) {
                    segs.add(new LiteralSegment(rawTemplate.substring(cursor)));
                }
                break;
            }
            if (open > cursor) {
                segs.add(new LiteralSegment(rawTemplate.substring(cursor, open)));
            }
            int close = rawTemplate.indexOf("}}", open + 2);
            if (close < 0) {
                malformed = true;
                break;
            }
            String key = rawTemplate.substring(open + 2, close).trim();
            if (key.isEmpty() || key.contains("{") || key.contains("}")) {
                malformed = true;
                break;
            }
            segs.add(new SlotSegment(key));
            slots.add(key);
            cursor = close + 2;
        }

        return new CompiledTemplate(rawTemplate, segs, slots, malformed || segs.isEmpty());
    }

    /**
     * Điền dữ kiện thật vào khuôn đã biên dịch (0 regex).
     * Trả {@link Optional#empty()} ngay nếu khuôn lỗi hoặc thiếu bất kỳ slot bắt buộc nào.
     */
    public Optional<String> fill(Map<String, String> facts) {
        if (malformed || segments.isEmpty()) {
            return Optional.empty();
        }
        Map<String, String> safeFacts = facts != null ? facts : Collections.emptyMap();
        StringBuilder sb = new StringBuilder(rawTemplate.length() + 32);
        for (Segment seg : segments) {
            if (seg instanceof LiteralSegment lit) {
                sb.append(lit.text());
            } else if (seg instanceof SlotSegment slot) {
                String value = resolveFact(safeFacts, slot.canonicalKey());
                if (value == null || value.isBlank()) {
                    return Optional.empty();
                }
                sb.append(value);
            }
        }
        String out = sb.toString().trim();
        if (out.isEmpty() || out.contains("{{")) {
            return Optional.empty();
        }
        return Optional.of(out);
    }

    private static String resolveFact(Map<String, String> facts, String key) {
        String direct = facts.get(key);
        if (direct != null) {
            return direct;
        }
        // Hỗ trợ fallback tên chuẩn: TARGET_NAME <-> USER.fullName khi chỉ có 1 bên
        if ("TARGET_NAME".equals(key)) {
            return facts.get("USER.fullName");
        }
        if ("USER.fullName".equals(key)) {
            return facts.get("TARGET_NAME");
        }
        return null;
    }

    public String rawTemplate() {
        return rawTemplate;
    }

    public List<Segment> segments() {
        return segments;
    }

    public Set<String> requiredSlots() {
        return requiredSlots;
    }

    public boolean isMalformed() {
        return malformed;
    }
}
