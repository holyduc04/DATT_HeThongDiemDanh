package com.attendance.module.chatbot.engine.tool;

import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import java.util.*;

/**
 * Bộ điều phối chung (Mediator) quản lý việc trao đổi ngữ cảnh liên-domain qua Turn Blackboard
 * nằm trong {@link ToolExecutionContext}.
 * <p>
 * - Các domain hoàn toàn cô lập, không import trực tiếp repository/service của nhau.
 * - Dùng {@link ObjectProvider} để phân giải lazy, tránh circular dependency khi một domain
 *   vừa đóng góp ({@link DomainContextContributor}) vừa hỏi ngữ cảnh liên-domain.
 * - Kết quả đã đóng góp trong lượt chat được cache trên Blackboard theo {@code (domain + attributes)}.
 */
@Slf4j
@Component
public class DomainContextCoordinator {

    private final ObjectProvider<DomainContextContributor> contributorProvider;
    private volatile Map<String, DomainContextContributor> contributorsByDomain;

    @Autowired
    public DomainContextCoordinator(ObjectProvider<DomainContextContributor> contributorProvider) {
        this.contributorProvider = contributorProvider;
    }

    /** Constructor thuận tiện cho unit test thuần không cần Spring container. */
    public DomainContextCoordinator(List<DomainContextContributor> contributors) {
        this.contributorProvider = null;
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
                    log.info("Đã đăng ký DomainContextContributor: {}", key);
                }
            }
        }
        return Collections.unmodifiableMap(map);
    }

    public Map<String, Object> collectLinkedContext(
            ToolExecutionContext executionContext,
            List<String> targetDomains,
            Map<String, Object> attributes) {
        if (executionContext == null || targetDomains == null || targetDomains.isEmpty()) {
            return Map.of();
        }
        Map<String, DomainContextContributor> registry = resolveContributors();
        DomainContextRequest req = new DomainContextRequest(executionContext, attributes);
        Map<String, Object> linked = new LinkedHashMap<>();

        for (String rawDomain : targetDomains) {
            if (rawDomain == null || rawDomain.isBlank()) continue;
            String domain = rawDomain.trim().toUpperCase(Locale.ROOT);
            DomainContextContributor contributor = registry.get(domain);
            if (contributor == null) continue;

            String cacheKey = req.cacheFingerprint(domain);
            Optional<Map<String, Object>> cached = executionContext.getBlackboardEntry(cacheKey);
            Optional<Map<String, Object>> value;
            if (cached != null) {
                value = cached;
            } else {
                try {
                    value = contributor.contribute(req);
                    if (value == null) value = Optional.empty();
                } catch (Exception e) {
                    log.debug("[BLACKBOARD] Lỗi đóng góp ngữ cảnh domain={}: {}", domain, e.getMessage());
                    value = Optional.empty();
                }
                executionContext.putBlackboardEntry(cacheKey, value);
            }
            value.ifPresent(map -> {
                if (!map.isEmpty()) {
                    linked.put(domain, map);
                }
            });
        }
        return linked;
    }
}
