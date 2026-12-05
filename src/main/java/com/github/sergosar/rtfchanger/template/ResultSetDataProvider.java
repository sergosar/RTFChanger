package com.github.sergosar.rtfchanger.template;

import java.sql.ResultSet;
import java.sql.ResultSetMetaData;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Провайдер данных из JDBC-курсоров: имя набора → ResultSet.
 *
 * <p>Каждый курсор читается один раз целиком (в список карт, имена колонок —
 * по метаданным, в нижнем регистре), поэтому вложенные Scan могут
 * переигрывать набор на каждой внешней итерации. Для «мастер-деталь»-фильтрации
 * по внешней записи реализуйте {@link RtfDataProvider} самостоятельно.
 */
public final class ResultSetDataProvider implements RtfDataProvider {

    private final Map<String, ResultSet> cursors = new LinkedHashMap<>();
    private final Map<String, List<Map<String, Object>>> cache = new LinkedHashMap<>();

    public ResultSetDataProvider(Map<String, ResultSet> cursors) {
        for (Map.Entry<String, ResultSet> entry : cursors.entrySet()) {
            this.cursors.put(entry.getKey().toLowerCase(Locale.ROOT), entry.getValue());
        }
    }

    @Override
    public List<Map<String, Object>> rows(String dataSet, List<Map<String, Object>> outerRecords) {
        return cache.computeIfAbsent(dataSet, this::load);
    }

    private List<Map<String, Object>> load(String dataSet) {
        ResultSet rs = cursors.get(dataSet);
        if (rs == null) {
            return List.of();
        }
        try {
            ResultSetMetaData meta = rs.getMetaData();
            int columnCount = meta.getColumnCount();
            List<String> columns = new ArrayList<>(columnCount);
            for (int i = 1; i <= columnCount; i++) {
                columns.add(meta.getColumnLabel(i).toLowerCase(Locale.ROOT));
            }
            List<Map<String, Object>> rows = new ArrayList<>();
            while (rs.next()) {
                Map<String, Object> row = new LinkedHashMap<>();
                for (int i = 1; i <= columnCount; i++) {
                    row.put(columns.get(i - 1), rs.getObject(i));
                }
                rows.add(row);
            }
            return rows;
        } catch (SQLException e) {
            throw new IllegalStateException("ошибка чтения курсора '" + dataSet + "'", e);
        }
    }
}
