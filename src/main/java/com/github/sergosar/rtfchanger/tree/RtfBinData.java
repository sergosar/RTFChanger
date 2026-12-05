package com.github.sergosar.rtfchanger.tree;

import java.io.IOException;
import java.io.OutputStream;

/**
 * Сырые данные, следующие за управляющим словом <code>\binN</code>.
 */
public final class RtfBinData extends RtfNode {

    private final byte[] data;

    public RtfBinData(byte[] data) {
        this.data = data;
    }

    public byte[] data() {
        return data;
    }

    @Override
    public void writeTo(OutputStream out) throws IOException {
        out.write(data);
    }

    @Override
    public RtfBinData deepCopy() {
        return new RtfBinData(data.clone());
    }

    @Override
    public String toString() {
        return "RtfBinData{" + data.length + " байт}";
    }
}
