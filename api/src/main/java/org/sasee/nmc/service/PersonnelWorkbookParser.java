package org.sasee.nmc.service;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.math.BigDecimal;
import java.net.URI;
import java.net.URISyntaxException;
import java.nio.file.Path;
import java.nio.file.InvalidPathException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.zip.ZipEntry;
import java.util.zip.ZipException;
import java.util.zip.ZipInputStream;

import javax.xml.XMLConstants;
import javax.xml.parsers.ParserConfigurationException;
import javax.xml.parsers.SAXParserFactory;

import org.xml.sax.Attributes;
import org.xml.sax.InputSource;
import org.xml.sax.SAXException;
import org.xml.sax.XMLReader;
import org.xml.sax.helpers.DefaultHandler;

/** 安全读取人员名册所需的最小 OOXML 子集，不执行公式或外部引用。 */
final class PersonnelWorkbookParser {

    private static final String WORKSHEET_NAME = "工作人员名单";
    private static final String OFFICE_RELATIONSHIP_NAMESPACE =
        "http://schemas.openxmlformats.org/officeDocument/2006/relationships";
    private static final List<String> EXPECTED_HEADERS = List.of(
        "姓名", "学号", "性别", "联系方式", "微信号", "志愿者编号", "部门", "组别一", "组别二"
    );
    private static final int MAX_ARCHIVE_ENTRIES = 256;
    private static final long MAX_ENTRY_BYTES = 8L * 1024 * 1024;
    private static final long MAX_TOTAL_UNCOMPRESSED_BYTES = 16L * 1024 * 1024;
    private static final int MAX_SHARED_STRINGS = 20_000;
    private static final int MAX_SHEET_ROWS = 10_000;
    private static final int MAX_SHEET_CELLS = 50_000;
    private static final int MAX_CELL_TEXT_LENGTH = 1_024;
    private static final int MAX_COLUMN_INDEX = 64;
    private static final int MAX_VOLUNTEER_NO_LENGTH = 64;

    private PersonnelWorkbookParser() {
    }

    static ParsedWorkbook parse(byte[] workbookBytes) {
        if (workbookBytes == null || workbookBytes.length < 4
            || workbookBytes[0] != 'P' || workbookBytes[1] != 'K') {
            throw invalidWorkbook("文件不是有效的 .xlsx 压缩包。");
        }

        Map<String, byte[]> entries = readArchive(workbookBytes);
        byte[] workbookXml = requiredEntry(entries, "xl/workbook.xml");
        byte[] workbookRelationships = requiredEntry(entries, "xl/_rels/workbook.xml.rels");

        WorkbookHandler workbookHandler = new WorkbookHandler();
        parseXml(workbookXml, workbookHandler, "工作簿结构");
        if (workbookHandler.sheets.isEmpty()) {
            throw invalidWorkbook("工作簿中没有工作表。");
        }

        RelationshipsHandler relationshipsHandler = new RelationshipsHandler();
        parseXml(workbookRelationships, relationshipsHandler, "工作簿关系");
        SheetReference selected = workbookHandler.sheets.stream()
            .filter(sheet -> WORKSHEET_NAME.equals(sheet.name()))
            .findFirst()
            .orElseThrow(() -> invalidWorkbook(
                "模板校验失败：工作表名必须保持为“" + WORKSHEET_NAME + "”，请重新下载参考模板后填写。"
            ));
        Relationship relationship = relationshipsHandler.relationships.get(selected.relationshipId());
        if (relationship == null || relationship.external()) {
            throw invalidWorkbook("无法定位人员名单工作表。");
        }
        String sheetEntryName = resolveWorkbookTarget(relationship.target());
        byte[] sheetXml = requiredEntry(entries, sheetEntryName);

        List<String> sharedStrings = List.of();
        byte[] sharedStringsXml = entries.get("xl/sharedStrings.xml");
        if (sharedStringsXml != null) {
            SharedStringsHandler handler = new SharedStringsHandler();
            parseXml(sharedStringsXml, handler, "共享字符串");
            sharedStrings = List.copyOf(handler.values);
        }

        WorksheetHandler worksheetHandler = new WorksheetHandler(sharedStrings);
        parseXml(sheetXml, worksheetHandler, "人员名单工作表");
        return validateRows(worksheetHandler.rows);
    }

