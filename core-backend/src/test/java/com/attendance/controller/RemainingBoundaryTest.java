package com.attendance.controller;
import com.attendance.module.auth.controller.*;
import com.attendance.module.auth.model.*;
import com.attendance.module.auth.repository.*;
import com.attendance.module.auth.service.*;
import com.attendance.module.attendance.service.FaceAiClient;
import com.attendance.module.system.service.*;
import com.attendance.module.system.controller.ReportController;
import com.attendance.exception.GlobalExceptionHandler;
import com.attendance.enums.AccountStatus;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.*;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.http.HttpStatus;
import java.io.ByteArrayInputStream;
import java.time.LocalDate;
import java.util.*;
import static org.mockito.Mockito.*;
import static org.mockito.ArgumentMatchers.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;
@ExtendWith(MockitoExtension.class)
class RemainingBoundaryTest {
    @Mock DataScopeService scope;
    @Mock AuthenticatedUserService current;
    @Mock UserRepository users;
    @Mock JobTitleRepository titles;
    @Mock BranchRepository branches;
    @Mock AuditLogService audit;
    @Mock FileStorageService storage;
    @Mock FaceAiClient face;
    @Mock BranchService branchService;
    @Mock ReportService reports;
    @InjectMocks AdminController admin;
    @InjectMocks BranchController branch;
    @InjectMocks ReportController report;

    @Test void invalidCoordinatesDoNotReachPersistence() throws Exception {
        var mvc=MockMvcBuilders.standaloneSetup(branch).setControllerAdvice(new GlobalExceptionHandler()).build();
        for(String body:List.of("{\"latitude\":91}","{\"longitude\":181}","{\"radiusMeters\":-1}"))
            mvc.perform(post("/api/v1/branches").contentType("application/json").content(body)).andExpect(status().isBadRequest());
        verifyNoInteractions(branchService);
    }
    @Test void faceRejectionIs400WithoutInternalUrlAndMultipartWorks() throws Exception {
        var mvc=MockMvcBuilders.standaloneSetup(admin).setControllerAdvice(new GlobalExceptionHandler()).build();
        when(face.extractFace(any())).thenThrow(new HttpClientErrorException(HttpStatus.BAD_REQUEST,"internal SQL upstream"));
        mvc.perform(multipart("/api/v1/admin/face/extract").file(new MockMultipartFile("image","qa.jpg","image/jpeg",new byte[]{1})))
                .andExpect(status().isBadRequest()).andExpect(content().string(org.hamcrest.Matchers.not(org.hamcrest.Matchers.containsString("upstream"))));
        doReturn(Map.of("face_encoding",Collections.nCopies(128,0.1))).when(face).extractFace(any());
        mvc.perform(multipart("/api/v1/admin/face/extract").file(new MockMultipartFile("image","qa.jpg","image/jpeg",new byte[]{1})))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.face_encoding.length()").value(128));
    }
    @Test void invalidTitleDoesNotCreateUser() {
        var input=User.builder().jobTitleEntity(JobTitle.builder().id(999999L).build()).build();
        assertThrows(com.attendance.exception.AppException.class,()->admin.createUser(input,null));
        verify(users,never()).save(any());
        verifyNoInteractions(storage);
    }
    @Test void deactivateUsesWriteScopeAndRetainsRecordsAndImages() {
        var user=User.builder().id(42L).email("qa@example.invalid").status(AccountStatus.ACTIVE).build();
        when(users.findById(42L)).thenReturn(Optional.of(user));
        when(current.getCurrentUser()).thenReturn(User.builder().id(1L).build());
        assertThrows(com.attendance.exception.AppException.class,()->admin.deleteUser(42L));
        verify(users,never()).save(any());
        when(scope.canAccessUser(42L,"user:delete")).thenReturn(true);
        admin.deleteUser(42L);
        assertEquals(AccountStatus.INACTIVE,user.getStatus());
        verify(users).save(user);verify(users,never()).delete(any());verifyNoInteractions(storage);
    }
    @Test void exportUsesExportGrantAndUserFilterOnlyNarrowsIt() throws Exception {
        when(scope.visibleUserIds(anyString())).thenAnswer(c->c.getArgument(0).equals("report:export")?Set.of(1L,2L):Set.of());
        when(reports.exportAttendanceReport(any(),any(),any(),any(),any(),any())).thenReturn(new ByteArrayInputStream(new byte[0]));
        report.downloadReport(LocalDate.of(2026,10,1),LocalDate.of(2026,10,31),null,null,9L);
        verify(reports).exportAttendanceReport(any(),any(),isNull(),isNull(),eq(0L),eq(Set.of()));
    }
}
