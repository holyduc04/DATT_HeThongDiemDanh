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
    }

    @Getter
    public static class EntitySchemaDescriptor {
        private final EntityType entityType;
        private final Class<?> entityClass;
        private final String typeName;
        private final List<String> aliases;
        private final Map<String, FieldDescriptor> fieldsByName = new LinkedHashMap<>();
        private final Function<Long, Object> entityFinder;

        public EntitySchemaDescriptor(EntityType entityType, Class<?> entityClass, String typeName,
                                      List<String> aliases, Function<Long, Object> entityFinder) {
            this.entityType = entityType;
            this.entityClass = entityClass;
            this.typeName = typeName;
            this.aliases = aliases;
            this.entityFinder = entityFinder;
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
        registerClass(Branch.class, EntityType.BRANCH, id -> branchRepository != null ? branchRepository.findById(id).orElse(null) : null);
        registerClass(Department.class, EntityType.DEPARTMENT, id -> departmentRepository != null ? departmentRepository.findById(id).orElse(null) : null);
        registerClass(User.class, EntityType.USER, id -> userRepository != null ? userRepository.findById(id).orElse(null) : null);
        registerClass(Shift.class, EntityType.SHIFT, id -> shiftRepository != null ? shiftRepository.findById(id).orElse(null) : null);
        registerClass(LeaveType.class, EntityType.LEAVE_TYPE, id -> leaveTypeRepository != null ? leaveTypeRepository.findById(id).orElse(null) : null);
        registerClass(Policy.class, EntityType.POLICY, id -> policyRepository != null ? policyRepository.findById(id).orElse(null) : null);
        registerClass(JobTitle.class, EntityType.JOB_TITLE, id -> jobTitleRepository != null ? jobTitleRepository.findById(id).orElse(null) : null);
        registerClass(AnnualLeavePeriod.class, EntityType.ANNUAL_LEAVE_PERIOD, id -> annualLeavePeriodRepository != null ? annualLeavePeriodRepository.findById(id).orElse(null) : null);

        log.info("EntitySchemaRegistry: Đã khởi tạo thành công {} Entity Schemas cho Chatbot Engine.", schemaRegistry.size());
    }

    private void registerClass(Class<?> clazz, EntityType defaultType, Function<Long, Object> finder) {
        EntitySchema classAnnotation = clazz.getAnnotation(EntitySchema.class);
        EntityType type = classAnnotation != null ? classAnnotation.type() : defaultType;
        String typeName = classAnnotation != null ? classAnnotation.name() : clazz.getSimpleName();
        List<String> typeAliases = classAnnotation != null ? Arrays.asList(classAnnotation.aliases()) : Collections.emptyList();

        EntitySchemaDescriptor descriptor = new EntitySchemaDescriptor(type, clazz, typeName, typeAliases, finder);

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

                    Function<Object, Object> getter = target -> {
                        try {
                            return field.get(target);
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
                        try {
                            return method.invoke(target);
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
            String formattedValue = formatFieldValue(rawValue);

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

    private String stripAccents(String s) {
        if (s == null) return "";
        return Normalizer.normalize(s, Normalizer.Form.NFD)
                .replaceAll("\\p{InCombiningDiacriticalMarks}+", "")
                .replace('đ', 'd').replace('Đ', 'D');
    }
}
