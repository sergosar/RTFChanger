package com.github.sergosar.rtfchanger.table;

import com.github.sergosar.rtfchanger.tree.RtfDocument;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.charset.Charset;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class TableFinderTest {

    private static final Charset CP1251 = Charset.forName("windows-1251");

    private RtfDocument doc(String source) {
        return RtfDocument.parse(source.getBytes(CP1251));
    }

    @Test
    void findsSingleRowTable() {
        RtfDocument doc = doc("{\\rtf1\\trowd\\trleft0\\cellx1000\\cellx2000"
                + "\\intbl A\\cell\\intbl B\\cell\\row}");
        List<RtfTable> tables = doc.tables();
        assertEquals(1, tables.size());
        RtfTable table = tables.get(0);
        assertEquals(1, table.rowCount());
        assertEquals(2, table.row(0).cellCount());
        assertEquals("A", table.cell(0, 0).text());
        assertEquals("B", table.cell(0, 1).text());
        assertEquals(List.of(1000, 2000), table.row(0).cellxBoundaries());
    }

    @Test
    void adjacentRowsFormOneTable() {
        String row = "\\trowd\\cellx1000\\intbl X\\cell\\row";
        RtfDocument doc = doc("{\\rtf1" + row + row + "}");
        List<RtfTable> tables = doc.tables();
        assertEquals(1, tables.size());
        assertEquals(2, tables.get(0).rowCount());
    }

    @Test
    void paragraphBreaksTable() {
        String row = "\\trowd\\cellx1000\\intbl X\\cell\\row";
        RtfDocument doc = doc("{\\rtf1" + row + "\\par" + row + "}");
        assertEquals(2, doc.tables().size(), "строки, разделённые \\par, — разные таблицы");
    }

    @Test
    void cellTextComesFromNestedGroups() {
        RtfDocument doc = doc("{\\rtf1\\trowd\\cellx1000{\\pard\\intbl A1\\cell}\\row}");
        assertEquals("A1", doc.tables().get(0).cell(0, 0).text());
    }

    @Test
    void findsTotalsInRealTemplate() throws IOException {
        RtfDocument doc = RtfDocument.parse(Path.of("src/test/resources/samples/accounts_51_52.rtf"));
        List<RtfTable> tables = doc.tables();
        assertTrue(tables.size() >= 1, "таблицы должны быть найдены");
        boolean totalsFound = tables.stream()
                .flatMap(t -> t.rows().stream())
                .flatMap(r -> r.cells().stream())
                .anyMatch(c -> c.text().contains("ИТОГО"));
        assertTrue(totalsFound, "ячейка с 'ИТОГО' не найдена");
    }

    @Test
    void rowWrappedInGroupIsSelfContained() {
        RtfDocument doc = doc("{\\rtf1{\\trowd\\cellx1000\\intbl X\\cell\\row}}");
        RtfTable table = doc.tables().get(0);
        assertEquals(1, table.rowCount());
        assertTrue(table.row(0).isSelfContained());
    }

    @Test
    void implicitRowEndAtNextTrowd() {
        // первая строка без \row: закрывается следующим \trowd; преамбула
        // внутри группы (\fs16) до \trowd относится ещё к первой строке
        RtfDocument doc = doc("{\\rtf1\\trowd\\cellx1000\\intbl A\\cell"
                + "{\\fs16\\trowd\\cellx1000\\intbl B\\cell\\row}}");
        RtfTable table = doc.tables().get(0);
        assertEquals(2, table.rowCount());
        assertEquals("A", table.row(0).cell(0).text());
        assertEquals("B", table.row(1).cell(0).text());
        assertTrue(!table.row(0).isSelfContained(),
                "строка, пересекающая границы групп, не должна быть самодостаточной");
        assertTrue(table.row(1).isSelfContained());
    }

    @Test
    void cloneDuplicatesRowInOutput() {
        RtfDocument doc = doc("{\\rtf1{\\trowd\\irow0\\cellx1000\\intbl X\\cell\\row}}");
        doc.tables().get(0).row(0).cloneAndInsertAfter();
        RtfDocument reparsed = RtfDocument.parse(doc.toBytes());
        assertEquals(1, reparsed.tables().size());
        assertEquals(2, reparsed.tables().get(0).rowCount());
        assertEquals("X", reparsed.tables().get(0).row(1).cell(0).text());
    }

    @Test
    void diagnosticsOnAllSamples() throws IOException {
        try (var stream = Files.walk(Path.of("src/test/resources/samples"))) {
            List<Path> files = stream.filter(Files::isRegularFile).sorted()
                    .collect(java.util.stream.Collectors.toList());
            for (Path file : files) {
                RtfDocument doc = RtfDocument.parse(Files.readAllBytes(file));
                List<RtfTable> tables = doc.tables();
                int rows = tables.stream().mapToInt(RtfTable::rowCount).sum();
                int cells = tables.stream().flatMap(t -> t.rows().stream())
                        .mapToInt(RtfTableRow::cellCount).sum();
                System.out.printf("%-40s таблиц: %2d, строк: %3d, ячеек: %4d%n",
                        file.getFileName(), tables.size(), rows, cells);
            }
        }
    }
}