    private static ParsedWorkbook validateRows(List<SheetRow> rows) {
        SheetRow headerRow = rows.stream().filter(row -> row.number() == 1).findFirst()
            .orElseThrow(() -> invalidWorkbook("第 1 行必须是表头。"));
        for (int column = 1; column <= EXPECTED_HEADERS.size(); column++) {
            String actual = normalizeCell(headerRow.cells().get(column));
            if (column == 1 && actual.startsWith("\uFEFF")) {
                actual = actual.substring(1);
            }
            String expected = EXPECTED_HEADERS.get(column - 1);
            if (!expected.equals(actual)) {
                throw invalidWorkbook("第 1 行第 " + column + " 列表头必须是“" + expected + "”。");
            }
        }
        rejectExtraColumns(headerRow);

        List<PersonnelRow> personnel = new ArrayList<>();
        Set<String> studentNumbers = new HashSet<>();
        Set<String> volunteerNumbers = new HashSet<>();
        Set<String> names = new HashSet<>();
        Set<String> groupNames = new LinkedHashSet<>();
        List<String> warnings = new ArrayList<>();

        for (SheetRow row : rows) {
            if (row.number() == 1 || isBlankDataRow(row)) {
                continue;
            }
            rejectExtraColumns(row);
            String name = requiredCell(row, 1, "姓名");
            String studentNo = requiredCell(row, 2, "学号");
            String phone = requiredCell(row, 4, "联系方式");
            String volunteerNo = normalizeCell(row.cells().get(6));
            String department = requiredCell(row, 7, "部门");
            String groupOne = normalizeGroup(row.cells().get(8));
            String groupTwo = normalizeGroup(row.cells().get(9));

            validatePersistedText(name, "姓名", row.number(), 50, false);
            validatePersistedText(
                volunteerNo, "志愿者编号", row.number(), MAX_VOLUNTEER_NO_LENGTH, false
            );
            validatePersistedText(department, "部门", row.number(), 100, false);
            validatePersistedText(groupOne, "组别一", row.number(), 50, true);
            validatePersistedText(groupTwo, "组别二", row.number(), 50, true);

            if (!studentNo.matches("\\d{8}")) {
                throw invalidWorkbook("第 " + row.number() + " 行学号必须是 8 位数字文本。");
            }
            if (!phone.matches("\\d{11}")) {
                throw invalidWorkbook("第 " + row.number() + " 行联系方式必须是 11 位数字。");
            }
            if (!studentNumbers.add(studentNo)) {
                throw invalidWorkbook("学号重复：" + studentNo + "（第 " + row.number() + " 行）。");
            }
            if (!volunteerNo.isEmpty() && !volunteerNumbers.add(volunteerNo)) {
                throw invalidWorkbook("志愿者编号重复：" + volunteerNo + "（第 " + row.number() + " 行）。");
            }
            if (!names.add(name)) {
                throw invalidWorkbook("姓名重复：" + name + "（第 " + row.number() + " 行）。");
            }

            RoleMapping mapping = mapRole(department);
            if ("LEADER".equals(mapping.role())) {
                if (groupOne.isEmpty()) {
                    warnings.add("第 " + row.number() + " 行组长“" + name + "”未填写组别一，未绑定负责组。");
                } else {
                    groupNames.add(groupOne);
                }
                if (!groupTwo.isEmpty()) {
                    warnings.add("第 " + row.number() + " 行组长“" + name + "”的组别二已忽略。");
                }
            } else if ("CORE_MEMBER".equals(mapping.role())) {
                if (groupOne.isEmpty() && groupTwo.isEmpty()) {
                    warnings.add("第 " + row.number() + " 行骨干“" + name + "”未绑定工作组。");
                }
                if (!groupOne.isEmpty()) {
                    groupNames.add(groupOne);
                }
                if (!groupTwo.isEmpty()) {
                    groupNames.add(groupTwo);
                }
            } else if (!groupOne.isEmpty() || !groupTwo.isEmpty()) {
                warnings.add("第 " + row.number() + " 行负责人“" + name + "”的组别信息已忽略。");
            }

            personnel.add(new PersonnelRow(
                row.number(), name, studentNo, volunteerNo, phone, department, mapping.role(), mapping.identityTag(),
                groupOne, groupTwo
            ));
        }
        if (personnel.isEmpty()) {
            throw invalidWorkbook("人员名单不能为空。");
        }
        return new ParsedWorkbook(List.copyOf(personnel), List.copyOf(groupNames), List.copyOf(warnings));
    }

