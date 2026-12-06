package com.attendance.module.chatbot.engine.schema;

import com.attendance.module.auth.model.Branch;
import com.attendance.module.auth.model.Department;
import com.attendance.module.auth.model.JobTitle;
import com.attendance.module.auth.model.User;
import com.attendance.module.auth.repository.BranchRepository;
import com.attendance.module.auth.repository.DepartmentRepository;
import com.attendance.module.auth.repository.JobTitleRepository;
import com.attendance.module.auth.repository.UserRepository;
import com.attendance.module.auth.service.DataScopeService;
import com.attendance.module.chatbot.engine.subject.EntityType;
import com.attendance.module.leave.model.AnnualLeavePeriod;
import com.attendance.module.leave.model.LeaveType;
import com.attendance.module.leave.repository.AnnualLeavePeriodRepository;
import com.attendance.module.leave.repository.LeaveTypeRepository;
import com.attendance.module.schedule.model.Shift;
import com.attendance.module.schedule.repository.ShiftRepository;
import com.attendance.module.system.model.Policy;
import com.attendance.module.system.repository.PolicyRepository;
import jakarta.annotation.PostConstruct;
import lombok.Getter;
import lombok.extern.slf4j.Slf4j;
import org.hibernate.proxy.HibernateProxy;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.math.BigDecimal;
import java.text.Normalizer;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Function;
import java.util.function.Supplier;
import java.util.regex.Pattern;

/**
 * Registry trung tâm quản lý Đồ thị Thực thể Động (Dynamic Entity-Schema Graph)
 * Tự động quét và lập chỉ mục metadata từ các Annotation @EntitySchema và @SchemaField trên các Entity.
 */
@Slf4j
@Component
public class EntitySchemaRegistry {

    private final BranchRepository branchRepository;
    private final DepartmentRepository departmentRepository;
    private final UserRepository userRepository;
    private final ShiftRepository shiftRepository;
    private final LeaveTypeRepository leaveTypeRepository;
    private final PolicyRepository policyRepository;
    private final JobTitleRepository jobTitleRepository;
    private final AnnualLeavePeriodRepository annualLeavePeriodRepository;
    private final DataScopeService dataScopeService;

    private final Map<EntityType, EntitySchemaDescriptor> schemaRegistry = new ConcurrentHashMap<>();

    @Autowired
    public EntitySchemaRegistry(
            @Autowired(required = false) BranchRepository branchRepository,
            @Autowired(required = false) DepartmentRepository departmentRepository,
            @Autowired(required = false) UserRepository userRepository,
            @Autowired(required = false) ShiftRepository shiftRepository,
            @Autowired(required = false) LeaveTypeRepository leaveTypeRepository,
            @Autowired(required = false) PolicyRepository policyRepository,
            @Autowired(required = false) JobTitleRepository jobTitleRepository,
            @Autowired(required = false) AnnualLeavePeriodRepository annualLeavePeriodRepository,
            @Autowired(required = false) DataScopeService dataScopeService) {
        this.branchRepository = branchRepository;
        this.departmentRepository = departmentRepository;
        this.userRepository = userRepository;
        this.shiftRepository = shiftRepository;
        this.leaveTypeRepository = leaveTypeRepository;
        this.policyRepository = policyRepository;
        this.jobTitleRepository = jobTitleRepository;
        this.annualLeavePeriodRepository = annualLeavePeriodRepository;
        this.dataScopeService = dataScopeService;
    }

    public EntitySchemaRegistry(
            BranchRepository branchRepository,
            DepartmentRepository departmentRepository,
            UserRepository userRepository,
            DataScopeService dataScopeService) {
        this(branchRepository, departmentRepository, userRepository, null, null, null, null, null, dataScopeService);
        init();
    }

    public record EntityLookupResult(
            EntityType type,
            Long id,
            String displayName,
            String matchedAlias
    ) {}

    @Getter
    public static class EntitySchemaDescriptor {
        private final EntityType entityType;
        private final Class<?> entityClass;
        private final String typeName;
        private final List<String> aliases;
        private final Map<String, FieldDescriptor> fieldsByName = new LinkedHashMap<>();
        private final Function<Long, Object> entityFinder;
        private final Supplier<List<?>> allEntitiesProvider;

        public EntitySchemaDescriptor(EntityType entityType, Class<?> entityClass, String typeName,
                                      List<String> aliases, Function<Long, Object> entityFinder,
                                      Supplier<List<?>> allEntitiesProvider) {
            this.entityType = entityType;
            this.entityClass = entityClass;
            this.typeName = typeName;
            this.aliases = aliases;
            this.entityFinder = entityFinder;
            this.allEntitiesProvider = allEntitiesProvider != null ? allEntitiesProvider : Collections::emptyList;
        }

        public EntitySchemaDescriptor(EntityType entityType, Class<?> entityClass, String typeName,
                                      List<String> aliases, Function<Long, Object> entityFinder) {
            this(entityType, entityClass, typeName, aliases, entityFinder, Collections::emptyList);
        }

        public void addField(FieldDescriptor descriptor) {
            fieldsByName.put(descriptor.getFieldName(), descriptor);
        }

        public Collection<FieldDescriptor> getFields() {
            return fieldsByName.values();
        }

        public FieldDescriptor getField(String name) {
            return fieldsByName.get(name);
        }
    }

    @Getter
    public static class FieldDescriptor {
        private final String fieldName;
        private final String label;
        private final List<String> aliases;
        private final boolean isPublic;
        private final String requiredPermission;
        private final Function<Object, Object> getter;

