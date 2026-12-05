package com.github.sergosar.rtfchanger.template;

import com.github.sergosar.rtfchanger.table.RtfTable;
import com.github.sergosar.rtfchanger.table.RtfTableRow;
import com.github.sergosar.rtfchanger.text.TextIndex;
import com.github.sergosar.rtfchanger.text.TextSegment;
import com.github.sergosar.rtfchanger.tree.RtfControlWord;
import com.github.sergosar.rtfchanger.tree.RtfDocument;
import com.github.sergosar.rtfchanger.tree.RtfGroup;
import com.github.sergosar.rtfchanger.tree.RtfNode;
import com.github.sergosar.rtfchanger.tree.RtfText;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Движок заполнения шаблона.
 *
 * <p>Обрабатывает блоки {@code \Scan(набор)\} … {@code \EndScan(набор)\}:
 * содержимое между абзацем открывающего и абзацем закрывающего маркера
 * клонируется на каждую запись набора; ссылки {@code \набор.поле\} внутри
 * копии заменяются значениями текущей записи (и внешних записей при
 * вложенности). Маркеры удаляются вместе со своим абзацем. После заполнения
 * перенумеровываются \irow/\irowband и \lastrow переносится на последнюю
 * строку каждой таблицы.
 */
final class TemplateEngine {

    private static final Pattern SCAN_OPEN =
            Pattern.compile("\\\\\\s*Scan\\s*\\(([^)]*)\\)\\s*\\\\", Pattern.CASE_INSENSITIVE);
    private static final Pattern ANY_MARKER =
            Pattern.compile("\\\\\\s*(End)?\\s*Scan\\s*\\(([^)]*)\\)\\s*\\\\", Pattern.CASE_INSENSITIVE);
    private static final Pattern FIELD =
            Pattern.compile("\\\\\\s*([A-Za-z_][\\w ]*?)\\s*\\.\\s*([A-Za-z_][\\w]*)\\s*\\\\");

    private final RtfDocument document;
    private final RtfDataProvider provider;
    private final Map<String, Object> scalars;
    private final Deque<ContextRecord> context = new ArrayDeque<>();

    TemplateEngine(RtfDocument document, RtfDataProvider provider, Map<String, Object> scalars) {
        this.document = document;
        this.provider = provider;
        this.scalars = scalars;
    }

    void fill() {
        processScans(List.of(document.root()));
        substituteScalars();
        fixTables();
    }

    // ---------- Scan-блоки ----------

    private void processScans(List<? extends RtfNode> scope) {
        while (true) {
            // каждая итерация работает только с живыми узлами: обработка блока
            // удаляет узлы из дерева, но не из списка scope
            List<RtfNode> live = new ArrayList<>();
            for (RtfNode node : scope) {
                if (node == document.root() || node.parent() != null) {
                    live.add(node);
                }
            }
            if (live.isEmpty()) {
                return;
            }
            TextIndex index = new TextIndex(live, document.charset());
            String text = index.text();
            Matcher open = SCAN_OPEN.matcher(text);
            if (!open.find()) {
                return;
            }
            String dataSet = normalize(open.group(1));

            int depth = 1;
            int endStart = -1;
            int endEnd = -1;
            Matcher markers = ANY_MARKER.matcher(text);
            markers.region(open.end(), text.length());
            while (markers.find()) {
                if (markers.group(1) != null) {
                    if (--depth == 0) {
                        endStart = markers.start();
                        endEnd = markers.end();
                        break;
                    }
                } else {
                    depth++;
                }
            }
            if (endStart < 0) {
                throw new IllegalStateException("для Scan(" + dataSet + ") не найден парный EndScan");
            }

            int blockStart = text.indexOf(TextIndex.PAR_MARK, open.end());
            if (blockStart < 0 || blockStart > endStart) {
                blockStart = open.end();
            } else {
                blockStart++;
            }
            processBlock(index, text, dataSet, open.start(), open.end(), blockStart, endStart, endEnd);
        }
    }

