package com.attendance.testing;

import com.attendance.enums.*;
import com.attendance.module.auth.model.*;
import com.attendance.module.auth.repository.*;
import com.attendance.module.auth.service.*;
import com.attendance.module.attendance.controller.CorrectionController;
import com.attendance.module.attendance.dto.SubmitAttendanceCorrectionRequest;
import com.attendance.module.attendance.model.Attendance;
import com.attendance.module.attendance.repository.AttendanceRepository;
import com.attendance.module.attendance.service.*;
import com.attendance.module.adjustment.service.*;
import com.attendance.module.leave.controller.LeaveController;
import com.attendance.module.leave.repository.PublicHolidayRepository;
import com.attendance.module.leave.service.*;
import com.attendance.module.payroll.dto.*;
import com.attendance.module.payroll.controller.PayrollWorkflowController;
import com.attendance.module.payroll.model.EmploymentProfile;
import com.attendance.module.payroll.repository.EmploymentProfileRepository;
import com.attendance.module.payroll.service.*;
import com.attendance.module.schedule.controller.ShiftChangeRequestController;
import com.attendance.module.schedule.dto.SubmitShiftChangeRequest;
import com.attendance.module.schedule.model.Shift;
import com.attendance.module.schedule.repository.ShiftRepository;
import com.attendance.module.schedule.service.DepartmentScheduleService;
import com.attendance.module.system.service.*;
import com.attendance.security.ResourceContext;
import com.fasterxml.jackson.databind.*;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.boot.autoconfigure.ImportAutoConfiguration;
import org.springframework.boot.autoconfigure.domain.EntityScan;
import org.springframework.boot.autoconfigure.jdbc.*;
import org.springframework.boot.autoconfigure.orm.jpa.HibernateJpaAutoConfiguration;
import org.springframework.boot.autoconfigure.transaction.TransactionAutoConfiguration;
import org.springframework.context.annotation.*;
import org.springframework.core.env.MapPropertySource;
import org.springframework.data.jpa.repository.config.EnableJpaRepositories;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.jdbc.datasource.init.ScriptUtils;
import org.springframework.core.io.ClassPathResource;
import org.flywaydb.core.Flyway;
import org.springframework.messaging.simp.SimpMessagingTemplate;
import org.springframework.messaging.support.ExecutorSubscribableChannel;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.security.MessageDigest;
import java.sql.*;
import java.time.*;
import java.util.*;
import java.util.function.Supplier;
import java.util.stream.StreamSupport;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.mock;

/**
 * Offline operator harness, excluded unless explicitly selected AND opted in by private environment.
 * Uses an explicit context: no AttendanceApplication, component scan, runner, scheduler, servlet,
 * Flyway/Hibernate DDL, email, AI, bank transport or object-storage client is instantiated.
 * Reset is one DML transaction; seed stages commit independently. Recovery is the verified full dump.
 */
@EnabledIfEnvironmentVariable(named = "RESET_DEMO_ENABLED", matches = "true")
class DemoDataResetHarnessTest {
    private static final String TASK = "RESET-DEMO-DATA-20261104";
    private static final String PLAN = "8131b36956a49169b9557b078d442dbdabd30b6282afa859946b4c6cb0195c61";
    private static final String SOURCE_UUID = "8f4a12e8-99ec-11f1-ba9e-2e38c254d64d";
    private static final String FIXTURE_SHA = "f02a3e346ceb3e07d063f23f76a81a018df0d03eb7a9daab4e43fe64bb322a64";
    private static final String MIGRATION = "db/migration/V81__add_payroll_hr_confirmed_state.sql";
    private static final String OLD_STATE_TYPE = "enum('DRAFT','CALCULATED','VERIFIED','APPROVED','PAID','INVALIDATED')";
    private static final String NEW_STATE_TYPE = "enum('DRAFT','CALCULATED','VERIFIED','APPROVED','PAID','INVALIDATED','HR_CONFIRMED')";
    private static final String NOTE = "SYNTHETIC_DEMO: RESET-DEMO-DATA-20261104; không phải chứng cứ khuôn mặt/vị trí";
    private static final ObjectMapper JSON = new ObjectMapper().findAndRegisterModules();
    private JsonNode fixture;
    private AnnotationConfigApplicationContext context;
    private JdbcTemplate jdbc;
    private TransactionTemplate tx;
    private final Map<String, Long> userIds = new LinkedHashMap<>();
    private final Map<String, Long> branchIds = new LinkedHashMap<>();
    private final Map<String, Long> departmentIds = new LinkedHashMap<>();
    private final Map<String, Long> titleIds = new LinkedHashMap<>();
    private final Map<String, Long> shiftIds = new LinkedHashMap<>();
    private final Map<String, Object> evidence = new LinkedHashMap<>();

    @Configuration(proxyBeanMethods = false)
    @ImportAutoConfiguration({DataSourceAutoConfiguration.class, JdbcTemplateAutoConfiguration.class,
            HibernateJpaAutoConfiguration.class, TransactionAutoConfiguration.class})
    @EntityScan("com.attendance.module")
    @EnableJpaRepositories("com.attendance.module")
    @EnableMethodSecurity
    @Import({RbacService.class, AuthenticatedUserService.class, DataScopeService.class, AuditLogService.class,
            CompensationAdministrationService.class, CompensationPolicyService.class,
            DepartmentScheduleService.class, WorkingDayService.class, OvertimePolicyService.class,
            SalaryAdvancePolicyService.class, SalaryAdvanceService.class, PayrollWorkflowService.class, AttendanceService.class,
            TimesheetRequestGateService.class, TimesheetService.class, DailyTimesheetSnapshotService.class,
            OvertimeSnapshotService.class, AnnualLeaveService.class, LeaveAttendanceEffectService.class,
            LateRequestIntakeService.class, PayrollAdjustmentCaseService.class, IdempotencyService.class,
            CorrectionController.class, ShiftChangeRequestController.class, LeaveController.class, PayrollWorkflowController.class})
    static class OfflineConfig {
        @Bean ObjectMapper objectMapper() { return JSON; }
        @Bean FileStorageService fileStorageService() {
            return mock(FileStorageService.class, call -> { throw new IllegalStateException("Object storage bị cấm trong offline reset"); });
        }
        @Bean DigitalSignatureService digitalSignatureService() {
            return mock(DigitalSignatureService.class, call -> { throw new IllegalStateException("Ký/ngân hàng bị cấm trong offline reset"); });
        }
        @Bean SimpMessagingTemplate messagingTemplate() {
            ExecutorSubscribableChannel channel = new ExecutorSubscribableChannel();
            channel.subscribe(message -> { /* in-process notification sink; no broker or network */ });
            return new SimpMessagingTemplate(channel);
        }
    }

