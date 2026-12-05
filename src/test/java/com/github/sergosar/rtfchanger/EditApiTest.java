package com.github.sergosar.rtfchanger;

import com.github.sergosar.rtfchanger.table.RtfTable;
import com.github.sergosar.rtfchanger.tree.RtfControlWord;
import com.github.sergosar.rtfchanger.tree.RtfDocument;
import com.github.sergosar.rtfchanger.tree.RtfNode;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.charset.Charset;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class EditApiTest {

    private static final Charset CP1251 = Charset.forName("windows-1251");

    private RtfDocument doc(String source) {
        return RtfDocument.parse(source.getBytes(CP1251));
    }

    private RtfDocument reparse(RtfDocument doc) {
        return RtfDocument.parse(doc.toBytes());
    }

    @Test
    void replaceTextReplacesAllOccurrences() {
        RtfDocument doc = doc("{\\rtf1\\ansicpg1251 Кот сидит. {\\b Кот} спит.}");
        int count = doc.replaceText("Кот", "Пёс");
        assertEquals(2, count);
        assertEquals("Пёс сидит. Пёс спит.", reparse(doc).plainText());
        assertTrue(new String(doc.toBytes(), CP1251).contains("{\\b "),
                "форматирование неизменённых частей сохраняется");
    }

    @Test
    void replaceTextWithoutMatchKeepsDocumentByteExact() throws IOException {
        byte[] source = Files.readAllBytes(Path.of("src/test/resources/samples/payment_order.rtf"));
        RtfDocument doc = RtfDocument.parse(source);
        assertEquals(0, doc.replaceText("ТАКОГО_ТЕКСТА_НЕТ", "x"));
        assertArrayEquals(source, doc.toBytes());
    }

    @Test
    void replaceTextTerminatesWhenReplacementContainsFind() {
        RtfDocument doc = doc("{\\rtf1 a}");
        assertEquals(1, doc.replaceText("a", "aa"));
        assertEquals("aa", reparse(doc).plainText());
    }

    @Test
    void replaceTextFindsMarkerSplitAcrossGroups() {
        RtfDocument doc = doc("{\\rtf1\\ansicpg1251 \\\\Ba{\\i nk}55.oin\\\\}");
        int count = doc.replaceText("\\Bank55.oin\\", "12345,67");
        assertEquals(1, count);
        assertEquals("12345,67", reparse(doc).plainText().trim());
    }

    @Test
    void cellSetTextReplacesContent() {
        RtfDocument doc = doc("{\\rtf1\\ansicpg1251\\trowd\\cellx1000\\cellx2000"
                + "\\intbl A\\cell\\intbl {\\b B}\\cell\\row}");
        doc.tables().get(0).cell(0, 1).setText("Новое");
        RtfTable table = reparse(doc).tables().get(0);
        assertEquals("A", table.cell(0, 0).text(), "соседняя ячейка не должна измениться");
        assertEquals("Новое", table.cell(0, 1).text());
    }

    @Test
    void cellSetTextInsertsIntoEmptyCell() {
        RtfDocument doc = doc("{\\rtf1\\ansicpg1251\\trowd\\cellx1000{\\pard\\intbl\\cell}\\row}");
        doc.tables().get(0).cell(0, 0).setText("Вставлено");
        assertEquals("Вставлено", reparse(doc).tables().get(0).cell(0, 0).text());
    }

    @Test
    void rowRemoveDeletesRow() {
        String row = "\\trowd\\cellx1000\\intbl X\\cell\\row";
        String row2 = "\\trowd\\cellx1000\\intbl Y\\cell\\row";
        RtfDocument doc = doc("{\\rtf1" + row + row2 + "}");
        doc.tables().get(0).row(0).remove();
        RtfTable table = reparse(doc).tables().get(0);
        assertEquals(1, table.rowCount());
        assertEquals("Y", table.row(0).cell(0).text());
    }

    @Test
    void rowRemoveRejectsCrossBoundaryRow() {
        RtfDocument doc = doc("{\\rtf1\\trowd\\cellx1000\\intbl A\\cell"
                + "{\\fs16\\trowd\\cellx1000\\intbl B\\cell\\row}}");
        assertThrows(IllegalStateException.class, () -> doc.tables().get(0).row(0).remove());
    }

    @Test
    void clonedRowsCanBeRenumbered() {
        RtfDocument doc = doc("{\\rtf1{\\trowd\\irow0\\irowband0\\cellx1000\\intbl X\\cell\\row}}");
        doc.tables().get(0).row(0).cloneAndInsertAfter();
        doc.tables().get(0).row(0).cloneAndInsertAfter();

        RtfTable table = doc.tables().get(0);
        assertEquals(3, table.rowCount());
        for (int i = 0; i < table.rowCount(); i++) {
            table.row(i).setRowIndex(i);
        }
        List<Integer> irowParams = reparse(doc).tables().get(0).rows().stream()
                .flatMap(r -> r.nodes().stream())
                .filter(RtfControlWord.class::isInstance)
                .map(RtfControlWord.class::cast)
                .filter(cw -> "irow".equals(cw.word()))
                .map(RtfControlWord::param)
                .collect(Collectors.toList());
        assertEquals(List.of(0, 1, 2), irowParams);
    }

    @Test
    void replacesMarkerInRealTemplate() throws IOException {
        RtfDocument doc = RtfDocument.parse(Path.of("src/test/resources/samples/accounts_51_52.rtf"));
        int count = doc.replaceText("\\Bank55it.oin\\", "987654,32");
        assertEquals(1, count, "маркер \\Bank55it.oin\\ должен найтись в логическом тексте");
        RtfDocument reparsed = RtfDocument.parse(doc.toBytes());
        assertTrue(reparsed.plainText().contains("987654,32"));
        assertTrue(reparsed.plainText().contains("ИТОГО"), "остальной текст не пострадал");
    }
}
