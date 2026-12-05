package com.github.sergosar.rtfchanger.lexer;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

/**
 * Лексер RTF: разбивает исходный байтовый поток на токены {@link RtfToken}.
 *
 * <p>Лексер ничего не декодирует и не выбрасывает: конкатенация
 * {@link RtfToken#raw()} всех токенов побайтово совпадает с входом.
 */
public final class RtfLexer {

    public List<RtfToken> tokenize(byte[] source) {
        List<RtfToken> tokens = new ArrayList<>();
        int i = 0;
        int n = source.length;
        while (i < n) {
            int b = source[i] & 0xFF;
            if (b == '{') {
                tokens.add(RtfToken.of(RtfToken.Type.OPEN_GROUP, source, i, i + 1));
                i++;
            } else if (b == '}') {
                tokens.add(RtfToken.of(RtfToken.Type.CLOSE_GROUP, source, i, i + 1));
                i++;
            } else if (b == '\\') {
                i = readBackslashToken(source, i, tokens);
            } else {
                int start = i;
                while (i < n && source[i] != '{' && source[i] != '}' && source[i] != '\\') {
                    i++;
                }
                tokens.add(RtfToken.of(RtfToken.Type.TEXT, source, start, i));
            }
        }
        return tokens;
    }

    private int readBackslashToken(byte[] src, int i, List<RtfToken> tokens) {
        int n = src.length;
        if (i + 1 >= n) {
            tokens.add(RtfToken.of(RtfToken.Type.TEXT, src, i, i + 1));
            return i + 1;
        }
        int next = src[i + 1] & 0xFF;
        if (isLetter(next)) {
            return readControlWord(src, i, tokens);
        }
        if (next == '\'') {
            int end = Math.min(i + 4, n);
            tokens.add(RtfToken.of(RtfToken.Type.HEX_ESCAPE, src, i, end));
            return end;
        }
        tokens.add(RtfToken.of(RtfToken.Type.CONTROL_SYMBOL, src, i, i + 2));
        return i + 2;
    }

    private int readControlWord(byte[] src, int i, List<RtfToken> tokens) {
        int n = src.length;
        int j = i + 1;
        while (j < n && isLetter(src[j] & 0xFF)) {
            j++;
        }
        String word = new String(src, i + 1, j - i - 1, StandardCharsets.US_ASCII);
        boolean negative = false;
        if (j < n && src[j] == '-') {
            negative = true;
            j++;
        }
        int numStart = j;
        while (j < n && isDigit(src[j] & 0xFF)) {
            j++;
        }
        Integer param = null;
        if (j > numStart) {
            int value = Integer.parseInt(new String(src, numStart, j - numStart, StandardCharsets.US_ASCII));
            param = negative ? -value : value;
        }
        if (j < n && src[j] == ' ') {
            j++;
        }
        tokens.add(RtfToken.controlWord(src, i, j, word, param));
        if ("bin".equals(word) && param != null && param > 0) {
            int end = Math.min(j + param, n);
            tokens.add(RtfToken.of(RtfToken.Type.BIN_DATA, src, j, end));
            return end;
        }
        return j;
    }

    private static boolean isLetter(int c) {
        return (c >= 'a' && c <= 'z') || (c >= 'A' && c <= 'Z');
    }

    private static boolean isDigit(int c) {
        return c >= '0' && c <= '9';
    }
}
