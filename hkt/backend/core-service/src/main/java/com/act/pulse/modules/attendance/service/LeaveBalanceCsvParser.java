package com.act.pulse.modules.attendance.service;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.text.Normalizer;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.time.format.ResolverStyle;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Đọc file CSV số dư phép HR tải lên — logic thuần, không phụ thuộc Spring.
 *
 * <p>Hỗ trợ: BOM UTF-8, trường có dấu phẩy trong ngoặc kép, xuống dòng CRLF/LF,
 * số thập phân kiểu Việt Nam ({@code 12,5}) hoặc quốc tế ({@code 12.5}).
 * Tên cột được nhận diện linh hoạt (có/không dấu, alias tiếng Anh).</p>
 */
public final class LeaveBalanceCsvParser {

    public static final String TEMPLATE_HEADER =
            "Mã NV,Tên NV,Phép còn lại có thể sử dụng,Phép tồn năm cũ,Phép đã sử dụng đăng ký nghỉ năm nay,Ngày chốt số dư";

    private static final DateTimeFormatter ISO = DateTimeFormatter.ISO_LOCAL_DATE;
    /** STRICT để ngày không tồn tại (31/02) bị báo lỗi thay vì tự dồn sang 28/02. */
    private static final DateTimeFormatter DMY = DateTimeFormatter.ofPattern("dd/MM/uuuu")
            .withResolverStyle(ResolverStyle.STRICT);

    private LeaveBalanceCsvParser() { }

    /** Một dòng dữ liệu đã tách cột và chuyển số. */
    public record CsvRow(int rowNumber,
                         String employeeCode,
                         String fullName,
                         BigDecimal used,
                         BigDecimal carried,
                         BigDecimal totalRemaining,
                         LocalDate cutoffDate) { }

    /** Dòng lỗi cấu trúc/số liệu — chưa xét tới việc mã NV có tồn tại hay không. */
    public record ParseError(int rowNumber, String employeeCode, String fullName, String message) { }

    public record ParseResult(List<CsvRow> rows, List<ParseError> errors, int totalRows) { }

    /** Một nhân viên được dựng sẵn dòng trong file mẫu. */
    public record TemplateRow(String employeeCode, String fullName) { }

    /** File mẫu chỉ có header (không kèm nhân viên). */
    public static byte[] templateBytes() {
        return templateBytes(List.of());
    }

    /**
     * File mẫu: BOM + header, rồi một dòng cho mỗi nhân viên (mã + tên đã điền sẵn,
     * các cột số/ngày để trống) để HR chỉ cần sửa tham số. Dòng nào để trống số liệu
     * sẽ được bỏ qua khi nhập, nên không sợ vô tình ghi đè người chưa điền.
     */
    public static byte[] templateBytes(List<TemplateRow> employees) {
        StringBuilder content = new StringBuilder("﻿").append(TEMPLATE_HEADER).append("\r\n");
        if (employees != null) {
            for (TemplateRow row : employees) {
                content.append(escape(row.employeeCode())).append(',')
                        .append(escape(row.fullName()))
                        .append(",,,,\r\n");
            }
        }
        return content.toString().getBytes(StandardCharsets.UTF_8);
    }