        public FieldDescriptor(String fieldName, String label, List<String> aliases,
                               boolean isPublic, String requiredPermission, Function<Object, Object> getter) {
            this.fieldName = fieldName;
            this.label = label;
            this.aliases = aliases;
            this.isPublic = isPublic;
            this.requiredPermission = requiredPermission;
            this.getter = getter;
        }
    }

    @PostConstruct
    public void init() {
        registerClass(Branch.class, EntityType.BRANCH,
                id -> branchRepository != null ? branchRepository.findById(id).orElse(null) : null,
                () -> branchRepository != null ? branchRepository.findAll() : Collections.emptyList());

        registerClass(Department.class, EntityType.DEPARTMENT,
                id -> departmentRepository != null ? departmentRepository.findById(id).orElse(null) : null,
                () -> departmentRepository != null ? departmentRepository.findAll() : Collections.emptyList());

        registerClass(User.class, EntityType.USER,
                id -> userRepository != null ? userRepository.findById(id).orElse(null) : null,
                () -> userRepository != null ? userRepository.findAll() : Collections.emptyList());

        registerClass(Shift.class, EntityType.SHIFT,
                id -> shiftRepository != null ? shiftRepository.findById(id).orElse(null) : null,
                () -> shiftRepository != null ? shiftRepository.findAll() : Collections.emptyList());

        registerClass(LeaveType.class, EntityType.LEAVE_TYPE,
                id -> leaveTypeRepository != null ? leaveTypeRepository.findById(id).orElse(null) : null,
                () -> leaveTypeRepository != null ? leaveTypeRepository.findAll() : Collections.emptyList());

        registerClass(Policy.class, EntityType.POLICY,
                id -> policyRepository != null ? policyRepository.findById(id).orElse(null) : null,
                () -> policyRepository != null ? policyRepository.findAll() : Collections.emptyList());

        registerClass(JobTitle.class, EntityType.JOB_TITLE,
                id -> jobTitleRepository != null ? jobTitleRepository.findById(id).orElse(null) : null,
                () -> jobTitleRepository != null ? jobTitleRepository.findAll() : Collections.emptyList());

        registerClass(AnnualLeavePeriod.class, EntityType.ANNUAL_LEAVE_PERIOD,
                id -> annualLeavePeriodRepository != null ? annualLeavePeriodRepository.findById(id).orElse(null) : null,
                () -> annualLeavePeriodRepository != null ? annualLeavePeriodRepository.findAll() : Collections.emptyList());

        log.info("EntitySchemaRegistry: Đã khởi tạo thành công {} Entity Schemas cho Chatbot Engine.", schemaRegistry.size());
    }

    public static Object unproxy(Object entity) {
        if (entity == null) {
            return null;
        }
        if (entity instanceof HibernateProxy proxy) {
            return proxy.getHibernateLazyInitializer().getImplementation();
        }
        return entity;
    }

    private void registerClass(Class<?> clazz, EntityType defaultType, Function<Long, Object> finder) {
        registerClass(clazz, defaultType, finder, Collections::emptyList);
    }

    private void registerClass(Class<?> clazz, EntityType defaultType, Function<Long, Object> finder, Supplier<List<?>> allEntitiesProvider) {
        EntitySchema classAnnotation = clazz.getAnnotation(EntitySchema.class);
        EntityType type = classAnnotation != null ? classAnnotation.type() : defaultType;
        String typeName = classAnnotation != null ? classAnnotation.name() : clazz.getSimpleName();
        List<String> typeAliases = classAnnotation != null ? Arrays.asList(classAnnotation.aliases()) : Collections.emptyList();

        EntitySchemaDescriptor descriptor = new EntitySchemaDescriptor(type, clazz, typeName, typeAliases, finder, allEntitiesProvider);

        // Duyệt toàn bộ các fields trong class và class cha
        Class<?> current = clazz;
        while (current != null && current != Object.class) {
            for (Field field : current.getDeclaredFields()) {
                SchemaField schemaField = field.getAnnotation(SchemaField.class);
                if (schemaField != null) {
                    field.setAccessible(true);
                    String fieldName = field.getName();
                    String label = schemaField.label();
                    List<String> aliases = Arrays.asList(schemaField.aliases());
                    boolean isPublic = schemaField.isPublic();
                    String permission = schemaField.requiredPermission();

                    // Ưu tiên tìm getter method (getX / isX) trên class để dynamic dispatch / Hibernate Proxy hoạt động đúng
                    String cap = Character.toUpperCase(fieldName.charAt(0)) + fieldName.substring(1);
                    Method getterMethod = null;
                    try {
                        getterMethod = clazz.getMethod("get" + cap);
                    } catch (NoSuchMethodException e) {
                        try {
                            getterMethod = clazz.getMethod("is" + cap);
                        } catch (NoSuchMethodException ignored) {}
                    }
                    final Method resolvedMethod = getterMethod;
                    if (resolvedMethod != null) {
                        resolvedMethod.setAccessible(true);
                    }

                    Function<Object, Object> getter = target -> {
                        if (target == null) return null;
                        Object unwrapped = unproxy(target);
                        try {
                            if (resolvedMethod != null) {
                                return resolvedMethod.invoke(unwrapped);
                            }
                            return field.get(unwrapped);
                        } catch (Exception e) {
                            return null;
                        }
                    };

                    descriptor.addField(new FieldDescriptor(fieldName, label, aliases, isPublic, permission, getter));
                }
            }

            // Đồng thời duyệt các getter methods nếu có gắn @SchemaField
            for (Method method : current.getDeclaredMethods()) {
                SchemaField schemaField = method.getAnnotation(SchemaField.class);
                if (schemaField != null && method.getParameterCount() == 0) {
                    method.setAccessible(true);
                    String fieldName = resolveFieldNameFromGetter(method.getName());
                    String label = schemaField.label();
                    List<String> aliases = Arrays.asList(schemaField.aliases());
                    boolean isPublic = schemaField.isPublic();
                    String permission = schemaField.requiredPermission();

                    Function<Object, Object> getter = target -> {
                        if (target == null) return null;
                        Object unwrapped = unproxy(target);
                        try {
                            return method.invoke(unwrapped);
                        } catch (Exception e) {
                            return null;
                        }
                    };

                    descriptor.addField(new FieldDescriptor(fieldName, label, aliases, isPublic, permission, getter));
                }
            }
            current = current.getSuperclass();
        }

        schemaRegistry.put(type, descriptor);
        log.debug("EntitySchemaRegistry: Đã đăng ký Entity [{}] với {} trường dữ liệu.", type, descriptor.getFields().size());
    }

