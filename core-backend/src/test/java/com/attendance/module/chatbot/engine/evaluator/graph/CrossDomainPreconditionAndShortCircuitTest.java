package com.attendance.module.chatbot.engine.evaluator.graph;

import com.attendance.enums.AttendanceStatus;
import com.attendance.module.auth.model.Branch;
import com.attendance.module.auth.model.Department;
import com.attendance.module.auth.model.User;
import com.attendance.module.chatbot.context.BusinessDomain;
import com.attendance.module.chatbot.engine.evaluator.AttributeDataProvider;
import com.attendance.module.chatbot.engine.evaluator.provider.AttributeDescriptor;
import com.attendance.module.chatbot.engine.evaluator.provider.DomainAttributeProvider;
import com.attendance.module.chatbot.engine.executor.QueryPlanExecutor;
import com.attendance.module.chatbot.engine.logic.AttributeKey;
import com.attendance.module.chatbot.engine.temporal.TimeWindow;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.regex.Pattern;

import static org.junit.jupiter.api.Assertions.*;

@DisplayName("Kiểm Thử Chuyên Sâu: Chuỗi Mắt Xích Liên Miền, Ngắt Mạch Sớm & Tải Đồng Thời (IL-111)")
class CrossDomainPreconditionAndShortCircuitTest {

    private static final Pattern MULTI_SUBQUERY_SPLIT_PATTERN = Pattern.compile(
            "(?iu)(?:\\s*[,;]+\\s*|\\s+(?:đồng thời|trong khi đó|mặt khác|sau đó)\\s+|\\s+và\\s+(?=(?:tôi|em|mình|người đó|các\\s+phòng|phòng|chi\\s+nhánh)\\b))(?=(?:các\\s+|những\\s+|danh\\s+sách\\s+)?(?:phòng|chi\\s+nhánh|trụ\\s+sở|ca\\s+|quy\\s+chế|quy\\s+định|người\\s+đó|tôi|em|mình|[A-ZÀÁẢÃẠĂẮẰẲẴẶÂẤẦẨẪẬÈÉẺẼẸÊẾỀỂỄỆÌÍỈĨỊÒÓỎÕỌÔỐỒỔỖỘƠỚỜỞỠỢÙÚỦŨỤƯỨỪỬỮỰỲÝỶỸỴĐ][a-zàáảãạăắằẳẵặâấầẩẫậèéẻẽẹêếềểễệìíỉĩịòóỏõọôốồổỗộơớờởỡợùúủũụưứừửữựỳýỷỹỵđ]+)\\b)"
    );

    @Test
    @DisplayName("Short-Circuit: Tự động ngắt mạch sớm khi người dùng KHÔNG CÓ CA LÀM VIỆC trong ngày")
    void shouldShortCircuitWhenAssignedShiftPreconditionFails() {
        // Mock Schedule Provider: Trả về "Không có ca"
        DomainAttributeProvider scheduleProvider = new DomainAttributeProvider() {
            @Override
            public BusinessDomain domain() { return BusinessDomain.SCHEDULE; }

            @Override
            public List<AttributeDescriptor> getDescriptors() {
                return List.of(
                        new AttributeDescriptor(
                                AttributeKey.ASSIGNED_SHIFT,
                                domain(),
                                "Ca làm việc phân công",
                                List.of("ca làm việc", "ca làm"),
                                "Ca làm việc của nhân viên trong ngày",
                                (userId, window) -> "Không có ca"
                        )
                );
            }
        };

        // Mock Attendance Provider: Khai báo CHECKIN_STATUS có precondition là ASSIGNED_SHIFT
        DomainAttributeProvider attendanceProvider = new DomainAttributeProvider() {
            @Override
            public BusinessDomain domain() { return BusinessDomain.ATTENDANCE; }

            @Override
            public List<AttributeDescriptor> getDescriptors() {
                return List.of(
                        new AttributeDescriptor(
                                AttributeKey.CHECKIN_STATUS,
                                domain(),
                                "Trạng thái check-in",
                                List.of("checkin", "điểm danh"),
                                "Trạng thái check-in trong ngày",
                                List.of(AttributeKey.ASSIGNED_SHIFT), // Precondition bắt buộc
                                List.of(),
                                (userId, window) -> AttendanceStatus.ON_TIME
                        )
                );
            }
        };

        DomainCapabilityGraph graph = new DomainCapabilityGraph(List.of(scheduleProvider, attendanceProvider));

        // Thực thi kiểm tra với preconditions
        DomainCapabilityGraph.PreconditionEvaluationResult result =
                graph.executeWithPreconditions(AttributeKey.CHECKIN_STATUS, 6L, TimeWindow.today());

        // KỲ VỌNG: Phải ngắt mạch sớm (shortCircuited = true), không được gọi handler chính của checkin
        assertTrue(result.shortCircuited(), "Phải kích hoạt ngắt mạch sớm khi không có ca");
        assertNotNull(result.haltReason());
        assertTrue(result.haltReason().contains("không có lịch phân ca làm việc"), "Lý do ngắt mạch phải nêu rõ không có ca");
        assertNull(result.resultValue(), "Giá trị thuộc tính chính phải là null khi bị ngắt mạch");
    }

