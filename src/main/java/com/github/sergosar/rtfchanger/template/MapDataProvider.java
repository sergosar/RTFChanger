package com.github.sergosar.rtfchanger.template;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Провайдер данных из карт в памяти: имя набора → список записей.
 * Вложенные Scan получают полный список набора на каждой внешней итерации.
 */
public final class MapDataProvider implements RtfDataProvider {

    private final Map<String, List<Map<String, Object>>> data = new LinkedHashMap<>();

    public MapDataProvider(Map<String, ? extends List<? extends Map<String, ?>>> data) {
        for (Map.Entry<String, ? extends List<? extends Map<String, ?>>> entry : data.entrySet()) {
            List<Map<String, Object>> rows = new ArrayList<>();
            for (Map<String, ?> row : entry.getValue()) {
                Map<String, Object> lowered = new LinkedHashMap<>();
                for (Map.Entry<String, ?> cell : row.entrySet()) {
                    lowered.put(cell.getKey().toLowerCase(Locale.ROOT), cell.getValue());
                }
                rows.add(lowered);
            }
            this.data.put(entry.getKey().toLowerCase(Locale.ROOT), rows);
        }
    }

    @Override
    public List<Map<String, Object>> rows(String dataSet, List<Map<String, Object>> outerRecords) {
        return data.getOrDefault(dataSet, List.of());
    }
}
