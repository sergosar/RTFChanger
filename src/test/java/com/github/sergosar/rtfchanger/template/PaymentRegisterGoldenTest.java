package com.github.sergosar.rtfchanger.template;

import com.github.sergosar.rtfchanger.table.RtfTable;
import com.github.sergosar.rtfchanger.tree.RtfDocument;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Golden-сверка с эталоном V2-движка: данные извлекаются из заполненного
 * образца {@code reference/payment_register_filled.RTF}, шаблон
 * {@code payment_register.rtf} заполняется этими данными, итоговый
 * логический текст сравнивается с эталонным. Хвостовые метки абзацев/ячеек
 * в конце документа не учитываются (финальный {@code \par} не считается ошибкой).
 */
class PaymentRegisterGoldenTest {

    private static final Path SAMPLES = Path.of("src/test/resources/samples");
    private static final String NBSP = "\u00A0";
    private static final String SEP = "[\\s\\x07]*";
    private static final String AMOUNT = "(-?[\\d" + NBSP + "]+,\\d{2})";

    @Test
    void filledTemplateMatchesReferenceText() throws IOException {
        RtfDocument reference = RtfDocument.parse(Files.readAllBytes(
                SAMPLES.resolve("reference/payment_register_filled.RTF")));
        Dataset dataset = extract(reference);

        RtfTemplate template = RtfTemplate.parse(Files.readAllBytes(SAMPLES.resolve("payment_register.rtf")));
        // ручная правка из эталона (подпись «Предлагаю в оплату»)
        template.document().replaceText("Габелев А.М.", "Юртаева Д.В.");
        template.dataProvider(dataset.provider()).fields(dataset.scalars).fill();

        RtfDocument filled = RtfDocument.parse(template.toBytes());
        String expected = stripTrailingMarks(reference.plainText());
        String actual = stripTrailingMarks(filled.plainText());
        assertEquals(expected, actual, "логический текст заполненного шаблона совпадает с эталоном");

        assertFalse(actual.contains("\\"), "неразрешённых маркеров не осталось");
        assertFalse(actual.contains("Scan("), "маркеры циклов удалены");
        assertTrue(filled.tables().size() >= 10,
                "таблицы распознаются после заполнения: " + filled.tables().size());
    }

    // ---------- Извлечение набора данных из эталона ----------

    private static String stripTrailingMarks(String text) {
        int end = text.length();
        while (end > 0) {
            char c = text.charAt(end - 1);
            if (c == '\n' || c == ' ' || Character.isWhitespace(c)) {
                end--;
            } else {
                break;
            }
        }
        return text.substring(0, end);
    }

    /** Наборы данных + скаляры, собранные из эталона. */
    static final class Dataset {
        final Map<String, Object> scalars = new LinkedHashMap<>();
        final Map<String, List<Map<String, Object>>> sets = new LinkedHashMap<>();

        RtfDataProvider provider() {
            return (dataSet, outers) -> {
                List<Map<String, Object>> all = sets.getOrDefault(dataSet, List.of());
                if (outers == null || outers.isEmpty()) {
                    return all;
                }
                Object parentKey = outers.get(outers.size() - 1).get("_key");
                return all.stream()
                        .filter(r -> Objects.equals(parentKey, r.get("_parent")))
                        .collect(Collectors.toList());
            };
        }
    }

