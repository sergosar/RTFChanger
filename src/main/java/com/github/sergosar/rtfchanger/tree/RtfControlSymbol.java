package com.github.sergosar.rtfchanger.tree;

import java.io.IOException;
import java.io.OutputStream;
import java.nio.charset.Charset;

/**
 * Управляющий символ: <code>\\</code>, <code>\{</code>, <code>\}</code>, <code>\~</code>, <code>\*</code> и т.п.
 */
public final class RtfControlSymbol extends RtfNode {

    private final char symbol;

    public RtfControlSymbol(char symbol) {
        this.symbol = symbol;
    }

    /** Символ после обратного слэша. */
    public char symbol() {
        return symbol;
    }

    @Override
    public void writeTo(OutputStream out) throws IOException {
        out.write('\\');
        out.write(symbol);
    }

    @Override
    public RtfControlSymbol deepCopy() {
        return new RtfControlSymbol(symbol);
    }

    @Override
    public String toString() {
        return "RtfControlSymbol{\\" + symbol + "}";
    }
}
