package com.attendance.module.chatbot.service.client;

import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.text.Normalizer;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * Embedding giả lập chạy offline (không cần API ngoài), có nhận biết ngữ nghĩa ở mức khái niệm nghiệp vụ.
 * <ul>
 *   <li>Chiều [0, LEXICAL_DIM): băm unigram + bigram của văn bản đã bỏ dấu, bỏ từ dừng.</li>
 *   <li>Chiều [LEXICAL_DIM, 768): các chiều khái niệm (concept) - từ đồng nghĩa nghiệp vụ cùng kích hoạt một chiều,
 *       giúp "bộ phận tính lương" gần với "Phòng Kế toán - Tài chính" dù khác mặt chữ.</li>
 * </ul>
 */
@Slf4j
@Component
public class MockEmbeddingClient implements EmbeddingClient {

    private static final int DEFAULT_DIMENSION = 768;
    private static final int CONCEPT_DIM = 64;
    private static final int LEXICAL_DIM = DEFAULT_DIMENSION - CONCEPT_DIM;

    private static final float UNIGRAM_WEIGHT = 1.0f;
    private static final float BIGRAM_WEIGHT = 1.5f;
    private static final float CONCEPT_WEIGHT = 1.5f;

    private static final Pattern DIACRITICS = Pattern.compile("\\p{InCombiningDiacriticalMarks}+");

    /** Từ dừng (đã bỏ dấu) không mang nghĩa nghiệp vụ, tránh tạo độ tương đồng giả giữa các câu không liên quan. */
    private static final Set<String> STOP_WORDS = Set.of(
            "cho", "toi", "minh", "em", "xin", "thong", "tin", "cua", "ban", "co", "the", "khong", "mot", "vai",
            "noi", "dung", "can", "lien", "he", "la", "ai", "bi", "duoc", "nhe", "a", "oi", "va", "voi", "den",
            "ve", "thi", "da", "chua", "nao", "gi", "nay", "do", "cac", "nhung", "dang", "se", "rat", "xem"
    );

    /**
     * Khái niệm nghiệp vụ -> tập cụm từ đồng nghĩa (đã bỏ dấu, chữ thường).
     * Thứ tự khai báo quyết định chỉ số chiều khái niệm nên phải ổn định (LinkedHashMap).
     */
    private static final Map<String, List<String>> CONCEPTS = new LinkedHashMap<>();
    static {
        CONCEPTS.put("PAYROLL", List.of("luong", "tinh luong", "bang luong", "phieu luong", "ke toan", "tai chinh",
                "thu nhap", "payroll", "tam ung", "hach toan", "thue"));
        CONCEPTS.put("HR", List.of("nhan su", "hr", "phuc loi", "tuyen dung", "hop dong", "bao hiem", "nhan luc"));
        CONCEPTS.put("TECH", List.of("ky thuat", "trien khai", "cong nghe", "phan mem", "it", "he thong mang"));
        CONCEPTS.put("SALES", List.of("kinh doanh", "ban hang", "khach hang", "sales", "thi truong", "van hanh"));
        CONCEPTS.put("EXECUTIVE", List.of("giam doc", "ban giam doc", "dieu hanh", "tong giam doc"));
        CONCEPTS.put("ATTENDANCE", List.of("cham cong", "diem danh", "check in", "check out", "checkin", "checkout",
                "quet mat", "vao ca", "ra ve"));
        CONCEPTS.put("LATE", List.of("di muon", "di tre", "tre gio", "muon"));
        CONCEPTS.put("FORGOT", List.of("quen cham cong", "quen check", "quen diem danh", "thieu cong", "bo sung cong",
                "giai trinh", "sua gio cong", "quen"));
        CONCEPTS.put("LEAVE", List.of("phep", "nghi phep", "ngay phep", "tru phep", "phep nam", "nghi om", "thai san",
                "don nghi"));
        CONCEPTS.put("MANAGER", List.of("truong phong", "quan ly", "sep", "lanh dao", "manager", "line manager",
                "nguoi phu trach"));
        CONCEPTS.put("SHIFT", List.of("ca lam", "lam ca", "ca gi", "ca nao", "ca sang", "ca chieu", "phan ca", "lich lam",
                "tan ca", "ca kip", "vao ca", "het ca"));
        CONCEPTS.put("POLICY", List.of("quy che", "quy dinh", "noi quy", "chinh sach", "che tai", "muc phat", "phat",
                "khau tru"));
        CONCEPTS.put("OVERTIME", List.of("lam them", "ot", "overtime", "tang ca"));
        CONCEPTS.put("GREETING", List.of("xin chao", "chao ban", "hello", "hi", "cam on", "thoi tiet", "tan gau"));
    }