    public static ParseResult parse(String raw) {
        if (raw == null || raw.isBlank()) {
            throw new IllegalArgumentException("File CSV rỗng");
        }
        List<List<String>> records = splitRecords(stripBom(raw));
        if (records.isEmpty()) throw new IllegalArgumentException("File CSV rỗng");

        List<String> header = records.get(0);
        int codeIdx = findHeader(header, "code");
        int nameIdx = findHeader(header, "name");
        int usedIdx = findHeader(header, "used");
        int carriedIdx = findHeader(header, "carried");
        int remainingIdx = findHeader(header, "remaining");
        int cutoffIdx = findHeader(header, "cutoff");

        if (codeIdx < 0) {
            throw new IllegalArgumentException("Không tìm thấy cột 'Mã NV' trong file");
        }
        if (remainingIdx < 0) {
            throw new IllegalArgumentException("Không tìm thấy cột 'Phép còn lại có thể sử dụng' trong file");
        }

        List<CsvRow> rows = new ArrayList<>();
        List<ParseError> errors = new ArrayList<>();
        int totalRows = 0;

        for (int i = 1; i < records.size(); i++) {
            List<String> cells = records.get(i);
            int rowNumber = i + 1; // số dòng như Excel (header = 1)
            if (isBlankRecord(cells)) continue;

            String code = cell(cells, codeIdx);
            String name = nameIdx >= 0 ? cell(cells, nameIdx) : "";
            // Dòng dựng sẵn từ file mẫu mà HR chưa điền số liệu → bỏ qua, không tính là dòng nhập.
            // Nhờ vậy HR có thể chỉ sửa vài người mà không ghi đè số dư của người còn lại.
            if (hasNoData(cells, usedIdx, carriedIdx, remainingIdx, cutoffIdx)) continue;
            totalRows++;

            if (code.isBlank()) {
                errors.add(new ParseError(rowNumber, "", name, "Thiếu Mã NV"));
                continue;
            }

            try {
                BigDecimal used = parseDecimal(cell(cells, usedIdx), "Phép đã sử dụng");
                BigDecimal carried = parseDecimal(cell(cells, carriedIdx), "Phép tồn năm cũ");
                BigDecimal remaining = parseDecimal(cell(cells, remainingIdx), "Phép còn lại");
                LocalDate cutoff = cutoffIdx >= 0 ? parseDate(cell(cells, cutoffIdx), "Ngày chốt số dư") : null;
                rows.add(new CsvRow(rowNumber, code, name, used, carried, remaining, cutoff));
            } catch (IllegalArgumentException ex) {
                errors.add(new ParseError(rowNumber, code, name, ex.getMessage()));
            }
        }
        return new ParseResult(rows, errors, totalRows);
    }

    // ── Tách CSV ────────────────────────────────────────────────────────────

    /** Tách toàn bộ file thành các bản ghi; hỗ trợ ngoặc kép và dấu phẩy bên trong. */
    static List<List<String>> splitRecords(String content) {
        List<List<String>> records = new ArrayList<>();
        List<String> current = new ArrayList<>();
        StringBuilder field = new StringBuilder();
        boolean quoted = false;

        for (int i = 0; i < content.length(); i++) {
            char c = content.charAt(i);
            if (quoted) {
                if (c == '"') {
                    if (i + 1 < content.length() && content.charAt(i + 1) == '"') {
                        field.append('"');
                        i++;
                    } else {
                        quoted = false;
                    }
                } else {
                    field.append(c);
                }
                continue;
            }
            if (c == '"' && field.length() == 0) {
                quoted = true;
            } else if (c == ',') {
                current.add(field.toString());
                field.setLength(0);
            } else if (c == '\n' || c == '\r') {
                if (c == '\r' && i + 1 < content.length() && content.charAt(i + 1) == '\n') i++;
                current.add(field.toString());
                field.setLength(0);
                records.add(current);
                current = new ArrayList<>();
            } else {
                field.append(c);
            }
        }
        if (field.length() > 0 || !current.isEmpty()) {
            current.add(field.toString());
            records.add(current);
        }
        return records;
    }

    // ── Header + số ─────────────────────────────────────────────────────────

    private static int findHeader(List<String> header, String field) {
        for (int i = 0; i < header.size(); i++) {
            String h = normalize(header.get(i));
            if (h.isEmpty()) continue;
            boolean match = switch (field) {
                case "code" -> h.equals("employeecode") || h.equals("manv")
                        || (h.contains("ma") && (h.contains("nv") || h.contains("nhanvien")));
                case "name" -> h.equals("fullname") || h.equals("tennv") || h.contains("ten");
                case "used" -> h.contains("dasudung") || h.contains("dadung") || h.contains("used");
                case "carried" -> h.contains("ton") || h.contains("carried") || h.contains("baoluu");
                case "remaining" -> h.contains("conlai") || h.contains("conthesudung")
                        || h.contains("remaining") || h.contains("tongcon");
                case "cutoff" -> h.contains("chot") || h.contains("cutoff")
                        || h.equals("date") || h.equals("ngay");
                default -> false;
            };
            if (match) return i;
        }
        return -1;
    }

