package com.attendance.module.attendance.controller;

import com.attendance.enums.FaceVerifyResult;
import com.attendance.module.attendance.service.FaceAiClient;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class CheckInControllerFaceVoteTest {

    @Test
    void spoofInThirdFrameVetoesTwoMatches() {
        FaceAiClient client = mock(FaceAiClient.class);
        when(client.verifySinglePass(anyString(), anyList())).thenAnswer(invocation ->
                "frame-3".equals(invocation.getArgument(0))
                        ? FaceVerifyResult.SPOOF : FaceVerifyResult.MATCH);
        CheckInController controller = new CheckInController(
                client, null, null, null, null, null, null, null, null, null);

        Object framesResult = ReflectionTestUtils.invokeMethod(
                controller, "verifyFrames", List.of("frame-1", "frame-2", "frame-3"), List.of(0.0));

        assertThat(ReflectionTestUtils.getField(framesResult, "result"))
                .isEqualTo(FaceVerifyResult.SPOOF);
        verify(client).verifySinglePass("frame-3", List.of(0.0));
    }
}
