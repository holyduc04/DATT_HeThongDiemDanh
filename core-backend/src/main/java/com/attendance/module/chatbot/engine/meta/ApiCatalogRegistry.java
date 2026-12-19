package com.attendance.module.chatbot.engine.meta;

import com.attendance.module.auth.model.User;
import com.attendance.module.auth.service.DataScopeService;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.SmartInitializingSingleton;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Component;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMethod;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.method.HandlerMethod;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.servlet.mvc.method.RequestMappingInfo;
import org.springframework.web.servlet.mvc.method.annotation.RequestMappingHandlerMapping;

import java.lang.reflect.Field;
import java.lang.reflect.RecordComponent;
import java.util.*;

/**
 * Tự động quét tất cả các REST Endpoint có gắn {@link ChatbotCapable} từ Spring MVC,
 * trích xuất HTTP method, path, path variables và JSON Schema của DTO/RequestParam làm Single Source of Truth.
 */
@Slf4j
@Component
public class ApiCatalogRegistry implements SmartInitializingSingleton {

    public record FieldSpec(
            String name,
            String type,
            boolean required,
            String description
    ) {}

    public record ApiOperationSpec(
            String operationId,
            String title,
            String description,
            String permission,
            String httpMethod,
            String pathTemplate,
            boolean multipart,
            List<FieldSpec> pathParams,
            List<FieldSpec> bodyFields
    ) {}

    private final Map<String, ApiOperationSpec> catalog = new LinkedHashMap<>();

    @Autowired(required = false)
    @Qualifier("requestMappingHandlerMapping")
    private RequestMappingHandlerMapping handlerMapping;

    @Override
    public void afterSingletonsInstantiated() {
        if (handlerMapping == null) {
            return;
        }
        scanHandlerMapping(handlerMapping);
    }

    public void scanHandlerMapping(RequestMappingHandlerMapping mapping) {
        catalog.clear();
        Map<RequestMappingInfo, HandlerMethod> handlerMethods = mapping.getHandlerMethods();
        for (Map.Entry<RequestMappingInfo, HandlerMethod> entry : handlerMethods.entrySet()) {
            HandlerMethod hm = entry.getValue();
            ChatbotCapable ann = hm.getMethodAnnotation(ChatbotCapable.class);
            if (ann == null) {
                continue;
            }
            RequestMappingInfo info = entry.getKey();
            String httpMethod = info.getMethodsCondition().getMethods().stream()
                    .findFirst()
                    .map(RequestMethod::name)
                    .orElse("POST");
            String path = resolveFirstPath(info);
            if (path == null || path.isBlank()) {
                continue;
            }
            List<FieldSpec> pathParams = new ArrayList<>();
            List<FieldSpec> bodyFields = new ArrayList<>();
            extractParameters(hm, ann.multipart(), pathParams, bodyFields);

            ApiOperationSpec spec = new ApiOperationSpec(
                    ann.operationId(),
                    ann.title(),
                    ann.description(),
                    ann.permission(),
                    httpMethod,
                    path,
                    ann.multipart(),
                    Collections.unmodifiableList(pathParams),
                    Collections.unmodifiableList(bodyFields)
            );
            catalog.put(spec.operationId(), spec);
            log.info("[API_CATALOG] Registered @ChatbotCapable: {} -> {} {}", spec.operationId(), httpMethod, path);
        }
    }

    public void registerForTest(ApiOperationSpec spec) {
        if (spec != null && spec.operationId() != null) {
            catalog.put(spec.operationId(), spec);
        }
    }

    public boolean hasOperations() {
        return !catalog.isEmpty();
    }

    public Optional<ApiOperationSpec> findById(String operationId) {
        if (operationId == null || operationId.isBlank()) {
            return Optional.empty();
        }
        return Optional.ofNullable(catalog.get(operationId.trim()));
    }

    public List<ApiOperationSpec> getAuthorizedOperations(User currentUser, DataScopeService dataScopeService) {
        List<ApiOperationSpec> result = new ArrayList<>();
        for (ApiOperationSpec spec : catalog.values()) {
            if (isAuthorized(spec, currentUser, dataScopeService)) {
                result.add(spec);
            }
        }
        return result;
    }

    public boolean isAuthorized(ApiOperationSpec spec, User currentUser, DataScopeService dataScopeService) {
        if (spec == null) {
            return false;
        }
        if (spec.permission() == null || spec.permission().isBlank()) {
            return currentUser != null;
        }
        if (currentUser == null || currentUser.getId() == null || dataScopeService == null) {
            return false;
        }
        return dataScopeService.canAccessUser(currentUser.getId(), spec.permission());
    }

