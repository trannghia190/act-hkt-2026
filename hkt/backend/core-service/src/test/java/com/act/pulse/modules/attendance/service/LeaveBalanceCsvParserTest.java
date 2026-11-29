package com.act.pulse.modules.attendance.service;

import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class LeaveBalanceCsvParserTest {

    @Test
    void parsesVietnameseHeaderBomQuotedFieldAndDecimalComma() {
        String csv = "﻿Mã NV,Tên NV,Phép còn lại có thể sử dụng,Phép tồn năm cũ,Phép đã sử dụng đăng ký nghỉ năm nay\r\n"
                + "136ACT,\"Nguyễn, Văn A\",\"12,5\",2,3\r\n"
                + "05ACT,B,8,0,\r\n";

        LeaveBalanceCsvParser.ParseResult result = LeaveBalanceCsvParser.parse(csv);

        assertEquals(2, result.totalRows());
        assertTrue(result.errors().isEmpty());
        LeaveBalanceCsvParser.CsvRow first = result.rows().get(0);
        assertEquals("136ACT", first.employeeCode());
        assertEquals("Nguyễn, Văn A", first.fullName());
        assertDecimal("12.5", first.totalRemaining());
        assertDecimal("2", first.carried());
        assertDecimal("3", first.used());

        LeaveBalanceCsvParser.CsvRow second = result.rows().get(1);
        assertDecimal("8", second.totalRemaining());
        assertDecimal("0", second.used());
    }

    @Test
    void acceptsEnglishHeaderAliases() {
        String csv = "employeeCode,fullName,remaining,carried,used\nA1,B,10,1,2\n";
        LeaveBalanceCsvParser.ParseResult result = LeaveBalanceCsvParser.parse(csv);
        assertEquals(1, result.rows().size());
        assertDecimal("10", result.rows().get(0).totalRemaining());
    }

    @Test
    void reportsMissingCodeAndBadNumber() {
        String csv = "Mã NV,Tên NV,Phép còn lại có thể sử dụng,Phép tồn năm cũ,Phép đã sử dụng\n"
                + ",B,1,0,0\n"
                + "136ACT,A,abc,0,0\n";
        LeaveBalanceCsvParser.ParseResult result = LeaveBalanceCsvParser.parse(csv);

        assertTrue(result.rows().isEmpty());
        assertEquals(2, result.errors().size());
        assertEquals(2, result.errors().get(0).rowNumber());
        assertTrue(result.errors().get(0).message().contains("Mã NV"));
        assertEquals(3, result.errors().get(1).rowNumber());
        assertTrue(result.errors().get(1).message().contains("không phải số"));
    }

    @Test
    void rejectsMissingRequiredHeader() {
        assertThrows(IllegalArgumentException.class,
                () -> LeaveBalanceCsvParser.parse("Tên NV,Phép đã sử dụng\nA,1\n"));
    }

    @Test
    void templateContainsAllColumns() {
        String template = new String(LeaveBalanceCsvParser.templateBytes(), StandardCharsets.UTF_8);
        LeaveBalanceCsvParser.ParseResult result = LeaveBalanceCsvParser.parse(template);
        assertEquals(0, result.totalRows());
        assertTrue(template.contains("Mã NV"));
        assertTrue(template.contains("Phép tồn năm cũ"));
        assertTrue(template.contains("Ngày chốt số dư"));
    }

    // ── Ngày chốt số dư (cột tùy chọn) ───────────────────────────────────────────

    @Test
    void parsesCutoffDateInVietnameseAndIsoFormats() {
        String csv = "Mã NV,Tên NV,Phép còn lại có thể sử dụng,Phép tồn năm cũ,"
                + "Phép đã sử dụng đăng ký nghỉ năm nay,Ngày chốt số dư\n"
                + "A1,Nguyễn Văn A,9,2,4,31/03/2026\n"
                + "A2,B,8,0,0,2026-11-20\n";

        LeaveBalanceCsvParser.ParseResult result = LeaveBalanceCsvParser.parse(csv);

        assertTrue(result.errors().isEmpty());
        assertEquals(java.time.LocalDate.of(2026, 3, 31), result.rows().get(0).cutoffDate());
        assertEquals(java.time.LocalDate.of(2026, 11, 20), result.rows().get(1).cutoffDate());
    }

    @Test
    void cutoffDateIsOptionalAndBlankMeansImportTime() {
        String csv = "Mã NV,Tên NV,Phép còn lại có thể sử dụng,Phép tồn năm cũ,"
                + "Phép đã sử dụng đăng ký nghỉ năm nay,Ngày chốt số dư\n"
                + "A1,A,9,2,4,\n";

        LeaveBalanceCsvParser.ParseResult result = LeaveBalanceCsvParser.parse(csv);

        assertTrue(result.rows().get(0).cutoffDate() == null);
    }

    @Test
    void reportsInvalidCutoffDate() {
        String csv = "Mã NV,Tên NV,Phép còn lại có thể sử dụng,Phép tồn năm cũ,"
                + "Phép đã sử dụng đăng ký nghỉ năm nay,Ngày chốt số dư\n"
                + "A1,A,9,2,4,31/02/2026\n";

        LeaveBalanceCsvParser.ParseResult result = LeaveBalanceCsvParser.parse(csv);

        assertEquals(1, result.errors().size());
        assertTrue(result.errors().get(0).message().contains("Ngày chốt số dư"));
    }

    @Test
    void templatePrefillsEmployeesAndSkipsUntouchedRows() {
        byte[] bytes = LeaveBalanceCsvParser.templateBytes(List.of(
                new LeaveBalanceCsvParser.TemplateRow("A1", "Nguyễn, Văn A"),
                new LeaveBalanceCsvParser.TemplateRow("A2", "Trần B")));
        String template = new String(bytes, StandardCharsets.UTF_8);

        assertTrue(template.contains("A1"));
        assertTrue(template.contains("\"Nguyễn, Văn A\""), "tên có dấu phẩy phải được bọc ngoặc kép");

        // Cả hai dòng để trống số liệu → chưa nhập gì, không có lỗi.
        LeaveBalanceCsvParser.ParseResult untouched = LeaveBalanceCsvParser.parse(template);
        assertEquals(0, untouched.totalRows());
        assertTrue(untouched.errors().isEmpty());

        // HR chỉ điền cho A2 → chỉ A2 được nhập, A1 (còn trống) bị bỏ qua.
        String edited = template.replace("A2,Trần B,,,,", "A2,Trần B,10,2,3,");
        LeaveBalanceCsvParser.ParseResult filled = LeaveBalanceCsvParser.parse(edited);
        assertEquals(1, filled.totalRows());
        assertEquals("A2", filled.rows().get(0).employeeCode());
        assertDecimal("10", filled.rows().get(0).totalRemaining());
    }

    private void assertDecimal(String expected, BigDecimal actual) {
        assertEquals(0, actual.compareTo(new BigDecimal(expected)),
                "expected " + expected + " but was " + actual);
    }
}
