package com.act.pulse.modules.attendance.service;

import com.act.pulse.modules.attendance.entity.AuditLog;
import com.act.pulse.modules.attendance.entity.RequestEntity;
import com.act.pulse.modules.attendance.repository.AuditLogRepository;
import com.act.pulse.modules.attendance.repository.RequestRepository;
import com.act.pulse.modules.notification.service.NotificationDispatcher;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.YearMonth;
import java.time.format.DateTimeFormatter;
import java.util.List;

/**
 * Đóng các đơn còn chờ duyệt khi đã hết tháng của ngày đơn áp dụng.
 *
 * <p>Quy định: một đơn chỉ được duyệt trong tháng mà nó có hiệu lực. Sang ngày đầu
 * tháng kế tiếp mà quản lý vẫn chưa xử lý thì đơn bị coi là quá hạn, tự động chuyển
 * sang {@code EXPIRED} và không thể duyệt/từ chối/rút nữa — tránh việc duyệt bù đơn
 * nghỉ của tháng trước sau khi bảng công đã chốt.</p>
 *
 * <p>Hạn duyệt lấy theo ngày cuối cùng đơn phủ ({@code endDate}, không có thì
 * {@code workDate}) để đơn nhiều ngày vắt qua tháng vẫn được giữ tới hết tháng của
 * ngày cuối.</p>
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class RequestExpiryService {

    public static final String STATUS_PENDING = "PENDING_APPROVAL";
    public static final String STATUS_EXPIRED = "EXPIRED";

    private static final DateTimeFormatter MONTH = DateTimeFormatter.ofPattern("MM/yyyy");

    private final RequestRepository requestRepository;
    private final NotificationDispatcher notificationDispatcher;
    private final AuditLogRepository auditLogRepository;

    /** Ngày cuối cùng đơn còn hiệu lực; null nếu đơn không có ngày áp dụng. */
    public static LocalDate lastCoveredDate(RequestEntity r) {
        if (r.getWorkDate() == null) return null;
        LocalDate end = r.getEndDate();
        return end != null && end.isAfter(r.getWorkDate()) ? end : r.getWorkDate();
    }

    /** Hạn duyệt = ngày cuối của tháng chứa ngày cuối đơn. */
    public static LocalDate approvalDeadline(RequestEntity r) {
        LocalDate last = lastCoveredDate(r);
        return last == null ? null : YearMonth.from(last).atEndOfMonth();
    }

    /** Đơn đang chờ duyệt nhưng đã qua hạn cuối tháng của ngày áp dụng. */
    public static boolean isOverdue(RequestEntity r, LocalDate today) {
        if (!STATUS_PENDING.equals(r.getStatus())) return false;
        LocalDate deadline = approvalDeadline(r);
        return deadline != null && deadline.isBefore(today);
    }

    /** Chạy đầu mỗi ngày: đơn của tháng trước còn chờ sẽ bị đóng ngay khi sang tháng mới. */
    @Scheduled(cron = "0 5 0 * * *")
    @Transactional
    public void scheduledExpiry() {
        expireOverdue(LocalDate.now());
    }

    /** Quét và đóng toàn bộ đơn chờ duyệt đã quá hạn. Trả về số đơn vừa đóng. */
    @Transactional
    public int expireOverdue(LocalDate today) {
        List<RequestEntity> pending = requestRepository.findByStatus(STATUS_PENDING);
        int expired = 0;
        for (RequestEntity r : pending) {
            if (!isOverdue(r, today)) continue;
            expire(r, today);
            expired++;
        }
        if (expired > 0) {
            log.info("Tự động đóng {} đơn quá hạn duyệt (mốc {})", expired, today);
        }
        return expired;
    }

    /**
     * Đóng một đơn quá hạn: ghi trạng thái EXPIRED + lý do, audit và báo cho người gửi.
     * Dùng cả từ job định kỳ lẫn từ chốt chặn lúc quản lý bấm duyệt (phòng khi job chưa chạy).
     */
    @Transactional
    public void expire(RequestEntity r, LocalDate today) {
        LocalDate last = lastCoveredDate(r);
        String reason = "Quá hạn duyệt — đơn tự động đóng vì chưa được duyệt trước khi hết tháng "
                + (last == null ? "" : YearMonth.from(last).format(MONTH)) + ".";

        r.setStatus(STATUS_EXPIRED);
        // Đóng bởi hệ thống, không phải một quản lý quyết định.
        r.setDecidedBy(null);
        r.setDecidedAt(LocalDateTime.now());
        r.setDecisionComment(reason);
        requestRepository.save(r);

        AuditLog audit = AuditLog.builder()
                .action("EXPIRE_REQUEST")
                .entityName("REQUEST")
                .entityId(String.valueOf(r.getId()))
                .userCode("SYSTEM")
                .oldValue(STATUS_PENDING)
                .newValue(STATUS_EXPIRED)
                .reason(reason)
                .build();
        audit.setCreatedAt(LocalDateTime.now());
        auditLogRepository.save(audit);

        try {
            notificationDispatcher.dispatch(
                    "REQUEST_EXPIRED",
                    r.getUserId(),
                    "Đơn của bạn đã quá hạn duyệt",
                    "Đơn " + typeLabel(r.getRequestType())
                            + (r.getWorkDate() == null ? "" : " ngày " + formatDate(r.getWorkDate())
                            + (r.getEndDate() != null && !r.getEndDate().equals(r.getWorkDate())
                                ? " → " + formatDate(r.getEndDate()) : ""))
                            + " chưa được duyệt trước khi hết tháng nên đã tự động đóng."
                            + " Nếu vẫn cần, vui lòng tạo đơn mới.",
                    "REQUEST",
                    "MEDIUM",
                    "/attendance/requests/" + r.getId(),
                    "request:" + r.getId() + ":expired");
        } catch (Exception e) {
            log.warn("Không gửi được thông báo đơn quá hạn {}: {}", r.getId(), e.getMessage());
        }
    }

    private static String typeLabel(String type) {
        if ("LEAVE".equals(type)) return "nghỉ phép";
        if ("WFH".equals(type)) return "làm việc từ xa (WFH)";
        if ("LATE_EARLY".equals(type)) return "đi muộn / về sớm";
        if ("ADJUST".equals(type)) return "bổ sung chấm công";
        return type == null ? "đơn từ" : type;
    }

    private static String formatDate(LocalDate d) {
        return String.format("%02d/%02d/%04d", d.getDayOfMonth(), d.getMonthValue(), d.getYear());
    }
}
