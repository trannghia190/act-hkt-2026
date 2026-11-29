package com.act.pulse.modules.attendance.repository;

import com.act.pulse.modules.attendance.entity.LeaveBalanceSnapshot;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.Optional;
import java.util.UUID;

@Repository
public interface LeaveBalanceSnapshotRepository extends JpaRepository<LeaveBalanceSnapshot, UUID> {

    Optional<LeaveBalanceSnapshot> findByUserIdAndYear(UUID userId, Integer year);
}
