package com.github.sergosar.rtfchanger.table;

import com.github.sergosar.rtfchanger.tree.RtfControlWord;
import com.github.sergosar.rtfchanger.tree.RtfGroup;
import com.github.sergosar.rtfchanger.tree.RtfNode;

import java.util.ArrayList;
import java.util.List;
import java.util.stream.Collectors;

/**
 * Строка таблицы: фрагмент плоского потока от \trowd до \row
 * (или до следующего \trowd, если \row отсутствует).
 *
 * <p>Модифицирующие операции доступны только для «самодостаточных» строк —
 * тех, чьи узлы образуют непрерывный диапазон детей одной группы.
 */
public final class RtfTableRow {

    private final List<FlatScanner.FlatNode> span;
    private final List<RtfTableCell> cells;
    private final List<Integer> cellxBoundaries;

    RtfTableRow(List<FlatScanner.FlatNode> span, List<RtfTableCell> cells, List<Integer> cellxBoundaries) {
        this.span = span;
        this.cells = cells;
        this.cellxBoundaries = cellxBoundaries;
    }

    public int cellCount() {
        return cells.size();
    }

    public RtfTableCell cell(int index) {
        return cells.get(index);
    }

    public List<RtfTableCell> cells() {
        return cells;
    }

    /** Границы колонок из \cellxN определения строки. */
    public List<Integer> cellxBoundaries() {
        return cellxBoundaries;
    }

    /** Листовые узлы строки в порядке документа. */
    public List<RtfNode> nodes() {
        return span.stream().map(FlatScanner.FlatNode::node).collect(Collectors.toList());
    }

    /** Текст строки: тексты ячеек через « | ». */
    public String text() {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < cells.size(); i++) {
            if (i > 0) {
                sb.append(" | ");
            }
            sb.append(cells.get(i).text());
        }
        return sb.toString();
    }

    /**
     * true, если все узлы строки — непрерывный диапазон детей одной группы.
     * Только такие строки можно клонировать и удалять.
     */
    public boolean isSelfContained() {
        if (span.isEmpty()) {
            return false;
        }
        RtfGroup parent = span.get(0).parent();
        int expected = span.get(0).indexInParent();
        for (FlatScanner.FlatNode flat : span) {
            if (flat.parent() != parent || flat.indexInParent() != expected++) {
                return false;
            }
        }
        return true;
    }

    /**
     * Клонирует строку и вставляет копию сразу после неё.
     * Если строка занимает группу целиком, клонируется группа, иначе — диапазон узлов.
     * После вызова ранее полученные модели таблиц устаревают — выполните поиск заново.
     */
    public void cloneAndInsertAfter() {
        if (!isSelfContained()) {
            throw new IllegalStateException("строка пересекает границы групп, клонирование невозможно");
        }
        RtfGroup parent = span.get(0).parent();
        int from = span.get(0).indexInParent();
        int to = span.get(span.size() - 1).indexInParent();
        boolean wholeGroup = from == 0 && to == parent.childCount() - 1 && parent.parent() != null;
        if (wholeGroup) {
            RtfGroup grand = parent.parent();
            grand.insert(grand.indexOf(parent) + 1, parent.deepCopy());
        } else {
            List<RtfNode> copies = new ArrayList<>();
            for (int i = from; i <= to; i++) {
                copies.add(parent.childAt(i).deepCopy());
            }
            parent.insertAll(to + 1, copies);
        }
    }

    /**
     * Удаляет строку из документа. Если строка занимает группу целиком,
     * удаляется вся группа, иначе — диапазон узлов строки.
     * После вызова ранее полученные модели таблиц устаревают — выполните поиск заново.
     */
    public void remove() {
        if (!isSelfContained()) {
            throw new IllegalStateException("строка пересекает границы групп, удаление невозможно");
        }
        RtfGroup parent = span.get(0).parent();
        int from = span.get(0).indexInParent();
        int to = span.get(span.size() - 1).indexInParent();
        boolean wholeGroup = from == 0 && to == parent.childCount() - 1 && parent.parent() != null;
        if (wholeGroup) {
            parent.remove();
        } else {
            for (int i = to; i >= from; i--) {
                parent.removeChildAt(i);
            }
        }
    }

    /**
     * Перенумеровывает управляющие слова \irow и \irowband строки.
     * Word использует их для отрисовки таблицы; после клонирования строк
     * индексы должны быть последовательными.
     */
    public void setRowIndex(int index) {
        for (FlatScanner.FlatNode flat : span) {
            if (flat.isControlWord("irow") || flat.isControlWord("irowband")) {
                ((RtfControlWord) flat.node()).setParam(index);
            }
        }
    }

    @Override
    public String toString() {
        return "RtfTableRow{" + text() + "}";
    }
}