    private String resolveFieldNameFromGetter(String methodName) {
        if (methodName.startsWith("get") && methodName.length() > 3) {
            return Character.toLowerCase(methodName.charAt(3)) + methodName.substring(4);
        } else if (methodName.startsWith("is") && methodName.length() > 2) {
            return Character.toLowerCase(methodName.charAt(2)) + methodName.substring(3);
        }
        return methodName;
    }

    public EntitySchemaDescriptor getSchema(EntityType type) {
        return schemaRegistry.get(type);
    }

    /**
     * So khớp thông minh ngôn ngữ tự nhiên với một trường dữ liệu trong Schema của Entity.
     * Ví dụ: "địa chỉ", "ở đâu", "vị trí" -> khớp trường 'address'.
     */
    public Optional<FieldDescriptor> matchField(EntityType type, String naturalQuery) {
        if (type == null || naturalQuery == null || naturalQuery.isBlank()) {
            return Optional.empty();
        }
        EntitySchemaDescriptor schema = schemaRegistry.get(type);
        if (schema == null) {
            return Optional.empty();
        }

        String normQuery = stripAccents(naturalQuery.toLowerCase());

        FieldDescriptor bestField = null;
        int maxMatchedLength = 0;

        // Ưu tiên so khớp alias dài nhất và cụ thể nhất (Longest Match Wins)
        for (FieldDescriptor field : schema.getFields()) {
            for (String alias : field.getAliases()) {
                String normAlias = stripAccents(alias.toLowerCase());
                if (normQuery.matches(".*\\b" + java.util.regex.Pattern.quote(normAlias) + "\\b.*")) {
                    if (normAlias.length() > maxMatchedLength) {
                        maxMatchedLength = normAlias.length();
                        bestField = field;
                    }
                }
            }
            // Khớp với label tiếng Việt
            String normLabel = stripAccents(field.getLabel().toLowerCase());
            if (normQuery.matches(".*\\b" + java.util.regex.Pattern.quote(normLabel) + "\\b.*")) {
                if (normLabel.length() > maxMatchedLength) {
                    maxMatchedLength = normLabel.length();
                    bestField = field;
                }
            }
        }

        return Optional.ofNullable(bestField);
    }

    /**
     * Đọc và kết xuất dữ liệu chi tiết của Thực thể (Branch, Department, User) theo đúng Schema và quyền RBAC.
     */
    public String renderEntityDetail(EntityType type, Long entityId, List<String> requestedFieldNames, User currentUser) {
        EntitySchemaDescriptor schema = schemaRegistry.get(type);
        if (schema == null || entityId == null) {
            return null;
        }

        Object entity = schema.getEntityFinder().apply(entityId);
        if (entity == null) {
            return String.format("Hệ thống không tìm thấy dữ liệu cho %s với mã số %d.", schema.getTypeName(), entityId);
        }

        String entityDisplayName = resolveDisplayName(entity, type);
        StringBuilder sb = new StringBuilder();
        sb.append(String.format("Thông tin công vụ của **%s (%s)**:\n", schema.getTypeName(), entityDisplayName));

        Collection<FieldDescriptor> fieldsToRender = resolveFieldsToRender(schema, requestedFieldNames);

        for (FieldDescriptor field : fieldsToRender) {
            Object rawValue = field.getGetter().apply(entity);
            if (hasConflictingLeaderRole(type, field, rawValue)) {
                sb.append(String.format("- **%s:** *(Chưa thể xác nhận do chức danh người được gán không khớp; cần xác minh dữ liệu tổ chức)*\n",
                        field.getLabel()));
                continue;
            }
            String formattedValue = formatFieldValue(rawValue);
            log.info("[SCHEMA_REGISTRY] Entity [{}] Field '{}' (Label: '{}'): rawValue={}, formattedValue='{}'",
                    type, field.getFieldName(), field.getLabel(), rawValue, formattedValue);

            if (field.isPublic()) {
                if (formattedValue != null && !formattedValue.isBlank()) {
                    sb.append(String.format("- **%s:** %s\n", field.getLabel(), formattedValue));
                }
            } else {
                // Kiểm tra quyền RBAC cho dữ liệu riêng tư
                if (isAuthorized(type, entityId, field, currentUser)) {
                    if (formattedValue != null && !formattedValue.isBlank()) {
                        sb.append(String.format("- **%s:** %s\n", field.getLabel(), formattedValue));
                    }
                } else {
                    sb.append(String.format("- **%s:** *(Dữ liệu được bảo mật theo chính sách quyền hạn)*\n", field.getLabel()));
                }
            }
        }

        return sb.toString().trim();
    }

