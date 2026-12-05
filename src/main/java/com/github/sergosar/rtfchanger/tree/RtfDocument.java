package com.github.sergosar.rtfchanger.tree;

import java.io.IOException;
import java.nio.charset.Charset;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import com.github.sergosar.rtfchanger.table.RtfTable;
import com.github.sergosar.rtfchanger.table.TableFinder;
import com.github.sergosar.rtfchanger.text.TextIndex;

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

    /** Логический текст документа с привязкой к узлам дерева. */
    public TextIndex textIndex() {
        return new TextIndex(root, charset);
    }

    /** Видимый текст документа одной строкой. */
    public String plainText() {
        return textIndex().text();
    }

    /** Таблицы документа в порядке следования. */
    public List<RtfTable> tables() {
        return TableFinder.findTables(root, charset);
    }

    /**
     * Заменяет все вхождения строки find на replacement в логическом тексте.
     * Замена наследует форматирование первого фрагмента каждого вхождения.
     * Возвращает число замен; если совпадений нет, документ не изменяется.
     */
    public int replaceText(String find, String replacement) {
        int count = 0;
        int from = 0;
        while (true) {
            TextIndex index = textIndex();
            int pos = index.text().indexOf(find, from);
            if (pos < 0) {
                return count;
            }
            index.replace(pos, pos + find.length(), replacement);
            from = pos + replacement.length();
            count++;
        }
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