    private static final List<String> CONCEPT_KEYS = new ArrayList<>(CONCEPTS.keySet());

    @Override
    public float[] embedDocument(String text) {
        return generateVector(text);
    }

    @Override
    public float[] embedQuery(String query) {
        return generateVector(query);
    }

    @Override
    public List<float[]> embedBatch(List<String> texts) {
        if (texts == null || texts.isEmpty()) {
            return Collections.emptyList();
        }
        List<float[]> result = new ArrayList<>(texts.size());
        for (String text : texts) {
            result.add(embedDocument(text));
        }
        return result;
    }

    @Override
    public int getDimension() {
        return DEFAULT_DIMENSION;
    }

    @Override
    public String getProviderName() {
        return "MOCK";
    }

    @Override
    public boolean isAvailable() {
        return true;
    }

    @Override
    public boolean isLocalFast() {
        return true;
    }

    static String normalize(String text) {
        String lower = text.toLowerCase().replace('đ', 'd');
        String stripped = DIACRITICS.matcher(Normalizer.normalize(lower, Normalizer.Form.NFD)).replaceAll("");
        return stripped.replaceAll("[^\\p{L}\\p{Nd}\\s]", " ").replaceAll("\\s+", " ").trim();
    }

    /**
     * Vector xác định (deterministic), không âm, chuẩn hóa L2.
     * Dùng mặt nạ 0x7FFFFFFF để tránh bucket âm khi hashCode = Integer.MIN_VALUE.
     */
    private float[] generateVector(String text) {
        float[] vector = new float[DEFAULT_DIMENSION];
        if (text == null || text.isBlank()) {
            return vector;
        }

        // 1. Phần từ vựng (giữ nguyên hành vi cũ): băm unigram + bigram trên toàn bộ chiều
        String lexical = text.toLowerCase().replaceAll("[^\\p{L}\\p{Nd}\\s]", " ");
        String prev = null;
        for (String token : lexical.trim().split("\\s+")) {
            if (token.isBlank()) {
                continue;
            }
            int bucket = (token.hashCode() & 0x7FFFFFFF) % DEFAULT_DIMENSION;
            vector[bucket] += UNIGRAM_WEIGHT;
            if (prev != null) {
                int biBucket = ((prev + "_" + token).hashCode() & 0x7FFFFFFF) % DEFAULT_DIMENSION;
                vector[biBucket] += BIGRAM_WEIGHT;
            }
            prev = token;
        }

        // 2. Phần khái niệm (cộng thêm): từ đồng nghĩa nghiệp vụ (đã bỏ dấu) cùng kích hoạt một chiều
        String padded = " " + normalize(text) + " ";
        for (int i = 0; i < CONCEPT_KEYS.size() && i < CONCEPT_DIM; i++) {
            for (String phrase : CONCEPTS.get(CONCEPT_KEYS.get(i))) {
                if (padded.contains(" " + phrase + " ")) {
                    vector[LEXICAL_DIM + i] += CONCEPT_WEIGHT;
                    break;
                }
            }
        }

        double sumSquares = 0.0;
        for (float v : vector) {
            sumSquares += v * v;
        }
        float norm = (float) Math.sqrt(sumSquares);
        if (norm > 0) {
            for (int i = 0; i < DEFAULT_DIMENSION; i++) {
                vector[i] /= norm;
            }
        }
        return vector;
    }
}