    private void processBlock(TextIndex index, String text, String dataSet,
                              int scanStart, int scanEnd, int blockStart, int endStart, int endEnd) {
        List<RtfNode> scanMarkerNodes = paragraphNodes(index, scanStart, scanEnd);
        List<RtfNode> endMarkerNodes = paragraphNodes(index, endStart, endEnd);

        // Границы блока — по плоскому потоку листьев: от листа после \par
        // абзаца Scan-маркера до листа перед первым фрагментом EndScan-маркера.
        // Так в блок попадают и структурные слова без текста (\trowd, \cellx…).
        List<RtfNode> blockNodes = new ArrayList<>();
        RtfGroup blockParent = null;
        List<RtfNode> leaves = collectLeaves(index);
        RtfNode scanParLeaf = leafAt(index, leaves, blockStart - 1);
        RtfNode endMarkerLeaf = leafAt(index, leaves, endStart);
        if (scanParLeaf != null && endMarkerLeaf != null) {
            int from = leaves.indexOf(scanParLeaf) + 1;
            int to = leaves.indexOf(endMarkerLeaf);
            if (from >= 0 && to > from) {
                Range range = topLevelRange(leaves.get(from), leaves.get(to - 1));
                blockNodes = range.nodes;
                blockParent = range.parent;
                // topLevelRange расширяет границы до узлов верхнего уровня и может
                // захватить группу, в которой лежит фрагмент собственного маркера
                // блока (маркеры разорваны форматированием) — такие узлы отрезаем:
                // их маркерные листья удалит removeNodes, копировать их нельзя
                Set<RtfNode> ownMarkers = new HashSet<>(scanMarkerNodes);
                ownMarkers.addAll(endMarkerNodes);
                while (!blockNodes.isEmpty()
                        && containsAny(blockNodes.get(blockNodes.size() - 1), ownMarkers)) {
                    blockNodes.remove(blockNodes.size() - 1);
                }
                while (!blockNodes.isEmpty() && containsAny(blockNodes.get(0), ownMarkers)) {
                    blockNodes.remove(0);
                }
                if (blockNodes.isEmpty()) {
                    blockParent = null;
                }
            }
        }

        List<Map<String, Object>> records = provider.rows(dataSet, outerRecords());

        if (blockParent != null && !blockNodes.isEmpty()) {
            // якорь: рекурсия обрабатывает вставленные копии и может удалять
            // их крайние узлы, поэтому позицию вставки держим на пустышке
            RtfNode anchor = new RtfText(new byte[0]);
            blockParent.insert(blockParent.indexOf(blockNodes.get(blockNodes.size() - 1)) + 1, anchor);
            for (Map<String, Object> record : records) {
                List<RtfNode> copies = new ArrayList<>();
                for (RtfNode node : blockNodes) {
                    copies.add(node.deepCopy());
                }
                blockParent.insertAll(blockParent.indexOf(anchor), copies);
                context.push(new ContextRecord(dataSet, lowerKeys(record)));
                try {
                    substituteContextFields(copies);
                    processScans(copies);
                } finally {
                    context.pop();
                }
            }
            anchor.remove();
            for (RtfNode node : blockNodes) {
                node.remove();
            }
        }

        removeNodes(scanMarkerNodes);
        removeNodes(endMarkerNodes);
    }

    /** Листовой узел, порождающий символ логического текста на позиции pos, или null. */
    private RtfNode leafAt(TextIndex index, List<RtfNode> leaves, int pos) {
        if (pos < 0 || pos >= index.length()) {
            return null;
        }
        List<TextSegment> segments = index.locate(pos, pos + 1);
        return segments.isEmpty() ? null : segments.get(0).node();
    }

    /**
     * Листья области действия в порядке документа. Список узлов TextIndex
     * не подходит: узлы без символов (\trowd, \cellx) в него не попадают.
     */
    private List<RtfNode> collectLeaves(TextIndex index) {
        List<RtfNode> leaves = new ArrayList<>();
        for (RtfNode node : index.scope()) {
            collectLeaves(node, leaves);
        }
        return leaves;
    }

