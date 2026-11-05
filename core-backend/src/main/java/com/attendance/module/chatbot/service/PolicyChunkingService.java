package com.attendance.module.chatbot.service;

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

    /**
     * Parse markdown policy content into semantic article-based chunks.
     * Supports Vietnamese legal & administrative document structures:
     * Điều, Chương, Mục, Phần, Khoản, hierarchical numbering (1., 1.1.), and Markdown headers.
     */
    public List<RawChunk> splitIntoChunks(String policyTitle, String policyContent, String provider, String model) {
        if (policyContent == null || policyContent.isBlank()) {
            return Collections.emptyList();
        }

        List<RawChunk> chunks = new ArrayList<>();

        List<Integer> headerStarts = new ArrayList<>();
        List<Integer> headerEnds = new ArrayList<>();
        List<String> titles = new ArrayList<>();

        // Strategy 1: High-level administrative headers (Điều, Chương, Phần)
        Matcher matcher = HIGH_LEVEL_HEADER_PATTERN.matcher(policyContent);
        while (matcher.find()) {
            headerStarts.add(matcher.start());
            headerEnds.add(matcher.end());
            titles.add(matcher.group(1).trim());
        }

        // Strategy 2: Markdown headers (#, ##, ###, ####)
        if (headerStarts.isEmpty()) {
            matcher = MD_HEADER_PATTERN.matcher(policyContent);
            while (matcher.find()) {
                headerStarts.add(matcher.start());
                headerEnds.add(matcher.end());
                titles.add(matcher.group(1).trim());
            }
        }

        // Strategy 3: Section / Hierarchical numbering (Mục, Khoản, 1., 1.1., A.)
        if (headerStarts.isEmpty()) {
            matcher = SECTION_HEADER_PATTERN.matcher(policyContent);
            while (matcher.find()) {
                headerStarts.add(matcher.start());
                headerEnds.add(matcher.end());
                titles.add(matcher.group(1).trim());
            }
        }

        if (headerStarts.isEmpty()) {
            // Fallback: chunk by general paragraphs
            return splitByParagraphs(policyTitle, policyContent, provider, model);
        }

        String prefix = resolveDocumentPrefix(policyTitle);

        for (int i = 0; i < headerStarts.size(); i++) {
            String title = titles.get(i);
            int contentStart = headerEnds.get(i);
            int contentEnd = (i + 1 < headerStarts.size()) ? headerStarts.get(i + 1) : policyContent.length();

            String body = policyContent.substring(contentStart, contentEnd).trim();
            String sectionCode = extractSectionCode(title, i + 1);

            String enriched = String.format("[%s: %s]\n[%s]\n%s", prefix, policyTitle, title, body);
            int tokenEstimate = estimateTokens(enriched);
            String hash = calculateSha256(enriched + "::" + provider + "::" + model);

            chunks.add(RawChunk.builder()
                    .sectionCode(sectionCode)
                    .title(title)
                    .enrichedContent(enriched)
                    .tokenEstimate(tokenEstimate)
                    .contentHash(hash)
                    .build());
        }

        return chunks;
    }

    private List<RawChunk> splitByParagraphs(String policyTitle, String content, String provider, String model) {
        List<RawChunk> chunks = new ArrayList<>();
        String[] paragraphs = content.split("(?:\r?\n){2,}");
        int index = 1;
        String prefix = resolveDocumentPrefix(policyTitle);
        for (String p : paragraphs) {
            String clean = p.trim();
            if (clean.length() < 20) {
                continue;
            }
            String sectionCode = "SEC_" + index;
            String title = String.format("Mục %d - %s", index, policyTitle);
            String enriched = String.format("[%s: %s]\n[%s]\n%s", prefix, policyTitle, title, clean);
            int tokenEstimate = estimateTokens(enriched);
            String hash = calculateSha256(enriched + "::" + provider + "::" + model);

            chunks.add(RawChunk.builder()
                    .sectionCode(sectionCode)
                    .title(title)
                    .enrichedContent(enriched)
                    .tokenEstimate(tokenEstimate)
                    .contentHash(hash)
                    .build());
            index++;
        }
        return chunks;
    }

    public String resolveDocumentPrefix(String policyTitle) {
        if (policyTitle == null || policyTitle.isBlank()) {
            return "Văn bản";
        }
        String lower = policyTitle.toLowerCase();
        if (lower.contains("nội quy") || lower.contains("noi quy")) {
            return "Nội quy";
        } else if (lower.contains("chính sách") || lower.contains("chinh sach")) {
            return "Chính sách";
        } else if (lower.contains("quyết định") || lower.contains("quyet dinh")) {
            return "Quyết định";
        } else if (lower.contains("quy chế") || lower.contains("quy che")) {
            return "Quy chế";
        } else if (lower.contains("quy định") || lower.contains("quy dinh")) {
            return "Quy định";
        } else if (lower.contains("thông báo") || lower.contains("thong bao")) {
            return "Thông báo";
        } else {
            return "Văn bản";
        }
    }

    public String extractSectionCode(String title, int fallbackIndex) {
        if (title == null || title.isBlank()) {
            return "SEC_" + fallbackIndex;
        }

        String clean = title.replaceFirst("^#{1,4}\\s*", "").trim();

        // 1. Điều \d+
        Matcher mDieu = Pattern.compile("^(?:Điều|Dieu)\\s+(\\d+)", Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE).matcher(clean);
        if (mDieu.find()) {
            return "DIEU_" + mDieu.group(1);
        }

        // 2. Chương [IVXLCDM\d]+
        Matcher mChuong = Pattern.compile("^(?:Chương|Chuong)\\s+([IVXLCDM\\d]+)", Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE).matcher(clean);
        if (mChuong.find()) {
            return "CHUONG_" + mChuong.group(1).toUpperCase();
        }

        // 3. Phần [IVXLCDM\d]+
        Matcher mPhan = Pattern.compile("^(?:Phần|Phan)\\s+([IVXLCDM\\d]+)", Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE).matcher(clean);
        if (mPhan.find()) {
            return "PHAN_" + mPhan.group(1).toUpperCase();
        }

        // 4. Khoản \d+
        Matcher mKhoan = Pattern.compile("^(?:Khoản|Khoan)\\s+(\\d+)", Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE).matcher(clean);
        if (mKhoan.find()) {
            return "KHOAN_" + mKhoan.group(1);
        }

        // 5. Mục \d+(.\d+)*
        Matcher mMuc = Pattern.compile("^(?:Mục|Muc)\\s+(\\d+(?:\\.\\d+)*)", Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE).matcher(clean);
        if (mMuc.find()) {
            return "MUC_" + mMuc.group(1).replace(".", "_");
        }

        // 6. Số thứ tự phân cấp (1. hoặc 1.1. hoặc 1.1.1.)
        Matcher mNum = Pattern.compile("^(\\d+(?:\\.\\d+)*)\\.", Pattern.CASE_INSENSITIVE).matcher(clean);
        if (mNum.find()) {
            return "MUC_" + mNum.group(1).replace(".", "_");
        }

        // 7. Chữ cái phân cấp (A. hoặc B.)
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
        // Approximate for Vietnamese: ~3.5 chars per token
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
