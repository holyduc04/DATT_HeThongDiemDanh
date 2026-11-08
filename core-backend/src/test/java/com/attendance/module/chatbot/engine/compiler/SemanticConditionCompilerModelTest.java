package com.attendance.module.chatbot.engine.compiler;

import com.attendance.module.auth.model.User;
import com.attendance.module.auth.model.Department;
import com.attendance.module.auth.repository.BranchRepository;
import com.attendance.module.auth.repository.DepartmentRepository;
import com.attendance.module.auth.repository.UserRepository;
import com.attendance.module.chatbot.engine.context.ConversationEntityMemory;
import com.attendance.module.chatbot.engine.logic.ConditionNode;
import com.attendance.module.chatbot.engine.subject.SeedType;
import com.attendance.module.chatbot.service.client.ChatModelClient;
import com.attendance.module.chatbot.service.client.ChatModelClientFactory;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class SemanticConditionCompilerModelTest {
    private final ChatModelClient model = mock(ChatModelClient.class);
    private final ChatModelClientFactory factory = mock(ChatModelClientFactory.class);
    private final ObjectMapper mapper = new ObjectMapper();

    private SemanticConditionCompiler compiler() {
        when(factory.getClient()).thenReturn(model);
        return new SemanticConditionCompiler(null, factory, mapper, mock(UserRepository.class),
                mock(DepartmentRepository.class), mock(BranchRepository.class),
                new ConversationEntityMemory(), new StructuredQueryPlanDecoder(mapper));
    }

    @Test
    void selectedProviderSuppliesValidatedNestedPlan() {
        when(model.isAvailable()).thenReturn(true);
        when(model.generateResponse(anyString(), anyString())).thenReturn("""
                {"seedType":"SELF","seedName":null,"pipelineSteps":[],
                 "conditionTree":{"kind":"NOT","child":{"kind":"PREDICATE","attribute":"TODAY_CHECKIN_STATUS",
                    "operator":"EQ","targetValue":"ON_TIME","timeWindow":{"scope":"TODAY","date":"2026-11-06"}}},
                 "projections":[{"attribute":"USER_FULL_NAME","queryOp":"ASK","claimedValue":null,"topLimit":1,"timeWindow":null}]}
                """);
        var plan = compiler().compile("Ai chưa chấm công đúng giờ?", User.builder().id(1L).build());
        assertEquals(SeedType.SELF, plan.subjectPipeline().seed().type());
        assertInstanceOf(ConditionNode.NotNode.class, plan.conditionTree());
        verify(model).generateResponse(contains("conditionTree"), eq("Ai chưa chấm công đúng giờ?"));
    }

    @Test
    void invalidProviderOutputFallsBackToVectorCompiler() {
        when(model.isAvailable()).thenReturn(true);
        when(model.generateResponse(anyString(), anyString())).thenReturn("{\"seedType\":\"SELF\",\"projections\":[]}");
        var plan = compiler().compile("Hôm nay tôi đã chấm công chưa?", User.builder().id(1L).build());
        assertNotNull(plan);
        assertEquals(SeedType.SELF, plan.subjectPipeline().seed().type());
        assertFalse(plan.projections().isEmpty());
    }

    @Test
    void modelCannotReplaceNamedHrDepartmentWithSelf() {
        UserRepository users = mock(UserRepository.class);
        DepartmentRepository departments = mock(DepartmentRepository.class);
        BranchRepository branches = mock(BranchRepository.class);
        Department hr = Department.builder().id(2L).departmentName("Phòng Nhân sự").domain("HR").build();
        when(users.findAll()).thenReturn(java.util.List.of());
        when(departments.findAll()).thenReturn(java.util.List.of(hr));
        when(branches.findAll()).thenReturn(java.util.List.of());
        when(factory.getClient()).thenReturn(model);
        when(model.isAvailable()).thenReturn(true);
        when(model.generateResponse(anyString(), anyString())).thenReturn("""
                {"seedType":"SELF","seedName":null,"pipelineSteps":[],"conditionTree":null,
                 "projections":[{"attribute":"USER_FULL_NAME","queryOp":"ASK"}]}
                """);
        SemanticConditionCompiler compiler = new SemanticConditionCompiler(null, factory, mapper,
                users, departments, branches, new ConversationEntityMemory(), new StructuredQueryPlanDecoder(mapper));
        var plan = compiler.compile("cho tôi xin thông tin Phòng Nhân sự", User.builder().id(1L).build());
        assertEquals(SeedType.NAMED_DEPARTMENT, plan.subjectPipeline().seed().type());
        assertEquals("Phòng Nhân sự", plan.subjectPipeline().seed().nameFilter());
    }

    @Test
    void modelCannotIgnoreDepartmentDomainAlias() {
        UserRepository users = mock(UserRepository.class);
        DepartmentRepository departments = mock(DepartmentRepository.class);
        BranchRepository branches = mock(BranchRepository.class);
        Department hr = Department.builder().id(2L).departmentName("Phòng Nhân sự").domain("HR").build();
        when(users.findAll()).thenReturn(java.util.List.of());
        when(departments.findAll()).thenReturn(java.util.List.of(hr));
        when(branches.findAll()).thenReturn(java.util.List.of());
        when(factory.getClient()).thenReturn(model);
        when(model.isAvailable()).thenReturn(true);
        when(model.generateResponse(anyString(), anyString())).thenReturn("""
                {"seedType":"SELF","seedName":null,"pipelineSteps":[],"conditionTree":null,
                 "projections":[{"attribute":"USER_FULL_NAME","queryOp":"ASK"}]}
                """);
        SemanticConditionCompiler compiler = new SemanticConditionCompiler(null, factory, mapper,
                users, departments, branches, new ConversationEntityMemory(), new StructuredQueryPlanDecoder(mapper));
        var plan = compiler.compile("tôi muốn xin thông tin về bộ phận hr", User.builder().id(1L).build());
        assertEquals(SeedType.NAMED_DEPARTMENT, plan.subjectPipeline().seed().type());
        assertEquals("HR", plan.subjectPipeline().seed().nameFilter());
    }

    @Test
    void modelCannotInventNamedDirectoryEntityWhenQuestionNamesNone() {
        UserRepository users = mock(UserRepository.class);
        DepartmentRepository departments = mock(DepartmentRepository.class);
        BranchRepository branches = mock(BranchRepository.class);
        Department hr = Department.builder().id(2L).departmentName("Phòng Nhân sự").domain("HR").build();
        when(users.findAll()).thenReturn(java.util.List.of());
        when(departments.findAll()).thenReturn(java.util.List.of(hr));
        when(branches.findAll()).thenReturn(java.util.List.of());
        when(factory.getClient()).thenReturn(model);
        when(model.isAvailable()).thenReturn(true);
        when(model.generateResponse(anyString(), anyString())).thenReturn("""
                {"seedType":"NAMED_DEPARTMENT","seedName":"Phòng Nhân sự","pipelineSteps":[],
                 "conditionTree":null,"projections":[{"attribute":"USER_FULL_NAME","queryOp":"ASK"}]}
                """);
        SemanticConditionCompiler compiler = new SemanticConditionCompiler(null, factory, mapper,
                users, departments, branches, new ConversationEntityMemory(), new StructuredQueryPlanDecoder(mapper));
        var plan = compiler.compile("cho tôi hỏi thông tin", User.builder().id(1L).build());
        assertNotEquals(SeedType.NAMED_DEPARTMENT, plan.subjectPipeline().seed().type());
    }
}
