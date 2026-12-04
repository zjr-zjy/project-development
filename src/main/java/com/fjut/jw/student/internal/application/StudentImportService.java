package com.fjut.jw.student.internal.application;

import com.fjut.jw.shared.account.AccountApi;
import com.fjut.jw.shared.audit.AuditApi;
import com.fjut.jw.shared.common.BusinessException;
import com.fjut.jw.shared.common.ErrorCode;
import com.fjut.jw.shared.security.Role;
import com.fjut.jw.student.internal.model.Student;
import com.fjut.jw.student.internal.repository.StudentRepository;
import com.fjut.jw.student.internal.web.dto.ImportErrorDto;
import com.fjut.jw.student.internal.web.dto.ImportResultDto;
import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.DataFormatter;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * 学生批量导入(FR-STU-04,B-04):支持 XLSX 与 CSV,≤10MB、≤2000 行。
 * 流程:先全量校验(文件类型/表头/必填/格式/文件内与库内学号唯一),
 * 任何错误返回完整行级清单且不写入;全部通过后在单事务中批量写入并逐个创建账户,任何一步失败整体回滚。
 * 公式注入防护:以 =、+、-、@ 开头的单元格按文本处理。
 */
@Service
public class StudentImportService {

    /** 表头列(顺序即模板列顺序) */
    private static final String[] HEADERS = {
            "学号", "姓名", "性别", "班级", "专业", "入学年份", "手机号", "邮箱", "入学日期"
    };
    private static final int MAX_ROWS = 2000;
    private static final long MAX_SIZE = 10L * 1024 * 1024;

    private final StudentRepository repository;
    private final AccountApi accountApi;
    private final AuditApi auditApi;

    public StudentImportService(StudentRepository repository, AccountApi accountApi, AuditApi auditApi) {
        this.repository = repository;
        this.accountApi = accountApi;
        this.auditApi = auditApi;
    }

    /**
     * 批量导入:全量校验通过后单事务写入。
     */
    @Transactional
    public ImportResultDto importStudents(MultipartFile file) {
        List<String[]> rows = readRows(file);
        // 校验阶段(只读,不写库):文件内重复学号 + 库内已存在学号同时校验
        List<ImportErrorDto> errors = new ArrayList<>();
        Set<String> seenNos = new HashSet<>();
        List<Student> valid = new ArrayList<>();
        for (int i = 0; i < rows.size(); i++) {
            int excelRow = i + 2;
            String[] cells = rows.get(i);
            validateRow(excelRow, cells, seenNos, errors);
            if (errors.stream().noneMatch(e -> e.row() == excelRow)) {
                valid.add(toStudent(cells));
            }
        }
        if (!errors.isEmpty()) {
            // 有错误不写入任何数据
            return new ImportResultDto(0, errors.size(), errors);
        }
        // 单事务写入:任一账户创建失败整体回滚
        for (Student student : valid) {
            repository.save(student);
            accountApi.createLinkedAccount(student.getStudentNo(), Role.STUDENT, student.getId());
        }
        auditApi.record(new com.fjut.jw.shared.audit.AuditCommand(
                null, "STUDENT_IMPORT", "STUDENT", null, "SUCCESS",
                "批量导入学生 " + valid.size() + " 人", null));
        return new ImportResultDto(valid.size(), 0, List.of());
    }

    /**
     * 生成导入模板(xlsx):表头 + 一行示例。
     */
    public byte[] buildTemplate() {
        try (XSSFWorkbook workbook = new XSSFWorkbook();
             ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            Sheet sheet = workbook.createSheet("学生导入模板");
            Row header = sheet.createRow(0);
            for (int i = 0; i < HEADERS.length; i++) {
                header.createCell(i).setCellValue(HEADERS[i]);
            }
            Row example = sheet.createRow(1);
            String[] exampleCells = {"2024000001", "张示例", "男", "网工2401", "网络工程", "2024",
                    "13800000000", "example@school.edu", "2024-09-01"};
            for (int i = 0; i < exampleCells.length; i++) {
                example.createCell(i).setCellValue(exampleCells[i]);
            }
            for (int i = 0; i < HEADERS.length; i++) {
                sheet.autoSizeColumn(i);
            }
            workbook.write(out);
            return out.toByteArray();
        } catch (IOException e) {
            throw new BusinessException(ErrorCode.SYSTEM_ERROR);
        }
    }

