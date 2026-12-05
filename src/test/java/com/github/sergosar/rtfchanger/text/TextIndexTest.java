package com.github.sergosar.rtfchanger.text;

import com.github.sergosar.rtfchanger.tree.RtfDocument;
import com.github.sergosar.rtfchanger.tree.RtfNode;
import org.junit.jupiter.api.Test;

import java.nio.charset.Charset;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class TextIndexTest {

    private static final Charset CP1251 = Charset.forName("windows-1251");

    private RtfDocument doc(String source) {
        return RtfDocument.parse(source.getBytes(CP1251));
    }

    @Test
    void skipsDestinationsAndFormatting() {
        RtfDocument doc = doc("{\\rtf1\\ansicpg1251{\\fonttbl{\\f0 Arial;}}{\\stylesheet{\\s0 Normal;}}Привет {\\b мир}}");
        assertEquals("Привет мир", doc.plainText());
    }

    @Test
    void decodesUnicodeWithFallback() {
        RtfDocument doc = doc("{\\rtf1\\uc1\\u1055?\\u1088?}");
        assertEquals("Пр", doc.plainText());
    }

    @Test
    void decodesHexEscapes() {
        RtfDocument doc = doc("{\\rtf1\\ansicpg1251\\'cf\\'f0}");
        assertEquals("Пр", doc.plainText());
    }

    @Test
    void findsMarkerSplitAcrossGroups() {
        RtfDocument doc = doc("{\\rtf1\\\\Sc{\\i an}(Ba{\\b nk}55)\\\\}");
        TextIndex index = doc.textIndex();
        assertEquals("\\Scan(Bank55)\\", index.text());
        int pos = index.indexOf("\\Scan(Bank55)\\");
        assertEquals(0, pos);
        List<TextSegment> segments = index.locate(pos, pos + "\\Scan(Bank55)\\".length());
        assertTrue(segments.size() >= 4, "маркер должен покрываться несколькими узлами, а не " + segments);
    }

    @Test
    void emitsStructuralMarks() {
        RtfDocument doc = doc("{\\rtf1 a\\par b\\cell c\\row}");
        assertEquals("a\nbc", doc.plainText());
    }

    @Test
    void replacesMarkerAcrossGroups() {
        RtfDocument doc = doc("{\\rtf1 \\\\Sc{\\i an}(x)\\\\ tail}");
        TextIndex index = doc.textIndex();
        int pos = index.indexOf("\\Scan(x)\\");
        assertTrue(pos >= 0, "маркер не найден в: " + index.text());
        index.replace(pos, pos + "\\Scan(x)\\".length(), "VAL");

        RtfDocument reparsed = RtfDocument.parse(doc.toBytes());
        assertEquals("VAL tail", reparsed.plainText().trim());
        assertTrue(new String(doc.toBytes(), CP1251).contains("\\i"),
                "группа форматирования \\i должна остаться в документе");
    }

    @Test
    void replacesInsideSingleTextNode() {
        RtfDocument doc = doc("{\\rtf1 abc}");
        TextIndex index = doc.textIndex();
        int pos = index.indexOf("b");
        index.replace(pos, pos + 1, "X");
        assertEquals("aXc", RtfDocument.parse(doc.toBytes()).plainText());
    }

    @Test
    void replacedTextInheritsFirstSegmentNode() {
        RtfDocument doc = doc("{\\rtf1\\ansicpg1251\\'cf{\\b р}ивет}");
        TextIndex index = doc.textIndex();
        assertEquals("Привет", index.text());
        List<TextSegment> segments = index.locate(0, 2);
        assertEquals(2, segments.size(), "'П' — hex-escape, 'р' — в группе {\\b}");
        RtfNode first = segments.get(0).node();
        assertTrue(first.getClass().getSimpleName().equals("RtfHexEscape"));
    }
}
