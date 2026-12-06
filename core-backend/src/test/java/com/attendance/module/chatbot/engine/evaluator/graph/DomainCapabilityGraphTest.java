package com.attendance.module.chatbot.engine.evaluator.graph;

import com.attendance.module.chatbot.context.BusinessDomain;
import com.attendance.module.chatbot.engine.evaluator.provider.*;
import com.attendance.module.chatbot.engine.logic.AttributeKey;
import com.attendance.module.chatbot.engine.temporal.TimeWindow;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;

class DomainCapabilityGraphTest {

    @Test
    @DisplayName("Graph: Khởi tạo đồ thị thành công từ danh sách các Provider và lập chỉ mục Node gốc và Node vệ tinh")
    void shouldInitializeCapabilityGraphFromProviders() {
        // Giả lập 2 Provider với Descriptor Functional Handlers
        DomainAttributeProvider attendanceProvider = new DomainAttributeProvider() {
            @Override
            public BusinessDomain domain() {
                return BusinessDomain.ATTENDANCE;
            }

            @Override
            public List<AttributeDescriptor> getDescriptors() {
                return List.of(
                        new AttributeDescriptor(
                                AttributeKey.CHECKIN_TIME,
                                domain(),
                                "Giờ check-in",
                                List.of("giờ checkin", "giờ vào ca", "thời gian checkin"),
                                "Thời điểm check-in thực tế",
                                (userId, window) -> "08:15:00"
                        )
                );
            }
        };

        DomainAttributeProvider payrollProvider = new DomainAttributeProvider() {
            @Override
            public BusinessDomain domain() {
                return BusinessDomain.PAYROLL;
            }

            @Override
            public List<AttributeDescriptor> getDescriptors() {
                return List.of(
                        new AttributeDescriptor(
                                AttributeKey.BASE_SALARY,
                                domain(),
                                "Lương cơ bản",
                                List.of("lương cơ bản", "mức lương", "lương cứng"),
                                "Lương cơ bản theo hợp đồng",
                                (userId, window) -> 20_000_000.0
                        )
                );
            }
        };

        DomainCapabilityGraph graph = new DomainCapabilityGraph(List.of(attendanceProvider, payrollProvider));

        // Kiểm tra Root Nodes (Domains)
        assertEquals(2, graph.getDomainNodes().size());

        // Kiểm tra Satellite Nodes
        assertEquals(2, graph.getAllCapabilities().size());

        Optional<SatelliteCapabilityNode> checkinNode = graph.findNode(AttributeKey.CHECKIN_TIME);
        assertTrue(checkinNode.isPresent());
        assertEquals("checkin_time", checkinNode.get().getKey());
        assertEquals(BusinessDomain.ATTENDANCE, checkinNode.get().getDomain());

        Optional<SatelliteCapabilityNode> salaryNode = graph.findNode("base_salary");
        assertTrue(salaryNode.isPresent());
        assertEquals(AttributeKey.BASE_SALARY, salaryNode.get().getAttributeKey());
        assertEquals(BusinessDomain.PAYROLL, salaryNode.get().getDomain());
    }

    @Test
    @DisplayName("Graph Traversal: Tra cứu theo Alias tiếng Việt có dấu và không dấu")
    void shouldFindCapabilityNodeByAliases() {
        DomainAttributeProvider payrollProvider = new DomainAttributeProvider() {
            @Override
            public BusinessDomain domain() {
                return BusinessDomain.PAYROLL;
            }

            @Override
            public List<AttributeDescriptor> getDescriptors() {
                return List.of(
                        new AttributeDescriptor(
                                AttributeKey.BASE_SALARY,
                                domain(),
                                "Lương cơ bản",
                                List.of("lương cơ bản", "mức lương", "lương cứng"),
                                "Lương cơ bản",
                                (userId, window) -> 25_000_000.0
                        )
                );
            }
        };

        DomainCapabilityGraph graph = new DomainCapabilityGraph(List.of(payrollProvider));

        // Tra cứu bằng alias có dấu
        Optional<SatelliteCapabilityNode> byAccent = graph.findByExactAlias("lương cứng");
        assertTrue(byAccent.isPresent());
        assertEquals(AttributeKey.BASE_SALARY, byAccent.get().getAttributeKey());

        // Tra cứu bằng alias không dấu hoặc chữ hoa thường
        Optional<SatelliteCapabilityNode> byNoAccent = graph.findByExactAlias("LUONG CO BAN");
        assertTrue(byNoAccent.isPresent());
        assertEquals(AttributeKey.BASE_SALARY, byNoAccent.get().getAttributeKey());
    }