    private boolean hasConflictingLeaderRole(EntityType type, FieldDescriptor field, Object rawValue) {
        if (field == null || !"manager".equals(field.getFieldName())) {
            return false;
        }
        Object unproxied = unproxy(rawValue);
        if (!(unproxied instanceof User u) || u.getJobTitleEntity() == null) {
            return false;
        }
        var jt = u.getJobTitleEntity();
        String code = jt.getTitleCode() != null ? jt.getTitleCode().trim().toUpperCase(Locale.ROOT) : "";
        boolean isMgr = "DEPT_HEAD".equals(code);
        boolean isDir = "CEO".equals(code) || "DIRECTOR".equals(code)
                || (jt.getLevel() != null && jt.getLevel() >= 2);
        if (type == EntityType.DEPARTMENT) {
            return !isMgr && !isDir;
        }
        if (type == EntityType.BRANCH) {
            return !isDir;
        }
        return false;
    }

    /**
     * Kết xuất câu trả lời đơn lẻ cho một trường cụ thể (ví dụ khi người dùng hỏi: "địa chỉ của TSC ở đâu").
     */
    public String renderSingleFieldAnswer(EntityType type, Long entityId, FieldDescriptor field, User currentUser) {
        EntitySchemaDescriptor schema = schemaRegistry.get(type);
        if (schema == null || entityId == null || field == null) return null;

        Object entity = schema.getEntityFinder().apply(entityId);
        if (entity == null) return null;

        String entityDisplayName = resolveDisplayName(entity, type);
        Object rawValue = field.getGetter().apply(entity);
        String formattedValue = formatFieldValue(rawValue);
        log.info("[SCHEMA_REGISTRY] SingleField Entity [{}] Field '{}' (Label: '{}'): rawValue={}, formattedValue='{}'",
                type, field.getFieldName(), field.getLabel(), rawValue, formattedValue);

        if (!field.isPublic() && !isAuthorized(type, entityId, field, currentUser)) {
            return String.format("Thông tin **%s** của %s được bảo mật theo chính sách quyền hạn của bạn.", field.getLabel(), entityDisplayName);
        }

        if (formattedValue == null || formattedValue.isBlank()) {
            return String.format("Hiện tại hệ thống chưa cập nhật thông tin **%s** của %s (%s).", field.getLabel(), schema.getTypeName(), entityDisplayName);
        }

        return String.format("**%s** của %s (%s) là: **%s**.", field.getLabel(), schema.getTypeName(), entityDisplayName, formattedValue);
    }

    private Collection<FieldDescriptor> resolveFieldsToRender(EntitySchemaDescriptor schema, List<String> requestedFieldNames) {
        if (requestedFieldNames == null || requestedFieldNames.isEmpty()) {
            return schema.getFields();
        }
        List<FieldDescriptor> list = new ArrayList<>();
        for (String req : requestedFieldNames) {
            FieldDescriptor f = schema.getField(req);
            if (f != null) {
                list.add(f);
            }
        }
        return list.isEmpty() ? schema.getFields() : list;
    }

    private String resolveDisplayName(Object entity, EntityType type) {
        if (entity == null) return "";
        entity = unproxy(entity);
        if (entity instanceof Branch b) {
            return b.getBranchName() != null ? b.getBranchName() : (b.getBranchCode() != null ? b.getBranchCode() : "Chi nhánh");
        }
        if (entity instanceof Department d) {
            return d.getDepartmentName() != null ? d.getDepartmentName() : "Phòng ban";
        }
        if (entity instanceof User u) {
            return u.getFullName() != null ? u.getFullName() : (u.getEmail() != null ? u.getEmail() : "Nhân sự");
        }
        if (entity instanceof Shift s) {
            return s.getShiftName() != null ? s.getShiftName() : (s.getShiftCode() != null ? s.getShiftCode() : "Ca làm việc");
        }
        if (entity instanceof LeaveType lt) {
            return lt.getTypeName() != null ? lt.getTypeName() : (lt.getTypeCode() != null ? lt.getTypeCode() : "Chế độ nghỉ phép");
        }
        if (entity instanceof Policy p) {
            return p.getTitle() != null ? p.getTitle() : "Quy định / Quy chế";
        }
        if (entity instanceof JobTitle jt) {
            return jt.getTitleName() != null ? jt.getTitleName() : (jt.getTitleCode() != null ? jt.getTitleCode() : "Chức danh");
        }
        if (entity instanceof AnnualLeavePeriod alp) {
            return "Năm " + alp.getLeaveYear();
        }
        return String.valueOf(entity);
    }

    private String formatFieldValue(Object value) {
        if (value == null) return "";
        value = unproxy(value);
        if (value instanceof Boolean b) {
            return b ? "Có" : "Không";
        }
        if (value instanceof LocalTime lt) {
            return lt.format(DateTimeFormatter.ofPattern("HH:mm"));
        }
        if (value instanceof LocalDate ld) {
            return ld.format(DateTimeFormatter.ofPattern("dd/MM/yyyy"));
        }
        if (value instanceof BigDecimal bd) {
            return bd.stripTrailingZeros().toPlainString() + "%";
        }
        if (value instanceof User u) {
            String name = u.getFullName() != null ? u.getFullName() : "Chưa cập nhật";
            String email = u.getEmail() != null ? " (" + u.getEmail() + ")" : "";
            return name + email;
        }
        if (value instanceof Branch b) {
            return b.getBranchName() != null ? b.getBranchName() : b.getBranchCode();
        }
        if (value instanceof Department d) {
            return d.getDepartmentName();
        }
        if (value instanceof Shift s) {
            return s.getShiftName() != null ? s.getShiftName() : s.getShiftCode();
        }
        if (value instanceof LeaveType lt) {
            return lt.getTypeName() != null ? lt.getTypeName() : lt.getTypeCode();
        }
        if (value instanceof JobTitle jt) {
            return jt.getTitleName() != null ? jt.getTitleName() : jt.getTitleCode();
        }
        if (value instanceof Policy p) {
            return p.getTitle();
        }
        if (value instanceof Number n) {
            if (value instanceof Double || value instanceof Float) {
                return String.format("%,.1f", n.doubleValue()).replace(".0", "");
            }
            return String.format("%,d", n.longValue());
        }
        return String.valueOf(value);
    }

