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
     * Tự động phát hiện và thu thập các Domain tiền điều kiện nhân-quả cho {@code callerDomain}
     * dựa trên diễn biến thực tế {@code currentTurnAttributes}.
     * Module gọi không cần biết tên các module phụ thuộc.
     */
    public Map<String, Object> resolveCausalPreconditions(
            ToolExecutionContext executionContext,
            String callerDomain,
            Map<String, Object> currentTurnAttributes) {
        if (executionContext == null || callerDomain == null || callerDomain.isBlank()) {
            return Map.of();
        }
        String normCaller = callerDomain.trim().toUpperCase(Locale.ROOT);
        List<String> matchedDomains = resolveContributors().values().stream()
                .filter(c -> !normCaller.equalsIgnoreCase(c.domain()))
                .filter(c -> c.enrichesDomains() != null && c.enrichesDomains().stream()
                        .anyMatch(d -> normCaller.equalsIgnoreCase(d)))
                .sorted(Comparator.comparingInt(DomainContextContributor::causalOrder))
                .map(c -> c.domain().trim().toUpperCase(Locale.ROOT))
                .distinct()
                .toList();
        return collectLinkedContext(executionContext, matchedDomains, currentTurnAttributes);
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
        String permKey = targetUserId + "|" + requiredPerm;
        Boolean cached = ctx.getPermissionBlackboardEntry(permKey);
        if (cached != null) {
            return cached;
        }
        User currentUser = ctx.getCurrentUser();
        boolean allowed;
        if (support != null) {
            allowed = support.canAccessPrivateUser(targetUserId, currentUser, requiredPerm);
        } else {
            allowed = currentUser != null && (Objects.equals(targetUserId, currentUser.getId())
                    || "ROLE_ADMIN".equalsIgnoreCase(currentUser.getRole())
                    || "ROLE_HR".equalsIgnoreCase(currentUser.getRole()));
        }
        ctx.putPermissionBlackboardEntry(permKey, allowed);
        return allowed;
    }
}