    /** Bỏ dấu tiếng Việt + ký tự không phải chữ/số để so khớp header. */
    static String normalize(String value) {
        if (value == null) return "";
        String noAccent = Normalizer.normalize(value, Normalizer.Form.NFD)
                .replaceAll("\\p{M}+", "")
                .replace('đ', 'd').replace('Đ', 'D');
        return noAccent.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]", "");
    }

    /**
     * Nhận cả {@code 12.5} lẫn {@code 12,5}. Nếu có cả hai thì coi dấu chấm là phân
     * cách hàng nghìn ({@code 1.234,5}) — số ngày phép luôn nhỏ nên cách hiểu này an toàn.
     */
    static BigDecimal parseDecimal(String raw, String fieldLabel) {
        String value = raw == null ? "" : raw.trim().replace(" ", "");
        if (value.isEmpty()) return BigDecimal.ZERO;
        if (value.indexOf('.') >= 0 && value.indexOf(',') >= 0) {
            value = value.replace(".", "").replace(',', '.');
        } else {
            value = value.replace(',', '.');
        }
        try {
            return new BigDecimal(value);
        } catch (NumberFormatException ex) {
            throw new IllegalArgumentException(fieldLabel + " không phải số: " + raw);
        }
    }

    /**
     * Ngày chốt số dư — chấp nhận {@code yyyy-MM-dd} (Excel/ISO) và {@code dd/MM/yyyy} (thói quen VN).
     * Để trống nghĩa là file chốt đúng lúc nhập.
     */
    static LocalDate parseDate(String raw, String fieldLabel) {
        String value = raw == null ? "" : raw.trim();
        if (value.isEmpty()) return null;
        try {
            return LocalDate.parse(value, ISO);
        } catch (DateTimeParseException ignored) {
            // thử định dạng ngày/tháng/năm
        }
        try {
            return LocalDate.parse(value, DMY);
        } catch (DateTimeParseException ex) {
            throw new IllegalArgumentException(fieldLabel + " không hợp lệ (cần yyyy-MM-dd hoặc dd/MM/yyyy): " + raw);
        }
    }

    private static String cell(List<String> cells, int index) {
        if (index < 0 || index >= cells.size()) return "";
        return cells.get(index) == null ? "" : cells.get(index).trim();
    }

    /** Đúng khi mọi cột số/ngày đều trống — dòng chưa được điền, cần bỏ qua. */
    private static boolean hasNoData(List<String> cells, int usedIdx, int carriedIdx,
                                     int remainingIdx, int cutoffIdx) {
        return cell(cells, usedIdx).isBlank()
                && cell(cells, carriedIdx).isBlank()
                && cell(cells, remainingIdx).isBlank()
                && cell(cells, cutoffIdx).isBlank();
    }

    /** Bọc ngoặc kép khi giá trị chứa dấu phẩy, ngoặc kép hoặc xuống dòng. */
    private static String escape(String value) {
        if (value == null) return "";
        if (value.indexOf(',') < 0 && value.indexOf('"') < 0
                && value.indexOf('\n') < 0 && value.indexOf('\r') < 0) {
            return value;
        }
        return '"' + value.replace("\"", "\"\"") + '"';
    }

    private static boolean isBlankRecord(List<String> cells) {
        return cells.stream().allMatch(c -> c == null || c.isBlank());
    }

    private static String stripBom(String raw) {
        return raw.startsWith("﻿") ? raw.substring(1) : raw;
    }
}
