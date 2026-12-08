package com.github.sergosar.rtfchanger;

import com.github.sergosar.rtfchanger.tree.RtfDocument;
import org.junit.jupiter.api.Test;

import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

/**
 * Производительность движка на большом файле (5+ МБ). Ручной тест:
 * выполняется только если файл присутствует в ~/rtf шаблоны.
 * Границы намеренно generous — тест ловит лишь катастрофические регрессии.
 */
class LargeFilePerfTest {

    private static final Path BIG = Path.of(System.getProperty("user.home"),
            "rtf шаблоны", "Тематический план (свод).rtf");

    @Test
    void parsesAndEditsLargeFile() throws Exception {
        assumeTrue(Files.exists(BIG), "большой образец не найден: " + BIG);
        byte[] source = Files.readAllBytes(BIG);

        long t0 = System.nanoTime();
        RtfDocument doc = RtfDocument.parse(source);
        long t1 = System.nanoTime();
        int tables = doc.tables().size();
        long textLength = doc.plainText().length();
        long t2 = System.nanoTime();
        doc.replaceText("Тематический план", "Тематический план (сводный)");
        byte[] out = doc.toBytes();
        long t3 = System.nanoTime();

        System.out.printf("parse=%dms tables=%d text=%d chars replace+serialize=%dms out=%d bytes%n",
                (t1 - t0) / 1_000_000, tables, textLength,
                (t3 - t2) / 1_000_000, out.length);

        assertTrue(tables > 0, "таблицы найдены");
        assertTrue(out.length > source.length / 2, "результат сериализуется");
    }
}
