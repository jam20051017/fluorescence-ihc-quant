import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.zip.*;

/** 极简 xlsx 生成器（无第三方依赖）：一行表头 + 数据，表头加粗底色。 */
public class Xlsx {

    static String esc(String s) {
        if (s == null) return "";
        StringBuilder b = new StringBuilder();
        for (char c : s.toCharArray()) {
            switch (c) {
                case '&': b.append("&amp;"); break;
                case '<': b.append("&lt;"); break;
                case '>': b.append("&gt;"); break;
                case '"': b.append("&quot;"); break;
                default:
                    if (c < 0x20) b.append(' ');
                    else b.append(c);
            }
        }
        return b.toString();
    }

    static String col(int i) {
        StringBuilder s = new StringBuilder();
        i++;
        while (i > 0) {
            int r = (i - 1) % 26;
            s.insert(0, (char) ('A' + r));
            i = (i - 1) / 26;
        }
        return s.toString();
    }

    static boolean isNum(String v) {
        if (v == null || v.isEmpty()) return false;
        if (v.startsWith("0") && v.length() > 1 && !v.contains(".")) return false;
        try { Double.parseDouble(v); return true; } catch (Exception e) { return false; }
    }

    public static byte[] build(List<String[]> rows, String sheetName) throws IOException {
        ByteArrayOutputStream bos = new ByteArrayOutputStream();
        ZipOutputStream zos = new ZipOutputStream(bos, StandardCharsets.UTF_8);

        StringBuilder sd = new StringBuilder();
        for (int r = 0; r < rows.size(); r++) {
            String[] row = rows.get(r);
            sd.append("<row r=\"").append(r + 1).append("\"")
              .append(r == 0 ? " ht=\"26\" customHeight=\"1\"" : "").append(">");
            for (int c = 0; c < row.length; c++) {
                String ref = col(c) + (r + 1);
                String v = row[c];
                int style = r == 0 ? 1 : 0;
                if (v != null && v.startsWith("=")) {
                    // 公式：模板 E 列就是 =C2/D2
                    sd.append("<c r=\"").append(ref).append("\" s=\"").append(style)
                      .append("\"><f>").append(esc(v.substring(1))).append("</f></c>");
                } else if (isNum(v)) {
                    sd.append("<c r=\"").append(ref).append("\" s=\"").append(style)
                      .append("\"><v>").append(v).append("</v></c>");
                } else if (v.isEmpty()) {
                    sd.append("<c r=\"").append(ref).append("\" s=\"").append(style).append("\"/>");
                } else {
                    sd.append("<c r=\"").append(ref).append("\" s=\"").append(style)
                      .append("\" t=\"inlineStr\"><is><t>").append(esc(v)).append("</t></is></c>");
                }
            }
            sd.append("</row>");
        }

        StringBuilder cols = new StringBuilder("<cols>");
        int ncol = rows.isEmpty() ? 0 : rows.get(0).length;
        for (int c = 0; c < ncol; c++) {
            cols.append("<col min=\"").append(c + 1).append("\" max=\"").append(c + 1)
                .append("\" width=\"18\" customWidth=\"1\"/>");
        }
        cols.append("</cols>");

        String sheet = "<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?>"
                + "<worksheet xmlns=\"http://schemas.openxmlformats.org/spreadsheetml/2006/main\""
                + " xmlns:r=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships\">"
                + "<sheetPr><pageSetUpPr fitToPage=\"1\"/></sheetPr><sheetViews><sheetView workbookViewId=\"0\">"
                + "<pane ySplit=\"1\" topLeftCell=\"A2\" activePane=\"bottomLeft\" state=\"frozen\"/>"
                + "</sheetView></sheetViews><sheetFormatPr defaultRowHeight=\"18\"/>"
                + cols + "<sheetData>" + sd + "</sheetData></worksheet>";

        String styles = "<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?>"
                + "<styleSheet xmlns=\"http://schemas.openxmlformats.org/spreadsheetml/2006/main\">"
                + "<fonts count=\"2\">"
                + "<font><sz val=\"11\"/><name val=\"微软雅黑\"/></font>"
                + "<font><b/><sz val=\"11\"/><color rgb=\"FF1F3864\"/><name val=\"微软雅黑\"/></font>"
                + "</fonts>"
                + "<fills count=\"3\">"
                + "<fill><patternFill patternType=\"none\"/></fill>"
                + "<fill><patternFill patternType=\"gray125\"/></fill>"
                + "<fill><patternFill patternType=\"solid\"><fgColor rgb=\"FFDCE6F1\"/><bgColor indexed=\"64\"/></patternFill></fill>"
                + "</fills>"
                + "<borders count=\"2\"><border/><border>"
                + "<left style=\"thin\"><color rgb=\"FFBFBFBF\"/></left>"
                + "<right style=\"thin\"><color rgb=\"FFBFBFBF\"/></right>"
                + "<top style=\"thin\"><color rgb=\"FFBFBFBF\"/></top>"
                + "<bottom style=\"thin\"><color rgb=\"FFBFBFBF\"/></bottom></border></borders>"
                + "<cellStyleXfs count=\"1\"><xf numFmtId=\"0\" fontId=\"0\" fillId=\"0\" borderId=\"0\"/></cellStyleXfs>"
                + "<cellXfs count=\"2\">"
                + "<xf numFmtId=\"0\" fontId=\"0\" fillId=\"0\" borderId=\"1\" xfId=\"0\" applyBorder=\"1\"/>"
                + "<xf numFmtId=\"0\" fontId=\"1\" fillId=\"2\" borderId=\"1\" xfId=\"0\""
                + " applyFont=\"1\" applyFill=\"1\" applyBorder=\"1\" applyAlignment=\"1\">"
                + "<alignment horizontal=\"center\" vertical=\"center\"/></xf>"
                + "</cellXfs>"
                + "<cellStyles count=\"1\"><cellStyle name=\"Normal\" xfId=\"0\" builtinId=\"0\"/></cellStyles>"
                + "</styleSheet>";

        String wb = "<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?>"
                + "<workbook xmlns=\"http://schemas.openxmlformats.org/spreadsheetml/2006/main\""
                + " xmlns:r=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships\">"
                + "<sheets><sheet name=\"" + esc(sheetName) + "\" sheetId=\"1\" r:id=\"rId1\"/></sheets></workbook>";

        String wbRels = "<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?>"
                + "<Relationships xmlns=\"http://schemas.openxmlformats.org/package/2006/relationships\">"
                + "<Relationship Id=\"rId1\" Type=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships/worksheet\" Target=\"worksheets/sheet1.xml\"/>"
                + "<Relationship Id=\"rId2\" Type=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships/styles\" Target=\"styles.xml\"/>"
                + "</Relationships>";

        String rels = "<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?>"
                + "<Relationships xmlns=\"http://schemas.openxmlformats.org/package/2006/relationships\">"
                + "<Relationship Id=\"rId1\" Type=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships/officeDocument\" Target=\"xl/workbook.xml\"/>"
                + "</Relationships>";

        String ct = "<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?>"
                + "<Types xmlns=\"http://schemas.openxmlformats.org/package/2006/content-types\">"
                + "<Default Extension=\"rels\" ContentType=\"application/vnd.openxmlformats-package.relationships+xml\"/>"
                + "<Default Extension=\"xml\" ContentType=\"application/xml\"/>"
                + "<Override PartName=\"/xl/workbook.xml\" ContentType=\"application/vnd.openxmlformats-officedocument.spreadsheetml.sheet.main+xml\"/>"
                + "<Override PartName=\"/xl/worksheets/sheet1.xml\" ContentType=\"application/vnd.openxmlformats-officedocument.spreadsheetml.worksheet+xml\"/>"
                + "<Override PartName=\"/xl/styles.xml\" ContentType=\"application/vnd.openxmlformats-officedocument.spreadsheetml.styles+xml\"/>"
                + "</Types>";

        put(zos, "[Content_Types].xml", ct);
        put(zos, "_rels/.rels", rels);
        put(zos, "xl/workbook.xml", wb);
        put(zos, "xl/_rels/workbook.xml.rels", wbRels);
        put(zos, "xl/styles.xml", styles);
        put(zos, "xl/worksheets/sheet1.xml", sheet);
        zos.close();
        return bos.toByteArray();
    }

    static void put(ZipOutputStream zos, String name, String content) throws IOException {
        zos.putNextEntry(new ZipEntry(name));
        zos.write(content.getBytes(StandardCharsets.UTF_8));
        zos.closeEntry();
    }
}
