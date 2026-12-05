package com.github.sergosar.rtfchanger.text;

import com.github.sergosar.rtfchanger.tree.RtfNode;

/**
 * Фрагмент логического текста, привязанный к узлу дерева:
 * узел + смещение в декодированном тексте узла + длина в символах.
 */
public final class TextSegment {

    private final RtfNode node;
    private final int offset;
    private final int length;

    public TextSegment(RtfNode node, int offset, int length) {
        this.node = node;
        this.offset = offset;
        this.length = length;
    }

    public RtfNode node() {
        return node;
    }

    public int offset() {
        return offset;
    }

    public int length() {
        return length;
    }

    @Override
    public String toString() {
        return "TextSegment{" + node + ", offset=" + offset + ", length=" + length + "}";
    }
}
