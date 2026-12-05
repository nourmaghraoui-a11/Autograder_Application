package com.nounou.autograder.execution;

import java.util.ArrayList;
import java.util.List;

/**
 * Splits a command string into argv tokens without invoking a shell interpreter.
 */
public final class CommandTokenizer {

    private CommandTokenizer() {
    }

    public static List<String> tokenize(String command) {
        if (command == null || command.isBlank()) {
            throw new IllegalArgumentException("Command must not be blank.");
        }
        List<String> tokens = new ArrayList<>();
        StringBuilder current = new StringBuilder();
        boolean inSingleQuote = false;
        boolean inDoubleQuote = false;

        for (int i = 0; i < command.length(); i++) {
            char c = command.charAt(i);
            if (c == '\'' && !inDoubleQuote) {
                inSingleQuote = !inSingleQuote;
            } else if (c == '"' && !inSingleQuote) {
                inDoubleQuote = !inDoubleQuote;
            } else if (Character.isWhitespace(c) && !inSingleQuote && !inDoubleQuote) {
                if (!current.isEmpty()) {
                    tokens.add(current.toString());
                    current.setLength(0);
                }
            } else {
                current.append(c);
            }
        }
        if (inSingleQuote || inDoubleQuote) {
            throw new IllegalArgumentException("Unterminated quote in command.");
        }
        if (!current.isEmpty()) {
            tokens.add(current.toString());
        }
        if (tokens.isEmpty()) {
            throw new IllegalArgumentException("Command produced no tokens.");
        }
        return tokens;
    }
}