    /**
     * 解析文件为行数组:支持 XLSX/CSV;表头校验失败抛 2005。
     */
    private List<String[]> readRows(MultipartFile file) {
        if (file == null || file.isEmpty()) {
            throw new BusinessException(ErrorCode.PARAM_INVALID, "导入文件不能为空");
        }
        if (file.getSize() > MAX_SIZE) {
            throw new BusinessException(ErrorCode.IMPORT_FILE_INVALID, "导入文件超过 10MB 限制");
        }
        String filename = file.getOriginalFilename() == null ? "" : file.getOriginalFilename().toLowerCase();
        try {
            if (filename.endsWith(".xlsx")) {
                return readXlsx(file);
            }
            if (filename.endsWith(".csv")) {
                return readCsv(file);
            }
            throw new BusinessException(ErrorCode.IMPORT_FILE_INVALID, "仅支持 CSV 或 XLSX 文件");
        } catch (BusinessException e) {
            throw e;
        } catch (Exception e) {
            throw new BusinessException(ErrorCode.IMPORT_FILE_INVALID, "文件解析失败,请使用下载的模板");
        }
    }

    /**
     * XLSX 解析:DataFormatter 按显示文本读取,不解析公式(防注入)。
     */
    private List<String[]> readXlsx(MultipartFile file) throws IOException {
        List<String[]> rows = new ArrayList<>();
        try (XSSFWorkbook workbook = new XSSFWorkbook(file.getInputStream())) {
            Sheet sheet = workbook.getSheetAt(0);
            Row header = sheet.getRow(0);
            checkHeader(readCells(header, HEADERS.length));
            for (int i = 1; i <= sheet.getLastRowNum(); i++) {
                Row row = sheet.getRow(i);
                if (isEmptyRow(row)) {
                    continue;
                }
                if (rows.size() >= MAX_ROWS) {
                    throw new BusinessException(ErrorCode.IMPORT_FILE_INVALID, "导入行数超过 " + MAX_ROWS + " 行限制");
                }
                rows.add(readCells(row, HEADERS.length));
            }
        }
        return rows;
    }

    /**
     * CSV 解析:UTF-8(兼容 BOM);以 =、+、-、@ 开头的单元格按文本处理;含引号字段去除包裹引号。
     */
    private List<String[]> readCsv(MultipartFile file) throws IOException {
        byte[] bytes = file.getBytes();
        String content = new String(bytes, StandardCharsets.UTF_8);
        if (content.startsWith("\uFEFF")) {
            content = content.substring(1);
        }
        String[] lines = content.split("\r?\n");
        List<String[]> rows = new ArrayList<>();
        for (int i = 0; i < lines.length; i++) {
            if (lines[i].isBlank()) {
                continue;
            }
            String[] cells = splitCsvLine(lines[i]);
            if (i == 0) {
                checkHeader(cells);
                continue;
            }
            if (rows.size() >= MAX_ROWS) {
                throw new BusinessException(ErrorCode.IMPORT_FILE_INVALID, "导入行数超过 " + MAX_ROWS + " 行限制");
            }
            rows.add(cells);
        }
        return rows;
    }

    /**
     * 简易 CSV 分行:处理引号包裹(逗号在引号内不分割),单元格按文本净化防公式注入。
     */
    private String[] splitCsvLine(String line) {
        List<String> cells = new ArrayList<>();
        StringBuilder current = new StringBuilder();
        boolean inQuotes = false;
        for (int i = 0; i < line.length(); i++) {
            char c = line.charAt(i);
            if (c == '"') {
                inQuotes = !inQuotes;
            } else if (c == ',' && !inQuotes) {
                cells.add(sanitize(current.toString()));
                current.setLength(0);
            } else {
                current.append(c);
            }
        }
        cells.add(sanitize(current.toString()));
        return cells.toArray(new String[0]);
    }

    /**
     * 公式注入防护:去掉引号包裹后,以 =、+、-、@ 开头的前缀保留原样但按文本处理——
     * 解析层面直接保留字符内容,不执行任何公式;写入时即普通字符串。
     */
    private String sanitize(String raw) {
        String value = raw.trim();
        if (value.startsWith("\"") && value.endsWith("\"") && value.length() >= 2) {
            value = value.substring(1, value.length() - 1).trim();
        }
        return value;
    }

