package com.attendance.module.chatbot.service;

import com.attendance.module.system.model.PolicyDocumentType;
import lombok.Builder;
import lombok.Getter;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.*;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

@Slf4j
@Service
public class PolicyChunkingService {

    static final int MAX_CHUNK_CHARS = 1800;
    static final int OVERLAP_CHARS = 200;

    private static final Pattern HIGH_LEVEL_HEADER_PATTERN = Pattern.compile(
            "^\\s*(?:#{1,4}\\s+)?((?:Điều|Dieu|Chương|Chuong|Phần|Phan)\\s+[IVXLCDM\\d]+[.:]?\\s*[^\\r\\n]*)",
            Pattern.MULTILINE | Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE);

    private static final Pattern MD_HEADER_PATTERN = Pattern.compile(
            "^\\s*(#{1,4}\\s+[^\\r\\n]+)",
            Pattern.MULTILINE);

    private static final Pattern SECTION_HEADER_PATTERN = Pattern.compile(
            "^\\s*(?:#{1,4}\\s+)?((?:(?:Mục|Muc|Khoản|Khoan)\\s+[IVXLCDM\\d]+(?:\\.\\d+)*[.:]?|\\d+(?:\\.\\d+)*\\.|[A-Z]\\.)\\s*[^\\r\\n]+)",
            Pattern.MULTILINE | Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE);

    @Getter
    @Builder
    public static class RawChunk {
        private String sectionCode;
        private String title;
        private String enrichedContent;
        private int tokenEstimate;
        private String contentHash;
    }

    public List<RawChunk> splitIntoChunks(String policyTitle, String policyContent, String provider, String model) {
        return splitIntoChunks(policyTitle, PolicyDocumentType.POLICY, policyContent, provider, model);
    }

    /**
     * Tách văn bản quy chế/thông báo theo cấu trúc đề mục (Điều/Chương/Phần, Markdown heading, phân mục số)
     * kết hợp recursive size splitting có overlap khi một mục vượt {@value #MAX_CHUNK_CHARS} ký tự.
     * Nhãn loại văn bản lấy trực tiếp từ {@link PolicyDocumentType} của bản ghi thay vì đoán theo tiêu đề.
     */
    public List<RawChunk> splitIntoChunks(
            String policyTitle,
            PolicyDocumentType documentType,
            String policyContent,
            String provider,
            String model) {
        if (policyContent == null || policyContent.isBlank()) {
            return Collections.emptyList();
        }

        String docLabel = resolveDocumentTypeLabel(documentType);

        List<Integer> headerStarts = new ArrayList<>();
        List<Integer> headerEnds = new ArrayList<>();
        List<String> titles = new ArrayList<>();

        // Strategy 1: High-level administrative headers (Điều, Chương, Phần)
        collectMatches(HIGH_LEVEL_HEADER_PATTERN, policyContent, headerStarts, headerEnds, titles);

        // Strategy 2: Markdown headers (#, ##, ###, ####)
        if (headerStarts.isEmpty()) {
            collectMatches(MD_HEADER_PATTERN, policyContent, headerStarts, headerEnds, titles);
        }

        // Strategy 3: Section / Hierarchical numbering (Mục, Khoản, 1., 1.1., A.)
        if (headerStarts.isEmpty()) {
            collectMatches(SECTION_HEADER_PATTERN, policyContent, headerStarts, headerEnds, titles);
        }

        if (headerStarts.isEmpty()) {
            return splitByParagraphs(policyTitle, docLabel, policyContent, provider, model);
        }

        List<RawChunk> chunks = new ArrayList<>();
        for (int i = 0; i < headerStarts.size(); i++) {
            String title = titles.get(i);
            int contentStart = headerEnds.get(i);
            int contentEnd = (i + 1 < headerStarts.size()) ? headerStarts.get(i + 1) : policyContent.length();

            String body = policyContent.substring(contentStart, contentEnd).trim();
            String baseSectionCode = extractSectionCode(title, i + 1);
            appendSizedChunks(chunks, docLabel, policyTitle, baseSectionCode, title, body, provider, model);
        }

        return chunks;
    }

    private void collectMatches(
            Pattern pattern,
            String content,
            List<Integer> starts,
            List<Integer> ends,
            List<String> titles) {
        Matcher matcher = pattern.matcher(content);
        while (matcher.find()) {
            starts.add(matcher.start());
            ends.add(matcher.end());
            titles.add(matcher.group(1).trim());
        }
    }

    private List<RawChunk> splitByParagraphs(
            String policyTitle,
            String docLabel,
            String content,
            String provider,
            String model) {
        List<RawChunk> chunks = new ArrayList<>();
        String[] paragraphs = content.split("(?:\r?\n){2,}");
        int index = 1;
        for (String p : paragraphs) {
            String clean = p.trim();
            if (clean.length() < 20) {
                continue;
            }
            String sectionCode = "SEC_" + index;
            String title = String.format("Mục %d - %s", index, policyTitle);
            appendSizedChunks(chunks, docLabel, policyTitle, sectionCode, title, clean, provider, model);
            index++;
        }
        return chunks;
    }