    @Test
    @DisplayName("Graph Execution: Kích hoạt trực tiếp Method Reference của Satellite Node mà không cần switch-case")
    void shouldExecuteMethodReferenceDirectly() {
        DomainAttributeProvider attendanceProvider = new DomainAttributeProvider() {
            @Override
            public BusinessDomain domain() {
                return BusinessDomain.ATTENDANCE;
            }

            @Override
            public List<AttributeDescriptor> getDescriptors() {
                return List.of(
                        new AttributeDescriptor(
                                AttributeKey.CHECKIN_TIME,
                                domain(),
                                "Giờ check-in",
                                List.of("checkin"),
                                "Thời điểm check-in",
                                (userId, window) -> "User " + userId + " checked in at 08:30"
                        )
                );
            }
        };

        DomainCapabilityGraph graph = new DomainCapabilityGraph(List.of(attendanceProvider));

        // 1. Thực thi theo AttributeKey
        Object resultByKey = graph.execute(AttributeKey.CHECKIN_TIME, 99L, TimeWindow.today());
        assertEquals("User 99 checked in at 08:30", resultByKey);

        // 2. Thực thi theo chuỗi String Key
        Object resultByString = graph.execute("checkin_time", 101L, TimeWindow.today());
        assertEquals("User 101 checked in at 08:30", resultByString);
    }

    @Test
    @DisplayName("Dynamic Plug & Play: Đăng ký một Domain Provider mới hoàn toàn với dynamic key và kiểm tra khả năng tự định tuyến")
    void shouldSupportDynamicNewDomainProviderWithoutModifyingCore() {
        // Giả sử có một module KPI mới xuất hiện trong hệ thống
        DomainAttributeProvider kpiProvider = new DomainAttributeProvider() {
            @Override
            public BusinessDomain domain() {
                return BusinessDomain.AUTH; // Hoặc một domain nghiệp vụ bất kỳ
            }

            @Override
            public List<AttributeDescriptor> getDescriptors() {
                return List.of(
                        new AttributeDescriptor(
                                "kpi_score", // Dynamic string key không có trong enum AttributeKey
                                domain(),
                                "Điểm đánh giá KPI",
                                List.of("điểm kpi", "kpi tháng", "kết quả đánh giá"),
                                "Điểm KPI đánh giá định kỳ hàng tháng của nhân viên",
                                (userId, window) -> 9.5
                        )
                );
            }
        };

        DomainCapabilityGraph graph = new DomainCapabilityGraph(List.of(kpiProvider));

        // Tra cứu node động
        Optional<SatelliteCapabilityNode> kpiNode = graph.findNode("kpi_score");
        assertTrue(kpiNode.isPresent());
        assertEquals("Điểm đánh giá KPI", kpiNode.get().getDisplayName());

        // Tra cứu qua alias
        Optional<SatelliteCapabilityNode> aliasMatch = graph.findByExactAlias("điểm kpi");
        assertTrue(aliasMatch.isPresent());
        assertEquals("kpi_score", aliasMatch.get().getKey());

        // Kích hoạt thực thi
        Object score = graph.execute("kpi_score", 42L, TimeWindow.today());
        assertEquals(9.5, score);
    }

    @Test
    @DisplayName("Graph Links: Tự động phát hiện và kích hoạt Preconditions & Companions qua các Provider khác nhau")
    void shouldResolvePreconditionsAndCompanionsAcrossGraph() {
        DomainAttributeProvider shiftProvider = new DomainAttributeProvider() {
            @Override
            public BusinessDomain domain() {
                return BusinessDomain.SCHEDULE;
            }

            @Override
            public List<AttributeDescriptor> getDescriptors() {
                return List.of(
                        new AttributeDescriptor(
                                AttributeKey.ASSIGNED_SHIFT,
                                domain(),
                                "Ca làm việc",
                                List.of("ca làm"),
                                "Ca làm việc",
                                (userId, window) -> "Ca sáng"
                        )
                );
            }
        };

        DomainAttributeProvider attendanceProvider = new DomainAttributeProvider() {
            @Override
            public BusinessDomain domain() {
                return BusinessDomain.ATTENDANCE;
            }

            @Override
            public List<AttributeDescriptor> getDescriptors() {
                return List.of(
                        new AttributeDescriptor(
                                AttributeKey.CHECKIN_STATUS,
                                domain(),
                                "Trạng thái check-in",
                                List.of("checkin"),
                                "Trạng thái check-in",
                                List.of(AttributeKey.ASSIGNED_SHIFT), // Precondition sang Schedule
                                List.of(AttributeKey.LATE_COUNT),    // Companion
                                (userId, window) -> "ON_TIME"
                        ),
                        new AttributeDescriptor(
                                AttributeKey.LATE_COUNT,
                                domain(),
                                "Số lần đi muộn",
                                List.of("muộn"),
                                "Số lần muộn",
                                (userId, window) -> 1
                        )
                );
            }
        };

        DomainCapabilityGraph graph = new DomainCapabilityGraph(List.of(shiftProvider, attendanceProvider));

        // 1. Kiểm tra Preconditions
        var preconditions = graph.resolvePreconditions(AttributeKey.CHECKIN_STATUS, 10L, TimeWindow.today());
        assertEquals(1, preconditions.size());
        assertEquals("Ca sáng", preconditions.get(AttributeKey.ASSIGNED_SHIFT));

        // 2. Kiểm tra Companions
        var companions = graph.resolveCompanions(AttributeKey.CHECKIN_STATUS, 10L, TimeWindow.today());
        assertEquals(1, companions.size());
        assertEquals(1, companions.get(AttributeKey.LATE_COUNT));
    }
}
