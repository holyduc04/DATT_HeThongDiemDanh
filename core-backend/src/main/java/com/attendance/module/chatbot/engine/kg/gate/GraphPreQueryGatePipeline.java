package com.attendance.module.chatbot.engine.kg.gate;

import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import java.time.LocalDate;
import java.util.Comparator;
import java.util.List;

/**
 * Chuỗi Chốt Chặn Đầu Vào Tập Trung ({@code GraphPreQueryGatePipeline}) đứng ngay biên Lõi Hexagon của nhánh Đọc
 * (đối xứng với {@code ActionValidationPipeline} của nhánh Ghi):
 * tự động thu gom mọi {@link PreQueryGate} bean theo {@link PreQueryGate#order()} tăng dần
 * ({@code SessionPreQueryGate -> InputIntegrityPreQueryGate -> TemporalBoundaryPreQueryGate -> ...})
 * và chặn ngay với 0 truy vấn DB nếu không đạt.
 */
@Slf4j
@Component
public class GraphPreQueryGatePipeline {

    private final List<PreQueryGate> gates;

    @Autowired
    public GraphPreQueryGatePipeline(List<PreQueryGate> gates) {
        this.gates = (gates == null ? List.<PreQueryGate>of() : gates).stream()
                .filter(g -> g != null)
                .sorted(Comparator.comparingInt(PreQueryGate::order))
                .toList();
    }

    /** Factory mặc định cho unit test thuần không cần Spring container. */
    public static GraphPreQueryGatePipeline defaultPipeline() {
        return new GraphPreQueryGatePipeline(List.of(
                new SessionPreQueryGate(),
                new InputIntegrityPreQueryGate(),
                new TemporalBoundaryPreQueryGate()
        ));
    }

    public GateDecision evaluate(PreQueryContext initialContext) {
        if (initialContext == null) {
            return GateDecision.reject("INVALID_INPUT", "Thiếu ngữ cảnh truy vấn.", "PIPELINE");
        }
        PreQueryContext current = initialContext;
        LocalDate finalStart = initialContext.startDate();
        LocalDate finalEnd = initialContext.endDate();
        boolean datesAdjusted = false;

        for (PreQueryGate gate : gates) {
            GateDecision decision = gate.evaluate(current);
            if (decision == null) continue;
            if (!decision.allowed()) {
                log.info("[KG_PRE_QUERY_GATE] BLOCKED domain={} gate={} code={} msg={}",
                        current.normalizedDomain(), gate.name(), decision.statusCode(), decision.message());
                return decision;
            }
            if (decision.adjustedStartDate() != null || decision.adjustedEndDate() != null) {
                finalStart = decision.adjustedStartDate() != null ? decision.adjustedStartDate() : finalStart;
                finalEnd = decision.adjustedEndDate() != null ? decision.adjustedEndDate() : finalEnd;
                current = current.withDates(finalStart, finalEnd);
                datesAdjusted = true;
            }
        }
        return datesAdjusted ? GateDecision.allowWithDates(finalStart, finalEnd) : GateDecision.allow();
    }
}
