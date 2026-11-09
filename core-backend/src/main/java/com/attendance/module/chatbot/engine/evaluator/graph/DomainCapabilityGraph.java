package com.attendance.module.chatbot.engine.evaluator.graph;

import com.attendance.module.chatbot.context.BusinessDomain;
import com.attendance.module.chatbot.engine.evaluator.provider.AttributeDescriptor;
import com.attendance.module.chatbot.engine.evaluator.provider.DomainAttributeProvider;
import com.attendance.module.chatbot.engine.logic.AttributeKey;
import com.attendance.module.chatbot.engine.temporal.TimeWindow;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import java.text.Normalizer;
import java.util.*;
import java.util.regex.Pattern;

/**
 * Đồ thị Năng lực Ngữ nghĩa (Domain Capability Graph).
 * Hoạt động như một Internal MCP Server / Semantic Knowledge Base:
 * - Quản lý các Node Gốc (DomainNode) và các Node Vệ tinh (SatelliteCapabilityNode).
 * - Lập chỉ mục đa chiều (Domain, AttributeKey, String Key, Semantic Aliases).
 * - Tự động định tuyến và kích hoạt trực tiếp hàm xử lý (Method Reference) mà không cần switch-case.
 */
@Slf4j
@Component
public class DomainCapabilityGraph {

    private final Map<BusinessDomain, DomainNode> domainNodes = new EnumMap<>(BusinessDomain.class);
    private final Map<String, SatelliteCapabilityNode> keyToNode = new HashMap<>();
    private final Map<AttributeKey, SatelliteCapabilityNode> attrKeyToNode = new EnumMap<>(AttributeKey.class);
    private final Map<String, SatelliteCapabilityNode> aliasToNode = new HashMap<>();
    private final List<SatelliteCapabilityNode> allCapabilities = new ArrayList<>();

    private static final Pattern DIACRITICS = Pattern.compile("\\p{InCombiningDiacriticalMarks}+");

    @Autowired
    public DomainCapabilityGraph(List<DomainAttributeProvider> providers) {
        if (providers != null) {
            for (DomainAttributeProvider provider : providers) {
                registerProvider(provider);
            }
        }
        log.info("DomainCapabilityGraph đã khởi tạo thành công: {} domains, {} capabilities",
                domainNodes.size(), allCapabilities.size());
    }

    public synchronized void registerProvider(DomainAttributeProvider provider) {
        if (provider == null) {
            return;
        }

        BusinessDomain domain = provider.domain() != null ? provider.domain() : BusinessDomain.GENERAL;
        DomainNode domainNode = domainNodes.computeIfAbsent(domain, d -> new DomainNode(d, provider));

        List<AttributeDescriptor> descriptors = provider.getDescriptors();
        if (descriptors != null && !descriptors.isEmpty()) {
            for (AttributeDescriptor descriptor : descriptors) {
                registerCapability(domainNode, descriptor);
            }
        } else if (provider.supportedAttributes() != null) {
            // Tương thích ngược: Provider kiểu cũ chưa khai báo getDescriptors()
            for (AttributeKey key : provider.supportedAttributes()) {
                AttributeDescriptor fallback = new AttributeDescriptor(
                        key,
                        domain,
                        key.name(),
                        List.of(),
                        key.semanticDescription(),
                        (userId, window) -> provider.resolveAttribute(userId, key, window)
                );
                registerCapability(domainNode, fallback);
            }
        }
    }

    private void registerCapability(DomainNode domainNode, AttributeDescriptor descriptor) {
        SatelliteCapabilityNode node = new SatelliteCapabilityNode(descriptor, domainNode);
        domainNode.addCapability(node);

        if (node.getKey() != null) {
            keyToNode.put(node.getKey().toLowerCase(), node);
        }
        if (node.getAttributeKey() != null) {
            attrKeyToNode.put(node.getAttributeKey(), node);
        }

        // Lập chỉ mục từ đồng nghĩa (Aliases) cho Lexical / Exact matching
        if (descriptor.semanticAliases() != null) {
            for (String alias : descriptor.semanticAliases()) {
                if (alias != null && !alias.isBlank()) {
                    String norm = normalizeAlias(alias);
                    aliasToNode.put(norm, node);
                }
            }
        }

        allCapabilities.add(node);
    }