    private static void collectLeaves(RtfNode node, List<RtfNode> out) {
        if (node instanceof RtfGroup) {
            RtfGroup group = (RtfGroup) node;
            if (group.isDestination()) {
                return;
            }
            for (RtfNode child : group.children()) {
                collectLeaves(child, out);
            }
        } else {
            out.add(node);
        }
    }

    /**
     * Узлы абзаца маркера: фрагменты текста маркера плюс завершающий \par,
     * если между маркером и концом абзаца нет видимого текста.
     */
    private List<RtfNode> paragraphNodes(TextIndex index, int markerStart, int markerEnd) {
        Set<RtfNode> nodes = new LinkedHashSet<>();
        for (TextSegment segment : index.locate(markerStart, markerEnd)) {
            nodes.add(segment.node());
        }
        String text = index.text();
        int parPos = text.indexOf(TextIndex.PAR_MARK, markerEnd);
        if (parPos >= 0 && text.substring(markerEnd, parPos).isBlank()) {
            for (TextSegment segment : index.locate(parPos, parPos + 1)) {
                nodes.add(segment.node());
            }
        }
        return new ArrayList<>(nodes);
    }

    /** Содержит ли узел (сам или среди потомков) хотя бы один из заданных узлов. */
    private static boolean containsAny(RtfNode node, Set<RtfNode> targets) {
        if (targets.contains(node)) {
            return true;
        }
        if (node instanceof RtfGroup) {
            for (RtfNode child : ((RtfGroup) node).children()) {
                if (containsAny(child, targets)) {
                    return true;
                }
            }
        }
        return false;
    }

    private void removeNodes(List<RtfNode> nodes) {
        Set<RtfGroup> parents = new LinkedHashSet<>();
        for (RtfNode node : nodes) {
            RtfGroup parent = node.parent();
            if (parent != null) {
                parents.add(parent);
                node.remove();
            }
        }
        for (RtfGroup parent : parents) {
            cleanupEmpty(parent);
        }
    }

    private void cleanupEmpty(RtfGroup group) {
        while (group.parent() != null && group.childCount() == 0) {
            RtfGroup up = group.parent();
            group.remove();
            group = up;
        }
    }

    /** Диапазон детей ближайшего общего предка, покрывающий оба узла. */
    private static final class Range {
        final RtfGroup parent;
        final List<RtfNode> nodes;

        Range(RtfGroup parent, List<RtfNode> nodes) {
            this.parent = parent;
            this.nodes = nodes;
        }
    }

    private static Range topLevelRange(RtfNode start, RtfNode end) {
        Set<RtfNode> path = new HashSet<>();
        for (RtfNode n = start; n != null; n = n.parent()) {
            path.add(n);
        }
        RtfNode common = end;
        while (common != null && !path.contains(common)) {
            common = common.parent();
        }
        if (!(common instanceof RtfGroup)) {
            throw new IllegalStateException("не удалось определить общий диапазон блока");
        }
        RtfGroup lca = (RtfGroup) common;
        RtfNode childA = start;
        while (childA.parent() != lca) {
            childA = childA.parent();
        }
        RtfNode childB = end;
        while (childB.parent() != lca) {
            childB = childB.parent();
        }
        int ia = lca.indexOf(childA);
        int ib = lca.indexOf(childB);
        int from = Math.min(ia, ib);
        int to = Math.max(ia, ib);
        // диапазон покрывает группу целиком — поднимаемся на уровень группы,
        // чтобы клонировать/удалять её как единое целое
        if (from == 0 && to == lca.childCount() - 1 && lca.parent() != null) {
            return new Range(lca.parent(), new ArrayList<>(List.of(lca)));
        }
        return new Range(lca, new ArrayList<>(lca.children().subList(from, to + 1)));
    }

    // ---------- Подстановка полей ----------

    private void substituteContextFields(List<? extends RtfNode> scope) {
        applyFields(new TextIndex(scope, document.charset()), this::lookupInContext);
    }

