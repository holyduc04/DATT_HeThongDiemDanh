package com.attendance.module.chatbot.engine.evaluator;

import com.attendance.module.auth.model.User;
import com.attendance.module.auth.service.DataScopeService;
import com.attendance.module.chatbot.engine.logic.AttributeKey;
import com.attendance.module.chatbot.engine.logic.ConditionNode;
import com.attendance.module.chatbot.engine.logic.LogicalOp;
import com.attendance.module.chatbot.engine.relation.SubjectPipelineResolver;
import com.attendance.module.chatbot.engine.security.VisibilityTier;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import java.util.*;

@Slf4j
@Component
public class ConditionTreeEvaluator {

    private final AttributeDataProvider attributeDataProvider;
    private final DataScopeService dataScopeService;
    private final SubjectPipelineResolver resolver;

    public record EvaluationResult(
            Set<Long> matchingUserIds,
            Set<Long> unauthorizedUserIds,
            Map<Long, Map<AttributeKey, Object>> cachedValues
    ) {}

    @Autowired
    public ConditionTreeEvaluator(
            AttributeDataProvider attributeDataProvider,
            @Autowired(required = false) DataScopeService dataScopeService,
            @Autowired(required = false) SubjectPipelineResolver resolver) {
        this.attributeDataProvider = attributeDataProvider;
        this.dataScopeService = dataScopeService;
        this.resolver = resolver;
    }

    public ConditionTreeEvaluator(
            AttributeDataProvider attributeDataProvider,
            DataScopeService dataScopeService) {
        this(attributeDataProvider, dataScopeService, null);
    }

    public EvaluationResult evaluate(ConditionNode node, Set<Long> candidateUserIds, User currentUser) {
        if (candidateUserIds == null || candidateUserIds.isEmpty()) {
            return new EvaluationResult(Collections.emptySet(), Collections.emptySet(), Collections.emptyMap());
        }

        Map<Long, Map<AttributeKey, Object>> cachedValues = new HashMap<>();
        Set<Long> unauthorizedUserIds = new LinkedHashSet<>();

        if (node == null) {
            return new EvaluationResult(new LinkedHashSet<>(candidateUserIds), Collections.emptySet(), cachedValues);
        }

        Set<Long> matchingUserIds = evaluateNode(node, candidateUserIds, currentUser, unauthorizedUserIds, cachedValues);
        return new EvaluationResult(matchingUserIds, unauthorizedUserIds, cachedValues);
    }

    private Set<Long> evaluateNode(
            ConditionNode node,
            Set<Long> candidates,
            User currentUser,
            Set<Long> unauthorizedCollector,
            Map<Long, Map<AttributeKey, Object>> cachedValues) {

        if (node instanceof ConditionNode.LogicalGroupNode group) {
            if (group.children() == null || group.children().isEmpty()) {
                return new LinkedHashSet<>(candidates);
            }

            if (group.operator() == LogicalOp.AND) {
                Set<Long> currentMatching = new LinkedHashSet<>(candidates);
                for (ConditionNode child : group.children()) {
                    Set<Long> childMatching = evaluateNode(child, currentMatching, currentUser, unauthorizedCollector, cachedValues);
                    currentMatching.retainAll(childMatching);
                    if (currentMatching.isEmpty()) {
                        break;
                    }
                }
                return currentMatching;
            } else {
                // OR
                Set<Long> combinedMatching = new LinkedHashSet<>();
                for (ConditionNode child : group.children()) {
                    Set<Long> childMatching = evaluateNode(child, candidates, currentUser, unauthorizedCollector, cachedValues);
                    combinedMatching.addAll(childMatching);
                }
                return combinedMatching;
            }
        }

        if (node instanceof ConditionNode.NotNode notNode) {
            Set<Long> childMatching = evaluateNode(notNode.child(), candidates, currentUser, unauthorizedCollector, cachedValues);
            Set<Long> negatedMatching = new LinkedHashSet<>(candidates);
            negatedMatching.removeAll(childMatching);
            // BẢO MẬT RBAC: Tuyệt đối không để user không có quyền truy cập bị lọt vào tập kết quả phủ định
            negatedMatching.removeAll(unauthorizedCollector);
            return negatedMatching;
        }

        if (node instanceof ConditionNode.AtomicPredicateNode predicate) {
            Set<Long> matching = new LinkedHashSet<>();
            AttributeKey attr = predicate.attribute();

            for (Long userId : candidates) {
                // RBAC Pre-filter
                if (attr.visibility() == VisibilityTier.PROTECTED) {
                    if (!isAuthorizedToAccess(userId, attr, currentUser)) {
                        unauthorizedCollector.add(userId);
                        continue; // Loại khỏi matching pool của predicate này
                    }
                }

                // Cache actual value
                Object actualVal = attributeDataProvider.getAttributeValue(userId, attr, predicate.timeWindow());
                cachedValues.computeIfAbsent(userId, k -> new HashMap<>()).put(attr, actualVal);

                boolean matches = attributeDataProvider.evaluatePredicate(
                        userId,
                        attr,
                        predicate.operator(),
                        predicate.targetValue(),
                        predicate.timeWindow()
                );
                if (matches) {
                    matching.add(userId);
                }
            }
            return matching;
        }

        if (node instanceof ConditionNode.RelationPredicateNode relNode) {
            if (resolver == null) {
                return new LinkedHashSet<>(candidates);
            }
            SubjectPipelineResolver.PipelineResolutionResult relResult = resolver.resolve(relNode.pipeline(), currentUser);
            Set<Long> matching = new LinkedHashSet<>(candidates);
            if (relResult != null && relResult.resolvedUserIds() != null) {
                matching.retainAll(relResult.resolvedUserIds());
            } else {
                matching.clear();
            }
            return matching;
        }

        return new LinkedHashSet<>(candidates);
    }

    public boolean isAuthorizedToAccess(Long targetUserId, AttributeKey attribute, User currentUser) {
        if (targetUserId == null) return false;
        if (currentUser != null && targetUserId.equals(currentUser.getId())) {
            return true; // Dữ liệu của chính mình luôn được phép
        }
        if (attribute.visibility() == VisibilityTier.PUBLIC) {
            return true;
        }
        if (dataScopeService == null) {
            return false;
        }

        List<String> permCodes = attribute.permissionCodes();
        if (permCodes == null || permCodes.isEmpty()) {
            return dataScopeService.canAccessUser(targetUserId, "user:read");
        }

        for (String perm : permCodes) {
            if (dataScopeService.canAccessUser(targetUserId, perm)) {
                return true;
            }
        }
        return false;
    }
}
