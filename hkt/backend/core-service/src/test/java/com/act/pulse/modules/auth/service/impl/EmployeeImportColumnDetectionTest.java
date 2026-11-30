package com.act.pulse.modules.auth.service.impl;

import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.Test;

import java.io.IOException;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * Test hồi quy: cột "Quản lý trực tiếp (Mã NV hoặc Email)" có chứa chuỗi "Mã NV"
 * nên từng bị nhận nhầm thành cột Mã nhân viên. Hậu quả: mã NV HR điền bị bỏ qua
 * và hệ thống tự sinh mã ASCxxx, hoặc mã NV bị đọc từ cột quản lý.
 */
class EmployeeImportColumnDetectionTest {

    private static int[] detect(String... headers) throws IOException {
        try (Workbook workbook = new XSSFWorkbook()) {
            Sheet sheet = workbook.createSheet();
            Row row = sheet.createRow(0);
            for (int i = 0; i < headers.length; i++) {
                row.createCell(i).setCellValue(headers[i]);
            }
            return EmployeeImportServiceImpl.detectColumnIndexes(row);
        }
    }

    @Test
    void templateHeaders_mapEveryColumnToItsOwnField() throws IOException {
        int[] cols = detect(
                "Mã nhân viên (tùy chọn)",
                "Họ và tên (*)",
                "Số điện thoại",
                "Email đăng nhập (*)",
                "Phòng ban (*)",
                "Nhóm",
                "Chức danh / Vị trí (*)",
                "Quản lý trực tiếp (Mã NV hoặc Email)",
                "Ngày vào làm (dd/MM/yyyy)",
                "Vai trò (*)",
                "Mật khẩu khởi tạo",
                "Loại nhân viên (Chính thức/Thử việc)"
        );

        // mã NV phải là cột 0, quản lý trực tiếp phải là cột 7 — không được lẫn nhau.
        assertArrayEquals(new int[]{0, 1, 2, 3, 4, 5, 6, 7, 8, 9, 10, 11}, cols);
    }

    @Test
    void employmentTypeColumn_isDetected() throws IOException {
        int[] cols = detect("Họ và tên", "Loại nhân viên (Chính thức/Thử việc)");

        assertEquals(1, cols[11], "Cột Loại nhân viên phải được nhận đúng");
    }

    @Test
    void managerColumnContainingMaNv_isNotTreatedAsEmployeeCode() throws IOException {
        int[] cols = detect("Mã nhân viên", "Họ và tên", "Quản lý trực tiếp (Mã NV hoặc Email)");

        assertEquals(0, cols[0], "Cột Mã nhân viên phải là cột 0");
        assertEquals(2, cols[7], "Cột Quản lý trực tiếp phải được nhận đúng là cột quản lý");
    }

    @Test
    void legacyHeaders_areStillDetected() throws IOException {
        int[] cols = detect("Mã NV", "Họ và tên", "Số điện thoại", "Email", "Phòng ban / Nhóm", "Chức danh");

        assertEquals(0, cols[0]);
        assertEquals(1, cols[1]);
        assertEquals(2, cols[2]);
        assertEquals(3, cols[3]);
        assertEquals(4, cols[4]);
        assertEquals(4, cols[5], "Cột gộp 'Phòng ban / Nhóm' dùng cho cả phòng ban và nhóm");
    }

    @Test
    void missingCodeColumn_leavesCodeUnset() throws IOException {
        int[] cols = detect("Họ và tên", "Email đăng nhập");

        assertEquals(-1, cols[0], "Không có cột Mã NV thì mới được phép tự sinh mã");
    }
}