    private static Dataset extract(RtfDocument ref) {
        Dataset ds = new Dataset();
        List<RtfTable> tables = ref.tables();
        String text = ref.plainText();

        RtfTable t0 = tables.get(0);
        ds.scalars.put("PayDirList_Repdate", t0.cell(0, 1).text());
        ds.sets.put("pdlgt", List.of(row(
                "mor", t0.cell(4, 1).text(), "inn", t0.cell(4, 2).text(),
                "outt", t0.cell(4, 3).text(), "ev", t0.cell(4, 4).text())));
        ds.sets.put("pdlall", List.of(row(
                "mor", t0.cell(6, 1).text(), "inn", t0.cell(6, 2).text(),
                "outt", t0.cell(6, 3).text(), "ev", t0.cell(6, 4).text())));

        RtfTable t4 = tables.get(4);
        ds.sets.put("pdl511", List.of(row(
                "mor", t4.cell(0, 3).text(), "inn", t4.cell(0, 4).text(),
                "outt", t4.cell(0, 5).text(), "ev", tables.get(6).cell(0, 2).text())));
        RtfTable t7 = tables.get(7);
        ds.sets.put("pdl512", List.of(row(
                "mor", t7.cell(0, 3).text(), "inn", t7.cell(0, 4).text(),
                "outt", t7.cell(0, 5).text(), "ev", tables.get(10).cell(1, 2).text())));

        // PDLCtot: сводка (cur/mornc/...), валютная секция (hl/mor), итог (hl/ev)
        Pattern summary = Pattern.compile(
                "(EUR|USD)" + SEP + AMOUNT + SEP + AMOUNT + SEP + AMOUNT + SEP + AMOUNT);
        List<String[]> sums = new ArrayList<>();
        Matcher m = summary.matcher(text);
        while (m.find()) {
            sums.add(new String[]{m.group(1), m.group(2), m.group(3), m.group(4), m.group(5)});
        }
        Pattern pair = Pattern.compile("(Евро|Доллар США)" + SEP + AMOUNT);
        List<String[]> hlMor = findPairs(pair, text,
                idx(text, "Валютные счета") + "Валютные счета".length(), idx(text, "Код\nОПДДС"));
        List<String[]> hlEv = findPairs(pair, text,
                text.lastIndexOf("Остаток на конец дня на валютных счетах:"), text.length());
        List<Map<String, Object>> pdlctot = new ArrayList<>();
        for (int i = 0; i < sums.size(); i++) {
            Map<String, Object> r = new LinkedHashMap<>();
            r.put("cur", sums.get(i)[0]);
            r.put("mornc", sums.get(i)[1]);
            r.put("innnc", sums.get(i)[2]);
            r.put("outtnc", sums.get(i)[3]);
            r.put("evnc", sums.get(i)[4]);
            r.put("hl", hlMor.get(i)[0]);
            r.put("mor", hlMor.get(i)[1]);
            r.put("ev", hlEv.get(i)[1]);
            pdlctot.add(r);
        }
        ds.sets.put("pdlctot", pdlctot);

        // PDLBank + вложенный M: таблица банков, шаг 6 (строка, M, пустая, «Кол-во»)
        RtfTable t5 = tables.get(5);
        List<Map<String, Object>> banks = new ArrayList<>();
        List<Map<String, Object>> ms = new ArrayList<>();
        for (int r = 0; r + 4 < t5.rowCount(); r += 6) {
            String key = "bank" + banks.size();
            Map<String, Object> bank = new LinkedHashMap<>();
            bank.put("_key", key);
            bank.put("num", t5.cell(r, 0).text());
            bank.put("hl", t5.cell(r, 1).text());
            bank.put("mor", t5.cell(r, 2).text());
            bank.put("inn", t5.cell(r, 3).text());
            bank.put("outt", t5.cell(r, 4).text());
            Matcher cm = Pattern.compile("Кол-во:\\s*(\\d+)").matcher(t5.cell(r + 4, 0).text());
            assertTrue(cm.find(), "«Кол-во: N» в строке " + (r + 4));
            bank.put("cnt", cm.group(1));
            bank.put("ev", t5.cell(r + 4, 2).text());
            banks.add(bank);
            // в эталоне поля M подставлены одиночным пробелом
            ms.add(row("_parent", key,
                    "cod", " ", "nom", " ", "stat", " ", "dep", " ",
                    "rec", " ", "inn", " ", "outt", " ", "e", " "));
        }
        ds.sets.put("pdlbank", banks);
        ds.sets.put("m", ms);

        // S: plainText между «2. Прочие счета» и «Остаток на конец дня на текущих»
        Pattern sRec = Pattern.compile("(\\d+\\.\\d+)" + SEP + "([^\\x07]+?)" + SEP
                + "([^\\x07]+?)" + SEP + AMOUNT + SEP + AMOUNT + SEP + AMOUNT);
        List<Map<String, Object>> ss = new ArrayList<>();
        Matcher sm = sRec.matcher(text);
        sm.region(idx(text, "2. Прочие счета"), idx(text, "Остаток на конец дня на текущих"));
        while (sm.find()) {
            ss.add(row("num", sm.group(1), "type", sm.group(2), "hl", sm.group(3).trim(),
                    "mor", sm.group(4), "inn", sm.group(5), "outt", sm.group(6), "e", ""));
        }
        ds.sets.put("s", ss);

        // PDLCta / PDLCa / C: таблица валютных счетов
        RtfTable t13 = tables.get(13);
        List<Map<String, Object>> tas = new ArrayList<>();
        List<Map<String, Object>> cas = new ArrayList<>();
        List<Map<String, Object>> cs = new ArrayList<>();
        Map<String, Object> curTa = null;
        Map<String, Object> curCa = null;
        int caIdx = 0;
        for (int r = 0; r < t13.rowCount(); r++) {
            var row = t13.row(r);
            int cc = row.cellCount();
            if (cc == 6 && row.cell(0).text().isEmpty() && !row.cell(1).text().isEmpty()) {
                curTa = new LinkedHashMap<>();
                curTa.put("_key", "ta" + tas.size());
                curTa.put("hl", row.cell(1).text());
                curTa.put("mor", row.cell(2).text());
                curTa.put("inn", row.cell(3).text());
                curTa.put("outt", row.cell(4).text());
                tas.add(curTa);
                curCa = null;
            } else if (cc == 7 && !row.cell(2).text().isEmpty()) {
                curCa = new LinkedHashMap<>();
                curCa.put("_key", "ca" + caIdx++);
                curCa.put("_parent", curTa.get("_key"));
                curCa.put("hl", row.cell(2).text());
                curCa.put("mor", row.cell(3).text());
                curCa.put("inn", row.cell(4).text());
                curCa.put("outt", row.cell(5).text());
                cas.add(curCa);
            } else if (cc >= 8 && row.cell(0).text().isEmpty() && row.cell(1).text().isEmpty()
                    && row.cell(2).text().isEmpty() && curCa != null) {
                cs.add(row("_parent", curCa.get("_key"),
                        "cod", " ", "snumber", " ", "bds_capt", " ", "dep_code", " ",
                        "rec", " ", "inn", " ", "outt", " ", "e", " "));
            }
        }
        ds.sets.put("pdlcta", tas);
        ds.sets.put("pdlca", cas);
        ds.sets.put("c", cs);
        return ds;
    }

    private static List<String[]> findPairs(Pattern p, String text, int from, int to) {
        List<String[]> out = new ArrayList<>();
        Matcher m = p.matcher(text);
        m.region(from, to);
        while (m.find()) {
            out.add(new String[]{m.group(1), m.group(2)});
        }
        return out;
    }

    private static int idx(String text, String needle) {
        int i = text.indexOf(needle);
        if (i < 0) {
            throw new IllegalStateException("не найден якорь: " + needle);
        }
        return i;
    }

    private static Map<String, Object> row(Object... kv) {
        Map<String, Object> m = new LinkedHashMap<>();
        for (int i = 0; i < kv.length; i += 2) {
            m.put((String) kv[i], kv[i + 1]);
        }
        return m;
    }
}
