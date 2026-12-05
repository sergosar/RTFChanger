package com.github.sergosar.rtfchanger.tree;

/**
 * Ошибка разбора RTF-документа.
 */
public class RtfParseException extends RuntimeException {

    public RtfParseException(String message) {
        super(message);
    }
}
