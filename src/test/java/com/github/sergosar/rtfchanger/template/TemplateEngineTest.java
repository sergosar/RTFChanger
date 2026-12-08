package com.github.sergosar.rtfchanger.template;

import com.github.sergosar.rtfchanger.table.RtfTable;
import com.github.sergosar.rtfchanger.tree.RtfDocument;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.lang.reflect.Proxy;
import java.nio.charset.Charset;
import java.nio.file.Path;
import java.sql.ResultSet;
import java.sql.ResultSetMetaData;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class TemplateEngineTest {

    private static final Charset CP1251 = Charset.forName("windows-1251");

    private static byte[] rtf(String body) {
        return ("{\\rtf1\\ansicpg1251 " + body + "}").getBytes(CP1251);
    }

    private static List<String> rowTexts(RtfDocument doc) {
        return doc.tables().stream()
                .flatMap(t -> t.rows().stream())
                .map(r -> r.text())
                .collect(Collectors.toList());
    }

    @Test
    void scanRepeatsTableRow() {
        byte[] tpl = rtf("\\trowd\\cellx2000\\intbl Товар\\cell\\row"
                + "\\\\Scan(g)\\\\\\par"
                + "{\\trowd\\irow1\\cellx2000\\intbl \\\\g.name\\\\\\cell\\row}"
                + "\\\\EndScan(g)\\\\\\par");
        RtfTemplate template = RtfTemplate.parse(tpl)
                .dataProvider(new MapDataProvider(Map.of("g", List.of(
                        Map.of("name", "Хлеб"),
                        Map.of("name", "Молоко")))))
                .fill();

        RtfDocument result = RtfDocument.parse(template.toBytes());
        assertEquals(List.of("Товар", "Хлеб", "Молоко"), rowTexts(result));
        assertFalse(result.plainText().contains("Scan"), "маркеры должны быть удалены");
    }

    @Test
    void emptyDataSetRemovesBlock() {
        byte[] tpl = rtf("\\trowd\\cellx2000\\intbl Заголовок\\cell\\row"
                + "\\\\Scan(g)\\\\\\par"
                + "{\\trowd\\cellx2000\\intbl \\\\g.name\\\\\\cell\\row}"
                + "\\\\EndScan(g)\\\\\\par");
        RtfTemplate template = RtfTemplate.parse(tpl)
                .dataProvider(new MapDataProvider(Map.of()))
                .fill();

        RtfDocument result = RtfDocument.parse(template.toBytes());
        assertEquals(List.of("Заголовок"), rowTexts(result));
        assertFalse(result.plainText().contains("Scan"));
    }

    @Test
    void nestedScansRepeatInsideEachOuterRecord() {
        byte[] tpl = rtf("\\\\Scan(g)\\\\\\par"
                + "{\\trowd\\cellx1000\\intbl G:\\\\g.name\\\\\\cell\\row}"
                + "\\\\Scan(t)\\\\\\par"
                + "{\\trowd\\cellx1000\\intbl T:\\\\t.val\\\\\\cell\\row}"
                + "\\\\EndScan(t)\\\\\\par"
                + "\\\\EndScan(g)\\\\\\par");
        RtfTemplate template = RtfTemplate.parse(tpl)
                .dataProvider(new MapDataProvider(Map.of(
                        "g", List.of(Map.of("name", "1"), Map.of("name", "2")),
                        "t", List.of(Map.of("val", "a"), Map.of("val", "b")))))
                .fill();

        assertEquals(List.of("G:1", "T:a", "T:b", "G:2", "T:a", "T:b"),
                rowTexts(RtfDocument.parse(template.toBytes())));
    }

    @Test
    void masterDetailThroughProviderContext() {
        byte[] tpl = rtf("\\\\Scan(g)\\\\\\par"
                + "{\\trowd\\cellx1000\\intbl G:\\\\g.name\\\\\\cell\\row}"
                + "\\\\Scan(t)\\\\\\par"
                + "{\\trowd\\cellx1000\\intbl T:\\\\t.val\\\\\\cell\\row}"
                + "\\\\EndScan(t)\\\\\\par"
                + "\\\\EndScan(g)\\\\\\par");
        RtfDataProvider provider = (dataSet, outer) -> {
            if (dataSet.equals("g")) {
                return List.of(Map.<String, Object>of("name", "Б1", "key", "k1"),
                        Map.<String, Object>of("name", "Б2", "key", "k2"));
            }
            if (dataSet.equals("t")) {
                String key = (String) outer.get(outer.size() - 1).get("key");
                return List.of(Map.<String, Object>of("gkey", "k1", "val", "A1"),
                                Map.<String, Object>of("gkey", "k1", "val", "A2"),
                                Map.<String, Object>of("gkey", "k2", "val", "B1"))
                        .stream().filter(r -> key.equals(r.get("gkey"))).collect(Collectors.toList());
            }
            return List.of();
        };
        RtfTemplate template = RtfTemplate.parse(tpl).dataProvider(provider).fill();

        assertEquals(List.of("G:Б1", "T:A1", "T:A2", "G:Б2", "T:B1"),
                rowTexts(RtfDocument.parse(template.toBytes())));
    }

    @Test
    void scalarFieldsAreFilled() {
        byte[] tpl = rtf("Платёжное поручение № \\\\a.sNumb\\\\ от сегодня");
        RtfTemplate template = RtfTemplate.parse(tpl).field("a.sNumb", "77").fill();
        assertEquals("Платёжное поручение № 77 от сегодня",
                RtfDocument.parse(template.toBytes()).plainText().trim());
    }

    @Test
    void dotlessScalarFieldsAreFilled() {
        byte[] tpl = rtf("Реестр на \\\\PayDirList_Repdate\\\\ (лист \\\\Sheet.No\\\\)");
        RtfTemplate template = RtfTemplate.parse(tpl)
                .field("PayDirList_Repdate", "11.02.2025")
                .field("Sheet.No", "3")
                .fill();
        assertEquals("Реестр на 11.02.2025 (лист 3)",
                RtfDocument.parse(template.toBytes()).plainText().trim());
    }

    @Test
    void resultSetProviderFeedsScan() {
        byte[] tpl = rtf("\\\\Scan(g)\\\\\\par"
                + "{\\trowd\\cellx1000\\intbl \\\\g.name\\\\ = \\\\g.qty\\\\\\cell\\row}"
                + "\\\\EndScan(g)\\\\\\par");
        ResultSet rs = fakeResultSet(
                new String[]{"NAME", "QTY"},
                new Object[][]{{"Гвозди", 100}, {"Шурупы", 250}});
        RtfTemplate template = RtfTemplate.parse(tpl)
                .dataProvider(new ResultSetDataProvider(Map.of("g", rs)))
                .fill();

        assertEquals(List.of("Гвозди = 100", "Шурупы = 250"),
                rowTexts(RtfDocument.parse(template.toBytes())));
    }

    @Test
    void fillsRealNestedTemplate() throws IOException {
        Map<String, List<Map<String, Object>>> data = Map.of(
                "bank55it", List.of(Map.of("oin", "ВХ-ИТОГО", "deb", "Д-ИТОГО",
                        "cred", "К-ИТОГО", "oout", "ВЫХ-ИТОГО")),
                "bank55", List.of(
                        Map.of("hl", "БАНК ПЕРВЫЙ", "oin", "1", "deb", "2", "cred", "3", "oout", "4"),
                        Map.of("hl", "БАНК ВТОРОЙ", "oin", "5", "deb", "6", "cred", "7", "oout", "8")),
                "bank55vn", List.of(Map.of("hl", "ВНУТР", "oin", "в1", "deb", "в2",
                        "cred", "в3", "oout", "в4")),
                "bank55fl", List.of(Map.of("hl", "ФИЗЛ", "oin", "ф1", "deb", "ф2",
                        "cred", "ф3", "oout", "ф4")),
                "acc55", List.of(
                        Map.of("ba", "СЧЁТ-А", "ostin", "1", "deb", "2", "cred", "3", "ostout", "4"),
                        Map.of("ba", "СЧЁТ-Б", "ostin", "5", "deb", "6", "cred", "7", "ostout", "8"),
                        Map.of("ba", "СЧЁТ-В", "ostin", "9", "deb", "10", "cred", "11", "ostout", "12")));

        RtfTemplate template = RtfTemplate.parse(
                Path.of("src/test/resources/samples/accounts_51_52.rtf"))
                .dataProvider(new MapDataProvider(data))
                .fill();

        String text = RtfDocument.parse(template.toBytes()).plainText();
        assertTrue(text.contains("БАНК ПЕРВЫЙ"), "первая запись внешнего цикла");
        assertTrue(text.contains("БАНК ВТОРОЙ"), "вторая запись внешнего цикла");
        assertEquals(2, countOccurrences(text, "СЧЁТ-А"),
                "внутренний цикл переигрывается на каждой внешней итерации");
        assertTrue(text.contains("ВХ-ИТОГО"), "итоги заполнены как скаляры из первой записи");
        assertFalse(text.contains("Scan("), "маркеры циклов удалены");
        assertFalse(text.contains("Bank55"), "все поля bank55 разрешены");
        assertFalse(text.contains("acc55"), "все поля acc55 разрешены");
    }

    private static int countOccurrences(String text, String needle) {
        int count = 0;
        for (int idx = 0; (idx = text.indexOf(needle, idx)) >= 0; idx += needle.length()) {
            count++;
        }
        return count;
    }

    static ResultSet fakeResultSet(String[] columns, Object[][] rows) {
        AtomicInteger position = new AtomicInteger(-1);
        ResultSetMetaData meta = (ResultSetMetaData) Proxy.newProxyInstance(
                TemplateEngineTest.class.getClassLoader(),
                new Class<?>[]{ResultSetMetaData.class},
                (proxy, method, args) -> {
                    switch (method.getName()) {
                        case "getColumnCount": return columns.length;
                        case "getColumnLabel":
                        case "getColumnName": return columns[(Integer) args[0] - 1];
                        default: throw new UnsupportedOperationException(method.getName());
                    }
                });
        return (ResultSet) Proxy.newProxyInstance(
                TemplateEngineTest.class.getClassLoader(),
                new Class<?>[]{ResultSet.class},
                (proxy, method, args) -> {
                    switch (method.getName()) {
                        case "getMetaData": return meta;
                        case "next": return position.incrementAndGet() < rows.length;
                        case "getObject": return rows[position.get()][(Integer) args[0] - 1];
                        default: throw new UnsupportedOperationException(method.getName());
                    }
                });
    }
}
