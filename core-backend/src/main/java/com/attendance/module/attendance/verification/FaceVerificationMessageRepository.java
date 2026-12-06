package com.attendance.module.attendance.verification;

import com.attendance.enums.FaceVerificationDeliveryStatus;
import com.attendance.enums.FaceVerificationMessageDirection;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;

@Repository
public interface FaceVerificationMessageRepository extends JpaRepository<FaceVerificationMessage, Long> {

    boolean existsByMessageId(String messageId);

    List<FaceVerificationMessage> findByDirectionAndDeliveryStatusOrderByCreatedAtAsc(
            FaceVerificationMessageDirection direction,
            FaceVerificationDeliveryStatus deliveryStatus,
            Pageable pageable);

    List<FaceVerificationMessage> findByJobIdOrderByCreatedAtAsc(Long jobId);
}