    private void appendSizedChunks(
            List<RawChunk> target,
            String docLabel,
            String policyTitle,
            String baseSectionCode,
            String title,
            String body,
            String provider,
            String model) {
        List<String> slices = splitOversizedText(body, MAX_CHUNK_CHARS, OVERLAP_CHARS);
        for (int partIdx = 0; partIdx < slices.size(); partIdx++) {
            String slice = slices.get(partIdx);
            String sectionCode = slices.size() > 1 ? baseSectionCode + "_P" + (partIdx + 1) : baseSectionCode;
            String partTitle = slices.size() > 1 ? title + " (Phần " + (partIdx + 1) + ")" : title;
            String enriched = String.format("[%s: %s]\n[%s]\n%s", docLabel, policyTitle, partTitle, slice);
            int tokenEstimate = estimateTokens(enriched);
            String hash = calculateSha256(enriched + "::" + provider + "::" + model);

            target.add(RawChunk.builder()
                    .sectionCode(sectionCode)
                    .title(partTitle)
                    .enrichedContent(enriched)
                    .tokenEstimate(tokenEstimate)
                    .contentHash(hash)
                    .build());
        }
    }

    /**
     * Recursive size splitting theo ranh giới đoạn -> dòng -> câu -> khoảng trắng với vùng gối overlap
     * để không cắt gãy câu khi một điều khoản quá dài.
     */
    static List<String> splitOversizedText(String text, int maxChars, int overlapChars) {
        if (text == null || text.isBlank()) {
            return List.of("");
        }
        String trimmed = text.trim();
        if (trimmed.length() <= maxChars) {
            return List.of(trimmed);
        }

        List<String> parts = new ArrayList<>();
        int start = 0;
        int len = trimmed.length();
        while (start < len) {
            int maxEnd = Math.min(len, start + maxChars);
            if (maxEnd == len) {
                parts.add(trimmed.substring(start).trim());
                break;
            }
            int splitPos = findNaturalSplitPoint(trimmed, start, maxEnd);
            String slice = trimmed.substring(start, splitPos).trim();
            if (!slice.isEmpty()) {
                parts.add(slice);
            }
            int nextStart = Math.max(start + 1, splitPos - overlapChars);
            while (nextStart < splitPos && !Character.isWhitespace(trimmed.charAt(nextStart - 1))) {
                nextStart++;
            }
            start = nextStart < len ? nextStart : splitPos;
        }
        return parts.isEmpty() ? List.of(trimmed) : parts;
    }

    private static int findNaturalSplitPoint(String text, int start, int maxEnd) {
        int minPreferred = start + (maxEnd - start) / 2;
        int paraBreak = text.lastIndexOf("\n\n", maxEnd);
        if (paraBreak >= minPreferred) return paraBreak;
        int lineBreak = text.lastIndexOf('\n', maxEnd);
        if (lineBreak >= minPreferred) return lineBreak;
        for (int i = maxEnd - 1; i >= minPreferred; i--) {
            char ch = text.charAt(i);
            if ((ch == '.' || ch == ';' || ch == '!' || ch == '?')
                    && (i + 1 >= text.length() || Character.isWhitespace(text.charAt(i + 1)))) {
                return i + 1;
            }
        }
        int space = text.lastIndexOf(' ', maxEnd);
        if (space >= minPreferred) return space;
        return maxEnd;
    }

    public String resolveDocumentTypeLabel(PolicyDocumentType documentType) {
        if (documentType == PolicyDocumentType.ANNOUNCEMENT) {
            return "Thông báo";
        }
        return "Quy chế";
    }

    public String extractSectionCode(String title, int fallbackIndex) {
        if (title == null || title.isBlank()) {
            return "SEC_" + fallbackIndex;
        }

        String clean = title.replaceFirst("^#{1,4}\\s*", "").trim();

        Matcher mDieu = Pattern.compile("^(?:Điều|Dieu)\\s+(\\d+)", Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE).matcher(clean);
        if (mDieu.find()) {
            return "DIEU_" + mDieu.group(1);
        }

        Matcher mChuong = Pattern.compile("^(?:Chương|Chuong)\\s+([IVXLCDM\\d]+)", Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE).matcher(clean);
        if (mChuong.find()) {
            return "CHUONG_" + mChuong.group(1).toUpperCase();
        }

        Matcher mPhan = Pattern.compile("^(?:Phần|Phan)\\s+([IVXLCDM\\d]+)", Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE).matcher(clean);
        if (mPhan.find()) {
            return "PHAN_" + mPhan.group(1).toUpperCase();
        }

        Matcher mKhoan = Pattern.compile("^(?:Khoản|Khoan)\\s+(\\d+)", Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE).matcher(clean);
        if (mKhoan.find()) {
            return "KHOAN_" + mKhoan.group(1);
        }

        Matcher mMuc = Pattern.compile("^(?:Mục|Muc)\\s+(\\d+(?:\\.\\d+)*)", Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE).matcher(clean);
        if (mMuc.find()) {
            return "MUC_" + mMuc.group(1).replace(".", "_");
        }

        Matcher mNum = Pattern.compile("^(\\d+(?:\\.\\d+)*)\\.", Pattern.CASE_INSENSITIVE).matcher(clean);
        if (mNum.find()) {
            return "MUC_" + mNum.group(1).replace(".", "_");
        }

        Matcher mChar = Pattern.compile("^([A-Z])\\.", Pattern.CASE_INSENSITIVE).matcher(clean);
        if (mChar.find()) {
            return "MUC_" + mChar.group(1).toUpperCase();
        }

        return "SEC_" + fallbackIndex;
    }

    public int estimateTokens(String text) {
        if (text == null || text.isBlank()) {
            return 0;
        }
        return Math.max(1, (int) Math.ceil(text.length() / 3.5));
    }

    public String calculateSha256(String input) {
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            byte[] digest = md.digest(input.getBytes(StandardCharsets.UTF_8));
            StringBuilder sb = new StringBuilder();
            for (byte b : digest) {
                sb.append(String.format("%02x", b));
            }
            return sb.toString();
        } catch (NoSuchAlgorithmException e) {
            throw new RuntimeException("SHA-256 algorithm not available", e);
        }
    }
}