    private static boolean isBlankDataRow(SheetRow row) {
        return row.cells().values().stream().allMatch(value -> normalizeCell(value).isEmpty());
    }

    private static void rejectExtraColumns(SheetRow row) {
        boolean hasExtraValue = row.cells().entrySet().stream()
            .anyMatch(entry -> entry.getKey() > EXPECTED_HEADERS.size() && !normalizeCell(entry.getValue()).isEmpty());
        if (hasExtraValue) {
            throw invalidWorkbook("第 " + row.number() + " 行包含模板范围外的非空列。");
        }
    }

    private static String requiredCell(SheetRow row, int column, String label) {
        String value = normalizeCell(row.cells().get(column));
        if (value.isEmpty()) {
            throw invalidWorkbook("第 " + row.number() + " 行“" + label + "”不能为空。");
        }
        return value;
    }

    private static String normalizeCell(String value) {
        String normalized = value == null ? "" : value.strip();
        if (normalized.length() > MAX_CELL_TEXT_LENGTH) {
            throw invalidWorkbook("单元格内容过长。");
        }
        return normalized;
    }

    private static String normalizeGroup(String value) {
        String normalized = normalizeCell(value);
        return "——".equals(normalized) ? "" : normalized;
    }

    private static void validatePersistedText(
        String value, String label, int rowNumber, int maxLength, boolean groupName
    ) {
        if (value.length() > maxLength) {
            throw invalidWorkbook("第 " + rowNumber + " 行“" + label + "”不能超过 " + maxLength + " 个字符。");
        }
        if (value.indexOf('\t') >= 0 || value.indexOf('\r') >= 0 || value.indexOf('\n') >= 0
            || (groupName && value.indexOf('|') >= 0)) {
            throw invalidWorkbook("第 " + rowNumber + " 行“" + label + "”包含不支持的分隔符或换行。");
        }
    }

    private static RoleMapping mapRole(String department) {
        if (department.contains("副部长") || department.contains("组长")) {
            return new RoleMapping("LEADER", "组长");
        }
        if (department.contains("副主席")) {
            return new RoleMapping("MINISTER", "主席部长");
        }
        if (department.contains("部长")) {
            return new RoleMapping("MINISTER", "主席部长");
        }
        if (department.contains("负责人")) {
            return new RoleMapping("MINISTER", "主席部长");
        }
        return new RoleMapping("CORE_MEMBER", "骨干");
    }

