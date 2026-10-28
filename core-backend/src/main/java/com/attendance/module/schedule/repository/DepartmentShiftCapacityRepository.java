package com.attendance.module.schedule.repository;

import com.attendance.module.schedule.model.DepartmentShiftCapacity;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;

public interface DepartmentShiftCapacityRepository extends JpaRepository<DepartmentShiftCapacity, Long> {
    List<DepartmentShiftCapacity> findByDepartmentId(Long departmentId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select c from DepartmentShiftCapacity c where c.department.id = :departmentId and c.shift.id = :shiftId")
    Optional<DepartmentShiftCapacity> lockByDepartmentAndShift(@Param("departmentId") Long departmentId,
                                                               @Param("shiftId") Long shiftId);
}
