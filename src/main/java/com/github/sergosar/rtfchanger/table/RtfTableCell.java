package com.github.sergosar.rtfchanger.table;

import com.github.sergosar.rtfchanger.text.TextIndex;
import com.github.sergosar.rtfchanger.tree.RtfGroup;
import com.github.sergosar.rtfchanger.tree.RtfNode;
import com.github.sergosar.rtfchanger.tree.RtfText;

import java.nio.charset.Charset;
import java.util.List;

/**
 * Ячейка таблицы: фрагмент плоского потока, завершающийся управляющим словом \cell.
 */
public final class RtfTableCell {

    private final List<FlatScanner.FlatNode> span;
    private final int columnIndex;
    private final Charset charset;

    RtfTableCell(List<FlatScanner.FlatNode> span, int columnIndex, Charset charset) {
        this.span = span;
        this.columnIndex = columnIndex;
        this.charset = charset;
    }

    /** Номер колонки (с нуля). */
    public int columnIndex() {
        return columnIndex;
    }

    /** Листовые узлы ячейки, включая завершающий \cell. */
    public List<RtfNode> nodes() {
        return span.stream().map(FlatScanner.FlatNode::node)
                .collect(java.util.stream.Collectors.toList());
    }

    /** Логический текст ячейки без меток конца ячейки. */
    public String text() {
        String text = new TextIndex(nodes(), charset).text();
        int end = text.length();
        while (end > 0 && (text.charAt(end - 1) == TextIndex.CELL_MARK
                || Character.isWhitespace(text.charAt(end - 1)))) {
            end--;
        }
        int start = 0;
        while (start < end && Character.isWhitespace(text.charAt(start))) {
            start++;
        }
        return text.substring(start, end);
    }

    /**
     * Заменяет текст ячейки, сохраняя форматирование первого текстового
     * фрагмента. Если ячейка пуста, текст вставляется перед завершающим \cell
     * и наследует действующее в ячейке форматирование. Внутренние разрывы
     * параграфов ячейки при замене удаляются.
     */
    public void setText(String newText) {
        TextIndex index = new TextIndex(nodes(), charset);
        String current = index.text();
        int cellMark = current.indexOf(TextIndex.CELL_MARK);
        int textEnd = cellMark >= 0 ? cellMark : current.length();
        if (textEnd > 0) {
            index.replace(0, textEnd, newText);
        } else {
            insertBeforeCellMark(newText);
        }
    }

    private void insertBeforeCellMark(String newText) {
        for (int i = span.size() - 1; i >= 0; i--) {
            FlatScanner.FlatNode flat = span.get(i);
            if (flat.isControlWord("cell")) {
                RtfGroup parent = flat.parent();
                parent.insert(parent.indexOf(flat.node()), new RtfText(newText, charset));
                return;
            }
        }
        throw new IllegalStateException("в ячейке нет завершающего \\cell — вставка текста невозможна");
    }

    @Override
    public String toString() {
        return "RtfTableCell[" + columnIndex + "] '" + text() + "'";
    }
}
