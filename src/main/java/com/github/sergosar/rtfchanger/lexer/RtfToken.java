package com.github.sergosar.rtfchanger.lexer;

import java.io.IOException;
import java.io.OutputStream;
import java.nio.charset.Charset;
import java.util.Arrays;

/**
 * Неизменяемый токен RTF-потока.
 *
 * <p>Каждый токен хранит точный срез исходных байтов ({@link #raw()}),
 * поэтому конкатенация raw-байтов всех токенов документа побайтово
 * совпадает с исходным файлом.
 */
public final class RtfToken {

    public enum Type {
        /** Открывающая скобка группы: <code>{</code> */
        OPEN_GROUP,
        /** Закрывающая скобка группы: <code>}</code> */
        CLOSE_GROUP,
        /** Управляющее слово: <code>\trowd</code>, <code>\cellx10210</code>, <code>\par</code> */
        CONTROL_WORD,
        /** Управляющий символ: <code>\\</code>, <code>\{</code>, <code>\}</code>, <code>\~</code>, <code>\*</code> и т.п. */
        CONTROL_SYMBOL,
        /** Шестнадцатеричный escape вида <code>\'e5</code> (байт в кодировке документа) */
        HEX_ESCAPE,
        /** Обычный текст в исходной кодировке документа */
        TEXT,
        /** Сырые данные после управляющего слова <code>\binN</code> */
        BIN_DATA
    }

    private final Type type;
    private final byte[] raw;
    private final String word;
    private final Integer param;

    private RtfToken(Type type, byte[] raw, String word, Integer param) {
        this.type = type;
        this.raw = raw;
        this.word = word;
        this.param = param;
    }

    static RtfToken of(Type type, byte[] source, int from, int to) {
        return new RtfToken(type, Arrays.copyOfRange(source, from, to), null, null);
    }

    static RtfToken controlWord(byte[] source, int from, int to, String word, Integer param) {
        return new RtfToken(Type.CONTROL_WORD, Arrays.copyOfRange(source, from, to), word, param);
    }

    public Type type() {
        return type;
    }

    /** Имя управляющего слова без '\' (только для {@link Type#CONTROL_WORD}), иначе null. */
    public String word() {
        return word;
    }

    /** Числовой параметр управляющего слова (только для {@link Type#CONTROL_WORD}), может быть null. */
    public Integer param() {
        return param;
    }

    /** Точные исходные байты токена. */
    public byte[] raw() {
        return raw;
    }

    /** Декодирует raw-байты токена указанной кодировкой (осмысленно для TEXT и HEX_ESCAPE). */
    public String decode(Charset charset) {
        return new String(raw, charset);
    }

    public void writeTo(OutputStream out) throws IOException {
        out.write(raw);
    }

    @Override
    public String toString() {
        StringBuilder sb = new StringBuilder(type.name());
        if (word != null) {
            sb.append('[').append(word);
            if (param != null) {
                sb.append(' ').append(param);
            }
            sb.append(']');
        }
        sb.append(" '");
        for (byte b : raw.length > 30 ? Arrays.copyOf(raw, 30) : raw) {
            char c = (char) (b & 0xFF);
            sb.append(c == '\r' ? '␍' : c == '\n' ? '␊' : (c >= 32 && c < 127) ? c : '·');
        }
        if (raw.length > 30) {
            sb.append('…');
        }
        return sb.append('\'').toString();
    }
}