    private boolean isAuthorized(EntityType type, Long entityId, FieldDescriptor field, User currentUser) {
        if (field.isPublic()) return true;
        if (currentUser == null) return false;
        if (type == EntityType.USER && Objects.equals(entityId, currentUser.getId())) return true;
        if ("ROLE_ADMIN".equalsIgnoreCase(currentUser.getRole()) || "ROLE_HR".equalsIgnoreCase(currentUser.getRole())) return true;
        if (dataScopeService != null && type == EntityType.USER) {
            String perm = (field.getRequiredPermission() != null && !field.getRequiredPermission().isBlank())
                    ? field.getRequiredPermission() : "user:read";
            return dataScopeService.canAccessUser(entityId, perm);
        }
        return false;
    }

    public Optional<EntityLookupResult> findEntity(EntityType type, String naturalQuery) {
        if (type == null || naturalQuery == null || naturalQuery.isBlank()) {
            return Optional.empty();
        }
        EntitySchemaDescriptor schema = schemaRegistry.get(type);
        if (schema == null || schema.getAllEntitiesProvider() == null) {
            return Optional.empty();
        }

        String normQuery = stripAccents(naturalQuery.toLowerCase());
        List<?> entities;
        try {
            entities = schema.getAllEntitiesProvider().get();
        } catch (Exception e) {
            return Optional.empty();
        }
        if (entities == null || entities.isEmpty()) {
            return Optional.empty();
        }

        EntityLookupResult bestResult = null;
        int maxMatchedLength = 0;

        for (Object rawEntity : entities) {
            Object entity = unproxy(rawEntity);
            Long id = extractEntityId(entity);
            if (id == null) continue;
            String displayName = resolveDisplayName(entity, type);

            for (String alias : extractEntitySearchAliases(entity, type)) {
                String normAlias = stripAccents(alias.toLowerCase()).trim();
                if (normAlias.length() < 2) continue;

                if (normQuery.matches(".*\\b" + Pattern.quote(normAlias) + "\\b.*")
                        || (normAlias.length() >= 4 && normQuery.contains(normAlias))) {
                    if (normAlias.length() > maxMatchedLength) {
                        maxMatchedLength = normAlias.length();
                        bestResult = new EntityLookupResult(type, id, displayName, alias);
                    }
                }
            }
        }

        return Optional.ofNullable(bestResult);
    }

    public Optional<EntityLookupResult> findEntity(String naturalQuery) {
        if (naturalQuery == null || naturalQuery.isBlank()) {
            return Optional.empty();
        }
        EntityLookupResult bestResult = null;
        int maxMatchedLength = 0;

        for (EntityType type : schemaRegistry.keySet()) {
            var opt = findEntity(type, naturalQuery);
            if (opt.isPresent()) {
                EntityLookupResult res = opt.get();
                int len = res.matchedAlias() != null ? res.matchedAlias().length() : 0;
                if (len > maxMatchedLength) {
                    maxMatchedLength = len;
                    bestResult = res;
                }
            }
        }

        return Optional.ofNullable(bestResult);
    }

    public Long resolveEntityId(EntityType type, String naturalQuery) {
        return findEntity(type, naturalQuery).map(EntityLookupResult::id).orElse(null);
    }

    /**
     * Lấy danh sách {@link com.attendance.module.chatbot.engine.subject.EntityRef} công khai của mọi bản ghi
     * thuộc một {@link EntityType} đã đăng ký {@code @EntitySchema} (dùng để nạp vào {@code ConversationContextGraph}).
     */
    public List<com.attendance.module.chatbot.engine.subject.EntityRef> listEntityRefs(EntityType type) {
        return toEntityRefs(type, queryEntities(type, Collections.emptyMap()));
    }

    /**
     * Chuyển danh sách bản ghi thực thể sang {@link com.attendance.module.chatbot.engine.subject.EntityRef}
     * để ghi nhận vào {@code ConversationContextGraph}.
     */
    public List<com.attendance.module.chatbot.engine.subject.EntityRef> toEntityRefs(EntityType type, List<?> entities) {
        if (type == null || entities == null || entities.isEmpty()) {
            return Collections.emptyList();
        }
        List<com.attendance.module.chatbot.engine.subject.EntityRef> refs = new ArrayList<>(entities.size());
        for (Object raw : entities) {
            Object entity = unproxy(raw);
            Long id = extractEntityId(entity);
            if (id == null) continue;
            String name = resolveDisplayName(entity, type);
            if (name != null && !name.isBlank()) {
                refs.add(new com.attendance.module.chatbot.engine.subject.EntityRef(id, type, name));
            }
        }
        return refs;
    }

