package com.github.sergosar.rtfchanger.table;

import java.util.List;

/**
 * Таблица — последовательность строк \trowd…\row в одной родительской группе.
 */
public final class RtfTable {

    private final List<RtfTableRow> rows;

    RtfTable(List<RtfTableRow> rows) {
        this.rows = rows;
    }

    public int rowCount() {
        return rows.size();
    }

    public RtfTableRow row(int index) {
        return rows.get(index);
    }

    public List<RtfTableRow> rows() {
        return rows;
    }

    public RtfTableCell cell(int rowIndex, int columnIndex) {
        return rows.get(rowIndex).cell(columnIndex);
    }

    @Override
    public String toString() {
        return "RtfTable{строк: " + rows.size() + "}";
    }
}
