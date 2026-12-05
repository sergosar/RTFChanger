package com.github.sergosar.rtfchanger.template;

import com.github.sergosar.rtfchanger.tree.RtfDocument;

import java.io.IOException;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * RTF-шаблон: документ плюс заполнение данными.
 *
 * <p>Пример:
 * <pre>
 * byte[] result = RtfTemplate.parse(Path.of("template.rtf"))
 *         .dataProvider(new ResultSetDataProvider(Map.of("bank55", rsBank)))
 *         .field("a.sNumb", "123")
 *         .fill()
 *         .toBytes();
 * </pre>
 *
 * <p>Синтаксис шаблона: циклы {@code \Scan(набор)\} … {@code \EndScan(набор)\}
 * (допускается вложенность), ссылки на поля {@code \набор.поле\}. Ссылки вне
 * циклов заполняются из {@link #field} либо из первой записи набора.
 * Неразрешённые ссылки остаются в документе как есть.
 */
public final class RtfTemplate {

    private final RtfDocument document;
    private RtfDataProvider dataProvider = (dataSet, outerRecords) -> List.of();
    private final Map<String, Object> fields = new LinkedHashMap<>();

    private RtfTemplate(RtfDocument document) {
        this.document = document;
    }

    public static RtfTemplate parse(Path path) throws IOException {
        return new RtfTemplate(RtfDocument.parse(path));
    }

    public static RtfTemplate parse(byte[] source) {
        return new RtfTemplate(RtfDocument.parse(source));
    }

    /** Источник записей для Scan-блоков и полей наборов. */
    public RtfTemplate dataProvider(RtfDataProvider provider) {
        this.dataProvider = provider;
        return this;
    }

    /** Скалярное поле: имя вида "набор.поле" (регистр не важен). */
    public RtfTemplate field(String name, Object value) {
        fields.put(name, value);
        return this;
    }

    public RtfTemplate fields(Map<String, ?> values) {
        fields.putAll(values);
        return this;
    }

    /** Выполняет заполнение шаблона. Повторный вызов на заполненном документе не имеет смысла. */
    public RtfTemplate fill() {
        new TemplateEngine(document, dataProvider, fields).fill();
        return this;
    }

    public byte[] toBytes() {
        return document.toBytes();
    }

    /** Доступ к документу для ручных правок до/после заполнения. */
    public RtfDocument document() {
        return document;
    }
}
