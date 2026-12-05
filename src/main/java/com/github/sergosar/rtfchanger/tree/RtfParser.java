package com.github.sergosar.rtfchanger.tree;

import com.github.sergosar.rtfchanger.lexer.RtfLexer;
import com.github.sergosar.rtfchanger.lexer.RtfToken;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.List;

/**
 * Строит дерево {@link RtfGroup} из потока токенов {@link RtfLexer}.
 *
 * <p>Документ обязан быть одной корневой группой; несбалансированные
 * скобки и содержимое вне корня приводят к {@link RtfParseException}.
 */
public final class RtfParser {

    public RtfGroup parse(byte[] source) {
        List<RtfToken> tokens = new RtfLexer().tokenize(source);
        RtfGroup root = null;
        Deque<RtfGroup> stack = new ArrayDeque<>();
        for (RtfToken token : tokens) {
            switch (token.type()) {
                case OPEN_GROUP: {
                    RtfGroup group = new RtfGroup();
                    if (stack.isEmpty()) {
                        if (root != null) {
                            throw new RtfParseException("обнаружена вторая корневая группа верхнего уровня");
                        }
                        root = group;
                    } else {
                        stack.peek().append(group);
                    }
                    stack.push(group);
                    break;
                }
                case CLOSE_GROUP: {
                    if (stack.isEmpty()) {
                        throw new RtfParseException("несбалансированная закрывающая скобка '}'");
                    }
                    stack.pop();
                    break;
                }
                default: {
                    if (stack.isEmpty()) {
                        throw new RtfParseException("содержимое вне корневой группы: " + token);
                    }
                    stack.peek().append(toNode(token));
                }
            }
        }
        if (root == null) {
            throw new RtfParseException("корневая группа не найдена — документ пуст или не является RTF");
        }
        if (!stack.isEmpty()) {
            throw new RtfParseException("несбалансированная открывающая скобка '{': не закрыто групп — " + stack.size());
        }
        return root;
    }

    private static RtfNode toNode(RtfToken token) {
        switch (token.type()) {
            case CONTROL_WORD:
                return RtfControlWord.fromToken(token);
            case CONTROL_SYMBOL:
                return new RtfControlSymbol((char) (token.raw()[1] & 0xFF));
            case HEX_ESCAPE:
                return RtfHexEscape.fromToken(token);
            case TEXT:
                return new RtfText(token.raw());
            case BIN_DATA:
                return new RtfBinData(token.raw());
            default:
                throw new RtfParseException("неожиданный токен внутри группы: " + token);
        }
    }
}