    /**
     * Bộ truy vấn tập thực thể tổng quát cho MỌI {@link EntityType} có {@code @EntitySchema}:
     * lọc trên chính bảng của {@code targetType} theo bất kỳ tập {@code relationFilters} ({@code EntityType -> entityId})
     * dựa hoàn toàn trên metadata {@code FieldDescriptor} đã đăng ký (0 hardcode theo từng cặp thực thể).
     */
    public List<Object> queryEntities(EntityType targetType, Map<EntityType, Long> relationFilters) {
        EntitySchemaDescriptor schema = targetType != null ? schemaRegistry.get(targetType) : null;
        if (schema == null || schema.getAllEntitiesProvider() == null) {
            return Collections.emptyList();
        }
        List<?> all;
        try {
            all = schema.getAllEntitiesProvider().get();
        } catch (Exception e) {
            return Collections.emptyList();
        }
        if (all == null || all.isEmpty()) {
            return Collections.emptyList();
        }
        List<Object> matched = new ArrayList<>(all.size());
        for (Object raw : all) {
            Object entity = unproxy(raw);
            if (entity == null) continue;
            if (relationFilters != null && !relationFilters.isEmpty()
                    && !matchesRelationFilters(entity, schema, relationFilters)) {
                continue;
            }
            matched.add(entity);
        }
        return matched;
    }

    private boolean matchesRelationFilters(
            Object entity,
            EntitySchemaDescriptor schema,
            Map<EntityType, Long> relationFilters) {
        for (Map.Entry<EntityType, Long> entry : relationFilters.entrySet()) {
            EntityType filterType = entry.getKey();
            Long filterId = entry.getValue();
            if (filterType == null || filterId == null) {
                continue;
            }
            boolean matchedThisFilter = false;
            for (FieldDescriptor field : schema.getFields()) {
                Object val;
                try {
                    val = unproxy(field.getGetter().apply(entity));
                } catch (Exception e) {
                    continue;
                }
                if (val == null) continue;
                EntityType valueType = resolveEntityTypeOf(val);
                if (valueType == filterType && Objects.equals(extractEntityId(val), filterId)) {
                    matchedThisFilter = true;
                    break;
                }
            }
            if (!matchedThisFilter) {
                return false;
            }
        }
        return true;
    }

    private EntityType resolveEntityTypeOf(Object entity) {
        if (entity == null) return null;
        Object unproxied = unproxy(entity);
        for (Map.Entry<EntityType, EntitySchemaDescriptor> entry : schemaRegistry.entrySet()) {
            Class<?> clazz = entry.getValue().getEntityClass();
            if (clazz != null && clazz.isInstance(unproxied)) {
                return entry.getKey();
            }
        }
        if (unproxied instanceof Branch) return EntityType.BRANCH;
        if (unproxied instanceof Department) return EntityType.DEPARTMENT;
        if (unproxied instanceof User) return EntityType.USER;
        if (unproxied instanceof Shift) return EntityType.SHIFT;
        if (unproxied instanceof LeaveType) return EntityType.LEAVE_TYPE;
        if (unproxied instanceof JobTitle) return EntityType.JOB_TITLE;
        if (unproxied instanceof Policy) return EntityType.POLICY;
        if (unproxied instanceof AnnualLeavePeriod) return EntityType.ANNUAL_LEAVE_PERIOD;
        return null;
    }

    /**
     * Kết xuất thống nhất cho MỌI {@link EntityType} và phép toán ({@code COUNT}, {@code LIST}, {@code ASK}).
     */
    public String renderEntityQueryResult(
            EntityType type,
            List<?> matchedEntities,
            String queryOp,
            String rawQuery,
            User currentUser) {
        EntitySchemaDescriptor schema = type != null ? schemaRegistry.get(type) : null;
        String typeName = schema != null ? schema.getTypeName() : "đối tượng";
        if (matchedEntities == null || matchedEntities.isEmpty()) {
            return String.format("Hiện hệ thống không tìm thấy **%s** nào thỏa mãn điều kiện.", typeName);
        }
        String effectiveOp = queryOp != null ? queryOp.trim().toUpperCase(Locale.ROOT) : "LIST";

        if (("ASK".equals(effectiveOp) || "GET".equals(effectiveOp)) && matchedEntities.size() == 1) {
            Long singleId = extractEntityId(unproxy(matchedEntities.get(0)));
            if (singleId != null) {
                return renderEntityAnswer(type, singleId, rawQuery, currentUser);
            }
        }

        StringBuilder sb = new StringBuilder();
        if ("COUNT".equals(effectiveOp)) {
            sb.append(String.format("Có tổng cộng **%d %s** thỏa mãn điều kiện:\n", matchedEntities.size(), typeName));
        } else {
            sb.append(String.format("Danh sách **%d %s** hiện có:\n", matchedEntities.size(), typeName));
        }

        for (Object raw : matchedEntities) {
            Object entity = unproxy(raw);
            if (entity == null) continue;
            Long entityId = extractEntityId(entity);
            String displayName = resolveDisplayName(entity, type);
            sb.append("\n- **").append(displayName != null ? displayName : typeName).append("**");
            if (schema != null) {
                for (FieldDescriptor field : schema.getFields()) {
                    if (isIdentityOrNameField(field.getFieldName())) {
                        continue;
                    }
                    if (!field.isPublic() && !isAuthorized(type, entityId, field, currentUser)) {
                        continue;
                    }
                    Object val = field.getGetter().apply(entity);
                    if (hasConflictingLeaderRole(type, field, val)) {
                        continue;
                    }
                    String formatted = formatFieldValue(val);
                    if (formatted != null && !formatted.isBlank() && !"Chưa cập nhật".equals(formatted)) {
                        sb.append("\n  - ").append(field.getLabel()).append(": ").append(formatted);
                    }
                }
            }
        }
        return sb.toString().trim();
    }

    /**
     * Kết xuất danh sách toàn bộ bản ghi của một {@link EntityType} (ủy quyền về bộ kết xuất tổng quát).
     */
    public String renderEntityList(EntityType type, User currentUser) {
        return renderEntityQueryResult(
                type,
                queryEntities(type, Collections.emptyMap()),
                "LIST",
                null,
                currentUser
        );
    }

