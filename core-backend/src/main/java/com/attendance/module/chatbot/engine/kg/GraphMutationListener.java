package com.attendance.module.chatbot.engine.kg;

import com.attendance.module.attendance.model.Attendance;
import com.attendance.module.attendance.model.TimesheetDeptConfirmation;
import com.attendance.module.attendance.model.TimesheetPeriod;
import com.attendance.module.auth.model.*;
import com.attendance.module.chatbot.engine.graph.OrganizationGraphService;
import com.attendance.module.leave.model.EmployeeRequest;
import com.attendance.module.payroll.model.ContractSalaryVersion;
import com.attendance.module.payroll.model.EmploymentProfile;
import com.attendance.module.payroll.model.PayrollRevision;
import com.attendance.module.payroll.model.SalaryAdvance;
import com.attendance.module.schedule.model.Shift;
import com.attendance.module.schedule.model.UserShiftSchedule;
import com.attendance.module.system.model.Policy;
import jakarta.annotation.PostConstruct;
import jakarta.persistence.EntityManagerFactory;
import lombok.extern.slf4j.Slf4j;
import org.hibernate.event.service.spi.EventListenerRegistry;
import org.hibernate.event.spi.*;
import org.hibernate.internal.SessionFactoryImpl;
import org.hibernate.persister.entity.EntityPersister;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import java.util.Set;

/**
 * Bộ lắng nghe sự kiện ghi dữ liệu sau khi DB commit (Hibernate {@code PostCommit*EventListener}):
 * tự động đánh dấu rebuild {@link OrganizationGraphService} (khi đổi cấu trúc tổ chức)
 * và xóa cache {@link KnowledgeGraphEngine} (khi đổi chấm công, ca, đơn nghỉ, lương, phụ cấp, quyền, quy chế)
 * mà không cần rải lời gọi {@code invalidate()} thủ công ở từng Service/Controller.
 */
@Slf4j
@Component
public class GraphMutationListener implements
        PostCommitInsertEventListener,
        PostCommitUpdateEventListener,
        PostCommitDeleteEventListener {

    private static final Set<Class<?>> STRUCTURAL_ENTITIES = Set.of(
            User.class,
            Department.class,
            Branch.class,
            JobTitle.class,
            Shift.class
    );

    private static final Set<Class<?>> DYNAMIC_FACET_ENTITIES = Set.of(
            Attendance.class,
            UserShiftSchedule.class,
            EmployeeRequest.class,
            ContractSalaryVersion.class,
            EmploymentProfile.class,
            SalaryAdvance.class,
            PermissionGrant.class,
            Policy.class,
            TimesheetPeriod.class,
            TimesheetDeptConfirmation.class,
            PayrollRevision.class
    );

    @Autowired(required = false)
    private EntityManagerFactory entityManagerFactory;

    @Autowired(required = false)
    private OrganizationGraphService organizationGraphService;

    @Autowired(required = false)
    private KnowledgeGraphEngine knowledgeGraphEngine;

    @Autowired(required = false)
    private GlobalFactsRegistry globalFactsRegistry;

    @PostConstruct
    public void registerHibernateListeners() {
        if (entityManagerFactory == null) return;
        try {
            SessionFactoryImpl sessionFactory = entityManagerFactory.unwrap(SessionFactoryImpl.class);
            EventListenerRegistry registry = sessionFactory.getServiceRegistry().getService(EventListenerRegistry.class);
            if (registry != null) {
                registry.getEventListenerGroup(EventType.POST_COMMIT_INSERT).appendListener(this);
                registry.getEventListenerGroup(EventType.POST_COMMIT_UPDATE).appendListener(this);
                registry.getEventListenerGroup(EventType.POST_COMMIT_DELETE).appendListener(this);
                log.info("[KG_MUTATION] Đã gắn Hibernate PostCommit listeners tự động rebuild Knowledge Graph.");
            }
        } catch (Exception e) {
            log.debug("[KG_MUTATION] Không gắn được Hibernate listener (môi trường test): {}", e.getMessage());
        }
    }

    @Override
    public void onPostInsert(PostInsertEvent event) {
        handleMutation(event != null ? event.getEntity() : null);
    }

    @Override
    public void onPostUpdate(PostUpdateEvent event) {
        handleMutation(event != null ? event.getEntity() : null);
    }

    @Override
    public void onPostDelete(PostDeleteEvent event) {
        handleMutation(event != null ? event.getEntity() : null);
    }

    @Override
    public void onPostInsertCommitFailed(PostInsertEvent event) { /* no-op */ }

    @Override
    public void onPostUpdateCommitFailed(PostUpdateEvent event) { /* no-op */ }

    @Override
    public void onPostDeleteCommitFailed(PostDeleteEvent event) { /* no-op */ }

    @Override
    public boolean requiresPostCommitHandling(EntityPersister persister) {
        if (persister == null) return false;
        Class<?> mapped = persister.getMappedClass();
        return isStructural(mapped) || isDynamicFacet(mapped);
    }

    /** Cho phép gọi chủ động từ các service ghi bằng JdbcTemplate (vd CompensationAdministrationService). */
    public void onExternalTableMutated(boolean structuralChanged) {
        if (structuralChanged && organizationGraphService != null) {
            organizationGraphService.invalidate();
        }
        if (knowledgeGraphEngine != null) {
            knowledgeGraphEngine.invalidateCache();
        }
        if (globalFactsRegistry != null) {
            globalFactsRegistry.invalidate();
        }
    }

    void handleMutation(Object entity) {
        if (entity == null) return;
        Class<?> cls = entity.getClass();
        if (isStructural(cls)) {
            if (organizationGraphService != null) {
                organizationGraphService.invalidate();
            }
            if (knowledgeGraphEngine != null) {
                knowledgeGraphEngine.invalidateCache();
            }
            if (globalFactsRegistry != null) {
                globalFactsRegistry.invalidate();
            }
            return;
        }
        if (isDynamicFacet(cls)) {
            if (knowledgeGraphEngine != null) {
                knowledgeGraphEngine.invalidateCache();
            }
            if (globalFactsRegistry != null && (Policy.class.isAssignableFrom(cls) || PayrollRevision.class.isAssignableFrom(cls))) {
                globalFactsRegistry.invalidate();
            }
        }
    }

    private boolean isStructural(Class<?> cls) {
        if (cls == null) return false;
        for (Class<?> s : STRUCTURAL_ENTITIES) {
            if (s.isAssignableFrom(cls)) return true;
        }
        return false;
    }

    private boolean isDynamicFacet(Class<?> cls) {
        if (cls == null) return false;
        for (Class<?> d : DYNAMIC_FACET_ENTITIES) {
            if (d.isAssignableFrom(cls)) return true;
        }
        return false;
    }
}
