package com.github.sergosar.rtfchanger.table;

import com.github.sergosar.rtfchanger.tree.RtfControlWord;
import com.github.sergosar.rtfchanger.tree.RtfGroup;
import com.github.sergosar.rtfchanger.tree.RtfNode;

import java.util.ArrayList;
import java.util.List;

/**
 * Плоский поток листовых узлов документа в порядке следования.
 *
 * <p>Структурные управляющие слова таблиц ({@code \trowd}, {@code \cell},
 * {@code \row}) действуют независимо от вложенности групп — группы ограничивают
 * только форматирование. Поэтому таблицы распознаются по плоскому потоку листьев;
 * destination-группы в поток не попадают.
 */
final class FlatScanner {

    /** Листовой узел с позицией в дереве на момент сканирования (снимок). */
    static final class FlatNode {
        private final RtfNode node;
        private final RtfGroup parent;
        private final int indexInParent;

        FlatNode(RtfNode node, RtfGroup parent, int indexInParent) {
            this.node = node;
            this.parent = parent;
            this.indexInParent = indexInParent;
        }

        RtfNode node() {
            return node;
        }

        RtfGroup parent() {
            return parent;
        }

        int indexInParent() {
            return indexInParent;
        }

        boolean isControlWord(String word) {
            return node instanceof RtfControlWord && word.equals(((RtfControlWord) node).word());
        }
    }

    private FlatScanner() {
    }

    static List<FlatNode> scan(RtfGroup root) {
        List<FlatNode> result = new ArrayList<>();
        collect(root, result);
        return result;
    }

    private static void collect(RtfGroup group, List<FlatNode> out) {
        if (group.isDestination()) {
            return;
        }
        List<RtfNode> children = group.children();
        for (int i = 0; i < children.size(); i++) {
            RtfNode child = children.get(i);
            if (child instanceof RtfGroup) {
                collect((RtfGroup) child, out);
            } else {
                out.add(new FlatNode(child, group, i));
            }
        }
    }
}
