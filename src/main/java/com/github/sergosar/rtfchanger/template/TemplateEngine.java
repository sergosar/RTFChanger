package com.github.sergosar.rtfchanger.template;

import com.github.sergosar.rtfchanger.table.RtfTable;
import com.github.sergosar.rtfchanger.table.RtfTableRow;
import com.github.sergosar.rtfchanger.text.TextIndex;
import com.github.sergosar.rtfchanger.text.TextSegment;
import com.github.sergosar.rtfchanger.tree.RtfControlSymbol;
import com.github.sergosar.rtfchanger.tree.RtfControlWord;
import com.github.sergosar.rtfchanger.tree.RtfDocument;
import com.github.sergosar.rtfchanger.tree.RtfGroup;
import com.github.sergosar.rtfchanger.tree.RtfHexEscape;
import com.github.sergosar.rtfchanger.tree.RtfNode;
import com.github.sergosar.rtfchanger.tree.RtfText;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.Deque;
import java.util.HashSet;
import java.util.IdentityHashMap;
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
            Pattern.compile("\\\\\\s*Scan\\s*\\(([^)]*)\\)\\\\", Pattern.CASE_INSENSITIVE);
    private static final Pattern ANY_MARKER =
            Pattern.compile("\\\\\\s*(End)?\\s*Scan\\s*\\(([^)]*)\\)\\\\", Pattern.CASE_INSENSITIVE);
    private static final Pattern FIELD =
            Pattern.compile("\\\\\\s*([A-Za-z_][\\w ]*?)\\s*\\.\\s*([A-Za-z_][\\w]*)\\\\");

    /** Скалярные поля: с точкой (набор.поле) или без неё ({@code \\Repdate\\}). */
    private static final Pattern SCALAR_FIELD =
            Pattern.compile("\\\\\\s*([A-Za-z_][\\w ]*?(?:\\s*\\.\\s*[A-Za-z_][\\w]*)?)\\\\");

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
                // Диапазон по узлам верхнего уровня может захватить группу,
                // содержащую фрагменты собственных маркеров (open/end) вперемешку
                // с содержимым блока — вырезаются точечно из копий, см. removeMarkerFragments.
            }
        }
        List<TextSegment> markerFrags = new ArrayList<>(
                markerFragments(index, text, scanStart, scanEnd, blockNodes, leaves));
        markerFrags.addAll(markerFragments(index, text, endStart, endEnd, blockNodes, leaves));

        List<Map<String, Object>> records = provider.rows(dataSet, outerRecords());

        if (blockParent != null && !blockNodes.isEmpty()) {
            // якорь: рекурсия обрабатывает вставленные копии и может удалять
            // их крайние узлы, поэтому позицию вставки держим на пустышке
            RtfNode anchor = new RtfText(new byte[0]);
            blockParent.insert(blockParent.indexOf(blockNodes.get(blockNodes.size() - 1)) + 1, anchor);
            for (Map<String, Object> record : records) {
                List<RtfNode> copies = new ArrayList<>();
                IdentityHashMap<RtfNode, RtfNode> copyByOriginal = new IdentityHashMap<>();
                for (RtfNode node : blockNodes) {
                    RtfNode copy = node.deepCopy();
                    copies.add(copy);
                    mapLeaves(node, copy, copyByOriginal);
                }
                blockParent.insertAll(blockParent.indexOf(anchor), copies);
                removeMarkerFragments(copies, copyByOriginal, markerFrags);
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

    /**
     * Сегменты листьев внутри блока, покрытые спаном маркера (open или end):
     * граница блока по узлам верхнего уровня может захватить группу, где фрагмент
     * маркера соседствует с содержимым. Плюс завершающий {@code \par}, если
     * маркер занимает абзац целиком и этот {@code \par} попал в блок.
     */
    private List<TextSegment> markerFragments(TextIndex index, String text, int start, int end,
                                              List<RtfNode> blockNodes, List<RtfNode> leaves) {
        Set<RtfNode> blockLeaves = new HashSet<>();
        for (RtfNode node : blockNodes) {
            collectLeaves(node, blockLeaves);
        }
        List<TextSegment> fragments = new ArrayList<>();
        for (TextSegment segment : index.locate(start, end)) {
            if (blockLeaves.contains(segment.node())) {
                fragments.add(segment);
            }
        }
        RtfNode parLeaf = ownParagraphParLeaf(index, leaves, start, end);
        if (parLeaf != null && blockLeaves.contains(parLeaf)) {
            fragments.add(new TextSegment(parLeaf, 0, 1));
        }
        return fragments;
    }

    /** Параллельный обход оригинала и глубокой копии: соответствие узлов. */
    private static void mapLeaves(RtfNode original, RtfNode copy,
                                  IdentityHashMap<RtfNode, RtfNode> map) {
        map.put(original, copy);
        if (original instanceof RtfGroup && copy instanceof RtfGroup) {
            List<RtfNode> origChildren = ((RtfGroup) original).children();
            List<RtfNode> copyChildren = ((RtfGroup) copy).children();
            if (origChildren.size() == copyChildren.size()) {
                for (int i = 0; i < origChildren.size(); i++) {
                    mapLeaves(origChildren.get(i), copyChildren.get(i), map);
                }
            }
        }
    }

    /**
     * Удаляет из копий блока фрагменты собственных маркеров: текстовые узлы
     * очищаются по покрытым диапазонам (при пустом остатке удаляются целиком),
     * остальные листья (управляющие символы, {@code \par}) удаляются как есть.
     * Смещения сегментов совпадают в оригинале и глубокой копии.
     */
    private void removeMarkerFragments(List<RtfNode> copies,
                                       IdentityHashMap<RtfNode, RtfNode> copyByOriginal,
                                       List<TextSegment> fragments) {
        Map<RtfNode, List<TextSegment>> byNode = new IdentityHashMap<>();
        for (TextSegment fragment : fragments) {
            byNode.computeIfAbsent(fragment.node(), k -> new ArrayList<>()).add(fragment);
        }
        List<RtfNode> toRemove = new ArrayList<>();
        for (Map.Entry<RtfNode, List<TextSegment>> entry : byNode.entrySet()) {
            RtfNode copy = copyByOriginal.get(entry.getKey());
            if (copy == null) {
                continue;
            }
            List<TextSegment> segments = entry.getValue();
            if (!(copy instanceof RtfText)) {
                toRemove.add(copy);
                continue;
            }
            RtfText textNode = (RtfText) copy;
            String decoded = textNode.decode(document.charset());
            segments.sort(Comparator.comparingInt(TextSegment::offset));
            for (int i = segments.size() - 1; i >= 0; i--) {
                TextSegment segment = segments.get(i);
                decoded = decoded.substring(0, segment.offset())
                        + decoded.substring(segment.offset() + segment.length());
            }
            boolean blank = decoded.chars().allMatch(c -> c == '\r' || c == '\n');
            if (decoded.isEmpty() || blank) {
                toRemove.add(copy);
            } else {
                textNode.setText(decoded, document.charset());
            }
        }
        removeNodes(toRemove);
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

    private static void collectLeaves(RtfNode node, Collection<RtfNode> out) {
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
     * Завершающий {@code \par} абзаца маркера: удаляется вместе с маркером,
     * если между маркером и {@code \par} нет видимого текста. Шаблоны
     * составлены так, что команды {@code \par} после Scan/EndScan всегда
     * удаляются вместе с маркером.
     */
    private RtfNode ownParagraphParLeaf(TextIndex index, List<RtfNode> leaves,
                                        int markerStart, int markerEnd) {
        String text = index.text();
        int parPos = text.indexOf(TextIndex.PAR_MARK, markerEnd);
        if (parPos < 0) {
            return null;
        }
        boolean blankAfterMarker = text.substring(markerEnd, parPos).chars()
                .allMatch(c -> c == TextIndex.CELL_MARK || Character.isWhitespace(c));
        if (!blankAfterMarker) {
            return null;
        }
        return leafAt(index, leaves, parPos);
    }

    /**
     * Узлы абзаца маркера: фрагменты текста маркера плюс завершающий \par,
     * если маркер занимает абзац целиком.
     */
    private List<RtfNode> paragraphNodes(TextIndex index, int markerStart, int markerEnd) {
        Set<RtfNode> nodes = new LinkedHashSet<>();
        for (TextSegment segment : index.locate(markerStart, markerEnd)) {
            nodes.add(segment.node());
        }
        List<RtfNode> leaves = collectLeaves(index);
        RtfNode parLeaf = ownParagraphParLeaf(index, leaves, markerStart, markerEnd);
        if (parLeaf != null) {
            nodes.add(parLeaf);
        }
        return new ArrayList<>(nodes);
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
        applyFields(new TextIndex(scope, document.charset()), FIELD, this::lookupInContext);
    }

    private void substituteScalars() {
        applyFields(new TextIndex(document.root(), document.charset()), SCALAR_FIELD, this::lookupScalar);
    }

    private void applyFields(TextIndex index, Pattern pattern, java.util.function.Function<String, String> resolver) {
        String text = index.text();
        Matcher matcher = pattern.matcher(text);
        List<int[]> spans = new ArrayList<>();
        List<String> values = new ArrayList<>();
        while (matcher.find()) {
            String raw = matcher.groupCount() >= 2 && matcher.group(2) != null
                    ? matcher.group(1) + "." + matcher.group(2)
                    : matcher.group(1);
            String key = normalize(raw);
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
        return name.replaceAll("\\s+", "").toLowerCase(Locale.ROOT);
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