    private static String env(String name) {
        String value = System.getenv(name);
        assertNotNull(value, "Thiếu private env: " + name);
        assertFalse(value.isBlank(), "Private env rỗng: " + name);
        return value;
    }
    private static String digest(byte[] value) throws Exception {
        return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(value));
    }
    private static List<JsonNode> rows(JsonNode value) {
        return StreamSupport.stream(value.spliterator(), false).toList();
    }
    private static String text(JsonNode value, String key) { return value.get(key).asText(); }
    private <T> T bean(Class<T> type) { return context.getBean(type); }
    private void stage(String name, Runnable writer) throws Exception {
        writer.run();
        evidence.put("lastCompletedStage", name);
        writeEvidence("in_progress");
        if (name.equals(System.getenv("RESET_DEMO_FAIL_AFTER_STAGE"))) throw new IllegalStateException("Injected stage failure: " + name);
    }
    private void transaction(Runnable work) { tx.executeWithoutResult(status -> work.run()); }
    private User user(String email) { return bean(UserRepository.class).findById(userIds.get(email)).orElseThrow(); }
    private <T> T as(String email, Supplier<T> work) {
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken(userIds.get(email), "offline", bean(RbacService.class)
                        .getPermissionsForUser(user(email)).stream().map(SimpleGrantedAuthority::new).toList()));
        try { return work.get(); } finally { SecurityContextHolder.clearContext(); }
    }
    private ResourceContext resource(User user) {
        return ResourceContext.builder().resourceKind("USER").resourceId(user.getId()).ownerUserId(user.getId())
                .departmentId(user.getDepartmentId()).branchId(user.getBranch().getId()).build();
    }
    private void requirePermission(String email, String permission, User target) {
        assertTrue(bean(RbacService.class).hasPermissionWithScope(userIds.get(email), permission,
                target == null ? null : resource(target)), "Actor thiếu permission/scope: " + permission);
    }

    @Test void resetApprovedDemoData() throws Exception {
        assertEquals(TASK, env("RESET_DEMO_TASK"));
        assertEquals(PLAN, env("RESET_DEMO_PLAN_SHA"));
        byte[] bytes = Files.readAllBytes(Path.of(env("RESET_DEMO_FIXTURE")));
        assertEquals(env("RESET_DEMO_FIXTURE_SHA"), digest(bytes));
        assertEquals(FIXTURE_SHA, digest(bytes), "Fixture thay đổi cần review lại code và guard");
        fixture = JSON.readTree(bytes);
        assertEquals(PLAN, text(fixture, "planSha256"));
        assertEquals(TASK, text(fixture, "task"));
        assertEquals(13, fixture.get("accounts").size());
        assertEquals(69, fixture.get("deleteOrder").size());
        assertEquals(10, fixture.get("preserveTables").size());
        String mode = env("RESET_DEMO_MODE");
        assertTrue(Set.of("apply", "rehearsal").contains(mode));
        String action = env("RESET_DEMO_ACTION");
        assertTrue(Set.of("migrate-schema", "migration-noop", "reset-seed", "verify", "workflow").contains(action));
        assertFalse(action.equals("workflow") && mode.equals("apply"), "Workflow không chạy trên dữ liệu bàn giao");
        byte[] gateBytes=Files.readAllBytes(Path.of(env("RESET_DEMO_GATE")));
        assertEquals(env("RESET_DEMO_GATE_SHA"),digest(gateBytes));
        JsonNode gate=JSON.readTree(gateBytes);
        assertEquals(TASK,text(gate,"task")); assertEquals(PLAN,text(gate,"planSha"));
        assertEquals(FIXTURE_SHA,text(gate,"fixtureSha"));
        int expectedVersion=Integer.parseInt(env("RESET_DEMO_EXPECTED_FLYWAY"));
        assertTrue(Set.of(80,81).contains(expectedVersion));
        assertEquals(expectedVersion,gate.path("expectedFlywayVersion").asInt());
        if(!action.equals("migrate-schema")) assertEquals(81,expectedVersion);
        assertEquals("accepted",text(gate,"toolingReview")); assertEquals("accepted",text(gate,"qaGuardReview"));
        assertEquals(mode,text(gate,"mode")); assertEquals(env("RESET_DEMO_CONTAINER"),text(gate,"targetContainer"));
        Path project=Path.of(env("RESET_DEMO_FIXTURE")).toAbsolutePath().getParent().getParent().getParent().getParent();
        List<String> toolHashes=new ArrayList<>();
        for(String file:List.of("scripts/testing/reset_demo_data.mjs","scripts/testing/reset_demo_guards.mjs",
                "core-backend/src/test/java/com/attendance/testing/DemoDataResetHarnessTest.java",
                "core-backend/src/main/resources/"+MIGRATION)) toolHashes.add(digest(Files.readAllBytes(project.resolve(file))));
        assertEquals(text(gate,"toolingSha"),digest(String.join("\n",toolHashes).getBytes(StandardCharsets.UTF_8)));
        assertEquals(env("RESET_DEMO_MIGRATION_SHA"),digest(Files.readAllBytes(project.resolve("core-backend/src/main/resources/"+MIGRATION))));
        try(var migrationBytes=new ClassPathResource(MIGRATION).getInputStream()) {
            assertEquals(env("RESET_DEMO_MIGRATION_SHA"),digest(migrationBytes.readAllBytes()),"Executed classpath migration must match reviewed source");
        }
        if(mode.equals("apply")) {
            assertEquals("attendance-db",env("RESET_DEMO_CONTAINER"));
            assertEquals("attendance-verify-mysql-20261103",env("RESET_DEMO_VOLUME"));
            for(String key:List.of("writersStopped","freshBackupRestored","resetSeedRehearsed","workflowVerified","recoveryVerified")) assertTrue(gate.path(key).asBoolean(false),"Thiếu gate "+key);
        } else {
            assertNotEquals("attendance-db",env("RESET_DEMO_CONTAINER"));
            assertNotEquals("attendance-verify-mysql-20261103",env("RESET_DEMO_VOLUME"));
        }
        String url = env("RESET_DEMO_JDBC_URL");
        assertTrue(url.matches("jdbc:mysql://127\\.0\\.0\\.1:[0-9]+/attendance_current(?:\\?[^#]*)?"), "JDBC chỉ localhost/exact database");
        // Check independently through the JDBC connection BEFORE any application context or writer.
        try (Connection c = DriverManager.getConnection(url, "root", env("RESET_DEMO_DB_PASSWORD"));
             Statement s = c.createStatement(); ResultSet r = s.executeQuery("SELECT DATABASE(), @@server_uuid, @@foreign_key_checks, @@version")) {
            assertTrue(r.next());
            assertEquals("attendance_current", r.getString(1));
            assertEquals(env("RESET_DEMO_SERVER_UUID"), r.getString(2));
            assertEquals(mode.equals("apply"), SOURCE_UUID.equals(r.getString(2)), "Source/clone UUID boundary");
            assertEquals(1, r.getInt(3));
            assertEquals("8.0.46", r.getString(4));
        }
        evidence.put("task", TASK); evidence.put("planSha", PLAN);
        evidence.put("fixtureSha", digest(bytes)); evidence.put("mode", mode);
        evidence.put("serverUuid", env("RESET_DEMO_SERVER_UUID"));
        if(action.equals("migrate-schema") || action.equals("migration-noop")) {
            assertFalse(action.equals("migration-noop") && mode.equals("apply"));
            jdbc=new JdbcTemplate(new DriverManagerDataSource(url,"root",env("RESET_DEMO_DB_PASSWORD")));
            try { migrateSchema(action,expectedVersion); writeEvidence("passed"); }
            catch(Throwable failure) { evidence.put("failureClass",failure.getClass().getName()); writeEvidence("failed_keep_maintenance_restore_verified_fresh_backup"); throw failure; }
            return;
        }
        context = new AnnotationConfigApplicationContext();
        Map<String, Object> config = new HashMap<>();
        config.put("spring.datasource.url", url); config.put("spring.datasource.username", "root");
        config.put("spring.datasource.password", env("RESET_DEMO_DB_PASSWORD"));
        config.put("spring.datasource.hikari.maximum-pool-size", "2");
        config.put("spring.jpa.hibernate.ddl-auto", "none"); config.put("spring.jpa.show-sql", "false");
        config.put("spring.jpa.properties.hibernate.format_sql", "false");
        config.put("attendance.working-days", System.getenv().getOrDefault("RESET_DEMO_WORKING_DAYS", "1,2,3,4,5,6"));
        context.getEnvironment().getPropertySources().addFirst(new MapPropertySource("private-reset", config));
        context.register(OfflineConfig.class);
        try {
            context.refresh();
            assertFalse(context.containsBean("dataSeeder"));
            assertFalse(context.containsBean("attendanceScheduler"));
            assertEquals(0, context.getBeansOfType(org.springframework.boot.ApplicationRunner.class).size());
            assertEquals(0, context.getBeansOfType(org.springframework.boot.CommandLineRunner.class).size());
            jdbc = bean(JdbcTemplate.class); tx = new TransactionTemplate(bean(PlatformTransactionManager.class));
            assertInventory();
            Map<String, String> catalogs = catalogDigests();
            evidence.put("catalogDigestsBefore", catalogs);
            evidence.put("schemaDigestBefore", schemaDigest());
            evidence.put("countsBefore", counts());
            if ("reset-seed".equals(action)) {
                assertTrue(env("RESET_DEMO_PASSWORD").length() >= 24, "Mật khẩu fixture mới cần ít nhất 24 ký tự");
                Map<String, Map<String, Object>> locations = captureLocations();
                stage("delete69", () -> transaction(() -> {
                    jdbc.execute("SET SESSION FOREIGN_KEY_CHECKS = 1");
                    for (JsonNode table : fixture.get("deleteOrder")) jdbc.update("DELETE FROM `" + identifier(table.asText()) + "`");
                    for (JsonNode table : fixture.get("deleteOrder")) assertEquals(0L, count(table.asText()));
                    assertEquals(catalogs, catalogDigests());
                    if ("delete-before-commit".equals(System.getenv("RESET_DEMO_FAIL_AFTER_STAGE"))) throw new IllegalStateException("Injected delete rollback");
                }));
                stage("organization", () -> transaction(() -> createOrganization(locations)));
                stage("rbac", () -> transaction(this::provisionRbac));
                stage("compensation", this::createCompensation);
                stage("schedule-attendance", this::createOperationalInputs);
                stage("pending-submissions", this::submitPendingCases);
            } else loadIds();
            transaction(this::verifyDataset);
            if ("workflow".equals(action)) stage("october-workflow",this::rehearseOctoberWorkflow);
            assertEquals(catalogs, catalogDigests());
            assertEquals(evidence.get("schemaDigestBefore"), schemaDigest());
            evidence.put("catalogDigestsAfter", catalogDigests()); evidence.put("countsAfter", counts());
            writeEvidence("passed");
        } catch (Throwable failure) {
            evidence.put("failureClass", failure.getClass().getName());
            // No exception message: driver/service errors may contain SQL/values. Raw log stays private.
            writeEvidence("failed_keep_maintenance_restore_verified_fresh_backup");
            throw failure;
        } finally { context.close(); SecurityContextHolder.clearContext(); }
    }

    private static String identifier(String value) { assertTrue(value.matches("[a-z_]+")); return value; }
    private long count(String table) { return jdbc.queryForObject("SELECT COUNT(*) FROM `" + identifier(table) + "`", Long.class); }
    private Map<String, Long> counts() {
        Map<String, Long> values = new TreeMap<>();
        jdbc.queryForList("SELECT table_name FROM information_schema.tables WHERE table_schema=DATABASE() AND table_type='BASE TABLE'", String.class)
                .forEach(t -> values.put(t, count(t)));
        return values;
    }
    private String rowsDigest(String sql) {
        try {
            List<String> values = jdbc.query(sql, (r, n) -> {
                List<String> columns = new ArrayList<>();
                for (int i = 1; i <= r.getMetaData().getColumnCount(); i++) {
                    Object value = r.getObject(i);
                    columns.add(value == null ? null : value instanceof byte[] b ? Base64.getEncoder().encodeToString(b) : value.toString());
                }
                try { return JSON.writeValueAsString(columns); } catch (Exception ex) { throw new IllegalStateException(ex); }
            });
            Collections.sort(values);
            return digest(String.join("\n", values).getBytes(StandardCharsets.UTF_8));
        } catch (Exception ex) { throw new IllegalStateException("Không tính được digest"); }
    }
    private Map<String, String> catalogDigests() {
        Map<String, String> values = new TreeMap<>();
        fixture.get("preserveTables").forEach(t -> values.put(t.asText(), rowsDigest("SELECT * FROM `" + identifier(t.asText()) + "`")));
        return values;
    }
    private String schemaDigest() {
        return rowsDigest("SELECT table_name,column_name,ordinal_position,column_type,is_nullable,column_default,extra,collation_name FROM information_schema.columns WHERE table_schema=DATABASE()");
    }
    private void migrateSchema(String action,int expectedVersion) throws Exception {
        assertEquals(expectedVersion,jdbc.queryForObject("SELECT COUNT(*) FROM flyway_schema_history WHERE success=1",Integer.class));
        assertEquals(0L,jdbc.queryForObject("SELECT COUNT(*) FROM flyway_schema_history WHERE success=0",Long.class));
        String oldHistory=rowsDigest("SELECT * FROM flyway_schema_history WHERE CAST(version AS UNSIGNED)<=80");
        String payrollRows=rowsDigest("SELECT * FROM payroll_revisions");
        Map<String,Long> beforeCounts=counts();
        Map<String,String> beforeCatalogs=catalogDigests();
        String beforeType=jdbc.queryForObject("SELECT column_type FROM information_schema.columns WHERE table_schema=DATABASE() AND table_name='payroll_revisions' AND column_name='state'",String.class);
        if(expectedVersion==80) assertTrue(Set.of(OLD_STATE_TYPE,NEW_STATE_TYPE).contains(beforeType),"Only reviewed legacy or already-compatible shape");
        else assertEquals(NEW_STATE_TYPE,beforeType);
        int executed=0;
        if(action.equals("migrate-schema")) {
            executed=Flyway.configure().dataSource(env("RESET_DEMO_JDBC_URL"),"root",env("RESET_DEMO_DB_PASSWORD"))
                    .locations("classpath:db/migration").target("81").cleanDisabled(true).load().migrate().migrationsExecuted;
            assertEquals(expectedVersion==80?1:0,executed);
        } else {
            // Re-execute the reviewed SQL on an already-compatible clone to prove
            // its own no-op branch; do not forge or modify a Flyway history row.
            try(Connection connection=jdbc.getDataSource().getConnection()) {
                ScriptUtils.executeSqlScript(connection,new ClassPathResource(MIGRATION));
            }
        }
        assertEquals(81L,jdbc.queryForObject("SELECT COUNT(*) FROM flyway_schema_history WHERE success=1",Long.class));
        assertEquals(0L,jdbc.queryForObject("SELECT COUNT(*) FROM flyway_schema_history WHERE success=0",Long.class));
        assertEquals(oldHistory,rowsDigest("SELECT * FROM flyway_schema_history WHERE CAST(version AS UNSIGNED)<=80"));
        assertEquals(payrollRows,rowsDigest("SELECT * FROM payroll_revisions"));
        assertEquals(NEW_STATE_TYPE,jdbc.queryForObject("SELECT column_type FROM information_schema.columns WHERE table_schema=DATABASE() AND table_name='payroll_revisions' AND column_name='state'",String.class));
        Map<String,Long> expectedCounts=new TreeMap<>(beforeCounts); expectedCounts.put("flyway_schema_history",81L);
        assertEquals(expectedCounts,counts());
        Map<String,String> afterCatalogs=catalogDigests();
        for(String table:beforeCatalogs.keySet()) if(!table.equals("flyway_schema_history")) assertEquals(beforeCatalogs.get(table),afterCatalogs.get(table),table);
        evidence.put("migration",Map.of("action",action,"beforeVersion",expectedVersion,"afterVersion",81,"migrationsExecuted",executed,
                "old80HistorySha",oldHistory,"payrollRowsUnchanged",true,"columnTypeBefore",beforeType,"columnTypeAfter",NEW_STATE_TYPE));
        evidence.put("countsBefore",beforeCounts); evidence.put("countsAfter",counts());
        evidence.put("lastCompletedStage",action);
    }
    private void assertInventory() {
        Set<String> tables = new HashSet<>();
        fixture.get("deleteOrder").forEach(n -> tables.add(n.asText())); fixture.get("preserveTables").forEach(n -> tables.add(n.asText()));
        assertEquals(tables, counts().keySet());
        assertEquals(0L, jdbc.queryForObject("SELECT COUNT(*) FROM information_schema.tables WHERE table_schema=DATABASE() AND engine<>'InnoDB'", Long.class));
        assertEquals(81L, jdbc.queryForObject("SELECT COUNT(*) FROM flyway_schema_history WHERE success=1", Long.class));
        assertEquals(0L, jdbc.queryForObject("SELECT COUNT(*) FROM flyway_schema_history WHERE success=0", Long.class));
        assertEquals("81", jdbc.queryForObject("SELECT version FROM flyway_schema_history ORDER BY installed_rank DESC LIMIT 1", String.class));
        List<Map<String,Object>> keys = jdbc.queryForList("""
                SELECT k.constraint_name,k.table_name child_table,k.referenced_table_name parent_table,r.delete_rule
                FROM information_schema.key_column_usage k JOIN information_schema.referential_constraints r
                ON r.constraint_schema=k.constraint_schema AND r.constraint_name=k.constraint_name AND r.table_name=k.table_name
                WHERE k.table_schema=DATABASE() AND k.referenced_table_name IS NOT NULL
                """);
        assertEquals(156, keys.size());
        assertEquals(149L,jdbc.queryForObject("SELECT COUNT(*) FROM information_schema.referential_constraints WHERE constraint_schema=DATABASE()",Long.class));
        assertEquals(89L,jdbc.queryForObject("SELECT COUNT(*) FROM information_schema.table_constraints WHERE constraint_schema=DATABASE() AND constraint_type='CHECK'",Long.class));
        List<String> order = rows(fixture.get("deleteOrder")).stream().map(JsonNode::asText).toList();
        for (Map<String,Object> key : keys) {
            int child = order.indexOf(key.get("child_table")); int parent = order.indexOf(key.get("parent_table"));
            assertFalse(child < 0 && parent >= 0, "Catalog->mutable FK");
            if (child >= 0 && parent >= 0 && !"SET NULL".equals(key.get("delete_rule"))) assertTrue(child < parent, "FK delete order drift");
        }
    }
    private Map<String, Map<String, Object>> captureLocations() {
        Map<String, Map<String, Object>> locations = new HashMap<>();
        for (JsonNode branch : fixture.get("branches")) {
            List<Map<String,Object>> found = jdbc.queryForList("""
                    SELECT address,latitude,longitude,radius_meters,accuracy_tolerance_meters,max_allowed_accuracy,
                           allowed_ip_ranges,wifi_ssid,verification_mode FROM branches WHERE branch_code=?
                    """, text(branch, "wageTemplateBranchCode"));
            assertEquals(1, found.size(), "Thiếu geofence template đã duyệt; không bịa/tắt location");
            locations.put(text(branch,"key"),found.get(0));
        }
        return locations;
    }
    private void createOrganization(Map<String, Map<String, Object>> locations) {
        for (JsonNode item : fixture.get("branches")) {
            Map<String,Object> p=locations.get(text(item,"key"));
            Branch b=Branch.builder().branchCode(text(item,"key")).branchName(text(item,"name"))
                    .address((String)p.get("address")).latitude(((Number)p.get("latitude")).doubleValue())
                    .longitude(((Number)p.get("longitude")).doubleValue()).radiusMeters(((Number)p.get("radius_meters")).doubleValue())
                    .accuracyToleranceMeters(((Number)p.get("accuracy_tolerance_meters")).doubleValue())
                    .maxAllowedAccuracy(((Number)p.get("max_allowed_accuracy")).doubleValue())
                    .allowedIpRanges((String)p.get("allowed_ip_ranges")).wifiSsid((String)p.get("wifi_ssid"))
                    .verificationMode((String)p.get("verification_mode")).build();
            branchIds.put(text(item,"key"),bean(BranchRepository.class).saveAndFlush(b).getId());
        }
        for (JsonNode item : fixture.get("departments")) {
            Department d=Department.builder().departmentCode(text(item,"key")).departmentName(text(item,"name"))
                    .domain(text(item,"domain")).branch(bean(BranchRepository.class).getReferenceById(branchIds.get(text(item,"branch")))).description(NOTE).build();
            if (!item.get("parent").isNull()) d.setParent(bean(DepartmentRepository.class).getReferenceById(departmentIds.get(text(item,"parent"))));
            departmentIds.put(text(item,"key"),bean(DepartmentRepository.class).saveAndFlush(d).getId());
        }
        for (JsonNode item : fixture.get("jobTitles")) {
            JobTitle title=JobTitle.builder().titleCode(text(item,"key")).titleName(text(item,"name")).level(item.get("level").asInt())
                    .defaultRole(text(item,"defaultRoleMetadata")).description(NOTE).build();
            titleIds.put(text(item,"key"),bean(JobTitleRepository.class).saveAndFlush(title).getId());
        }
        for (JsonNode item : fixture.get("shifts")) {
            Shift shift=Shift.builder().shiftCode(text(item,"key")).shiftName(text(item,"name"))
                    .startTime(LocalTime.parse(text(item,"startTime"))).endTime(LocalTime.parse(text(item,"endTime"))).build();
            shiftIds.put(text(item,"key"),bean(ShiftRepository.class).saveAndFlush(shift).getId());
        }
        int index=0;
        BCryptPasswordEncoder passwords=new BCryptPasswordEncoder();
        for (JsonNode item : fixture.get("accounts")) {
            Department d=bean(DepartmentRepository.class).getReferenceById(departmentIds.get(text(item,"department")));
            String role=text(item,"primaryRole");
            User u=User.builder().email(text(item,"email")).fullName(text(item,"syntheticFullName"))
                    .password(passwords.encode(env("RESET_DEMO_PASSWORD"))).status(AccountStatus.ACTIVE).leaveBalance(0)
                    .role("ROLE_LINE_MANAGER".equals(role)?"ROLE_MANAGER":role).employeeCode("DEMO%03d".formatted(++index))
                    .branch(d.getBranch()).passwordUpdatedAt(Timestamp.from(Instant.now())).build();
            u.setDepartmentEntity(d); u.setJobTitleEntity(bean(JobTitleRepository.class).getReferenceById(titleIds.get(text(item,"jobTitle"))));
            userIds.put(text(item,"email"),bean(UserRepository.class).saveAndFlush(u).getId());
            if (item.get("payrollSubject").asBoolean()) bean(EmploymentProfileRepository.class).saveAndFlush(
                    EmploymentProfile.builder().userId(u.getId()).startDate(LocalDate.of(2026,10,1)).notes(NOTE).build());
        }
        for (JsonNode item : fixture.get("departments")) {
            jdbc.update("UPDATE departments SET manager_id=? WHERE id=?",userIds.get(text(item,"headEmail")),departmentIds.get(text(item,"key")));
        }
        bean(AuthorizationScopeRepository.class).save(AuthorizationScope.builder().scopeType("SCOPE_SELF").targetKey("SELF").build());
        bean(AuthorizationScopeRepository.class).save(AuthorizationScope.builder().scopeType("SCOPE_TENANT").targetKey("TENANT").build());
        for (Long id : departmentIds.values()) for (String type : List.of("SCOPE_DEPT_DIRECT","SCOPE_UNIT_TREE")) {
            bean(AuthorizationScopeRepository.class).save(AuthorizationScope.builder().scopeType(type).targetKind("DEPARTMENT")
                    .departmentId(id).targetKey((type.equals("SCOPE_UNIT_TREE")?"DEPARTMENT_TREE:":"DEPARTMENT:")+id).build());
        }
        for (Long id : branchIds.values()) bean(AuthorizationScopeRepository.class).save(AuthorizationScope.builder()
                .scopeType("SCOPE_ASSIGNED_BRANCH").targetKind("BRANCH").branchId(id).targetKey("BRANCH:"+id).build());
    }
    private void provisionRbac() {
        for (JsonNode item : fixture.get("accounts")) {
            Set<Long> roles=new LinkedHashSet<>();
            List<String> codes=new ArrayList<>(List.of(text(item,"primaryRole")));
            item.get("additionalRoles").forEach(n -> codes.add(n.asText()));
            for (String code:codes) roles.add(bean(SystemRoleRepository.class).findByRoleCode(code).orElseThrow().getId());
            bean(RbacService.class).assignRolesToUser(1L,userIds.get(text(item,"email")),roles,user("admin@congty.com"));
        }
        for (JsonNode title:fixture.get("jobTitles")) {
            jdbc.update("""
                    INSERT INTO job_title_permissions(job_title_id,permission_id)
                    SELECT ?,rp.permission_id FROM role_permissions rp JOIN system_roles r ON r.id=rp.role_id WHERE r.role_code=?
                    """,titleIds.get(text(title,"key")),text(title,"primaryRuntimeRole"));
        }
    }
    private void createCompensation() {
        JsonNode money=fixture.get("financialFixtureConfig");
        LocalDate effective=LocalDate.parse(text(money,"effectiveFrom"));
        transaction(() -> {
            User ceo=user("ceo@demo.local"); requirePermission(ceo.getEmail(),"insurance:declaration_approve",null);
            JsonNode rates=money.get("statutoryInsuranceReference");
            assertEquals(0L,count("statutory_insurance_rules")); assertEquals(0L,count("branch_wage_rules"));
            jdbc.update("""
                    INSERT INTO statutory_insurance_rules(effective_from,employee_social_rate,employee_health_rate,employee_unemployment_rate,
                    employer_social_rate,employer_health_rate,employer_unemployment_rate,social_health_maximum_basis,legal_reference,approved_by)
                    VALUES(?,?,?,?,?,?,?,?,?,?)
                    """,effective,decimal(rates,"employeeSocialRate"),decimal(rates,"employeeHealthRate"),decimal(rates,"employeeUnemploymentRate"),
                    decimal(rates,"employerSocialRate"),decimal(rates,"employerHealthRate"),decimal(rates,"employerUnemploymentRate"),
                    decimal(rates,"socialHealthMaximumBasis"),NOTE,ceo.getId());
            JsonNode wage=money.get("branchWageReference");
            for (Long branch:branchIds.values()) jdbc.update("""
                    INSERT INTO branch_wage_rules(branch_id,effective_from,minimum_monthly_wage,unemployment_maximum_basis,legal_reference,approved_by)
                    VALUES(?,?,?,?,?,?)
                    """,branch,effective,decimal(wage,"minimumMonthlyWage"),decimal(wage,"unemploymentMaximumBasis"),NOTE,ceo.getId());
            bean(AuditLogService.class).record("IMPORT_SYNTHETIC_REFERENCE","DemoFixture",null,ceo,null,
                    "planSha="+PLAN+"; fixtureSha="+System.getenv("RESET_DEMO_FIXTURE_SHA")+"; statutory=1; branchRules=2; synthetic-not-legal-attestation");
            jdbc.update("INSERT INTO payroll_revision_cutover(id,migration_date,first_revision_period) VALUES(1,?,?)",
                    LocalDate.parse(text(fixture.get("marker"),"migrationDate")),LocalDate.parse(text(fixture.get("marker"),"firstRevisionPeriod")));
        });
        Set<Long> allowanceTitles=new HashSet<>();
        for (JsonNode item:fixture.get("accounts")) if (item.get("payrollSubject").asBoolean()) {
            transaction(() -> {
                User u=user(text(item,"email")), hr=user("nhung.dh@demo.local"), ceo=user("ceo@demo.local");
                JsonNode group=money.get("salaryAndAllowanceGroups").get(text(item,"salaryGroup"));
                var service=bean(CompensationAdministrationService.class);
                requirePermission(hr.getEmail(),"user:update",u); service.recordAssignment(u,hr,effective);
                requirePermission(hr.getEmail(),"contract:salary_propose",u);
                var proposal=service.proposeSalary(u.getId(),new CompensationAdministrationService.SalaryProposal(decimal(group,"monthlyBaseSalary"),effective,NOTE),hr);
                requirePermission(ceo.getEmail(),"salary:change_approve",u); service.approveSalary(proposal.getId(),ceo);
                if (allowanceTitles.add(u.getJobTitleId())) {
                    requirePermission(ceo.getEmail(),"allowance:policy_approve",null);
                    service.publishAllowance(new CompensationAdministrationService.AllowancePolicy(u.getJobTitleId(),decimal(group,"monthlyAllowance"),effective,NOTE),ceo);
                }
                requirePermission(hr.getEmail(),"insurance:enrollment_manage",u);
                service.publishEnrollment(new CompensationAdministrationService.InsuranceEnrollment(u.getId(),effective,
                        CompensationAdministrationService.ContractKind.LABOR_CONTRACT,CompensationAdministrationService.Citizenship.VIETNAMESE,false,effective,null,NOTE),hr);
                requirePermission(ceo.getEmail(),"insurance:declaration_approve",u);
                service.declareInsuranceMonth(u.getId(),new CompensationAdministrationService.InsuranceDeclarationRequest(2026,10,effective,NOTE),ceo);
            });
        }
        transaction(() -> {
            JsonNode ot=money.get("overtimePolicy"), advance=money.get("advancePolicy");
            String actor="ceo@demo.local";
            requirePermission(actor,"leave:policy_manage",null);
            bean(OvertimePolicyService.class).create(text(ot,"dayType"),text(ot,"timeBand"),decimal(ot,"multiplier"),
                    LocalDate.parse(text(ot,"effectiveFrom")),LocalDate.parse(text(ot,"effectiveTo")),NOTE,userIds.get(actor));
            requirePermission(actor,"salary-advance:policy_manage",null);
            bean(SalaryAdvancePolicyService.class).create(new SalaryAdvancePolicyRequest(LocalDate.parse(text(advance,"effectiveFrom")),
                    LocalDate.parse(text(advance,"effectiveTo")),advance.get("maxPerRequest").asLong(),advance.get("maxPerMonth").asLong(),NOTE),userIds.get(actor));
        });
    }
    private static BigDecimal decimal(JsonNode n,String key) { return n.get(key).decimalValue(); }
    private void createOperationalInputs() {
        transaction(() -> {
            requirePermission("nhung.dh@demo.local","timesheet:lock_company",null);
            bean(TimesheetService.class).getOrCreatePeriod(1L,10,2026);
            bean(TimesheetService.class).getOrCreatePeriod(1L,11,2026);
        });
        for (JsonNode item:fixture.get("accounts")) if (item.get("payrollSubject").asBoolean()) {
            transaction(() -> as("nhung.dh@demo.local", () -> {
                User u=user(text(item,"email")); requirePermission("nhung.dh@demo.local","schedule:assign",u);
                for (LocalDate d=LocalDate.of(2026,10,1);d.isBefore(LocalDate.of(2026,11,1));d=d.plusDays(1)) {
                    if (bean(WorkingDayService.class).isWorkingDay(d) && !"HOLIDAY".equals(bean(OvertimePolicyService.class).dayType(d))) scheduleAndAttend(u,d,"DEMO_DAY",true);
                }
                List<String> dates=new ArrayList<>(); fixture.get("periods").get("november").get("initialScheduleDates").forEach(n -> dates.add(n.asText()));
                fixture.get("periods").get("november").get("additionalSwapDates").forEach(n -> dates.add(n.asText()));
                for (String date:dates) {
                    String shift=u.getEmail().equals("employee.peer@demo.local")?"DEMO_LATE":"DEMO_DAY";
                    scheduleAndAttend(u,LocalDate.parse(date),shift,List.of("2026-11-02","2026-11-03").contains(date));
                }
                return null;
            }));
        }
    }
    private void scheduleAndAttend(User u,LocalDate date,String shiftCode,boolean completed) {
        Shift shift=bean(ShiftRepository.class).getReferenceById(shiftIds.get(shiftCode));
        bean(DepartmentScheduleService.class).assign(u.getId(),shift.getId(),java.sql.Date.valueOf(date),NOTE,user("nhung.dh@demo.local"));
        if (!completed) return;
        LocalDateTime in=date.atTime(shift.getStartTime()),out=date.atTime(shift.getEndTime());
        Attendance a=Attendance.builder().user(u).shift(shift).branch(u.getBranch()).date(java.sql.Date.valueOf(date))
                .checkInTime(Timestamp.valueOf(in)).checkOutTime(Timestamp.valueOf(out)).note(NOTE).verificationMode("SYNTHETIC_DEMO")
                .build();
        bean(AttendanceService.class).calculateAndSetCheckInStatus(a,u,in,java.sql.Date.valueOf(date));
        bean(AttendanceService.class).calculateAndSetCheckOutStatus(a,u,out,java.sql.Date.valueOf(date));
        a.setTotalHours(bean(AttendanceService.class).calculateActualWorkingMinutes(in,out,shift,u,java.sql.Date.valueOf(date)));
        bean(AttendanceRepository.class).saveAndFlush(a);
    }
    private void submitPendingCases() {
        JsonNode pending=fixture.get("pendingNovemberFixtures");
        for (JsonNode p:pending.get("corrections")) transaction(() -> as(text(p,"applicant"),() -> {
            User u=user(text(p,"applicant")); requirePermission(u.getEmail(),"correction:submit",u);
            Long id=jdbc.queryForObject("SELECT id FROM attendances WHERE user_id=? AND date=?",Long.class,u.getId(),text(p,"targetDate"));
            bean(CorrectionController.class).submitCorrection(new SubmitAttendanceCorrectionRequest(id,text(p,"targetDate")+" 08:01:00",null,NOTE,null));
            return null;
        }));
        for (JsonNode p:pending.get("leaveRequests")) transaction(() -> as(text(p,"applicant"),() -> {
            User u=user(text(p,"applicant")); requirePermission(u.getEmail(),"leave:submit_own",u);
            bean(LeaveController.class).submitLeaveRequest(u.getId(),"LEAVE",text(p,"date"),text(p,"date"),NOTE,null,null,null,null,null);
            return null;
        }));
        for (JsonNode p:pending.get("overtimeRequests")) transaction(() -> as(text(p,"applicant"),() -> {
            User u=user(text(p,"applicant")); requirePermission(u.getEmail(),"leave:submit_own",u);
            bean(LeaveController.class).submitLeaveRequest(u.getId(),"OVERTIME",text(p,"date"),text(p,"date"),NOTE,shiftIds.get(text(p,"assignedShift")),
                    LocalDate.parse(text(p,"date")).atTime(LocalTime.parse(text(p,"startTime"))),
                    LocalDate.parse(text(p,"date")).atTime(LocalTime.parse(text(p,"endTime"))),null,null);
            return null;
        }));
        for (JsonNode p:pending.get("shiftRequests")) transaction(() -> as(text(p,"applicant"),() -> {
            User u=user(text(p,"applicant")); requirePermission(u.getEmail(),"shift:swap_propose",u);
            bean(ShiftChangeRequestController.class).submitShiftRequest(UUID.randomUUID().toString(),new SubmitShiftChangeRequest(u.getId(),text(p,"date"),
                    shiftIds.get(text(p,"requestedShift")),shiftIds.get(text(p,"currentShift")),p.get("targetUser").isNull()?null:userIds.get(text(p,"targetUser")),NOTE));
            return null;
        }));
        for (JsonNode p:pending.get("advanceRequests")) transaction(() -> as(text(p,"applicant"),() -> {
            User u=user(text(p,"applicant")); requirePermission(u.getEmail(),"salary-advance:submit_own",u);
            bean(SalaryAdvanceService.class).createAdvance(u,SalaryAdvanceRequestDTO.builder().userId(u.getId()).month(p.get("month").asInt())
                    .year(p.get("year").asInt()).amount(p.get("amount").asLong()).reason(NOTE).build());
            return null;
        }));
    }
    private void loadIds() {
        for(JsonNode p:fixture.get("accounts")) userIds.put(text(p,"email"),jdbc.queryForObject("SELECT id FROM users WHERE email=?",Long.class,text(p,"email")));
        for(JsonNode p:fixture.get("departments")) departmentIds.put(text(p,"key"),jdbc.queryForObject("SELECT id FROM departments WHERE department_code=?",Long.class,text(p,"key")));
    }
    private void rehearseOctoberWorkflow() {
        Long period=jdbc.queryForObject("SELECT id FROM timesheet_periods WHERE year=2026 AND month=10",Long.class);
        Long november=jdbc.queryForObject("SELECT id FROM timesheet_periods WHERE year=2026 AND month=11",Long.class);
        // The only mutation target is an independently restored rehearsal server. Final delivery stays OPEN.
        for(JsonNode dept:fixture.get("departments")) as(text(dept,"headEmail"),() -> {
            bean(TimesheetService.class).confirmDepartment(1L,period,departmentIds.get(text(dept,"key")),user(text(dept,"headEmail")),NOTE);
            return null;
        });
        as("nhung.dh@demo.local",() -> {
            requirePermission("nhung.dh@demo.local","timesheet:lock_company",null);
            bean(TimesheetService.class).lockCompany(1L,period,user("nhung.dh@demo.local")); return null;
        });
        requirePermission("cb.specialist@demo.local","payroll:calculate",null);
        Long revision=bean(PayrollWorkflowService.class).calculatePayroll(1L,period,"REGULAR",user("cb.specialist@demo.local")).getId();
        assertEquals(12L,jdbc.queryForObject("SELECT COUNT(*) FROM payroll_lines WHERE payroll_revision_id=?",Long.class,revision));
        assertEquals(0L,jdbc.queryForObject("SELECT COUNT(*) FROM payroll_lines WHERE payroll_revision_id=? AND user_id=?",Long.class,revision,userIds.get("admin@congty.com")));
        requirePermission("cb.specialist@demo.local","payroll:verify",null);
        assertTrue(org.springframework.aop.support.AopUtils.isAopProxy(bean(PayrollWorkflowController.class)),"Production method-security proxy required");
        assertEquals("CALCULATED",jdbc.queryForObject("SELECT state FROM payroll_revisions WHERE id=?",String.class,revision));
        String beforeMaker=rowsDigest("SELECT * FROM payroll_revisions");
        String auditBeforeMaker=rowsDigest("SELECT * FROM audit_logs");
        var makerRefusal=assertThrows(com.attendance.exception.AppException.class,() -> as("cb.specialist@demo.local",
                () -> bean(PayrollWorkflowController.class).verifyPayroll(revision)),"Maker tự Checker phải bị từ chối bởi engine");
        assertEquals(ErrorCode.AUTH_FORBIDDEN,makerRefusal.getErrorCode());
        assertTrue(makerRefusal.getMessage().contains("SoD:") && makerRefusal.getMessage().contains("không được tự thẩm tra"));
        assertEquals(beforeMaker,rowsDigest("SELECT * FROM payroll_revisions"));
        assertEquals(auditBeforeMaker,rowsDigest("SELECT * FROM audit_logs"));
        evidence.put("makerSelfVerifyDenial",Map.of("level","production controller proxy and service SoD","state","CALCULATED",
                "errorCode",makerRefusal.getErrorCode().name(),"reason",makerRefusal.getMessage(),"revisionAndAuditUnchanged",true));
        requirePermission("chief.accountant@demo.local","payroll:verify",null);
        bean(PayrollWorkflowService.class).verifyPayroll(1L,revision,user("chief.accountant@demo.local"));
        requirePermission("nhung.dh@demo.local","payroll:hr_confirm",null);
        bean(PayrollWorkflowService.class).confirmByHr(revision,user("nhung.dh@demo.local"));
        assertEquals("HR_CONFIRMED",jdbc.queryForObject("SELECT state FROM payroll_revisions WHERE id=?",String.class,revision));
        assertFalse(bean(RbacService.class).hasPermissionWithScope(userIds.get("chief.accountant@demo.local"),"payroll:approve",null),"Checker không có quyền Executive approve");
        String beforeChecker=rowsDigest("SELECT * FROM payroll_revisions");
        String auditBeforeChecker=rowsDigest("SELECT * FROM audit_logs");
        var checkerRefusal=assertThrows(AccessDeniedException.class,() -> as("chief.accountant@demo.local",
                () -> bean(PayrollWorkflowController.class).approvePayroll(revision)));
        assertEquals("Access Denied",checkerRefusal.getMessage());
        assertEquals(beforeChecker,rowsDigest("SELECT * FROM payroll_revisions"));
        assertEquals(auditBeforeChecker,rowsDigest("SELECT * FROM audit_logs"));
        evidence.put("checkerApproveDenial",Map.of("level","production controller method-security; no HTTP listener", "state","HR_CONFIRMED",
                "exception",checkerRefusal.getClass().getName(),"reason",checkerRefusal.getMessage(),"requiredPermission","payroll:approve",
                "authoritiesFrom","active persisted permission grants","revisionAndAuditUnchanged",true));
        requirePermission("ceo@demo.local","payroll:approve",null);
        bean(PayrollWorkflowService.class).approvePayroll(1L,revision,user("ceo@demo.local"));
        assertEquals("APPROVED",jdbc.queryForObject("SELECT state FROM payroll_revisions WHERE id=?",String.class,revision));
        String novemberBefore=rowsDigest("SELECT * FROM timesheet_periods WHERE id="+november);
        Map<String,String> pendingBefore=new TreeMap<>();
        for(String table:List.of("attendance_corrections","leave_requests","shift_change_requests","salary_advances")) pendingBefore.put(table,rowsDigest("SELECT * FROM "+table));
        String auditBeforeNovember=rowsDigest("SELECT * FROM audit_logs");
        // Report the actual first guard (e.g. department confirmations), without
        // claiming the date-specific guard was reached or altering the clock.
        var novemberRefusal=assertThrows(com.attendance.exception.AppException.class,() -> as("nhung.dh@demo.local",() -> bean(TimesheetService.class)
                .lockCompany(1L,november,user("nhung.dh@demo.local"))));
        assertEquals(ErrorCode.VALIDATION_FAILED,novemberRefusal.getErrorCode());
        assertTrue(novemberRefusal.getMessage().startsWith("Còn đơn chờ xử lý trong kỳ:"));
        assertEquals("OPEN",jdbc.queryForObject("SELECT status FROM timesheet_periods WHERE id=?",String.class,november));
        assertEquals(novemberBefore,rowsDigest("SELECT * FROM timesheet_periods WHERE id="+november));
        for(String table:pendingBefore.keySet()) assertEquals(pendingBefore.get(table),rowsDigest("SELECT * FROM "+table));
        assertEquals(auditBeforeNovember,rowsDigest("SELECT * FROM audit_logs"));
        evidence.put("novemberLockDenial",Map.of("errorCode",novemberRefusal.getErrorCode().name(),"reason",novemberRefusal.getMessage(),
                "state","OPEN","periodPendingAndAuditUnchanged",true,"dateGuardReached","not claimed; actual first error recorded"));
        evidence.put("financialTotals",jdbc.queryForMap("SELECT COUNT(*) employees,SUM(base_salary) baseSalary,SUM(allowance) allowance,SUM(employee_insurance) employeeInsurance,SUM(employer_insurance) employerInsurance,SUM(net_salary) netSalary FROM payroll_lines WHERE payroll_revision_id=?",revision));
        evidence.put("payrollEmployeeSet",jdbc.queryForList("SELECT u.email FROM payroll_lines p JOIN users u ON u.id=p.user_id WHERE p.payroll_revision_id=? ORDER BY u.email",String.class,revision));
        evidence.put("workflow",Map.of("headsConfirmed",7,"payrollSubjects",12,"state","APPROVED","makerSelfCheckDenied",true,
                "checkerExecutiveApproveDenied",true,"novemberRemainedOpen",true,"bankWrites",0));
    }
    private void verifyDataset() {
        assertEquals(13L,count("users")); assertEquals(2L,count("branches")); assertEquals(7L,count("departments"));
        assertEquals(7L,count("job_titles")); assertEquals(2L,count("shifts")); assertEquals(16L,count("user_roles"));
        assertEquals(12L,count("employment_profiles")); assertEquals(12L,count("contract_salary_versions"));
        assertEquals(12L,count("employment_assignment_versions")); assertEquals(12L,count("employee_insurance_enrollments"));
        assertEquals(12L,count("insurance_monthly_declarations")); assertEquals(0L,count("bank_configs"));
        assertEquals(0L,jdbc.queryForObject("SELECT COUNT(*) FROM users WHERE face_encoding IS NOT NULL OR reset_token IS NOT NULL",Long.class));
        assertEquals(0L,jdbc.queryForObject("SELECT COUNT(*) FROM employment_profiles WHERE user_id=?",Long.class,userIds.get("admin@congty.com")));
        assertEquals(0L,jdbc.queryForObject("SELECT COUNT(*) FROM attendances WHERE user_id=?",Long.class,userIds.get("admin@congty.com")));
        assertEquals(0L,jdbc.queryForObject("SELECT COUNT(*) FROM attendances WHERE actual_latitude IS NOT NULL OR actual_ip IS NOT NULL OR snapshot_path IS NOT NULL OR note NOT LIKE 'SYNTHETIC_DEMO:%' OR verification_mode<>'SYNTHETIC_DEMO'",Long.class));
        assertEquals(2L,jdbc.queryForObject("SELECT COUNT(*) FROM timesheet_periods WHERE status='OPEN'",Long.class));
        assertEquals(3L,jdbc.queryForObject("SELECT COUNT(*) FROM attendance_corrections WHERE status='PENDING'",Long.class));
        assertEquals(4L,jdbc.queryForObject("SELECT COUNT(*) FROM leave_requests WHERE status='PENDING'",Long.class));
        assertEquals(3L,jdbc.queryForObject("SELECT COUNT(*) FROM shift_change_requests WHERE status='PENDING'",Long.class));
        assertEquals(1L,jdbc.queryForObject("SELECT COUNT(*) FROM salary_advances WHERE status='PENDING'",Long.class));
        assertEquals(7L,jdbc.queryForObject("SELECT COUNT(*) FROM departments WHERE manager_id IS NOT NULL",Long.class));
        for(JsonNode p:fixture.get("accounts")) {
            Set<String> expected=new HashSet<>(Set.of(text(p,"primaryRole"))); p.get("additionalRoles").forEach(n -> expected.add(n.asText()));
            assertEquals(expected,bean(RbacService.class).getRoleCodesForUser(user(text(p,"email"))));
            assertFalse(bean(RbacService.class).getPermissionsForUser(user(text(p,"email"))).isEmpty());
        }
        requirePermission("manager.hn@demo.local","timesheet:confirm_dept",user("employee.hn@demo.local"));
        for(String other:List.of("employee.child@demo.local","employee.hcm@demo.local")) assertFalse(bean(RbacService.class)
                .hasPermissionWithScope(userIds.get("manager.hn@demo.local"),"timesheet:confirm_dept",resource(user(other))));
        assertFalse(bean(RbacService.class).getRoleCodesForUser(user("chief.accountant@demo.local")).contains("ROLE_EXECUTIVE"));
        assertNotEquals(userIds.get("cb.specialist@demo.local"),userIds.get("chief.accountant@demo.local"));
        assertEquals(0L,count("payroll_revisions")); assertEquals(0L,count("bank_disbursement_orders"));
        assertInventory();
    }
    private void writeEvidence(String status) throws Exception {
        evidence.put("status",status); evidence.put("recordedAt",Instant.now().toString());
        evidence.put("limitation","Staged commits; fresh full-dump recovery required after failure. No workflow/UI/login acceptance implied.");
        Path output=Path.of(env("RESET_DEMO_EVIDENCE")).toAbsolutePath().normalize();
        assertTrue(output.toString().contains(".local-backups"),"Evidence phải là private artifact");
        Files.writeString(output,JSON.writerWithDefaultPrettyPrinter().writeValueAsString(evidence)+"\n",StandardCharsets.UTF_8);
    }
}
