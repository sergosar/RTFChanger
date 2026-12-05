package com.github.sergosar.rtfchanger.tree;

import java.io.IOException;
import java.nio.charset.Charset;
import java.nio.file.Files;
import java.nio.file.Path;

/**
 * RTF-документ: корень дерева плюс кодировка, определённая из заголовка.
 *
 * <p>Точка входа библиотеки:
 * <pre>
 * RtfDocument doc = RtfDocument.parse(Path.of("template.rtf"));
 * byte[] result = doc.toBytes();
 * </pre>
 */
public final class RtfDocument {

    private static final Charset DEFAULT_CHARSET = Charset.forName("windows-1252");

    private final RtfGroup root;
    private final Charset charset;

    private RtfDocument(RtfGroup root, Charset charset) {
        this.root = root;
        this.charset = charset;
    }

    public static RtfDocument parse(byte[] source) {
        RtfGroup root = new RtfParser().parse(source);
        return new RtfDocument(root, detectCharset(root));
    }

    public static RtfDocument parse(Path path) throws IOException {
        return parse(Files.readAllBytes(path));
    }

    /** Корневая группа документа. */
    public RtfGroup root() {
        return root;
    }

    /** Кодировка документа из \ansicpgN; если её нет — windows-1252 (по спецификации RTF). */
    public Charset charset() {
        return charset;
    }

    /** Сериализует документ. Неизменённые части побайтово совпадают с исходником. */
    public byte[] toBytes() {
        return root.toBytes();
    }

    public void writeTo(Path path) throws IOException {
        Files.write(path, toBytes());
    }

    private static Charset detectCharset(RtfGroup root) {
        return root.descendants()
                .filter(RtfControlWord.class::isInstance)
                .map(RtfControlWord.class::cast)
                .filter(cw -> "ansicpg".equals(cw.word()) && cw.param() != null)
                .findFirst()
                .map(cw -> charsetOrDefault(cw.param()))
                .orElse(DEFAULT_CHARSET);
    }

    private static Charset charsetOrDefault(int codePage) {
        try {
            return Charset.forName("windows-" + codePage);
        } catch (RuntimeException e) {
            return DEFAULT_CHARSET;
        }
    }
}
