package com.github.sergosar.rtfchanger.tree;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.io.UncheckedIOException;

/**
 * Узел дерева RTF-документа.
 *
 * <p>Сериализация узла в неизменённом виде побайтово совпадает
 * с соответствующим фрагментом исходного документа.
 */
public abstract class RtfNode {

    private RtfGroup parent;

    /** Родительская группа или null, если узел отсоединён от дерева. */
    public RtfGroup parent() {
        return parent;
    }

    void attachTo(RtfGroup parent) {
        this.parent = parent;
    }

    /** Удаляет узел из родительской группы. Возвращает false, если узел отсоединён. */
    public boolean remove() {
        return parent != null && parent.removeChild(this);
    }

    public abstract void writeTo(OutputStream out) throws IOException;

    /** Сериализует поддерево в байты. */
    public final byte[] toBytes() {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        try {
            writeTo(out);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        return out.toByteArray();
    }

    /** Глубокая копия узла, не привязанная к родителю. */
    public abstract RtfNode deepCopy();
}
