package com.github.sergosar.rtfchanger.text;

import com.github.sergosar.rtfchanger.tree.RtfControlSymbol;
import com.github.sergosar.rtfchanger.tree.RtfControlWord;
import com.github.sergosar.rtfchanger.tree.RtfGroup;
import com.github.sergosar.rtfchanger.tree.RtfHexEscape;
import com.github.sergosar.rtfchanger.tree.RtfNode;
import com.github.sergosar.rtfchanger.tree.RtfText;

import java.nio.charset.Charset;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * Логический текст документа с привязкой каждого символа к узлу дерева.
 *
 * <p>Собирает видимый текст, игнорируя destination-группы (fonttbl, stylesheet…)
 * и служебные переводы строк в исходнике. Маркеры вида {@code \поле\} можно искать
 * в {@link #text()} обычным {@code indexOf}, даже если в источнике они разорваны
 * группами форматирования: {@link #locate(int, int)} вернёт узлы, покрывающие
 * найденный диапазон, а {@link #replace(int, int, String)} выполнит замену,
 * сохранив форматирование первого фрагмента.
 *
 * <p>После {@link #replace} индекс считается устаревшим — для дальнейшей
 * работы постройте новый.
 */
public final class TextIndex {

    private static final Map<String, Character> CHAR_WORDS = Map.ofEntries(
            Map.entry("tab", '\t'),
            Map.entry("emdash", '—'), Map.entry("endash", '–'),
            Map.entry("bullet", '•'), Map.entry("ellipsis", '…'),
            Map.entry("lquote", '‘'), Map.entry("rquote", '’'),
            Map.entry("ldblquote", '“'), Map.entry("rdblquote", '”'));

    /** Символ-метка границы ячейки/строки таблицы в логическом тексте. */
    public static final char CELL_MARK = '\u0007';
    public static final char PAR_MARK = '\n';

    private final Charset charset;
    private final String text;
    private final RtfNode[] charNode;
    private final int[] charOffset;

    private final StringBuilder textBuilder = new StringBuilder();
    private final List<RtfNode> nodeList = new ArrayList<>();
    private final List<Integer> offsetList = new ArrayList<>();
    private int skipFallback;
    private int ucValue = 1;

    public TextIndex(RtfGroup root, Charset charset) {
        this.charset = charset;
        walk(root);
        this.text = textBuilder.toString();
        this.charNode = nodeList.toArray(new RtfNode[0]);
        this.charOffset = offsetList.stream().mapToInt(Integer::intValue).toArray();
        this.nodeList.clear();
        this.offsetList.clear();
    }

    public TextIndex(List<? extends RtfNode> nodes, Charset charset) {
        this.charset = charset;
        for (RtfNode node : nodes) {
            walk(node);
        }
        this.text = textBuilder.toString();
        this.charNode = nodeList.toArray(new RtfNode[0]);
        this.charOffset = offsetList.stream().mapToInt(Integer::intValue).toArray();
        this.nodeList.clear();
        this.offsetList.clear();
    }

    /** Логический текст целиком. */
    public String text() {
        return text;
    }

    public int length() {
        return text.length();
    }

    public int indexOf(String needle) {
        return text.indexOf(needle);
    }

    /** Все позиции вхождений подстроки. */
    public List<Integer> findAll(String needle) {
        List<Integer> positions = new ArrayList<>();
        int from = 0;
        while (true) {
            int idx = text.indexOf(needle, from);
            if (idx < 0) {
                return positions;
            }
            positions.add(idx);
            from = idx + 1;
        }
    }

    /**
     * Узлы, покрывающие диапазон [start, end) логического текста,
     * склеенные по принадлежности к одному узлу.
     */
    public List<TextSegment> locate(int start, int end) {
        List<TextSegment> segments = new ArrayList<>();
        int i = Math.max(0, start);
        while (i < Math.min(end, text.length())) {
            RtfNode node = charNode[i];
            int nodeOffset = charOffset[i];
            int j = i + 1;
            while (j < end && j < text.length() && charNode[j] == node
                    && charOffset[j] == charOffset[j - 1] + 1) {
                j++;
            }
            segments.add(new TextSegment(node, nodeOffset, j - i));
            i = j;
        }
        return segments;
    }

    /**
     * Заменяет диапазон [start, end) логического текста строкой replacement.
     * Текст записывается в первый узел диапазона (наследуя его форматирование),
     * остальные покрытые фрагменты удаляются. Односимвольные узлы (hex-escape,
     * управляющий символ) при замене подменяются текстовым узлом.
     */
    public void replace(int start, int end, String replacement) {
        List<TextSegment> segments = locate(start, end);
        if (segments.isEmpty()) {
            throw new IllegalArgumentException("пустой диапазон замены: [" + start + ", " + end + ")");
        }
        for (int i = 0; i < segments.size(); i++) {
            TextSegment segment = segments.get(i);
            String insert = (i == 0) ? replacement : "";
            RtfNode node = segment.node();
            if (node instanceof RtfText) {
                RtfText textNode = (RtfText) node;
                String current = textNode.decode(charset);
                textNode.setText(current.substring(0, segment.offset())
                        + insert
                        + current.substring(segment.offset() + segment.length()), charset);
            } else {
                replaceSingleCharNode(node, insert);
            }
        }
    }

    private void replaceSingleCharNode(RtfNode node, String insert) {
        RtfGroup parent = node.parent();
        if (parent == null) {
            throw new IllegalStateException("узел не привязан к дереву: " + node);
        }
        if (!insert.isEmpty()) {
            parent.insert(parent.indexOf(node), new RtfText(insert, charset));
        }
        node.remove();
    }

    private void walk(RtfNode node) {
        if (node instanceof RtfGroup) {
            RtfGroup group = (RtfGroup) node;
            if (group.isDestination()) {
                return;
            }
            for (RtfNode child : group.children()) {
                walk(child);
            }
        } else if (node instanceof RtfText) {
            walkText((RtfText) node);
        } else if (node instanceof RtfHexEscape) {
            if (consumeFallback()) {
                return;
            }
            emit(((RtfHexEscape) node).decode(charset).charAt(0), node, 0);
        } else if (node instanceof RtfControlSymbol) {
            walkControlSymbol((RtfControlSymbol) node);
        } else if (node instanceof RtfControlWord) {
            walkControlWord((RtfControlWord) node);
        }
    }

    private void walkText(RtfText textNode) {
        String decoded = textNode.decode(charset);
        for (int k = 0; k < decoded.length(); k++) {
            if (consumeFallback()) {
                continue;
            }
            char c = decoded.charAt(k);
            if (c == '\r' || c == '\n') {
                continue;
            }
            emit(c, textNode, k);
        }
    }

    private void walkControlSymbol(RtfControlSymbol symbol) {
        char c = symbol.symbol();
        if (c == '\\' || c == '{' || c == '}') {
            emit(c, symbol, 0);
        } else if (c == '~') {
            emit('\u00A0', symbol, 0);
        } else if (c == '_') {
            emit('\u2011', symbol, 0);
        }
    }

    private void walkControlWord(RtfControlWord controlWord) {
        String word = controlWord.word();
        Integer param = controlWord.param();
        if ("u".equals(word) && param != null) {
            emit((char) (param & 0xFFFF), controlWord, 0);
            skipFallback = ucValue;
        } else if ("uc".equals(word) && param != null) {
            ucValue = param;
        } else if ("par".equals(word) || "line".equals(word)) {
            emit(PAR_MARK, controlWord, 0);
        } else if ("cell".equals(word) || "row".equals(word)) {
            emit(CELL_MARK, controlWord, 0);
        } else if (CHAR_WORDS.containsKey(word)) {
            emit(CHAR_WORDS.get(word), controlWord, 0);
        }
    }

    private boolean consumeFallback() {
        if (skipFallback > 0) {
            skipFallback--;
            return true;
        }
        return false;
    }

    private void emit(char c, RtfNode node, int offset) {
        textBuilder.append(c);
        nodeList.add(node);
        offsetList.add(offset);
    }
}