    private void substituteScalars() {
        applyFields(new TextIndex(document.root(), document.charset()), this::lookupScalar);
    }

    private void applyFields(TextIndex index, java.util.function.Function<String, String> resolver) {
        String text = index.text();
        Matcher matcher = FIELD.matcher(text);
        List<int[]> spans = new ArrayList<>();
        List<String> values = new ArrayList<>();
        while (matcher.find()) {
            String key = normalize(matcher.group(1)) + "." + normalize(matcher.group(2));
            String value = resolver.apply(key);
            if (value != null) {
                spans.add(new int[]{matcher.start(), matcher.end()});
                values.add(value);
            }
        }
        for (int i = spans.size() - 1; i >= 0; i--) {
            index.replace(spans.get(i)[0], spans.get(i)[1], values.get(i));
        }
    }

    private String lookupInContext(String key) {
        for (ContextRecord record : context) {
            if (key.startsWith(record.dataSet + ".")) {
                String field = key.substring(record.dataSet.length() + 1);
                if (record.fields.containsKey(field)) {
                    return stringify(record.fields.get(field));
                }
            }
        }
        return null;
    }

    private String lookupScalar(String key) {
        for (Map.Entry<String, Object> entry : scalars.entrySet()) {
            if (normalize(entry.getKey()).equals(key)) {
                return stringify(entry.getValue());
            }
        }
        int dot = key.indexOf('.');
        if (dot > 0) {
            List<Map<String, Object>> rows = provider.rows(key.substring(0, dot), outerRecords());
            if (!rows.isEmpty()) {
                Map<String, Object> first = rows.get(0);
                if (first.containsKey(key.substring(dot + 1))) {
                    return stringify(first.get(key.substring(dot + 1)));
                }
            }
        }
        return null;
    }

    private List<Map<String, Object>> outerRecords() {
        List<Map<String, Object>> outer = new ArrayList<>();
        for (java.util.Iterator<ContextRecord> it = context.descendingIterator(); it.hasNext(); ) {
            outer.add(it.next().fields);
        }
        return outer;
    }

    // ---------- Финализация таблиц ----------

    private void fixTables() {
        for (RtfTable table : document.tables()) {
            List<RtfTableRow> rows = table.rows();
            boolean anyLastRow = false;
            for (RtfTableRow row : rows) {
                if (hasControlWord(row, "lastrow")) {
                    anyLastRow = true;
                    break;
                }
            }
            for (int i = 0; i < rows.size(); i++) {
                rows.get(i).setRowIndex(i);
                if (anyLastRow && i < rows.size() - 1) {
                    stripControlWord(rows.get(i), "lastrow");
                }
            }
        }
    }

    private static boolean hasControlWord(RtfTableRow row, String word) {
        for (RtfNode node : row.nodes()) {
            if (node instanceof RtfControlWord && word.equals(((RtfControlWord) node).word())) {
                return true;
            }
        }
        return false;
    }

    private static void stripControlWord(RtfTableRow row, String word) {
        for (RtfNode node : row.nodes()) {
            if (node instanceof RtfControlWord && word.equals(((RtfControlWord) node).word())) {
                node.remove();
            }
        }
    }

    // ---------- Утилиты ----------

    private static String normalize(String name) {
        return name.replace(" ", "").toLowerCase(Locale.ROOT);
    }

    private static String stringify(Object value) {
        return value == null ? "" : String.valueOf(value);
    }

    private static Map<String, Object> lowerKeys(Map<String, Object> record) {
        Map<String, Object> lowered = new java.util.LinkedHashMap<>();
        for (Map.Entry<String, Object> entry : record.entrySet()) {
            lowered.put(entry.getKey().toLowerCase(Locale.ROOT), entry.getValue());
        }
        return lowered;
    }

    private static final class ContextRecord {
        final String dataSet;
        final Map<String, Object> fields;

        ContextRecord(String dataSet, Map<String, Object> fields) {
            this.dataSet = dataSet;
            this.fields = fields;
        }
    }
}