    public String renderEntityAnswer(EntityType type, Long entityId, String naturalQuery, User currentUser) {
        EntitySchemaDescriptor schema = schemaRegistry.get(type);
        if (schema == null || entityId == null) {
            return "Hệ thống chưa tìm thấy thông tin đối tượng được yêu cầu.";
        }
        Optional<FieldDescriptor> matchedField = matchField(type, naturalQuery);
        if (matchedField.isPresent()) {
            FieldDescriptor field = matchedField.get();
            boolean isGeneralQuery = isGeneralInfoQuery(naturalQuery);
            boolean isNameField = isIdentityOrNameField(field.getFieldName());
            if (isGeneralQuery && isNameField) {
                return renderEntityDetail(type, entityId, null, currentUser);
            }
            return renderSingleFieldAnswer(type, entityId, field, currentUser);
        }
        return renderEntityDetail(type, entityId, null, currentUser);
    }

    private boolean isGeneralInfoQuery(String naturalQuery) {
        if (naturalQuery == null) return false;
        String norm = stripAccents(naturalQuery.toLowerCase());
        return norm.matches(".*\\b(?:thong tin|chi tiet|tong quan|gioi thieu|ho so)\\b.*");
    }

    private boolean isIdentityOrNameField(String fieldName) {
        if (fieldName == null) return false;
        return switch (fieldName) {
            case "branchName", "departmentName", "fullName", "shiftName", "typeName" -> true;
            default -> false;
        };
    }

    private Long extractEntityId(Object entity) {
        if (entity == null) return null;
        try {
            Method m = entity.getClass().getMethod("getId");
            Object idVal = m.invoke(entity);
            if (idVal instanceof Long l) return l;
            if (idVal instanceof Number n) return n.longValue();
        } catch (Exception ignored) {}
        return null;
    }

    private List<String> extractEntitySearchAliases(Object rawEntity, EntityType type) {
        Object entity = unproxy(rawEntity);
        if (entity == null) return Collections.emptyList();
        List<String> aliases = new ArrayList<>();
        String displayName = resolveDisplayName(entity, type);
        if (!displayName.isBlank()) {
            aliases.add(displayName);
            String core = displayName.replaceAll("\\s*\\(.*\\)", "").trim();
            if (!core.isEmpty() && !core.equalsIgnoreCase(displayName)) {
                aliases.add(core);
            }
        }

        if (entity instanceof Branch b) {
            if (b.getBranchCode() != null) aliases.add(b.getBranchCode());
            if (Boolean.TRUE.equals(b.getIsHeadquarters())) {
                aliases.addAll(List.of("trụ sở chính", "tru so chinh", "tsc", "trụ sở"));
            }
        } else if (entity instanceof Department d) {
            if (d.getDepartmentCode() != null) aliases.add(d.getDepartmentCode());
            if (d.getDomain() != null) aliases.add(d.getDomain());
            if (d.getDepartmentName() != null) {
                String core = d.getDepartmentName().replaceAll("^(?iu)(?:phòng|ban|bộ phận|bo phan)\\s+", "").trim();
                if (!core.isEmpty()) aliases.add(core);
            }
            if (d.getDescription() != null && !d.getDescription().isBlank()) {
                aliases.add(d.getDescription());
                String[] segments = d.getDescription().split("[,;.]|\\bvà\\b|\\bva\\b");
                for (String seg : segments) {
                    String cleanSeg = seg.trim();
                    if (cleanSeg.length() >= 3) {
                        aliases.add(cleanSeg);
                        String lowerSeg = cleanSeg.toLowerCase();
                        if (lowerSeg.contains("tính toán bảng lương") || lowerSeg.contains("tính lương") || lowerSeg.contains("bảng lương")) {
                            aliases.add("tính lương");
                            aliases.add("tính toán lương");
                            aliases.add("bảng lương");
                            aliases.add("lương");
                        }
                        if (lowerSeg.contains("dòng tiền")) {
                            aliases.add("dòng tiền");
                            aliases.add("quản trị dòng tiền");
                        }
                        if (lowerSeg.contains("chấm công")) {
                            aliases.add("chấm công");
                        }
                        if (lowerSeg.contains("phúc lợi")) {
                            aliases.add("phúc lợi");
                            aliases.add("chế độ phúc lợi");
                        }
                        if (lowerSeg.contains("nhân lực") || lowerSeg.contains("nhân sự")) {
                            aliases.add("nhân sự");
                            aliases.add("tuyển dụng");
                        }
                        if (lowerSeg.contains("khách hàng")) {
                            aliases.add("chăm sóc khách hàng");
                            aliases.add("khách hàng");
                        }
                    }
                }
            }
        } else if (entity instanceof Shift s) {
            if (s.getShiftCode() != null) aliases.add(s.getShiftCode());
        } else if (entity instanceof LeaveType lt) {
            if (lt.getTypeCode() != null) aliases.add(lt.getTypeCode());
        } else if (entity instanceof Policy p) {
            if (p.getCategory() != null) aliases.add(p.getCategory());
        } else if (entity instanceof JobTitle jt) {
            if (jt.getTitleCode() != null) aliases.add(jt.getTitleCode());
        } else if (entity instanceof User u) {
            if (u.getEmail() != null) aliases.add(u.getEmail());
        }

        return aliases;
    }

