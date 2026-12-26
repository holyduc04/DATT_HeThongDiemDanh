package com.attendance.module.chatbot.engine.tool;

import com.attendance.module.auth.model.User;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import java.time.LocalDate;
import java.util.*;

/**
 * Bộ điều phối chung (Mediator) kết hợp:
 * <ol>
 *   <li><b>Khuôn cố định trên Domain</b> ({@link DomainContextContributor#requiredInputKeys()},
 *       {@link DomainContextContributor#requiredPermission()}, {@link DomainContextContributor#enrichesDomains()},
 *       {@link DomainContextContributor#causalOrder()}).</li>
 *   <li><b>Diễn biến động tự sinh trên Turn Blackboard</b> ({@link ToolExecutionContext}):
 *       tự chiếu (project) tham số từ diễn biến hiện tại sang khuôn cố định của từng Domain tiền điều kiện,
 *       kiểm tra & cache quyền MDO-RBAC tập trung, và cache kết quả theo từng thực thể/khoảng thời gian.</li>
 * </ol>
 */
@Slf4j
@Component
public class DomainContextCoordinator {

    private final ObjectProvider<DomainContextContributor> contributorProvider;
    @Autowired(required = false)
    private ChatbotQuerySupport support;

    private volatile Map<String, DomainContextContributor> contributorsByDomain;

    @Autowired
    public DomainContextCoordinator(
            ObjectProvider<DomainContextContributor> contributorProvider,
            @Autowired(required = false) ChatbotQuerySupport support) {
        this.contributorProvider = contributorProvider;
        this.support = support;
    }

    /** Constructor thuận tiện cho unit test thuần không cần Spring container. */
    public DomainContextCoordinator(List<DomainContextContributor> contributors) {
        this(contributors, null);
    }

    public DomainContextCoordinator(List<DomainContextContributor> contributors, ChatbotQuerySupport support) {
        this.contributorProvider = null;
        this.support = support;
        this.contributorsByDomain = indexContributors(contributors);
    }

    private Map<String, DomainContextContributor> resolveContributors() {
        Map<String, DomainContextContributor> map = this.contributorsByDomain;
        if (map != null) {
            return map;
        }
        synchronized (this) {
            if (this.contributorsByDomain == null) {
                List<DomainContextContributor> list = contributorProvider != null
                        ? contributorProvider.orderedStream().toList()
                        : List.of();
                this.contributorsByDomain = indexContributors(list);
            }
            return this.contributorsByDomain;
        }
    }

    private Map<String, DomainContextContributor> indexContributors(List<DomainContextContributor> contributors) {
        Map<String, DomainContextContributor> map = new LinkedHashMap<>();
        if (contributors != null) {
            for (DomainContextContributor c : contributors) {
                if (c != null && c.domain() != null && !c.domain().isBlank()) {
                    String key = c.domain().trim().toUpperCase(Locale.ROOT);
                    map.put(key, c);
                    log.info("Đã đăng ký DomainContextContributor: {} (order={}, perm={}, enriches={})",
                            key, c.causalOrder(), c.requiredPermission(), c.enrichesDomains());
                }
            }
        }
        return Collections.unmodifiableMap(map);
    }

    /**
     * Tự động phát hiện và thu thập các Domain tiền điều kiện nhân-quả (bắc cầu trên DAG) cho {@code callerDomain}
     * dựa trên diễn biến thực tế {@code currentTurnAttributes}.
     * Module gọi không cần biết tên các module phụ thuộc.
     */
    public Map<String, Object> resolveCausalPreconditions(
            ToolExecutionContext executionContext,
            String callerDomain,
            Map<String, Object> currentTurnAttributes) {
        return resolveCausalGraph(executionContext, callerDomain, currentTurnAttributes, false, Set.of());
    }

    /**
     * Phiên bản có cắt tỉa ({@code Query Planner Pruning}): loại bỏ trước các domain nặng không cần thiết
     * ({@code excludedDomains}) trước khi thực thi truy vấn DB trên Turn Blackboard.
     */
    public Map<String, Object> resolveCausalPreconditions(
            ToolExecutionContext executionContext,
            String callerDomain,
            Map<String, Object> currentTurnAttributes,
            Set<String> excludedDomains) {
        return resolveCausalGraph(executionContext, callerDomain, currentTurnAttributes, false,
                excludedDomains != null ? excludedDomains : Set.of());
    }

    /**
     * Thu thập toàn bộ chuỗi nhân-quả bắc cầu trên DAG dẫn tới {@code targetDomain} VÀ bao gồm cả chính {@code targetDomain}
     * theo đúng thứ tự {@link DomainContextContributor#causalOrder()} tăng dần.
     * Dùng cho các tác vụ/đơn từ thuộc một Domain mà hoàn toàn không cần sửa {@code enrichesDomains()} của các Contributor.
     */
    public Map<String, Object> resolveCausalChainIncludingSelf(
            ToolExecutionContext executionContext,
            String targetDomain,
            Map<String, Object> currentTurnAttributes) {
        return resolveCausalGraph(executionContext, targetDomain, currentTurnAttributes, true, Set.of());
    }

