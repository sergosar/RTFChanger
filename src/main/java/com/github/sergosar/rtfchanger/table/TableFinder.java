package com.github.sergosar.rtfchanger.table;

import com.github.sergosar.rtfchanger.tree.RtfControlWord;
import com.github.sergosar.rtfchanger.tree.RtfGroup;
import com.github.sergosar.rtfchanger.tree.RtfNode;
import com.github.sergosar.rtfchanger.tree.RtfText;

import java.nio.charset.Charset;
import java.util.ArrayList;
import java.util.List;

/**
 * Находит таблицы по плоскому потоку листовых узлов (см. {@link FlatScanner}).
 *
 * <p>Автомат: {@code \trowd} открывает строку (неявно закрывая предыдущую),
 * {@code \cell} закрывает ячейку, {@code \row} закрывает строку. Строки,
 * между которыми нет {@code \par} и видимого текста, образуют одну таблицу.
 *
 * <p>Ограничение: вложенные таблицы (внутри ячеек) не поддерживаются —
 * их {@code \trowd} закроет внешнюю строку.
 */
public final class TableFinder {

    private TableFinder() {
    }

    public static List<RtfTable> findTables(RtfGroup root, Charset charset) {
        List<FlatScanner.FlatNode> leaves = FlatScanner.scan(root);
        List<RtfTable> tables = new ArrayList<>();
        List<RtfTableRow> currentRows = new ArrayList<>();

        List<FlatScanner.FlatNode> rowSpan = null;
        List<List<FlatScanner.FlatNode>> cellSpans = null;
        List<FlatScanner.FlatNode> cellCurrent = null;
        int rowStart = -1;
        int previousRowEnd = -1;

        for (int i = 0; i < leaves.size(); i++) {
            FlatScanner.FlatNode flat = leaves.get(i);
            if (flat.isControlWord("trowd")) {
                if (rowSpan != null) {
                    appendRow(tables, currentRows, leaves,
                            buildRow(rowSpan, cellSpans, charset), rowStart, previousRowEnd);
                    previousRowEnd = i - 1;
                }
                rowSpan = new ArrayList<>();
                cellSpans = new ArrayList<>();
                cellCurrent = new ArrayList<>();
                rowStart = i;
                rowSpan.add(flat);
            } else if (rowSpan != null) {
                rowSpan.add(flat);
                if (flat.isControlWord("cell")) {
                    cellCurrent.add(flat);
                    cellSpans.add(cellCurrent);
                    cellCurrent = new ArrayList<>();
                } else {
                    cellCurrent.add(flat);
                }
                if (flat.isControlWord("row")) {
                    appendRow(tables, currentRows, leaves,
                            buildRow(rowSpan, cellSpans, charset), rowStart, previousRowEnd);
                    previousRowEnd = i;
                    rowSpan = null;
                    cellSpans = null;
                    cellCurrent = null;
                    rowStart = -1;
                }
            }
        }
        if (rowSpan != null) {
            appendRow(tables, currentRows, leaves,
                    buildRow(rowSpan, cellSpans, charset), rowStart, previousRowEnd);
        }
        if (!currentRows.isEmpty()) {
            tables.add(new RtfTable(currentRows));
        }
        return tables;
    }

    private static void appendRow(List<RtfTable> tables, List<RtfTableRow> currentRows,
                                  List<FlatScanner.FlatNode> leaves, RtfTableRow row,
                                  int rowStart, int previousRowEnd) {
        if (!currentRows.isEmpty() && !onlyIgnorableBetween(leaves, previousRowEnd + 1, rowStart)) {
            tables.add(new RtfTable(new ArrayList<>(currentRows)));
            currentRows.clear();
        }
        currentRows.add(row);
    }

    private static boolean onlyIgnorableBetween(List<FlatScanner.FlatNode> leaves, int from, int to) {
        for (int i = Math.max(0, from); i < to; i++) {
            FlatScanner.FlatNode flat = leaves.get(i);
            if (flat.isControlWord("par")) {
                return false;
            }
            RtfNode node = flat.node();
            if (node instanceof RtfText) {
                String text = ((RtfText) node).decode(java.nio.charset.StandardCharsets.US_ASCII);
                if (!text.isBlank()) {
                    return false;
                }
            } else if (!(node instanceof RtfControlWord)) {
                return false;
            }
        }
        return true;
    }

    private static RtfTableRow buildRow(List<FlatScanner.FlatNode> rowSpan,
                                        List<List<FlatScanner.FlatNode>> cellSpans,
                                        Charset charset) {
        List<RtfTableCell> cells = new ArrayList<>();
        for (int i = 0; i < cellSpans.size(); i++) {
            cells.add(new RtfTableCell(cellSpans.get(i), i, charset));
        }
        List<Integer> cellxBoundaries = new ArrayList<>();
        for (FlatScanner.FlatNode flat : rowSpan) {
            if (flat.isControlWord("cellx")) {
                Integer param = ((RtfControlWord) flat.node()).param();
                if (param != null) {
                    cellxBoundaries.add(param);
                }
            }
        }
        return new RtfTableRow(new ArrayList<>(rowSpan), cells, cellxBoundaries);
    }
}
