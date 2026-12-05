package com.github.sergosar.rtfchanger.tree;

import java.io.IOException;
import java.io.OutputStream;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Stream;

/**
 * Группа <code>{...}</code> — основной структурный элемент RTF.
 *
 * <p>Destination-группа — группа, начинающаяся с <code>\*</code> либо
 * с известного управляющего слова-назначения ({@code \fonttbl},
 * {@code \stylesheet} и т.п.); её содержимое не является текстом документа.
 */
public final class RtfGroup extends RtfNode {

    private static final Set<String> KNOWN_DESTINATIONS = Set.of(
            "fonttbl", "colortbl", "stylesheet", "info", "pict", "object", "objdata",
            "header", "footer", "headerf", "footerf", "headerl", "headerr", "footerl", "footerr",
            "footnote", "annotation", "fldinst", "listtable", "listoverridetable",
            "rsidtbl", "generator", "themedata", "colorschememapping", "latentstyles",
            "datafield", "datastore", "xmlnstbl", "filetbl", "revtbl", "pgdsctbl",
            "background", "shpgrp", "nonshppict", "defchp", "defpap",
            "listtext", "pntext", "pntxta", "pntxtb", "opts");

    private final List<RtfNode> children = new ArrayList<>();

    /** Дети группы (неизменяемое представление). */
    public List<RtfNode> children() {
        return Collections.unmodifiableList(children);
    }

    public int childCount() {
        return children.size();
    }

    public RtfNode childAt(int index) {
        return children.get(index);
    }

    /** Добавляет узел в конец группы. */
    public RtfGroup append(RtfNode child) {
        child.attachTo(this);
        children.add(child);
        return this;
    }

    /** Вставляет узел на позицию index. */
    public RtfGroup insert(int index, RtfNode child) {
        child.attachTo(this);
        children.add(index, child);
        return this;
    }

    /** Вставляет все узлы списка начиная с позиции index. */
    public RtfGroup insertAll(int index, List<? extends RtfNode> nodes) {
        for (int i = 0; i < nodes.size(); i++) {
            insert(index + i, nodes.get(i));
        }
        return this;
    }

    boolean removeChild(RtfNode child) {
        boolean removed = children.remove(child);
        if (removed) {
            child.attachTo(null);
        }
        return removed;
    }

    public void removeChildAt(int index) {
        children.remove(index);
    }

    /** Индекс узла среди детей или -1. */
    public int indexOf(RtfNode child) {
        return children.indexOf(child);
    }

    /** Первое управляющее слово группы, если группа начинается с него. */
    public Optional<RtfControlWord> firstControlWord() {
        if (!children.isEmpty() && children.get(0) instanceof RtfControlWord) {
            return Optional.of((RtfControlWord) children.get(0));
        }
        return Optional.empty();
    }

    /**
     * Имя destination-группы или null, если группа обычная.
     * Для <code>{\*\name ...}</code> возвращает name; для групп, начинающихся
     * с известного слова-назначения, — это слово.
     */
    public String destinationName() {
        if (children.isEmpty()) {
            return null;
        }
        RtfNode first = children.get(0);
        if (first instanceof RtfControlSymbol && ((RtfControlSymbol) first).symbol() == '*') {
            if (children.size() > 1 && children.get(1) instanceof RtfControlWord) {
                return ((RtfControlWord) children.get(1)).word();
            }
            return null;
        }
        if (first instanceof RtfControlWord && KNOWN_DESTINATIONS.contains(((RtfControlWord) first).word())) {
            return ((RtfControlWord) first).word();
        }
        return null;
    }

    public boolean isDestination() {
        return destinationName() != null;
    }

    /** Дочерние группы этого уровня. */
    public List<RtfGroup> childGroups() {
        List<RtfGroup> groups = new ArrayList<>();
        for (RtfNode child : children) {
            if (child instanceof RtfGroup) {
                groups.add((RtfGroup) child);
            }
        }
        return groups;
    }

    /** Все потомки в глубину (DFS), включая вложенные. */
    public Stream<RtfNode> descendants() {
        return children.stream().flatMap(child ->
                child instanceof RtfGroup
                        ? Stream.concat(Stream.of(child), ((RtfGroup) child).descendants())
                        : Stream.of(child));
    }

    @Override
    public void writeTo(OutputStream out) throws IOException {
        out.write('{');
        for (RtfNode child : children) {
            child.writeTo(out);
        }
        out.write('}');
    }

    @Override
    public RtfGroup deepCopy() {
        RtfGroup copy = new RtfGroup();
        for (RtfNode child : children) {
            copy.append(child.deepCopy());
        }
        return copy;
    }

    @Override
    public String toString() {
        String dest = destinationName();
        return "RtfGroup{" + (dest != null ? dest : "группа") + ", детей: " + children.size() + "}";
    }
}