    private static Map<String, byte[]> readArchive(byte[] workbookBytes) {
        Map<String, byte[]> entries = new HashMap<>();
        Set<String> entryNames = new HashSet<>();
        long totalBytes = 0;
        int entryCount = 0;
        try (ZipInputStream zip = new ZipInputStream(new ByteArrayInputStream(workbookBytes))) {
            ZipEntry entry;
            byte[] buffer = new byte[8_192];
            while ((entry = zip.getNextEntry()) != null) {
                entryCount++;
                if (entryCount > MAX_ARCHIVE_ENTRIES) {
                    throw invalidWorkbook("压缩包条目数量过多。");
                }
                String rawName = entry.getName();
                if (entry.isDirectory() && rawName != null && rawName.endsWith("/")) {
                    rawName = rawName.substring(0, rawName.length() - 1);
                }
                String name = validateEntryName(rawName);
                if (!entryNames.add(name)) {
                    throw invalidWorkbook("压缩包包含重复条目。");
                }
                if (entry.isDirectory()) {
                    zip.closeEntry();
                    continue;
                }
                if (entry.getSize() > MAX_ENTRY_BYTES) {
                    throw invalidWorkbook("压缩包内文件过大。");
                }

                ByteArrayOutputStream output = shouldRetainEntry(name) ? new ByteArrayOutputStream() : null;
                long entryBytes = 0;
                int read;
                while ((read = zip.read(buffer)) != -1) {
                    entryBytes += read;
                    totalBytes += read;
                    if (entryBytes > MAX_ENTRY_BYTES || totalBytes > MAX_TOTAL_UNCOMPRESSED_BYTES) {
                        throw invalidWorkbook("Excel 解压后的内容超过安全限制。");
                    }
                    if (output != null) {
                        output.write(buffer, 0, read);
                    }
                }
                if (output != null) {
                    entries.put(name, output.toByteArray());
                }
                zip.closeEntry();
            }
        } catch (ZipException exception) {
            throw invalidWorkbook("Excel 压缩包已损坏。");
        } catch (IOException exception) {
            throw invalidWorkbook("无法读取 Excel 文件。");
        }
        if (entryCount == 0) {
            throw invalidWorkbook("Excel 压缩包为空。");
        }
        return entries;
    }

    private static String validateEntryName(String rawName) {
        if (rawName == null || rawName.isBlank() || rawName.length() > 512 || rawName.indexOf('\\') >= 0
            || rawName.startsWith("/") || rawName.indexOf('\0') >= 0) {
            throw invalidWorkbook("压缩包条目路径无效。");
        }
        try {
            Path normalized = Path.of(rawName).normalize();
            String normalizedName = normalized.toString().replace('\\', '/');
            if (normalized.isAbsolute() || normalizedName.startsWith("../") || "..".equals(normalizedName)
                || !normalizedName.equals(rawName)) {
                throw invalidWorkbook("压缩包包含不安全路径。");
            }
            return normalizedName;
        } catch (InvalidPathException exception) {
            throw invalidWorkbook("压缩包条目路径无效。");
        }
    }

    private static boolean shouldRetainEntry(String name) {
        return name.startsWith("xl/") && (name.endsWith(".xml") || name.endsWith(".rels"));
    }

    private static byte[] requiredEntry(Map<String, byte[]> entries, String name) {
        byte[] value = entries.get(name);
        if (value == null) {
            throw invalidWorkbook("Excel 文件缺少必要结构：" + name + "。");
        }
        return value;
    }

    private static String resolveWorkbookTarget(String target) {
        try {
            URI uri = new URI(target);
            if (uri.isAbsolute() || uri.getAuthority() != null || uri.getQuery() != null || uri.getFragment() != null) {
                throw invalidWorkbook("工作表引用不是内部文件。");
            }
            String path = uri.getPath();
            if (path == null || path.isBlank() || path.indexOf('\\') >= 0) {
                throw invalidWorkbook("工作表引用路径无效。");
            }
            Path resolved;
            if (path.startsWith("/")) {
                resolved = Path.of(path.substring(1)).normalize();
            } else {
                resolved = Path.of("xl").resolve(path).normalize();
            }
            String normalized = resolved.toString().replace('\\', '/');
            if (!normalized.startsWith("xl/") || normalized.contains("../")) {
                throw invalidWorkbook("工作表引用超出工作簿目录。");
            }
            return normalized;
        } catch (URISyntaxException | InvalidPathException exception) {
            throw invalidWorkbook("工作表引用路径无效。");
        }
    }