    public Optional<SatelliteCapabilityNode> findNode(AttributeKey key) {
        if (key == null) return Optional.empty();
        return Optional.ofNullable(attrKeyToNode.get(key));
    }

    public Optional<SatelliteCapabilityNode> findNode(String key) {
        if (key == null) return Optional.empty();
        return Optional.ofNullable(keyToNode.get(key.toLowerCase()));
    }

    public Optional<SatelliteCapabilityNode> findByExactAlias(String phrase) {
        if (phrase == null || phrase.isBlank()) return Optional.empty();
        String norm = normalizeAlias(phrase);
        return Optional.ofNullable(aliasToNode.get(norm));
    }

    public List<SatelliteCapabilityNode> getCapabilities(BusinessDomain domain) {
        DomainNode dNode = domainNodes.get(domain);
        if (dNode == null) return Collections.emptyList();
        return new ArrayList<>(dNode.getCapabilities());
    }

    public Collection<DomainNode> getDomainNodes() {
        return Collections.unmodifiableCollection(domainNodes.values());
    }

    public Collection<SatelliteCapabilityNode> getAllCapabilities() {
        return Collections.unmodifiableList(allCapabilities);
    }

    /**
     * Định tuyến và kích hoạt trực tiếp hàm xử lý theo AttributeKey
     */
    public Object execute(AttributeKey key, Long userId, TimeWindow window) {
        if (key == null || userId == null) return null;
        SatelliteCapabilityNode node = attrKeyToNode.get(key);
        if (node != null) {
            return node.execute(userId, window);
        }
        log.debug("DomainCapabilityGraph: Không tìm thấy node cho AttributeKey={}", key);
        return null;
    }

    /**
     * Định tuyến và kích hoạt trực tiếp hàm xử lý theo chuỗi key định danh
     */
    public Object execute(String key, Long userId, TimeWindow window) {
        if (key == null || userId == null) return null;
        SatelliteCapabilityNode node = keyToNode.get(key.toLowerCase());
        if (node != null) {
            return node.execute(userId, window);
        }
        log.debug("DomainCapabilityGraph: Không tìm thấy node cho key='{}'", key);
        return null;
    }

    /**
     * Tra cứu và kích hoạt các Companion Links (Cạnh Đồng hành) gắn với thuộc tính chính để làm giàu ngữ cảnh
     */
    public Map<AttributeKey, Object> resolveCompanions(AttributeKey mainKey, Long userId, TimeWindow window) {
        if (mainKey == null || userId == null) return Collections.emptyMap();
        SatelliteCapabilityNode node = attrKeyToNode.get(mainKey);
        if (node == null || node.getCompanionKeys().isEmpty()) return Collections.emptyMap();

        Map<AttributeKey, Object> map = new EnumMap<>(AttributeKey.class);
        for (AttributeKey companionKey : node.getCompanionKeys()) {
            Object val = execute(companionKey, userId, window);
            if (val != null) {
                map.put(companionKey, val);
            }
        }
        return Collections.unmodifiableMap(map);
    }

    /**
     * Tra cứu và kích hoạt các Precondition Links (Cạnh Tiên quyết) gắn với thuộc tính chính
     */
    public Map<AttributeKey, Object> resolvePreconditions(AttributeKey mainKey, Long userId, TimeWindow window) {
        if (mainKey == null || userId == null) return Collections.emptyMap();
        SatelliteCapabilityNode node = attrKeyToNode.get(mainKey);
        if (node == null || node.getPreconditionKeys().isEmpty()) return Collections.emptyMap();

        Map<AttributeKey, Object> map = new EnumMap<>(AttributeKey.class);
        for (AttributeKey preKey : node.getPreconditionKeys()) {
            Object val = execute(preKey, userId, window);
            if (val != null) {
                map.put(preKey, val);
            }
        }
        return Collections.unmodifiableMap(map);
    }