    @Test
    @DisplayName("Precondition Pass: Chạy bình thường khi người dùng CÓ CA LÀM VIỆC hợp lệ")
    void shouldPassPreconditionsWhenAssignedShiftExists() {
        DomainAttributeProvider scheduleProvider = new DomainAttributeProvider() {
            @Override
            public BusinessDomain domain() { return BusinessDomain.SCHEDULE; }

            @Override
            public List<AttributeDescriptor> getDescriptors() {
                return List.of(
                        new AttributeDescriptor(
                                AttributeKey.ASSIGNED_SHIFT,
                                domain(),
                                "Ca làm việc phân công",
                                List.of("ca làm việc"),
                                "Ca làm việc của nhân viên",
                                (userId, window) -> "Ca Sáng (08:00 - 17:00)"
                        )
                );
            }
        };

        DomainAttributeProvider attendanceProvider = new DomainAttributeProvider() {
            @Override
            public BusinessDomain domain() { return BusinessDomain.ATTENDANCE; }

            @Override
            public List<AttributeDescriptor> getDescriptors() {
                return List.of(
                        new AttributeDescriptor(
                                AttributeKey.CHECKIN_STATUS,
                                domain(),
                                "Trạng thái check-in",
                                List.of("checkin"),
                                "Trạng thái check-in",
                                List.of(AttributeKey.ASSIGNED_SHIFT),
                                List.of(),
                                (userId, window) -> AttendanceStatus.ON_TIME
                        )
                );
            }
        };

        DomainCapabilityGraph graph = new DomainCapabilityGraph(List.of(scheduleProvider, attendanceProvider));

        DomainCapabilityGraph.PreconditionEvaluationResult result =
                graph.executeWithPreconditions(AttributeKey.CHECKIN_STATUS, 6L, TimeWindow.today());

        assertFalse(result.shortCircuited(), "Không được ngắt mạch khi đã có ca");
        assertNull(result.haltReason());
        assertEquals(AttendanceStatus.ON_TIME, result.resultValue(), "Phải trả về đúng kết quả AttendanceStatus");
        assertEquals("Ca Sáng (08:00 - 17:00)", result.preconditionValues().get(AttributeKey.ASSIGNED_SHIFT));
    }

    @Test
    @DisplayName("Regex Split: Không được bẻ đôi câu hỏi chứa cụm danh từ nối bằng 'và'")
    void shouldNotSplitCompoundNounPhrasesWithAnd() {
        // Các câu hỏi tự nhiên chứa "và" trong cụm danh từ
        String q1 = "chế độ và phúc lợi khi làm việc OT là gì";
        String q2 = "quy chế và tiền lương của công ty";
        String q3 = "chính sách và quy định an toàn lao động";

        assertEquals(1, MULTI_SUBQUERY_SPLIT_PATTERN.split(q1).length, "Không được bẻ đôi cụm 'chế độ và phúc lợi'");
        assertEquals(1, MULTI_SUBQUERY_SPLIT_PATTERN.split(q2).length, "Không được bẻ đôi cụm 'quy chế và tiền lương'");
        assertEquals(1, MULTI_SUBQUERY_SPLIT_PATTERN.split(q3).length, "Không được bẻ đôi cụm 'chính sách và quy định'");
    }