    private static void parseXml(byte[] xml, DefaultHandler handler, String label) {
        try {
            SAXParserFactory factory = SAXParserFactory.newInstance();
            factory.setNamespaceAware(true);
            factory.setXIncludeAware(false);
            factory.setFeature(XMLConstants.FEATURE_SECURE_PROCESSING, true);
            factory.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true);
            factory.setFeature("http://xml.org/sax/features/external-general-entities", false);
            factory.setFeature("http://xml.org/sax/features/external-parameter-entities", false);
            factory.setFeature("http://apache.org/xml/features/nonvalidating/load-external-dtd", false);
            XMLReader reader = factory.newSAXParser().getXMLReader();
            reader.setFeature("http://xml.org/sax/features/external-general-entities", false);
            reader.setFeature("http://xml.org/sax/features/external-parameter-entities", false);
            reader.setFeature("http://apache.org/xml/features/nonvalidating/load-external-dtd", false);
            reader.setProperty(XMLConstants.ACCESS_EXTERNAL_DTD, "");
            reader.setProperty(XMLConstants.ACCESS_EXTERNAL_SCHEMA, "");
            reader.setEntityResolver((publicId, systemId) -> {
                throw new SAXException("禁止外部实体。");
            });
            reader.setContentHandler(handler);
            reader.parse(new InputSource(new ByteArrayInputStream(xml)));
        } catch (ParserConfigurationException | SAXException | IOException exception) {
            String detail = exception.getMessage();
            if (detail != null && detail.startsWith("人员名册：")) {
                throw new IllegalArgumentException(detail);
            }
            throw invalidWorkbook(label + "格式无效或已损坏。");
        }
    }

    private static String elementName(String localName, String qName) {
        if (localName != null && !localName.isEmpty()) {
            return localName;
        }
        int separator = qName == null ? -1 : qName.indexOf(':');
        return separator < 0 ? qName : qName.substring(separator + 1);
    }

    private static String attribute(Attributes attributes, String localName) {
        String value = attributes.getValue(localName);
        if (value != null) {
            return value;
        }
        for (int index = 0; index < attributes.getLength(); index++) {
            if (localName.equals(attributes.getLocalName(index)) || localName.equals(attributes.getQName(index))) {
                return attributes.getValue(index);
            }
        }
        return "";
    }

    private static IllegalArgumentException invalidWorkbook(String message) {
        return new IllegalArgumentException("人员名册：" + message);
    }

    record ParsedWorkbook(List<PersonnelRow> rows, List<String> groupNames, List<String> warnings) {
    }

    record PersonnelRow(
        int rowNumber,
        String name,
        String studentNo,
        String volunteerNo,
        String phone,
        String department,
        String role,
        String identityTag,
        String groupOne,
        String groupTwo
    ) {
    }

    private record RoleMapping(String role, String identityTag) {
    }

    private record SheetReference(String name, String relationshipId) {
    }

    private record Relationship(String target, boolean external) {
    }

    private record SheetRow(int number, Map<Integer, String> cells) {
    }

    private static final class WorkbookHandler extends DefaultHandler {
        private final List<SheetReference> sheets = new ArrayList<>();

        @Override
        public void startElement(String uri, String localName, String qName, Attributes attributes) throws SAXException {
            if (!"sheet".equals(elementName(localName, qName))) {
                return;
            }
            String name = attribute(attributes, "name");
            String relationshipId = attributes.getValue(OFFICE_RELATIONSHIP_NAMESPACE, "id");
            if (relationshipId == null || relationshipId.isBlank()) {
                relationshipId = attribute(attributes, "r:id");
            }
            if (name.isBlank() || relationshipId.isBlank()) {
                throw new SAXException("人员名册：工作表定义不完整。");
            }
            sheets.add(new SheetReference(name, relationshipId));
            if (sheets.size() > 128) {
                throw new SAXException("人员名册：工作表数量过多。");
            }
        }
    }

    private static final class RelationshipsHandler extends DefaultHandler {
        private final Map<String, Relationship> relationships = new HashMap<>();

        @Override
        public void startElement(String uri, String localName, String qName, Attributes attributes) throws SAXException {
            if (!"Relationship".equals(elementName(localName, qName))) {
                return;
            }
            String id = attribute(attributes, "Id");
            String target = attribute(attributes, "Target");
            boolean external = "External".equalsIgnoreCase(attribute(attributes, "TargetMode"));
            if (id.isBlank() || target.isBlank() || relationships.putIfAbsent(id, new Relationship(target, external)) != null) {
                throw new SAXException("人员名册：工作簿关系定义无效。");
            }
        }
    }

    private static final class SharedStringsHandler extends DefaultHandler {
        private final List<String> values = new ArrayList<>();
        private StringBuilder currentValue;
        private boolean captureText;

        @Override
        public void startElement(String uri, String localName, String qName, Attributes attributes) throws SAXException {
            String name = elementName(localName, qName);
            if ("si".equals(name)) {
                currentValue = new StringBuilder();
            } else if ("t".equals(name) && currentValue != null) {
                captureText = true;
            }
        }

        @Override
        public void characters(char[] characters, int start, int length) throws SAXException {
            if (captureText && currentValue != null) {
                currentValue.append(characters, start, length);
                if (currentValue.length() > MAX_CELL_TEXT_LENGTH) {
                    throw new SAXException("人员名册：共享字符串过长。");
                }
            }
        }

        @Override
        public void endElement(String uri, String localName, String qName) throws SAXException {
            String name = elementName(localName, qName);
            if ("t".equals(name)) {
                captureText = false;
            } else if ("si".equals(name) && currentValue != null) {
                values.add(currentValue.toString());
                currentValue = null;
                if (values.size() > MAX_SHARED_STRINGS) {
                    throw new SAXException("人员名册：共享字符串数量过多。");
                }
            }
        }
    }

    private static final class WorksheetHandler extends DefaultHandler {
        private final List<String> sharedStrings;
        private final List<SheetRow> rows = new ArrayList<>();
        private Map<Integer, String> currentRow;
        private int currentRowNumber;
        private int lastRowNumber;
        private int currentColumn;
        private int nextColumn = 1;
        private String cellType = "";
        private StringBuilder rawValue;
        private StringBuilder inlineValue;
        private boolean captureRawValue;
        private boolean captureInlineValue;
        private boolean formula;
        private int cellCount;

        private WorksheetHandler(List<String> sharedStrings) {
            this.sharedStrings = sharedStrings;
        }

        @Override
        public void startElement(String uri, String localName, String qName, Attributes attributes) throws SAXException {
            String name = elementName(localName, qName);
            switch (name) {
                case "row" -> startRow(attributes);
                case "c" -> startCell(attributes);
                case "v" -> {
                    if (currentColumn > 0) {
                        captureRawValue = true;
                    }
                }
                case "t" -> {
                    if (currentColumn > 0 && "inlineStr".equals(cellType)) {
                        captureInlineValue = true;
                    }
                }
                case "f" -> {
                    if (currentColumn > 0) {
                        formula = true;
                    }
                }
                default -> {
                }
            }
        }

        private void startRow(Attributes attributes) throws SAXException {
            if (currentRow != null) {
                throw new SAXException("人员名册：工作表行结构无效。");
            }
            String rawNumber = attribute(attributes, "r");
            int rowNumber = rawNumber.isBlank() ? lastRowNumber + 1 : parsePositiveInt(rawNumber, "行号");
            if (rowNumber <= lastRowNumber || rowNumber > MAX_SHEET_ROWS) {
                throw new SAXException("人员名册：工作表行号无效或超出限制。");
            }
            currentRowNumber = rowNumber;
            currentRow = new LinkedHashMap<>();
            nextColumn = 1;
        }

        private void startCell(Attributes attributes) throws SAXException {
            if (currentRow == null || currentColumn > 0) {
                throw new SAXException("人员名册：单元格结构无效。");
            }
            String reference = attribute(attributes, "r");
            int column = reference.isBlank() ? nextColumn : columnFromReference(reference, currentRowNumber);
            if (column < 1 || column > MAX_COLUMN_INDEX || currentRow.containsKey(column)) {
                throw new SAXException("人员名册：单元格列号无效或重复。");
            }
            currentColumn = column;
            nextColumn = column + 1;
            cellType = attribute(attributes, "t");
            rawValue = new StringBuilder();
            inlineValue = new StringBuilder();
            formula = false;
            cellCount++;
            if (cellCount > MAX_SHEET_CELLS) {
                throw new SAXException("人员名册：工作表单元格数量过多。");
            }
        }

        @Override
        public void characters(char[] characters, int start, int length) throws SAXException {
            if (captureRawValue && rawValue != null) {
                appendChecked(rawValue, characters, start, length);
            }
            if (captureInlineValue && inlineValue != null) {
                appendChecked(inlineValue, characters, start, length);
            }
        }

        @Override
        public void endElement(String uri, String localName, String qName) throws SAXException {
            String name = elementName(localName, qName);
            switch (name) {
                case "v" -> captureRawValue = false;
                case "t" -> captureInlineValue = false;
                case "c" -> finishCell();
                case "row" -> finishRow();
                default -> {
                }
            }
        }

        private void finishCell() throws SAXException {
            if (currentRow == null || currentColumn == 0) {
                throw new SAXException("人员名册：单元格结束位置无效。");
            }
            if (formula) {
                throw new SAXException("人员名册：人员名单不支持公式单元格。");
            }
            currentRow.put(currentColumn, decodeCellValue(cellType, rawValue.toString(), inlineValue.toString()));
            currentColumn = 0;
            cellType = "";
            rawValue = null;
            inlineValue = null;
            formula = false;
        }

        private void finishRow() throws SAXException {
            if (currentRow == null || currentColumn > 0) {
                throw new SAXException("人员名册：工作表行结束位置无效。");
            }
            rows.add(new SheetRow(currentRowNumber, Map.copyOf(currentRow)));
            lastRowNumber = currentRowNumber;
            currentRow = null;
        }

        private String decodeCellValue(String type, String raw, String inline) throws SAXException {
            return switch (type) {
                case "s" -> sharedString(raw);
                case "inlineStr" -> inline;
                case "str" -> raw;
                case "", "n" -> numericValue(raw);
                case "b" -> raw;
                case "e" -> throw new SAXException("人员名册：人员名单包含错误单元格。");
                default -> throw new SAXException("人员名册：人员名单包含不支持的单元格格式。");
            };
        }

        private String sharedString(String raw) throws SAXException {
            int index = parsePositiveOrZeroInt(raw, "共享字符串索引");
            if (index >= sharedStrings.size()) {
                throw new SAXException("人员名册：共享字符串索引超出范围。");
            }
            return sharedStrings.get(index);
        }

        private String numericValue(String raw) throws SAXException {
            if (raw.isBlank()) {
                return "";
            }
            try {
                return new BigDecimal(raw.strip()).stripTrailingZeros().toPlainString();
            } catch (NumberFormatException exception) {
                throw new SAXException("人员名册：数字单元格格式无效。");
            }
        }

        private void appendChecked(StringBuilder builder, char[] characters, int start, int length) throws SAXException {
            builder.append(characters, start, length);
            if (builder.length() > MAX_CELL_TEXT_LENGTH) {
                throw new SAXException("人员名册：单元格内容过长。");
            }
        }

        private int columnFromReference(String reference, int expectedRow) throws SAXException {
            int index = 0;
            int column = 0;
            while (index < reference.length() && Character.isLetter(reference.charAt(index))) {
                char letter = Character.toUpperCase(reference.charAt(index));
                if (letter < 'A' || letter > 'Z') {
                    throw new SAXException("人员名册：单元格引用无效。");
                }
                column = column * 26 + (letter - 'A' + 1);
                index++;
            }
            if (index == 0 || index == reference.length()) {
                throw new SAXException("人员名册：单元格引用无效。");
            }
            int row = parsePositiveInt(reference.substring(index), "单元格行号");
            if (row != expectedRow) {
                throw new SAXException("人员名册：单元格行号与所在行不一致。");
            }
            return column;
        }

        private int parsePositiveInt(String raw, String label) throws SAXException {
            int value = parsePositiveOrZeroInt(raw, label);
            if (value < 1) {
                throw new SAXException("人员名册：" + label + "无效。");
            }
            return value;
        }

        private int parsePositiveOrZeroInt(String raw, String label) throws SAXException {
            try {
                int value = Integer.parseInt(raw.strip());
                if (value < 0) {
                    throw new NumberFormatException();
                }
                return value;
            } catch (NumberFormatException exception) {
                throw new SAXException("人员名册：" + label + "无效。");
            }
        }
    }
}