    /**
     * Kết quả thẩm định tiền đề và thực thi năng lực thuộc tính (Sub-Module Result).
     * @param shortCircuited Cờ báo hiệu chuỗi mắt xích có bị ngắt mạch sớm do thiếu dữ liệu cơ sở không
     * @param haltReason Lý do ngắt mạch khách quan dựa trên sự thật CSDL để trả lời thẳng cho người dùng
     * @param resultValue Giá trị thuộc tính tính toán được nếu tiền đề thỏa mãn
     * @param preconditionValues Bản đồ lưu các giá trị tiền đề đã thu thập được từ các module trước đó
     */
    public record PreconditionEvaluationResult(
            boolean shortCircuited,
            String haltReason,
            Object resultValue,
            Map<AttributeKey, Object> preconditionValues
    ) {
        public static PreconditionEvaluationResult halt(String reason, Map<AttributeKey, Object> preValues) {
            return new PreconditionEvaluationResult(true, reason, null, preValues);
        }
        public static PreconditionEvaluationResult pass(Object resultValue, Map<AttributeKey, Object> preValues) {
            return new PreconditionEvaluationResult(false, null, resultValue, preValues);
        }
    }

    /**
     * [KIẾN TRÚC SUB-MODULE MẮT XÍCH NHÂN QUẢ]:
     * Thực thi một Sub-Module vệ tinh (Satellite Capability Node) kèm thẩm định các mắt xích tiền đề (preconditionKeys).
     * Áp dụng cơ chế Ngắt Mạch Sớm (Short-Circuit Evaluation):
     * - Ví dụ: Muốn tính CHECKIN_STATUS hay LATE_COUNT (Đi muộn), hệ thống bắt buộc phải kiểm tra ASSIGNED_SHIFT (Ca làm việc).
     * - Nếu nhân viên không có ca làm việc trong ngày (ngày nghỉ/chưa xếp ca) -> Ngắt mạch ngay lập tức!
     * - Không cho phép luồng chạy tiếp sang Policy RAG hay tự động suy đoán một ca hành chính 8h00 giả định.
     */
    public PreconditionEvaluationResult executeWithPreconditions(AttributeKey key, Long userId, TimeWindow window) {
        if (key == null || userId == null) {
            return PreconditionEvaluationResult.pass(null, Collections.emptyMap());
        }

        SatelliteCapabilityNode node = attrKeyToNode.get(key);
        if (node == null) {
            return PreconditionEvaluationResult.pass(null, Collections.emptyMap());
        }

        // 1. Tự động duyệt ngược đồ thị và thực thi các Sub-Module tiền đề trước
        Map<AttributeKey, Object> preValues = resolvePreconditions(key, userId, window);

        // 2. Kiểm tra tính toàn vẹn của chuỗi mắt xích:
        // Nếu thuộc tính yêu cầu tiền đề CA LÀM VIỆC (ASSIGNED_SHIFT), kiểm tra xem người này có ca thực tế không
        if (node.getPreconditionKeys().contains(AttributeKey.ASSIGNED_SHIFT)) {
            Object shiftVal = preValues.get(AttributeKey.ASSIGNED_SHIFT);
            if (shiftVal == null || "Không có ca".equalsIgnoreCase(shiftVal.toString().trim())) {
                log.info("[GRAPH_SHORT_CIRCUIT] Sub-Module '{}' kích hoạt ngắt mạch sớm vì User ID={} không có ca thực tế", key, userId);
                return PreconditionEvaluationResult.halt(
                        "Hôm nay bạn không có lịch phân ca làm việc (ngày nghỉ theo lịch). Do đó, việc bạn đến công ty không bị tính là đi làm hay phát sinh lỗi đi muộn.",
                        preValues
                );
            }
        }

        // 3. Tiền đề thỏa mãn -> Kích hoạt Handler nghiệp vụ chính của Sub-Module
        Object mainResult = node.execute(userId, window);
        return PreconditionEvaluationResult.pass(mainResult, preValues);
    }

    private String normalizeAlias(String raw) {
        if (raw == null) return "";
        String lower = raw.trim().toLowerCase();
        String nfd = Normalizer.normalize(lower, Normalizer.Form.NFD);
        return DIACRITICS.matcher(nfd).replaceAll("").replaceAll("\\s+", " ").trim();
    }
}