    private record IndexedEntityIdentity(
            EntityType type,
            Long id,
            String displayName,
            List<String> lowerKeys,
            List<String> normKeys,
            List<String> shortCodeKeys
    ) {}
    private volatile List<IndexedEntityIdentity> cachedEntityIdentities = null;
    private volatile long entityIdentityCacheExpiresAtMs = 0L;
    private static final long ENTITY_IDENTITY_CACHE_TTL_MS = 5 * 60 * 1000L;

    /**
     * [GENERIC_ENTITY_MEMORY + PERF] Quét tổng quát MỌI thực thể đang có trong hệ thống (User, Department, Branch,
     * Shift, LeaveType, Policy, JobTitle, AnnualLeavePeriod...) xuất hiện trong câu trả lời.
     * Sử dụng RAM cache (TTL 5 phút) để chạy trong < 1ms mà không query DB lặp lại mỗi lượt chat.
     */
    public Map<EntityType, List<com.attendance.module.chatbot.engine.subject.EntityRef>> extractMentionedEntities(String text) {
        if (text == null || text.isBlank() || schemaRegistry.isEmpty()) {
            return Collections.emptyMap();
        }
        String lowerText = text.toLowerCase(Locale.ROOT);
        String normText = stripAccents(lowerText);
        List<IndexedEntityIdentity> index = getOrBuildEntityIdentityIndex();
        if (index.isEmpty()) {
            return Collections.emptyMap();
        }

        Map<EntityType, List<com.attendance.module.chatbot.engine.subject.EntityRef>> found = new EnumMap<>(EntityType.class);
        for (IndexedEntityIdentity item : index) {
            boolean matched = item.lowerKeys().stream().anyMatch(lowerText::contains)
                    || item.normKeys().stream().anyMatch(normText::contains)
                    || item.shortCodeKeys().stream().anyMatch(code -> matchesWordBoundary(normText, code));
            if (matched) {
                found.computeIfAbsent(item.type(), k -> new ArrayList<>())
                        .add(new com.attendance.module.chatbot.engine.subject.EntityRef(item.id(), item.type(), item.displayName()));
            }
        }
        return found;
    }

    private static boolean matchesWordBoundary(String normText, String code) {
        if (normText == null || code == null || code.isBlank()) {
            return false;
        }
        Pattern p = Pattern.compile("(?:^|[^\\p{L}\\p{N}])" + Pattern.quote(code) + "(?:$|[^\\p{L}\\p{N}])");
        return p.matcher(normText).find();
    }

    private List<IndexedEntityIdentity> getOrBuildEntityIdentityIndex() {
        long now = System.currentTimeMillis();
        List<IndexedEntityIdentity> snapshot = this.cachedEntityIdentities;
        if (snapshot != null && now < this.entityIdentityCacheExpiresAtMs) {
            return snapshot;
        }
        List<IndexedEntityIdentity> built = new ArrayList<>();
        for (Map.Entry<EntityType, EntitySchemaDescriptor> entry : schemaRegistry.entrySet()) {
            EntityType type = entry.getKey();
            EntitySchemaDescriptor desc = entry.getValue();
            List<?> instances;
            try {
                instances = desc.getAllEntitiesProvider().get();
            } catch (Exception e) {
                continue;
            }
            if (instances == null || instances.isEmpty()) {
                continue;
            }
            for (Object rawEntity : instances) {
                Object entity = unproxy(rawEntity);
                if (entity == null) continue;
                Long id = extractEntityId(entity);
                if (id == null) continue;
                List<String> keys = extractMatchableIdentifiers(entity);
                if (keys.isEmpty()) continue;
                String displayName = keys.get(0);
                List<String> lowerKeys = keys.stream()
                        .filter(k -> k != null && k.length() >= 3)
                        .map(k -> k.toLowerCase(Locale.ROOT))
                        .distinct()
                        .toList();
                List<String> normKeys = lowerKeys.stream()
                        .map(this::stripAccents)
                        .filter(k -> k.length() >= 3)
                        .distinct()
                        .toList();
                List<String> shortCodeKeys = keys.stream()
                        .filter(k -> k != null && k.length() == 2)
                        .map(k -> stripAccents(k.toLowerCase(Locale.ROOT)))
                        .filter(k -> k.length() == 2)
                        .distinct()
                        .toList();
                if (!lowerKeys.isEmpty() || !shortCodeKeys.isEmpty()) {
                    built.add(new IndexedEntityIdentity(type, id, displayName, lowerKeys, normKeys, shortCodeKeys));
                }
            }
        }
        this.cachedEntityIdentities = List.copyOf(built);
        this.entityIdentityCacheExpiresAtMs = now + ENTITY_IDENTITY_CACHE_TTL_MS;
        return this.cachedEntityIdentities;
    }

    private List<String> extractMatchableIdentifiers(Object entity) {
        List<String> ids = new ArrayList<>();
        String[] candidateGetters = {
                "getFullName", "getDepartmentName", "getBranchName", "getShiftName",
                "getTitle", "getName", "getLeaveTypeName", "getJobTitleName", "getEmail",
                "getDepartmentCode", "getBranchCode", "getShiftCode", "getTypeCode", "getTitleCode"
        };
        for (String getter : candidateGetters) {
            try {
                Method m = entity.getClass().getMethod(getter);
                Object val = m.invoke(entity);
                if (val instanceof String s && !s.isBlank()) {
                    ids.add(s.trim());
                }
            } catch (Exception ignored) {
            }
        }
        return ids;
    }

    private String stripAccents(String s) {
        if (s == null) return "";
        return Normalizer.normalize(s, Normalizer.Form.NFD)
                .replaceAll("\\p{InCombiningDiacriticalMarks}+", "")
                .replace('đ', 'd').replace('Đ', 'D');
    }
}