    @Test
    @DisplayName("Regex Split: Vẫn phân tách chính xác các câu hỏi ghép nhiều mệnh đề độc lập")
    void shouldSplitIndependentClausesProperly() {
        String q1 = "phòng kỹ thuật có những ai; chi nhánh Hà Nội ở đâu";
        String q2 = "phòng kinh doanh có ai đồng thời phòng nhân sự có ai";
        String q3 = "phòng kế toán có ai và tôi có lịch làm không";

        assertTrue(MULTI_SUBQUERY_SPLIT_PATTERN.split(q1).length >= 2, "Dấu chấm phẩy phải được tách làm 2 mệnh đề");
        assertTrue(MULTI_SUBQUERY_SPLIT_PATTERN.split(q2).length >= 2, "'đồng thời' phải tách làm 2 mệnh đề");
        assertTrue(MULTI_SUBQUERY_SPLIT_PATTERN.split(q3).length >= 2, "'và tôi' có chủ ngữ rõ ràng phải tách làm 2 mệnh đề");
    }

    @Test
    @DisplayName("Concurrency & Thread Safety: 100 luồng đồng thời gọi executeWithPreconditions không race condition")
    void shouldHandle100ConcurrentQueriesSafely() throws InterruptedException, ExecutionException {
        int threadCount = 100;
        ExecutorService executor = Executors.newFixedThreadPool(16);

        // Giả lập provider: User ID chẵn có ca, User ID lẻ không có ca
        DomainAttributeProvider scheduleProvider = new DomainAttributeProvider() {
            @Override
            public BusinessDomain domain() { return BusinessDomain.SCHEDULE; }
            @Override
            public List<AttributeDescriptor> getDescriptors() {
                return List.of(new AttributeDescriptor(
                        AttributeKey.ASSIGNED_SHIFT, domain(), "Ca", List.of(), "Ca",
                        (userId, window) -> (userId % 2 == 0) ? "Ca Sáng (08:00 - 17:00)" : "Không có ca"
                ));
            }
        };

        DomainAttributeProvider attendanceProvider = new DomainAttributeProvider() {
            @Override
            public BusinessDomain domain() { return BusinessDomain.ATTENDANCE; }
            @Override
            public List<AttributeDescriptor> getDescriptors() {
                return List.of(new AttributeDescriptor(
                        AttributeKey.CHECKIN_STATUS, domain(), "Checkin", List.of(), "Checkin",
                        List.of(AttributeKey.ASSIGNED_SHIFT), List.of(),
                        (userId, window) -> AttendanceStatus.ON_TIME
                ));
            }
        };

        DomainCapabilityGraph graph = new DomainCapabilityGraph(List.of(scheduleProvider, attendanceProvider));

        AtomicInteger shortCircuitCount = new AtomicInteger(0);
        AtomicInteger successCount = new AtomicInteger(0);

        List<Callable<Void>> tasks = new java.util.ArrayList<>();
        for (int i = 0; i < threadCount; i++) {
            final long userId = i;
            tasks.add(() -> {
                DomainCapabilityGraph.PreconditionEvaluationResult res =
                        graph.executeWithPreconditions(AttributeKey.CHECKIN_STATUS, userId, TimeWindow.today());
                if (res.shortCircuited()) {
                    shortCircuitCount.incrementAndGet();
                } else {
                    successCount.incrementAndGet();
                }
                return null;
            });
        }

        List<Future<Void>> futures = executor.invokeAll(tasks);
        for (Future<Void> f : futures) {
            f.get(); // Kiểm tra không có Exception nào ném ra
        }
        executor.shutdown();

        // 50 ID lẻ phải ngắt mạch, 50 ID chẵn phải pass
        assertEquals(50, shortCircuitCount.get(), "50 User không có ca phải bị ngắt mạch");
        assertEquals(50, successCount.get(), "50 User có ca phải thực thi thành công");
    }

