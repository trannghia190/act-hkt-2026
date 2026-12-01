package com.act.pulse.modules.auth.controller;

import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;

/** Hồi quy cho sắp xếp danh sách nhân viên của HR (Họ tên · Ngày gia nhập · Thời gian thêm). */
class OrgStructureControllerSortTest {

    private static OrgStructureController.EmployeeDto dto(
            String code, String fullName, String hireDate, String createdAt) {
        return OrgStructureController.EmployeeDto.builder()
                .employeeCode(code)
                .fullName(fullName)
                .hireDate(hireDate)
                .joinDate(hireDate)
                .createdAt(createdAt)
                .build();
    }

    private static List<String> names(List<OrgStructureController.EmployeeDto> list) {
        return list.stream().map(OrgStructureController.EmployeeDto::getFullName).toList();
    }

    @Test
    void fullNameAscUsesVietnameseCollation() {
        List<OrgStructureController.EmployeeDto> list = new ArrayList<>(List.of(
                dto("NV03", "Trần Bình", "2024-03-01", "2024-03-01T08:00:00"),
                dto("NV01", "Ánh A", "2024-01-01", "2024-01-01T08:00:00"),
                dto("NV02", "Bảo C", "2024-02-01", "2024-02-01T08:00:00")));

        OrgStructureController.sortEmployees(list, "fullName", "asc");

        // Collation tiếng Việt: Á xếp theo A, không bị đẩy xuống sau Z.
        assertEquals(List.of("Ánh A", "Bảo C", "Trần Bình"), names(list));
    }

    @Test
    void fullNameDescReversesDirection() {
        List<OrgStructureController.EmployeeDto> list = new ArrayList<>(List.of(
                dto("NV01", "Ánh A", "2024-01-01", "2024-01-01T08:00:00"),
                dto("NV02", "Bảo C", "2024-02-01", "2024-02-01T08:00:00")));

        OrgStructureController.sortEmployees(list, "fullName", "desc");

        assertEquals(List.of("Bảo C", "Ánh A"), names(list));
    }

    @Test
    void joinDateUsesDisplayedHireDateAndPutsNullsLast() {
        List<OrgStructureController.EmployeeDto> list = new ArrayList<>(List.of(
                dto("NV01", "Cũ", "2023-05-01", "2023-05-01T08:00:00"),
                dto("NV02", "Chưa có ngày", null, "2023-01-01T08:00:00"),
                dto("NV03", "Mới", "2025-01-20", "2024-06-01T08:00:00")));

        OrgStructureController.sortEmployees(list, "joinDate", "desc");

        // Mới nhất trước, nhân viên thiếu ngày xuống cuối (không bị đảo lên đầu khi desc).
        assertEquals(List.of("Mới", "Cũ", "Chưa có ngày"), names(list));
    }

    @Test
    void createdAtDescSortsNewestFirstAndNullsLast() {
        List<OrgStructureController.EmployeeDto> list = new ArrayList<>(List.of(
                dto("NV01", "Cũ", "2024-01-01", "2024-01-01T08:00:00"),
                dto("NV02", "Không có", "2024-01-01", null),
                dto("NV03", "Mới", "2024-01-01", "2025-06-10T09:30:00")));

        OrgStructureController.sortEmployees(list, "createdAt", "desc");

        assertEquals(List.of("Mới", "Cũ", "Không có"), names(list));
    }

    @Test
    void equalValuesFallBackToEmployeeCodeForStableOrder() {
        List<OrgStructureController.EmployeeDto> list = new ArrayList<>(List.of(
                dto("NV02", "Trùng Tên", "2024-01-01", "2024-01-01T08:00:00"),
                dto("NV01", "Trùng Tên", "2024-01-01", "2024-01-01T08:00:00")));

        OrgStructureController.sortEmployees(list, "fullName", "asc");

        assertEquals(List.of("NV01", "NV02"),
                list.stream().map(OrgStructureController.EmployeeDto::getEmployeeCode).toList());
    }

    @Test
    void unknownSortKeyFallsBackToCreatedAt() {
        List<OrgStructureController.EmployeeDto> list = new ArrayList<>(List.of(
                dto("NV01", "Cũ", "2024-01-01", "2024-01-01T08:00:00"),
                dto("NV02", "Mới", "2024-01-01", "2025-06-10T09:30:00")));

        OrgStructureController.sortEmployees(list, "khong-ton-tai", "desc");

        assertEquals(List.of("Mới", "Cũ"), names(list));
    }
}
