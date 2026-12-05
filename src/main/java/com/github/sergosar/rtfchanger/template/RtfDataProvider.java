package com.github.sergosar.rtfchanger.template;

import java.util.List;
import java.util.Map;

/**
 * Источник данных для заполнения шаблона.
 *
 * <p>Для каждого блока {@code \Scan(набор)\} движок запрашивает записи набора.
 * При вложенных Scan провайдер получает стек текущих внешних записей
 * (outerRecords, крайняя — ближайшая внешняя), что позволяет реализовать
 * «мастер-деталь»: вернуть только записи, относящиеся к текущей внешней записи.
 *
 * <p>Ключи карт записей сравниваются без учёта регистра.
 */
@FunctionalInterface
public interface RtfDataProvider {

    /**
     * Записи набора данных для текущего контекста.
     *
     * @param dataSet      имя набора из Scan(имя), в нижнем регистре
     * @param outerRecords текущие записи внешних циклов (от внешней к внутренней), пусто вне циклов
     */
    List<Map<String, Object>> rows(String dataSet, List<Map<String, Object>> outerRecords);
}
