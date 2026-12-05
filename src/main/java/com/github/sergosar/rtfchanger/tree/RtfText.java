package com.github.sergosar.rtfchanger.tree;

import java.io.IOException;
import java.io.OutputStream;
import java.nio.charset.Charset;

/**
 * Текстовый фрагмент документа в исходной кодировке.
 */
public final class RtfText extends RtfNode {

    private byte[] bytes;

    public RtfText(byte[] bytes) {
        this.bytes = bytes;
    }

    public RtfText(String text, Charset charset) {
        this.bytes = escape(text.getBytes(charset));
    }

    /** Текущие байты фрагмента (включая RTF-экранирование, если оно было в источнике). */
    public byte[] bytes() {
        return bytes;
    }

    /** Декодирует байты фрагмента указанной кодировкой. */
    public String decode(Charset charset) {
        return new String(bytes, charset);
    }

    /**
     * Заменяет текст фрагмента. Символы <code>{</code>, <code>}</code> и <code>\</code>
     * автоматически экранируются по правилам RTF.
     */
    public void setText(String text, Charset charset) {
        this.bytes = escape(text.getBytes(charset));
    }

    private static byte[] escape(byte[] source) {
        int extra = 0;
        for (byte b : source) {
            if (b == '{' || b == '}' || b == '\\') {
                extra++;
            }
        }
        if (extra == 0) {
            return source;
        }
        byte[] escaped = new byte[source.length + extra];
        int j = 0;
        for (byte b : source) {
            if (b == '{' || b == '}' || b == '\\') {
                escaped[j++] = '\\';
            }
            escaped[j++] = b;
        }
        return escaped;
    }

    @Override
    public void writeTo(OutputStream out) throws IOException {
        out.write(bytes);
    }

    @Override
    public RtfText deepCopy() {
        return new RtfText(bytes.clone());
    }

    @Override
    public String toString() {
        StringBuilder sb = new StringBuilder("RtfText{");
        for (byte b : bytes.length > 40 ? java.util.Arrays.copyOf(bytes, 40) : bytes) {
            char c = (char) (b & 0xFF);
            sb.append(c == '\r' ? '␍' : c == '\n' ? '␊' : (c >= 32 && c < 127) ? c : '·');
        }
        return sb.append(bytes.length > 40 ? "…" : "").append('}').toString();
    }
}
