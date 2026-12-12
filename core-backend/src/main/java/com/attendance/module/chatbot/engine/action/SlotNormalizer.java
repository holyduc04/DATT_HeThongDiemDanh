package com.attendance.module.chatbot.engine.action;

import lombok.extern.slf4j.Slf4j;

import java.text.Normalizer;
import java.time.LocalDate;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Chuẩn hóa tên khóa và giá trị Slot theo Schema của ActionContract (IL-128).
 * - Khóa trùng alias -> đổi về khóa chuẩn; khóa ngoài Schema -> bỏ và log WARN.
 * - Giá trị DATE: "12/12/2026" -> "2026-12-12"; TIME: "14h", "2h chiều", "14:30" -> "HH:mm".
 */
@Slf4j
public final class SlotNormalizer {

    private static final Pattern TIME_PATTERN = Pattern.compile(
            "(?iu)(?<!\\d)(\\d{1,2})(?:\\s*(?:h|giờ|g)(?!\\p{L})\\s*(\\d{2})?|:\\s*(\\d{2}))(?:\\s*(?:phút|p)(?!\\p{L}))?(?:\\s*(sáng|trưa|chiều|tối|đêm|am|pm)(?!\\p{L}))?");
    private static final Pattern DMY_PATTERN = Pattern.compile("(\\d{1,2})[/-](\\d{1,2})(?:[/-](\\d{4}))?");
    private static final Pattern ISO_DATE = Pattern.compile("\\d{4}-\\d{2}-\\d{2}");

    /** Khóa nội bộ do hệ thống làm giàu, không coi là khóa lạ. */
    private static final List<String> SYSTEM_KEYS = List.of(
            "managerName", "managerEmail", "managerDepartment", "targetUserId", "targetPersonId");

    private SlotNormalizer() {
    }

    public static Map<String, Object> normalize(ActionContract contract, Map<String, Object> raw) {
        Map<String, Object> out = new LinkedHashMap<>();
        if (raw == null || raw.isEmpty()) {
            return out;
        }
        if (contract == null) {
            out.putAll(raw);
            return out;
        }
        List<SlotDefinition> defs = contract.getSlotDefinitions();
        for (Map.Entry<String, Object> e : raw.entrySet()) {
            String rawKey = e.getKey();
            Object value = e.getValue();
            if (rawKey == null || value == null || String.valueOf(value).isBlank()) {
                continue;
            }
            Optional<SlotDefinition> def = resolve(defs, rawKey);
            if (def.isEmpty()) {
                if (SYSTEM_KEYS.contains(rawKey)
                        || contract.getRequiredSlots().contains(rawKey)
                        || contract.getOptionalSlots().contains(rawKey)) {
                    out.putIfAbsent(rawKey, value);
                } else {
                    log.warn("[SLOT_NORMALIZER] Bỏ slot ngoài schema {}: {}", contract.getActionCode(), rawKey);
                }
                continue;
            }
            SlotDefinition d = def.get();
            Object normalizedValue = normalizeValue(d.dataType(), value);
            // Khóa chuẩn do LLM truyền đúng được ưu tiên hơn khóa alias
            if (d.key().equals(rawKey) || !out.containsKey(d.key())) {
                out.put(d.key(), normalizedValue);
            }
        }
        return out;
    }

    private static Optional<SlotDefinition> resolve(List<SlotDefinition> defs, String rawKey) {
        for (SlotDefinition d : defs) {
            if (d.key().equals(rawKey)) return Optional.of(d);
        }
        for (SlotDefinition d : defs) {
            if (d.key().equalsIgnoreCase(rawKey)) return Optional.of(d);
            for (String alias : d.aliases()) {
                if (alias.equalsIgnoreCase(rawKey)) return Optional.of(d);
            }
        }
        return Optional.empty();
    }

    public static Object normalizeValue(SlotDefinition.SlotDataType type, Object value) {
        if (!(value instanceof String s) || type == null) {
            return value;
        }
        String trimmed = s.trim();
        return switch (type) {
            case TIME -> parseTime(trimmed).orElse(trimmed);
            case DATE -> parseDate(trimmed).map(LocalDate::toString).orElse(trimmed);
            case ENTITY_USER -> stripHonorific(trimmed);
            default -> trimmed;
        };
    }

    public static Optional<String> parseTime(String text) {
        if (text == null || text.isBlank()) return Optional.empty();
        Matcher m = TIME_PATTERN.matcher(text);
        while (m.find()) {
            int hour = Integer.parseInt(m.group(1));
            String minuteGroup = m.group(2) != null ? m.group(2) : m.group(3);
            int minute = minuteGroup != null ? Integer.parseInt(minuteGroup) : 0;
            String period = m.group(4) != null ? m.group(4).toLowerCase() : "";
            if ((period.equals("chiều") || period.equals("tối") || period.equals("pm")) && hour < 12) {
                hour += 12;
            } else if (period.equals("đêm") && hour < 6) {
                // giữ nguyên giờ rạng sáng
            } else if (period.equals("trưa") && hour < 6) {
                hour += 12;
            }
            if (hour <= 23 && minute <= 59) {
                return Optional.of(String.format("%02d:%02d", hour, minute));
            }
        }
        return Optional.empty();
    }

    public static Optional<LocalDate> parseDate(String text) {
        if (text == null || text.isBlank()) return Optional.empty();
        try {
            if (ISO_DATE.matcher(text).matches()) {
                return Optional.of(LocalDate.parse(text));
            }
            Matcher m = DMY_PATTERN.matcher(text);
            if (m.find()) {
                int day = Integer.parseInt(m.group(1));
                int month = Integer.parseInt(m.group(2));
                int year = m.group(3) != null ? Integer.parseInt(m.group(3)) : LocalDate.now().getYear();
                return Optional.of(LocalDate.of(year, month, day));
            }
            String ascii = Normalizer.normalize(text.toLowerCase(), Normalizer.Form.NFD)
                    .replaceAll("\\p{InCombiningDiacriticalMarks}+", "").replace('đ', 'd');
            LocalDate today = LocalDate.now();
            if (ascii.contains("hom nay")) return Optional.of(today);
            if (ascii.contains("ngay kia") || ascii.contains("ngay mot")) return Optional.of(today.plusDays(2));
            if (ascii.contains("ngay mai")) return Optional.of(today.plusDays(1));
        } catch (Exception ignored) {
        }
        return Optional.empty();
    }

    public static String stripHonorific(String name) {
        return name.replaceFirst("(?iu)^(?:anh|chị|chi|em|bạn|ông|bà|cô|chú|sếp|mr\\.?|ms\\.?)\\s+", "").trim();
    }
}
