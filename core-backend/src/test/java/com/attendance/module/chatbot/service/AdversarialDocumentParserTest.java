package com.attendance.module.chatbot.service;

import com.attendance.module.system.dto.PolicyDTO;
import com.attendance.module.system.model.Policy;
import com.attendance.module.system.model.PolicyVisibility;
import com.attendance.module.system.repository.PolicyRepository;
import com.attendance.module.system.service.AuditLogService;
import com.attendance.module.system.service.FileStorageService;
import com.attendance.module.system.service.PolicyService;
import com.attendance.module.system.service.SystemMetadataService;
import com.attendance.module.auth.model.User;
import com.attendance.module.auth.repository.DepartmentRepository;
import com.attendance.module.auth.repository.PermissionRepository;
import com.attendance.module.auth.service.AuthenticatedUserService;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class AdversarialDocumentParserTest {

    private final DocumentParserService parser = new DocumentParserService();
    private final PolicyChunkingService chunker = new PolicyChunkingService();

    @Test
    @DisplayName("Kịch bản 1: Văn bản có nhiều số gây nhiễu (500 nhân sự, 3 chi nhánh, 10 năm, 50 chỗ ngồi)")
    void shouldNotConfuseDistractorNumbersWithOperationalParameters() {
        String distractorText = """
            THÔNG BÁO VẬN HÀNH DOANH NGHIỆP NĂM THỨ 10
            Công ty hiện có quy mô 500 nhân sự làm việc tại 3 chi nhánh trên toàn quốc.
            Mỗi phòng họp có sức chứa 50 người và thời gian họp tối đa 45 phút.
            Về giờ giấc: Thời gian làm việc tiêu chuẩn quy định là 8 giờ mỗi ngày.
            Thời gian linh hoạt đầu giờ cho phép nhân viên vào ca tối đa 15 phút.
            Sau 15 phút trên, áp dụng mức khấu trừ chế tài 150.000 VNĐ cho mỗi lần vi phạm.
            Làm thêm ngoài giờ ngày thường hưởng hệ số 1.5.
        """;

        var params = parser.extractParameters(distractorText);

        assertEquals("CHẤM CÔNG", params.detectedCategory());
        // Không được nhầm 45 phút (họp) hay 500 (nhân sự) thành thời gian linh hoạt
        assertEquals(15, params.suggestedGracePeriodMinutes(), "Phải trích xuất đúng 15 phút linh hoạt, không nhầm 45 phút họp");
        // Không được nhầm 500 hay 50 thành tiền phạt
        assertEquals(150000L, params.suggestedPenaltyAmount(), "Phải trích xuất đúng 150.000 VNĐ phạt");
        // Không được nhầm 10 (năm) hay 3 (chi nhánh) thành giờ làm việc
        assertEquals(8.0, params.suggestedStandardWorkHours(), "Phải trích xuất đúng 8 giờ làm việc");
        assertEquals(1.5, params.suggestedOtRateNormal(), "Phải trích xuất đúng hệ số 1.5");
    }

    @Test
    @DisplayName("Kịch bản 2: Văn bản siêu ngắn và dùng văn phong tin nhắn tự nhiên (15p phạt 100k)")
    void shouldHandleVeryShortInformalNaturalLanguage() {
        String informalText = "thông báo khẩn: vào ca trễ quá 15p thì bị phạt 100k nha anh em.";
        var params = parser.extractParameters(informalText);

        assertEquals(15, params.suggestedGracePeriodMinutes());
        assertEquals(100000L, params.suggestedPenaltyAmount());
        assertNull(params.suggestedStandardWorkHours(), "Văn bản không có giờ làm việc thì phải là null");
        assertNull(params.suggestedOtRateNormal(), "Văn bản không có OT thì phải là null");
    }

    @Test
    @DisplayName("Kịch bản 3: Văn bản thưa thớt (Sparse) chỉ điều chỉnh 1 tham số duy nhất")
    void shouldHandleSparseDocumentWithOnlySingleParameter() {
        String singleParamText = """
            QUYẾT ĐỊNH ĐIỀU CHỈNH CHẾ ĐỘ LÀM THÊM GIỜ
            Kể từ tháng 11/2026, toàn bộ nhân sự tăng ca vào ngày thường sẽ được hưởng hệ số 1.8 lần lương.
        """;

        var params = parser.extractParameters(singleParamText);

        assertEquals(1.8, params.suggestedOtRateNormal());
        assertNull(params.suggestedGracePeriodMinutes(), "Không đề cập thời gian linh hoạt -> null");
        assertNull(params.suggestedPenaltyAmount(), "Không đề cập tiền phạt -> null");
        assertNull(params.suggestedStandardWorkHours(), "Không đề cập giờ chuẩn -> null");
    }

    @Test
    @DisplayName("Kịch bản 4: Phân đoạn văn bản cấu trúc La Mã và chữ cái phân cấp (Chương, Phần, 1., 1.1)")
    void shouldChunkComplexHierarchicalRomanAndAlphabeticalDocument() {
        String complexDoc = """
            # NỘI QUY LAO ĐỘNG TỔNG THỂ
            Chương I. Quy định chung về thời gian
            Thời gian làm việc từ thứ Hai đến thứ Sáu.
            Chương II. Kỷ luật và tác phong
            Nhân viên phải tuân thủ đồng phục công sở.
            Mục 1.1. Thời gian linh hoạt đầu ca
            Nhân viên được linh hoạt tối đa 15 phút.
            Phần III. Khen thưởng và xử lý vi phạm
            Các trường hợp vi phạm sẽ bị xử lý theo quy định.
        """;

        var chunks = chunker.splitIntoChunks("Nội quy lao động tổng thể", complexDoc, "MOCK", "default");

        assertFalse(chunks.isEmpty());
        assertTrue(chunks.size() >= 3, "Phải nhận diện được ít nhất 3 phân đoạn phân cấp");

        // Kiểm tra tiền tố tài liệu động: Tiêu đề có 'Nội quy' thì prefix phải là 'Nội quy' thay vì 'Quy chế'
        for (var chunk : chunks) {
            assertTrue(chunk.getEnrichedContent().contains("[Nội quy: Nội quy lao động tổng thể]"),
                    "Tiền tố tài liệu phải là Nội quy, không được hardcode Quy chế");
        }

        // Kiểm tra mã mục phân cấp
        boolean hasChuong = chunks.stream().anyMatch(c -> c.getSectionCode().startsWith("CHUONG_"));
        boolean hasPhanOrMuc = chunks.stream().anyMatch(c -> c.getSectionCode().startsWith("PHAN_") || c.getSectionCode().startsWith("MUC_"));
        assertTrue(hasChuong, "Phải trích xuất được mã CHUONG_");
        assertTrue(hasPhanOrMuc, "Phải trích xuất được mã PHAN_ hoặc MUC_");
    }

    @Test
    @DisplayName("Kịch bản 5: Fallback an toàn bảo vệ Cấu hình Hiện hành (Không reset về 50k khi văn bản thiếu số)")
    void shouldPreserveCurrentActiveConfigWhenDocumentLacksParameters() {
        SystemMetadataService systemMetadataService = mock(SystemMetadataService.class);
        // Giả sử doanh nghiệp đã cấu hình mức phạt lên 200.000 VNĐ và linh hoạt 20 phút
        when(systemMetadataService.getIntConfig(eq("attendance_grace_period_late_minutes"), anyInt())).thenReturn(20);
        when(systemMetadataService.getLongConfig(eq("attendance_penalty_per_incident"), anyLong())).thenReturn(200000L);
        when(systemMetadataService.getDoubleConfig(eq("attendance_standard_work_hours_per_day"), anyDouble())).thenReturn(7.5);
        when(systemMetadataService.getDoubleConfig(eq("payroll_ot_rate_normal"), anyDouble())).thenReturn(2.0);

        PolicyRepository policyRepository = mock(PolicyRepository.class);
        PermissionRepository permissionRepository = mock(PermissionRepository.class);
        DepartmentRepository departmentRepository = mock(DepartmentRepository.class);
        AuthenticatedUserService authenticatedUserService = mock(AuthenticatedUserService.class);
        AuditLogService auditLogService = mock(AuditLogService.class);
        FileStorageService fileStorageService = mock(FileStorageService.class);
        PolicyEmbeddingService policyEmbeddingService = mock(PolicyEmbeddingService.class);

        PolicyService policyService = new PolicyService(
                policyRepository, permissionRepository, departmentRepository,
                authenticatedUserService, auditLogService, fileStorageService,
                parser, policyEmbeddingService, systemMetadataService
        );

        // Văn bản tải lên chỉ quy định về giờ làm chuẩn 8.0 giờ, hoàn toàn không nói về phạt, ân hạn hay OT
        String partialDoc = "Nội quy mới: Giờ làm việc tiêu chuẩn của công ty là 8.0 giờ mỗi ngày.";

        PolicyDTO.ExtractParametersResponse response = policyService.extractParametersFromText(partialDoc);

        // Giờ làm chuẩn có trong văn bản -> Lấy giá trị trích xuất (8.0), cờ = true
        assertEquals(8.0, response.getSuggestedStandardWorkHours());
        assertTrue(response.getIsStandardWorkHoursFromDocument());

        // Ba tham số còn lại KHÔNG có trong văn bản -> Phải giữ nguyên cấu hình hiện hành (20 phút, 200k, 2.0x), cờ = false
        assertEquals(20, response.getSuggestedGracePeriodMinutes(), "Phải giữ nguyên 20 phút cấu hình hiện tại, không được reset về 5");
        assertFalse(response.getIsGracePeriodFromDocument());

        assertEquals(200000L, response.getSuggestedPenaltyAmount(), "Phải giữ nguyên 200.000 VNĐ cấu hình hiện tại, không được reset về 50.000");
        assertFalse(response.getIsPenaltyAmountFromDocument());

        assertEquals(2.0, response.getSuggestedOtRateNormal(), "Phải giữ nguyên hệ số 2.0 cấu hình hiện tại, không được reset về 1.5");
        assertFalse(response.getIsOtRateNormalFromDocument());
    }

    @Test
    @DisplayName("Kịch bản 6: Dùng các từ đồng nghĩa và biến thể nghiệp vụ HR (Dung sai, Cấn trừ, Định mức, Phụ trội)")
    void shouldExtractParametersUsingSynonymsAndNearSynonyms() {
        String synonymDoc = """
            QUY ĐỊNH VẬN HÀNH CA KÍP MỚI
            1. Dung sai đi muộn cho phép là 10 min đầu ca.
            2. Vượt quá mức trên, nhân viên sẽ bị cấn trừ 200 ngàn đồng mỗi lần.
            3. Định mức làm việc chuẩn là 8 tiếng mỗi ngày.
            4. Tăng ca phụ trội ngày thường hưởng hệ số 2.0.
        """;

        var params = parser.extractParameters(synonymDoc);

        assertEquals("CHẤM CÔNG", params.detectedCategory());
        assertEquals(10, params.suggestedGracePeriodMinutes(), "Phải nhận diện 'dung sai đi muộn 10 min'");
        assertEquals(200000L, params.suggestedPenaltyAmount(), "Phải nhận diện 'cấn trừ 200 ngàn đồng'");
        assertEquals(8.0, params.suggestedStandardWorkHours(), "Phải nhận diện 'định mức làm việc chuẩn là 8 tiếng'");
        assertEquals(2.0, params.suggestedOtRateNormal(), "Phải nhận diện 'tăng ca phụ trội hưởng hệ số 2.0'");
    }

    @Test
    @DisplayName("Kịch bản 7: Từ ngữ khẩu ngữ thực tế (Xê dịch đầu giờ, Trừ tiền chuyên cần, Tính tiền OT 150%)")
    void shouldExtractParametersUsingColloquialAndAlternativePhrasings() {
        String colloquialDoc = """
            Thông báo điều chỉnh nội bộ:
            - Chấp nhận xê dịch tối đa 12 phút đầu ca sáng.
            - Vi phạm sẽ bị trừ 50k vào tiền chuyên cần cuối tháng.
            - Đi làm tăng ca ngoài giờ tính tiền OT 150% lương.
        """;

        var params = parser.extractParameters(colloquialDoc);

        assertEquals(12, params.suggestedGracePeriodMinutes(), "Phải nhận diện 'xê dịch tối đa 12 phút'");
        assertEquals(50000L, params.suggestedPenaltyAmount(), "Phải nhận diện 'trừ 50k vào tiền chuyên cần'");
        assertEquals(1.5, params.suggestedOtRateNormal(), "Phải nhận diện 'OT 150% lương' -> 1.5");
        assertNull(params.suggestedStandardWorkHours(), "Không nói giờ chuẩn -> null");
    }
}
