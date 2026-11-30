package com.act.pulse.modules.auth.service;

import com.act.pulse.modules.auth.entity.User;
import jakarta.persistence.EntityManager;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.UUID;

/**
 * Xóa CỨNG một nhân sự: xóa bản ghi {@code users} cùng toàn bộ dữ liệu do người đó sở hữu
 * (chấm công, sổ phép, đơn từ, bảng công, OKR, thông báo, thiết bị, khuôn mặt...), rồi
 * NULL hóa các cột chỉ-tham-chiếu-tới-người-này trên bản ghi của người khác để không để lại
 * ID mồ côi.
 *
 * <p>Khác với "Đã nghỉ" / "Tạm khóa" (chỉ đổi status, giữ nguyên dữ liệu). Schema có một số FK
 * thật trỏ tới {@code users}, nên phải: xóa các bản ghi do người đó sở hữu, rồi NULL hóa các cột
 * chỉ-tham-chiếu (kể cả cột chưa được entity map) trước khi xóa bản ghi user.</p>
 *
 * <p><b>Audit log được GIỮ LẠI</b> (`audit_logs`, `okr_audit_logs`) làm bằng chứng — các bảng này
 * đã lưu mã/tên dạng text nên vẫn tra cứu được sau khi xóa.</p>
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class UserPurgeService {

    private final EntityManager em;

    @Transactional
    public long purge(User user) {
        if (user == null || user.getId() == null) {
            return 0;
        }
        UUID uid = user.getId();
        String code = user.getEmployeeCode();
        String email = user.getEmail();

        // Đẩy các thay đổi đang chờ (cleanupDeactivatedUser: chuyển cấp dưới/đơn chờ) xuống DB
        // trước khi chạy bulk DML, tránh thứ tự flush bất ngờ.
        em.flush();

        long deleted = 0;

        // ── Bảng con của bảng công: cell audit → cell → dispute attachment → dispute → timesheet
        deleted += q("delete from TimesheetCellAudit a where a.timesheetCellId in "
                + "(select c.id from TimesheetCell c where c.timesheetId in "
                + "(select t.id from Timesheet t where t.userId = :uid))", uid);
        deleted += q("delete from DisputeAttachment a where a.disputeId in "
                + "(select d.id from TimesheetDispute d where d.userId = :uid)", uid);
        deleted += q("delete from TimesheetCell c where c.timesheetId in "
                + "(select t.id from Timesheet t where t.userId = :uid)", uid);
        deleted += q("delete from TimesheetDispute d where d.userId = :uid", uid);
        deleted += q("delete from Timesheet t where t.userId = :uid", uid);

        // ── Đơn từ + tệp đính kèm
        deleted += q("delete from RequestAttachment a where a.requestId in "
                + "(select r.id from RequestEntity r where r.userId = :uid)", uid);
        deleted += q("delete from RequestEntity r where r.userId = :uid", uid);

        // ── OKR: chỉ xóa nơi người này là CHỦ THỂ (userId); không xóa review của cấp dưới
        //    nơi họ là managerId (chỉ NULL hóa managerId bên dưới).
        deleted += q("delete from OKRCheckInAttachment a where a.batchId in "
                + "(select c.batchId from OKRCheckIn c where c.userId = :uid)", uid);
        deleted += q("delete from OKRCheckIn c where c.userId = :uid", uid);
        deleted += q("delete from OKRItem i where i.reviewId in "
                + "(select r.id from OKRReview r where r.userId = :uid)", uid);
        deleted += q("delete from OKRReview r where r.userId = :uid", uid);

        // ── Chấm công / phép / việc cần làm / thông báo
        deleted += q("delete from AttendanceLog a where a.userId = :uid", uid);
        deleted += q("delete from LeaveLedgerEntry l where l.userId = :uid", uid);
        deleted += q("delete from LeaveBalanceSnapshot s where s.userId = :uid", uid);
        deleted += q("delete from TodoCompletion t where t.userId = :uid", uid);
        deleted += q("delete from TodoCustomTask t where t.userId = :uid", uid);
        deleted += q("delete from Notification n where n.userId = :uid", uid);
        deleted += q("delete from NotificationDelivery n where n.userId = :uid", uid);
        deleted += q("delete from NotificationPreference n where n.userId = :uid", uid);
        deleted += q("delete from PushSubscription p where p.userId = :uid", uid);

        // ── Danh tính / thiết bị / khuôn mặt / phiên
        deleted += q("delete from DeviceRegistration d where d.userId = :uid", uid);
        deleted += q("delete from PasskeyCredential p where p.userId = :uid", uid);
        deleted += q("delete from WebAuthnChallenge w where w.userId = :uid", uid);
        deleted += q("delete from FaceProfile f where f.userId = :uid", uid);
        deleted += q("delete from FaceEnrollmentRequest f where f.userId = :uid", uid);
        deleted += q("delete from RefreshToken r where r.userId = :uid", uid);
        if (code != null) {
            deleted += qs("delete from LoginAttempt l where lower(l.identifier) = lower(:v)", code);
        }
        if (email != null) {
            deleted += qs("delete from LoginAttempt l where lower(l.identifier) = lower(:v)", email);
        }

        // ── NULL hóa tham chiếu chéo: bản ghi của người khác trỏ tới người bị xóa.
        //    Dùng NATIVE SQL vì DB có FK thật trên nhiều cột (kể cả cột chưa được entity map
        //    như okr_cycles.director_reviewed_by / timesheet_disputes.resolved_by); NULL hóa
        //    để giữ nguyên bản ghi & audit, đồng thời không vi phạm FK khi xóa user.
        //    (cleanupDeactivatedUser đã chuyển cấp dưới/đơn chờ; đây là lớp dọn cuối.)
        np("update audit_logs set user_id = null where user_id = :uid", uid);
        np("update users set manager_id = null where manager_id = :uid", uid);
        np("update teams set leader_id = null where leader_id = :uid", uid);
        np("update requests set decided_by = null where decided_by = :uid", uid);
        np("update devices set approved_by = null where approved_by = :uid", uid);
        np("update holidays set created_by = null where created_by = :uid", uid);
        np("update rule_versions set created_by = null where created_by = :uid", uid);
        np("update leave_balance_snapshot set imported_by = null where imported_by = :uid", uid);
        np("update leave_ledger set performed_by = null where performed_by = :uid", uid);
        np("update okr_reviews set manager_id = null where manager_id = :uid", uid);
        np("update okr_midyear_reviews set manager_id = null where manager_id = :uid", uid);
        np("update okr_cycles set director_reviewed_by = null where director_reviewed_by = :uid", uid);
        np("update okr_audit_logs set actor_id = null where actor_id = :uid", uid);
        np("update timesheet_audit_logs set changed_by = null where changed_by = :uid", uid);
        np("update timesheet_disputes set resolved_by = null where resolved_by = :uid", uid);
        np("update request_attachments set uploaded_by = null where uploaded_by = :uid", uid);
        np("update dispute_attachments set uploaded_by = null where uploaded_by = :uid", uid);
        np("update face_enrollment_requests set reviewed_by = null where reviewed_by = :uid", uid);
        np("update face_profiles set enrolled_by = null where enrolled_by = :uid", uid);
        np("update face_profiles set reset_by = null where reset_by = :uid", uid);

        // ── Cuối cùng: chính bản ghi user
        deleted += q("delete from User u where u.id = :uid", uid);
        em.clear();

        log.info("Đã xóa cứng nhân sự {} ({}) — tổng {} bản ghi liên quan.",
                code, uid, deleted);
        return deleted;
    }

    private int q(String jpql, UUID uid) {
        return em.createQuery(jpql).setParameter("uid", uid).executeUpdate();
    }

    private int qs(String jpql, String value) {
        return em.createQuery(jpql).setParameter("v", value).executeUpdate();
    }

    private void np(String sql, UUID uid) {
        em.createNativeQuery(sql).setParameter("uid", uid).executeUpdate();
    }
}
