package com.github.sergosar.rtfchanger.tree;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class RtfParserTest {

    private static final java.nio.charset.Charset CP1251 = java.nio.charset.Charset.forName("windows-1251");

    private RtfGroup parse(String ascii) {
        return new RtfParser().parse(ascii.getBytes(StandardCharsets.US_ASCII));
    }

    @Test
    void parsesSimpleDocument() {
        RtfGroup root = parse("{\\rtf1\\ansi Hello}");
        assertEquals(3, root.childCount());
        RtfControlWord rtf = assertInstanceOf(RtfControlWord.class, root.childAt(0));
        assertEquals("rtf", rtf.word());
        assertEquals(1, rtf.param());
        RtfText text = assertInstanceOf(RtfText.class, root.childAt(2));
        assertEquals("Hello", text.decode(StandardCharsets.US_ASCII));
    }

    @Test
    void parsesNestedGroups() {
        RtfGroup root = parse("{a{b}c}");
        assertEquals(3, root.childCount());
        RtfGroup inner = assertInstanceOf(RtfGroup.class, root.childAt(1));
        assertEquals("b", ((RtfText) inner.childAt(0)).decode(StandardCharsets.US_ASCII));
        assertEquals(root, inner.parent());
    }

    @Test
    void detectsDestinations() {
        RtfGroup root = parse("{\\rtf1{\\fonttbl{\\f0 Arial;}}{\\*\\unknown x}текст}");
        List<RtfGroup> groups = root.childGroups();
        assertEquals(2, groups.size());
        assertEquals("fonttbl", groups.get(0).destinationName());
        assertTrue(groups.get(0).isDestination());
        assertEquals("unknown", groups.get(1).destinationName());
        RtfGroup font = groups.get(0).childGroups().get(0);
        assertNull(font.destinationName(), "группа {\\f0 Arial;} — обычная, не destination");
    }

    @Test
    void detectsCharsetFromAnsicpg() {
        RtfDocument doc = RtfDocument.parse("{\\rtf1\\ansi\\ansicpg1251 x}".getBytes(StandardCharsets.US_ASCII));
        assertEquals(CP1251, doc.charset());
        RtfDocument doc2 = RtfDocument.parse("{\\rtf1\\ansi x}".getBytes(StandardCharsets.US_ASCII));
        assertEquals("windows-1252", doc2.charset().name());
    }

    @Test
    void rejectsUnbalancedDocuments() {
        assertThrows(RtfParseException.class, () -> parse("{a"));
        assertThrows(RtfParseException.class, () -> parse("a}"));
        assertThrows(RtfParseException.class, () -> parse("без групп"));
        assertThrows(RtfParseException.class, () -> parse("{a}{b}"));
    }

    @Test
    void deepCopyIsIndependent() {
        RtfGroup root = parse("{\\rtf1 {\\b текст}}");
        RtfGroup copy = root.deepCopy();
        assertArrayEquals(root.toBytes(), copy.toBytes());

        RtfText originalText = (RtfText) root.childGroups().get(0).childAt(1);
        originalText.setText("ИЗМЕНЕНО", StandardCharsets.US_ASCII);
        assertFalse(java.util.Arrays.equals(root.toBytes(), copy.toBytes()),
                "изменение оригинала не должно затрагивать копию");
    }

    @Test
    void removeDetachesNode() {
        RtfGroup root = parse("{a{b}c}");
        RtfGroup inner = (RtfGroup) root.childAt(1);
        assertTrue(inner.remove());
        assertEquals("{ac}", new String(root.toBytes(), StandardCharsets.US_ASCII));
        assertNull(inner.parent());
    }

    @Test
    void setTextEscapesSpecialChars() {
        RtfText text = new RtfText("a{b}\\c", StandardCharsets.US_ASCII);
        assertEquals("a\\{b\\}\\\\c", new String(text.toBytes(), StandardCharsets.US_ASCII));
    }

    @Test
    void controlWordMutationRegeneratesRaw() {
        RtfGroup root = parse("{\\cellx10210}");
        RtfControlWord cellx = (RtfControlWord) root.childAt(0);
        assertEquals("{\\cellx10210}", new String(root.toBytes(), StandardCharsets.US_ASCII));
        cellx.setParam(9000);
        assertEquals("{\\cellx9000}", new String(root.toBytes(), StandardCharsets.US_ASCII));
    }

    static Stream<Arguments> sampleFiles() throws IOException {
        List<Arguments> files;
        try (Stream<Path> walk = Files.walk(Path.of("src/test/resources/samples"))) {
            files = walk.filter(Files::isRegularFile)
                    .sorted()
                    .map(Arguments::of)
                    .collect(Collectors.toList());
        }
        return files.stream();
    }

    @ParameterizedTest(name = "round-trip дерева: {0}")
    @MethodSource("sampleFiles")
    void treeRoundTripIsByteExact(Path file) throws IOException {
        byte[] source = Files.readAllBytes(file);
        RtfDocument doc = RtfDocument.parse(source);
        assertNotNull(doc.root());
        assertArrayEquals(source, doc.toBytes(), () -> "расхождение в файле " + file);
    }

    @ParameterizedTest(name = "round-trip копии: {0}")
    @MethodSource("sampleFiles")
    void deepCopyRoundTripIsByteExact(Path file) throws IOException {
        byte[] source = Files.readAllBytes(file);
        RtfDocument doc = RtfDocument.parse(source);
        assertArrayEquals(source, doc.root().deepCopy().toBytes(),
                () -> "расхождение в копии файла " + file);
    }
}