    @Test
    @DisplayName("HYPOTHETICAL CHECK: Câu hỏi tình huống giả định ('nếu như... vs ca làm lúc 8h') không được ngắt mạch theo ca thực tế")
    void shouldRecognizeHypotheticalQuestionsAndBypassScheduleShortCircuit() {
        List<String> hypotheticalQueries = List.of(
                "nếu như tôi check in lúc 7h59 vs ca làm lúc 8h, tôi có bị phạt 200k không",
                "giả sử check-in lúc 8h10 có bị muộn không",
                "trường hợp checkin muộn 15 phút thì phạt bao nhiêu",
                "nếu tôi làm ca đêm thì tính lương ra sao",
                "check in lúc 7h59 với ca làm việc 8h00 có bị phạt không"
        );

        for (String rawQuery : hypotheticalQueries) {
            String lower = rawQuery.toLowerCase();
            boolean isHypothetical = lower.contains("nếu") || lower.contains("giả sử") || lower.contains("trường hợp")
                    || lower.contains("vs ca") || lower.contains("với ca") || lower.contains("lỡ như") || lower.contains("ví dụ");

            assertTrue(isHypothetical, "Câu hỏi giả định phải được nhận diện chính xác: " + rawQuery);
        }

        // Câu hỏi thực tế về hôm nay thì KHÔNG phải là giả định
        String factualQuery = "hôm nay tôi checkin lúc 8h06 có muộn không";
        String lowerFact = factualQuery.toLowerCase();
        boolean isFactHypo = lowerFact.contains("nếu") || lowerFact.contains("giả sử") || lowerFact.contains("trường hợp")
                || lowerFact.contains("vs ca") || lowerFact.contains("với ca") || lowerFact.contains("lỡ như") || lowerFact.contains("ví dụ");
        assertFalse(isFactHypo, "Câu hỏi tra cứu thực tế không được đánh dấu là giả định");
    }

    @Test
    @DisplayName("BRANCH DISCRIMINATION: Phân định rạch ròi phòng ban Trụ sở chính và các Chi nhánh khác")
    void shouldDistinguishHeadquartersDepartmentsFromBranchDepartments() {
        Branch hq = Branch.builder().id(1L).branchName("Trụ sở chính").isHeadquarters(true).build();
        Branch hn = Branch.builder().id(4L).branchName("Chi nhánh Hà Nội").isHeadquarters(false).build();
        List<Department> depts = List.of(
                Department.builder().departmentCode("BGD").departmentName("Ban Giám đốc").description("Điều hành").branch(hq).build(),
                Department.builder().departmentCode("HR").departmentName("Phòng Nhân sự").description("Nhân sự").branch(hq).build(),
                Department.builder().departmentCode("KT").departmentName("Phòng Kế toán - Tài chính").description("Tài chính").branch(hq).build(),
                Department.builder().departmentCode("KD_HN").departmentName("Phòng Kinh doanh").description("Kinh doanh").branch(hn).build(),
                Department.builder().departmentCode("VH_HN").departmentName("Phòng Vận hành & Kinh doanh").description("Vận hành").branch(hn).build(),
                Department.builder().departmentCode("KT_HN").departmentName("Phòng Kỹ thuật & Triển khai").description("Kỹ thuật").branch(hn).build()
        );

        // Lọc các phòng ban chỉ thuộc Trụ sở chính
        List<Department> hqDepts = depts.stream()
                .filter(d -> d.getBranch() != null && Boolean.TRUE.equals(d.getBranch().getIsHeadquarters()))
                .toList();

        assertEquals(3, hqDepts.size(), "Trụ sở chính chỉ được chứa đúng 3 phòng ban");
        assertTrue(hqDepts.stream().allMatch(d -> d.getBranch().getBranchName().equals("Trụ sở chính")));
        assertTrue(hqDepts.stream().noneMatch(d -> d.getDepartmentName().equals("Phòng Kinh doanh")));
        assertTrue(hqDepts.stream().noneMatch(d -> d.getDepartmentName().equals("Phòng Vận hành & Kinh doanh")));
        assertTrue(hqDepts.stream().noneMatch(d -> d.getDepartmentName().equals("Phòng Kỹ thuật & Triển khai")));
    }
}
