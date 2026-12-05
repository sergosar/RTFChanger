package com.github.sergosar.rtfchanger.lexer;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

class RtfLexerTest {

    private final RtfLexer lexer = new RtfLexer();

    private static List<RtfToken.Type> types(List<RtfToken> tokens) {
        return tokens.stream().map(RtfToken::type).collect(Collectors.toList());
    }

    private List<RtfToken> tokenize(String ascii) {
        return lexer.tokenize(ascii.getBytes(StandardCharsets.US_ASCII));
    }

    @Test
    void tokenizesSimpleDocument() {
        List<RtfToken> tokens = tokenize("{\\rtf1\\ansi Hello}");
        assertEquals(List.of(
                RtfToken.Type.OPEN_GROUP,
                RtfToken.Type.CONTROL_WORD,
                RtfToken.Type.CONTROL_WORD,
                RtfToken.Type.TEXT,
                RtfToken.Type.CLOSE_GROUP), types(tokens));
        assertEquals("rtf", tokens.get(1).word());
        assertEquals(1, tokens.get(1).param());
        assertEquals("ansi", tokens.get(2).word());
        assertNull(tokens.get(2).param());
        assertEquals("Hello", tokens.get(3).decode(StandardCharsets.US_ASCII));
    }

    @Test
    void tokenizesNegativeParam() {
        List<RtfToken> tokens = tokenize("\\cellx-100");
        assertEquals("cellx", tokens.get(0).word());
        assertEquals(-100, tokens.get(0).param());
    }

    @Test
    void delimiterSpaceBelongsToControlWord() {
        List<RtfToken> tokens = tokenize("\\fs20 text");
        assertEquals(RtfToken.Type.CONTROL_WORD, tokens.get(0).type());
        assertEquals("\\fs20 ", new String(tokens.get(0).raw(), StandardCharsets.US_ASCII));
        assertEquals("text", tokens.get(1).decode(StandardCharsets.US_ASCII));
    }

    @Test
    void tokenizesHexEscapes() {
        List<RtfToken> tokens = tokenize("\\'e5\\'ea");
        assertEquals(List.of(RtfToken.Type.HEX_ESCAPE, RtfToken.Type.HEX_ESCAPE), types(tokens));
    }

    @Test
    void literalBackslashIsControlSymbol() {
        List<RtfToken> tokens = tokenize("\\\\Scan(x)");
        assertEquals(List.of(RtfToken.Type.CONTROL_SYMBOL, RtfToken.Type.TEXT), types(tokens));
        assertEquals("Scan(x)", tokens.get(1).decode(StandardCharsets.US_ASCII));
    }

    @Test
    void escapedBracesAreControlSymbols() {
        List<RtfToken> tokens = tokenize("\\{x\\}");
        assertEquals(List.of(
                RtfToken.Type.CONTROL_SYMBOL,
                RtfToken.Type.TEXT,
                RtfToken.Type.CONTROL_SYMBOL), types(tokens));
    }

    @Test
    void binDataIsNotTokenized() {
        List<RtfToken> tokens = tokenize("\\bin4AB{C");
        assertEquals(List.of(RtfToken.Type.CONTROL_WORD, RtfToken.Type.BIN_DATA), types(tokens));
        assertEquals("bin", tokens.get(0).word());
        assertEquals(4, tokens.get(0).param());
        assertEquals("AB{C", tokens.get(1).decode(StandardCharsets.US_ASCII));
    }

    @Test
    void textStopsAtSpecialChars() {
        List<RtfToken> tokens = tokenize("abc{d\\par}");
        assertEquals(List.of(
                RtfToken.Type.TEXT,
                RtfToken.Type.OPEN_GROUP,
                RtfToken.Type.TEXT,
                RtfToken.Type.CONTROL_WORD,
                RtfToken.Type.CLOSE_GROUP), types(tokens));
    }

    static Stream<Arguments> sampleFiles() throws IOException {
        List<Arguments> files;
        try (Stream<Path> walk = Files.walk(Path.of("src/test/resources/samples"))) {
            files = walk.filter(Files::isRegularFile)
                    .sorted()
                    .map(p -> Arguments.of(p))
                    .collect(Collectors.toList());
        }
        return files.stream();
    }

    @ParameterizedTest(name = "round-trip: {0}")
    @MethodSource("sampleFiles")
    void roundTripIsByteExact(Path file) throws IOException {
        byte[] source = Files.readAllBytes(file);
        List<RtfToken> tokens = lexer.tokenize(source);
        ByteArrayOutputStream out = new ByteArrayOutputStream(source.length);
        for (RtfToken token : tokens) {
            token.writeTo(out);
        }
        assertArrayEquals(source, out.toByteArray(), () -> "расхождение в файле " + file);
    }
}
