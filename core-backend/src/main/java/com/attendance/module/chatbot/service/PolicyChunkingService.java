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

    private static final Pattern ARTICLE_HEADER_PATTERN =
            Pattern.compile("^(?:#{1,3}\\s+)?(Điều\\s+\\d+[.:]?\\s*[^\\r\\n]*)", Pattern.MULTILINE | Pattern.CASE_INSENSITIVE);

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
     */
    public List<RawChunk> splitIntoChunks(String policyTitle, String policyContent, String provider, String model) {
        if (policyContent == null || policyContent.isBlank()) {
            return Collections.emptyList();
        }

        List<RawChunk> chunks = new ArrayList<>();
        Matcher matcher = ARTICLE_HEADER_PATTERN.matcher(policyContent);

        List<Integer> headerStarts = new ArrayList<>();
        List<Integer> headerEnds = new ArrayList<>();
        List<String> titles = new ArrayList<>();

        while (matcher.find()) {
            headerStarts.add(matcher.start());
            headerEnds.add(matcher.end());
            titles.add(matcher.group(1).trim());
        }

        if (headerStarts.isEmpty()) {
            // Fallback: chunk by general markdown header or paragraphs
            return splitByParagraphs(policyTitle, policyContent, provider, model);
        }

        for (int i = 0; i < headerStarts.size(); i++) {
            String title = titles.get(i);
            int contentStart = headerEnds.get(i);
            int contentEnd = (i + 1 < headerStarts.size()) ? headerStarts.get(i + 1) : policyContent.length();

            String body = policyContent.substring(contentStart, contentEnd).trim();
            String sectionCode = extractSectionCode(title, i + 1);

            String enriched = String.format("[Quy chế: %s]\n[%s]\n%s", policyTitle, title, body);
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
        for (String p : paragraphs) {
            String clean = p.trim();
            if (clean.length() < 20) {
                continue;
            }
            String sectionCode = "SEC_" + index;
            String title = String.format("Mục %d - %s", index, policyTitle);
            String enriched = String.format("[Quy chế: %s]\n[%s]\n%s", policyTitle, title, clean);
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

    private String extractSectionCode(String title, int fallbackIndex) {
        Pattern numPattern = Pattern.compile("Điều\\s+(\\d+)", Pattern.CASE_INSENSITIVE);
        Matcher m = numPattern.matcher(title);
        if (m.find()) {
            return "DIEU_" + m.group(1);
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
