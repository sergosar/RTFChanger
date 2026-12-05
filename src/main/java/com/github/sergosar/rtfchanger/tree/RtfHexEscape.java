package com.github.sergosar.rtfchanger.tree;

import com.github.sergosar.rtfchanger.lexer.RtfToken;

import java.io.IOException;
import java.io.OutputStream;
import java.nio.charset.Charset;

/**
 * Шестнадцатеричный escape вида <code>\'e5</code> — один байт в кодировке документа.
 */
public final class RtfHexEscape extends RtfNode {

    private int value;
    private byte[] raw;

    private RtfHexEscape(int value, byte[] raw) {
        this.value = value;
        this.raw = raw;
    }

    public RtfHexEscape(int value) {
        this(value, null);
        this.raw = regenerate();
    }

    static RtfHexEscape fromToken(RtfToken token) {
        byte[] raw = token.raw();
        int value = 0;
        if (raw.length >= 4) {
            value = Integer.parseInt(new String(raw, 2, 2, java.nio.charset.StandardCharsets.US_ASCII), 16);
        }
        return new RtfHexEscape(value, raw);
    }

    /** Значение байта (0..255). */
    public int value() {
        return value;
    }

    public void setValue(int value) {
        this.value = value;
        this.raw = regenerate();
    }

    /** Декодирует байт указанной кодировкой. */
    public String decode(Charset charset) {
        return new String(new byte[]{(byte) value}, charset);
    }

    private byte[] regenerate() {
        return String.format("\\'%02x", value).getBytes(java.nio.charset.StandardCharsets.US_ASCII);
    }

    @Override
    public void writeTo(OutputStream out) throws IOException {
        out.write(raw);
    }

    @Override
    public RtfHexEscape deepCopy() {
        return new RtfHexEscape(value, raw.clone());
    }

    @Override
    public String toString() {
        return "RtfHexEscape{" + String.format("\\'%02x", value) + "}";
    }
}