    private Map<String, Object> resolveCausalGraph(
            ToolExecutionContext executionContext,
            String targetDomain,
            Map<String, Object> currentTurnAttributes,
            boolean includeTargetSelf,
            Set<String> excludedDomains) {
        if (executionContext == null || targetDomain == null || targetDomain.isBlank()) {
            return Map.of();
        }
        String normTarget = targetDomain.trim().toUpperCase(Locale.ROOT);
        Map<String, DomainContextContributor> all = resolveContributors();

        // Duyệt ngược DAG bắc cầu: tìm mọi Contributor làm tiền điều kiện trực tiếp hoặc gián tiếp cho targetDomain
        Set<String> visited = new LinkedHashSet<>();
        Deque<String> queue = new ArrayDeque<>();
        queue.add(normTarget);
        if (includeTargetSelf && all.containsKey(normTarget)) {
            visited.add(normTarget);
        }

        while (!queue.isEmpty()) {
            String curr = queue.poll();
            for (DomainContextContributor c : all.values()) {
                String cDom = c.domain().trim().toUpperCase(Locale.ROOT);
                if (cDom.equals(curr)) continue;
                boolean feedsCurr = c.enrichesDomains() != null && c.enrichesDomains().stream()
                        .anyMatch(d -> curr.equalsIgnoreCase(d));
                if (feedsCurr && visited.add(cDom)) {
                    queue.add(cDom);
                }
            }
        }

        List<String> orderedDomains = visited.stream()
                .filter(d -> excludedDomains == null || !excludedDomains.contains(d))
                .map(all::get)
                .filter(Objects::nonNull)
                .sorted(Comparator.comparingInt(DomainContextContributor::causalOrder))
                .map(c -> c.domain().trim().toUpperCase(Locale.ROOT))
                .distinct()
                .toList();

        return collectLinkedContext(executionContext, orderedDomains, currentTurnAttributes);
    }

    public Map<String, Object> collectLinkedContext(
            ToolExecutionContext executionContext,
            List<String> targetDomains,
            Map<String, Object> attributes) {
        if (executionContext == null || targetDomains == null || targetDomains.isEmpty()) {
            return Map.of();
        }
        Map<String, DomainContextContributor> registry = resolveContributors();
        DomainContextRequest rawReq = new DomainContextRequest(executionContext, attributes);
        LocalDate today = executionContext.getToday() != null ? executionContext.getToday() : LocalDate.now();
        Map<String, Object> linked = new LinkedHashMap<>();

        List<DomainContextContributor> ordered = targetDomains.stream()
                .filter(Objects::nonNull)
                .map(d -> registry.get(d.trim().toUpperCase(Locale.ROOT)))
                .filter(Objects::nonNull)
                .distinct()
                .sorted(Comparator.comparingInt(DomainContextContributor::causalOrder))
                .toList();

        for (DomainContextContributor contributor : ordered) {
            String domain = contributor.domain().trim().toUpperCase(Locale.ROOT);
            DomainContextRequest projectedReq = rawReq.projectForDomain(contributor.requiredInputKeys(), today);
            if (!projectedReq.satisfies(contributor.requiredInputKeys())) {
                continue;
            }

            // Cổng Permission tập trung trên Turn Blackboard
            if (!checkPermissionOnBoard(executionContext, projectedReq, contributor.requiredPermission())) {
                log.info("[BLACKBOARD] domain={} order={} DENIED perm={} attrs={}",
                        domain, contributor.causalOrder(), contributor.requiredPermission(), projectedReq.attributes());
                continue;
            }

            String cacheKey = projectedReq.cacheFingerprint(domain);
            Optional<Map<String, Object>> cached = executionContext.getBlackboardEntry(cacheKey);
            Optional<Map<String, Object>> value;
            boolean hit = cached != null;
            if (hit) {
                value = cached;
            } else {
                try {
                    value = contributor.contribute(projectedReq);
                    if (value == null) value = Optional.empty();
                } catch (Exception e) {
                    log.debug("[BLACKBOARD] Lỗi đóng góp ngữ cảnh domain={}: {}", domain, e.getMessage());
                    value = Optional.empty();
                }
                executionContext.putBlackboardEntry(cacheKey, value);
            }
            log.info("[BLACKBOARD] domain={} order={} hit={} attrs={} -> {}",
                    domain, contributor.causalOrder(), hit, projectedReq.attributes(), value.orElse(Map.of()));
            value.ifPresent(map -> {
                if (!map.isEmpty()) {
                    linked.put(domain, map);
                }
            });
        }
        return linked;
    }

    private boolean checkPermissionOnBoard(
            ToolExecutionContext ctx,
            DomainContextRequest projectedReq,
            String requiredPerm) {
        if (requiredPerm == null || requiredPerm.isBlank()) {
            return true;
        }
        Long targetUserId = projectedReq.getLong(DomainContextRequest.KEY_USER_ID);
        if (targetUserId == null) {
            return true;
        }
        User currentUser = ctx.getCurrentUser();
        if (support != null) {
            return support.canAccessPrivateUser(targetUserId, currentUser, requiredPerm);
        }
        return currentUser != null && (Objects.equals(targetUserId, currentUser.getId())
                || "ROLE_ADMIN".equalsIgnoreCase(currentUser.getRole())
                || "ROLE_HR".equalsIgnoreCase(currentUser.getRole()));
    }
}
