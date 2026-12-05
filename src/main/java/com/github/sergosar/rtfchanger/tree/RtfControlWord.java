package com.github.sergosar.rtfchanger.tree;

import com.github.sergosar.rtfchanger.lexer.RtfToken;

import java.io.IOException;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;

/**
 * Управляющее слово: <code>\trowd</code>, <code>\cellx10210</code>, <code>\fs20 </code>.
 *
 * <p>Хранит исходные байты и регенерирует их только после изменения
 * слова или параметра — неизменённый узел сериализуется точно как в источнике.
 */
public final class RtfControlWord extends RtfNode {

    private String word;
    private Integer param;
    private final boolean delimiterSpace;
    private byte[] raw;

    private RtfControlWord(String word, Integer param, boolean delimiterSpace, byte[] raw) {
        this.word = word;
        this.param = param;
        this.delimiterSpace = delimiterSpace;
        this.raw = raw;
    }

    public RtfControlWord(String word, Integer param) {
        this(word, param, false, null);
        this.raw = regenerate();
    }

    static RtfControlWord fromToken(RtfToken token) {
        byte[] raw = token.raw();
        boolean delimiterSpace = raw.length > 0 && raw[raw.length - 1] == ' ';
        return new RtfControlWord(token.word(), token.param(), delimiterSpace, raw);
    }

    public String word() {
        return word;
    }

    public Integer param() {
        return param;
    }

    public void setWord(String word) {
        this.word = word;
        this.raw = regenerate();
    }

    public void setParam(Integer param) {
        this.param = param;
        this.raw = regenerate();
    }

    private byte[] regenerate() {
        StringBuilder sb = new StringBuilder("\\").append(word);
        if (param != null) {
            sb.append(param);
        }
        if (delimiterSpace) {
            sb.append(' ');
        }
        return sb.toString().getBytes(StandardCharsets.US_ASCII);
    }

    @Override
    public void writeTo(OutputStream out) throws IOException {
        out.write(raw);
    }

    @Override
    public RtfControlWord deepCopy() {
        return new RtfControlWord(word, param, delimiterSpace, raw.clone());
    }

    @Override
    public String toString() {
        return "RtfControlWord{\\" + word + (param != null ? param : "") + "}";
    }
}