    private String resolveFirstPath(RequestMappingInfo info) {
        if (info.getPathPatternsCondition() != null && !info.getPathPatternsCondition().getPatternValues().isEmpty()) {
            return info.getPathPatternsCondition().getPatternValues().iterator().next();
        }
        if (info.getPatternsCondition() != null && !info.getPatternsCondition().getPatterns().isEmpty()) {
            return info.getPatternsCondition().getPatterns().iterator().next();
        }
        return null;
    }

    private void extractParameters(
            HandlerMethod hm,
            boolean multipart,
            List<FieldSpec> pathParams,
            List<FieldSpec> bodyFields) {
        for (var param : hm.getMethodParameters()) {
            Class<?> paramType = param.getParameterType();
            if (MultipartFile.class.isAssignableFrom(paramType)) {
                continue;
            }
            PathVariable pv = param.getParameterAnnotation(PathVariable.class);
            if (pv != null) {
                String name = !pv.value().isBlank() ? pv.value()
                        : (!pv.name().isBlank() ? pv.name() : param.getParameterName());
                if (name != null) {
                    Parameter doc = param.getParameterAnnotation(Parameter.class);
                    pathParams.add(new FieldSpec(
                            name,
                            simpleTypeName(paramType),
                            pv.required(),
                            doc != null && !doc.description().isBlank() ? doc.description() : "Mã định danh " + name
                    ));
                }
                continue;
            }
            RequestParam rp = param.getParameterAnnotation(RequestParam.class);
            if (rp != null && multipart) {
                String name = !rp.value().isBlank() ? rp.value()
                        : (!rp.name().isBlank() ? rp.name() : param.getParameterName());
                if (name != null && !"file".equals(name)) {
                    Parameter doc = param.getParameterAnnotation(Parameter.class);
                    bodyFields.add(new FieldSpec(
                            name,
                            simpleTypeName(paramType),
                            rp.required(),
                            doc != null && !doc.description().isBlank() ? doc.description() : name
                    ));
                }
                continue;
            }
            RequestBody rb = param.getParameterAnnotation(RequestBody.class);
            if (rb != null) {
                extractDtoFields(paramType, bodyFields);
            }
        }
    }

    private void extractDtoFields(Class<?> dtoClass, List<FieldSpec> out) {
        if (dtoClass == null || dtoClass == Object.class || Map.class.isAssignableFrom(dtoClass)) {
            return;
        }
        if (dtoClass.isRecord()) {
            for (RecordComponent rc : dtoClass.getRecordComponents()) {
                boolean req = rc.isAnnotationPresent(NotNull.class)
                        || rc.isAnnotationPresent(NotBlank.class)
                        || rc.isAnnotationPresent(NotEmpty.class);
                Schema schema = rc.getAnnotation(Schema.class);
                String desc = (schema != null && !schema.description().isBlank()) ? schema.description() : rc.getName();
                out.add(new FieldSpec(rc.getName(), simpleTypeName(rc.getType()), req, desc));
            }
            return;
        }
        for (Field f : dtoClass.getDeclaredFields()) {
            if (java.lang.reflect.Modifier.isStatic(f.getModifiers())) {
                continue;
            }
            boolean req = f.isAnnotationPresent(NotNull.class)
                    || f.isAnnotationPresent(NotBlank.class)
                    || f.isAnnotationPresent(NotEmpty.class);
            Schema schema = f.getAnnotation(Schema.class);
            String desc = (schema != null && !schema.description().isBlank()) ? schema.description() : f.getName();
            out.add(new FieldSpec(f.getName(), simpleTypeName(f.getType()), req, desc));
        }
    }

    private String simpleTypeName(Class<?> type) {
        if (type == null) return "string";
        if (type == Long.class || type == long.class || type == Integer.class || type == int.class) return "integer";
        if (type == Double.class || type == double.class || type == Float.class || type == float.class
                || java.math.BigDecimal.class.isAssignableFrom(type)) return "number";
        if (type == Boolean.class || type == boolean.class) return "boolean";
        if (type == java.time.LocalDate.class) return "date (YYYY-MM-DD)";
        if (type == java.time.LocalDateTime.class) return "datetime (YYYY-MM-DDTHH:mm:ss)";
        if (type == java.time.LocalTime.class) return "time (HH:mm)";
        return "string";
    }
}