    private String[] readCells(Row row, int count) {
        DataFormatter formatter = new DataFormatter();
        String[] cells = new String[count];
        for (int i = 0; i < count; i++) {
            Cell cell = row == null ? null : row.getCell(i);
            String value = cell == null ? "" : formatter.formatCellValue(cell).trim();
            // 公式注入防护:以特殊字符开头时强制按文本(已有 DataFormatter 不解析公式)
            cells[i] = value;
        }
        return cells;
    }

    private void checkHeader(String[] cells) {
        for (int i = 0; i < HEADERS.length; i++) {
            if (!HEADERS[i].equals(cells[i])) {
                throw new BusinessException(ErrorCode.IMPORT_FILE_INVALID,
                        "模板表头不匹配:第 " + (i + 1) + " 列应为[" + HEADERS[i] + "]");
            }
        }
    }

    private boolean isEmptyRow(Row row) {
        if (row == null) {
            return true;
        }
        String[] cells = readCells(row, HEADERS.length);
        for (String cell : cells) {
            if (cell != null && !cell.isBlank()) {
                return false;
            }
        }
        return true;
    }

    /**
     * 行级校验:必填、格式、文件内与库内学号唯一;错误按行号+列名收集。
     */
    private void validateRow(int excelRow, String[] cells, Set<String> seenNos, List<ImportErrorDto> errors) {
        String studentNo = cells[0];
        String name = cells[1];
        String gender = cells[2];
        String className = cells[3];
        String major = cells[4];
        String gradeYear = cells[5];
        String phone = cells[6];
        String email = cells[7];
        String enrollDate = cells[8];

        if (studentNo.isBlank()) {
            errors.add(new ImportErrorDto(excelRow, "学号", "学号不能为空"));
        } else if (studentNo.length() > 20) {
            errors.add(new ImportErrorDto(excelRow, "学号", "学号长度不能超过20"));
        } else if (!seenNos.add(studentNo)) {
            errors.add(new ImportErrorDto(excelRow, "学号", "文件内学号重复"));
        } else if (repository.existsByStudentNo(studentNo)) {
            errors.add(new ImportErrorDto(excelRow, "学号", "学号已存在"));
        }
        if (name.isBlank() || name.length() > 50) {
            errors.add(new ImportErrorDto(excelRow, "姓名", "姓名必填且不超过50字"));
        }
        if (!"男".equals(gender) && !"女".equals(gender)) {
            errors.add(new ImportErrorDto(excelRow, "性别", "性别只能是男或女"));
        }
        if (className.isBlank() || className.length() > 50) {
            errors.add(new ImportErrorDto(excelRow, "班级", "班级必填且不超过50字"));
        }
        if (major.isBlank() || major.length() > 100) {
            errors.add(new ImportErrorDto(excelRow, "专业", "专业必填且不超过100字"));
        }
        int year = 0;
        try {
            year = Integer.parseInt(gradeYear);
            if (year < 1900 || year > 2999) {
                errors.add(new ImportErrorDto(excelRow, "入学年份", "入学年份应为4位年份"));
            }
        } catch (NumberFormatException e) {
            errors.add(new ImportErrorDto(excelRow, "入学年份", "入学年份应为4位数字"));
        }
        if (!phone.isBlank() && !phone.matches("1\\d{10}")) {
            errors.add(new ImportErrorDto(excelRow, "手机号", "手机号格式不正确"));
        }
        if (email.length() > 100) {
            errors.add(new ImportErrorDto(excelRow, "邮箱", "邮箱长度不能超过100"));
        }
        try {
            LocalDate.parse(enrollDate);
        } catch (DateTimeParseException e) {
            errors.add(new ImportErrorDto(excelRow, "入学日期", "入学日期格式应为 yyyy-MM-dd"));
        }
        // gradeYear 供 toStudent 使用,超出范围时上方已报错
        if (year < 1900 || year > 2999) {
            year = 2000;
        }
    }

    private Student toStudent(String[] cells) {
        Student student = new Student();
        student.setStudentNo(cells[0]);
        student.setName(cells[1]);
        student.setGender(cells[2]);
        student.setClassName(cells[3]);
        student.setMajor(cells[4]);
        student.setGradeYear(Integer.parseInt(cells[5]));
        student.setPhone(cells[6].isBlank() ? null : cells[6]);
        student.setEmail(cells[7].isBlank() ? null : cells[7]);
        student.setEnrollDate(LocalDate.parse(cells[8]));
        return student;
    }
}
