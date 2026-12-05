package com.nounou.autograder.plagiarism;

import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Normalizes Java source code by stripping comments and whitespace, normalizing literals,
 * and systematically renaming non-keyword identifiers so variable-renaming plagiarism is detected.
 */
@Component
public class CodeNormalizer {

    private static final Set<String> JAVA_KEYWORDS = Set.of(
            "abstract", "assert", "boolean", "break", "byte", "case", "catch", "char", "class",
            "const", "continue", "default", "do", "double", "else", "enum", "extends", "final",
            "finally", "float", "for", "goto", "if", "implements", "import", "instanceof", "int",
            "interface", "long", "native", "new", "package", "private", "protected", "public",
            "return", "short", "static", "strictfp", "super", "switch", "synchronized", "this",
            "throw", "throws", "transient", "try", "void", "volatile", "while", "var", "record",
            "sealed", "permits", "yield", "true", "false", "null"
    );

    public List<String> normalizeToTokens(String sourceCode) {
        if (sourceCode == null || sourceCode.isBlank()) {
            return List.of();
        }

        List<String> rawTokens = stripCommentsAndTokenize(sourceCode);
        Map<String, String> identifierMap = new HashMap<>();
        List<String> normalized = new ArrayList<>(rawTokens.size());

        for (String token : rawTokens) {
            if (isIdentifier(token) && !JAVA_KEYWORDS.contains(token)) {
                String renamed = identifierMap.computeIfAbsent(
                        token, k -> "v" + identifierMap.size());
                normalized.add(renamed);
            } else {
                normalized.add(token);
            }
        }
        return normalized;
    }

    private List<String> stripCommentsAndTokenize(String src) {
        List<String> tokens = new ArrayList<>();
        int n = src.length();
        int i = 0;

        while (i < n) {
            char c = src.charAt(i);

            // Whitespace
            if (Character.isWhitespace(c)) {
                i++;
                continue;
            }

            // Line comment //
            if (c == '/' && i + 1 < n && src.charAt(i + 1) == '/') {
                i += 2;
                while (i < n && src.charAt(i) != '\n') {
                    i++;
                }
                continue;
            }

            // Block comment /* ... */
            if (c == '/' && i + 1 < n && src.charAt(i + 1) == '*') {
                i += 2;
                while (i + 1 < n && !(src.charAt(i) == '*' && src.charAt(i + 1) == '/')) {
                    i++;
                }
                i = Math.min(n, i + 2);
                continue;
            }

            // String literal "..."
            if (c == '"') {
                i = skipQuotedLiteral(src, i + 1, '"');
                tokens.add("STR");
                continue;
            }

            // Char literal '...'
            if (c == '\'') {
                i = skipQuotedLiteral(src, i + 1, '\'');
                tokens.add("CHR");
                continue;
            }

            // Identifier or keyword
            if (Character.isJavaIdentifierStart(c)) {
                int start = i;
                i++;
                while (i < n && Character.isJavaIdentifierPart(src.charAt(i))) {
                    i++;
                }
                tokens.add(src.substring(start, i));
                continue;
            }

            // Numeric literal
            if (Character.isDigit(c)) {
                while (i < n && (Character.isLetterOrDigit(src.charAt(i)) || src.charAt(i) == '.' || src.charAt(i) == '_')) {
                    i++;
                }
                tokens.add("NUM");
                continue;
            }

            // Multi-char operators
            if (i + 1 < n) {
                String two = src.substring(i, i + 2);
                if (Set.of("==", "!=", "<=", ">=", "&&", "||", "++", "--", "+=", "-=", "*=", "/=", "->").contains(two)) {
                    tokens.add(two);
                    i += 2;
                    continue;
                }
            }

            tokens.add(String.valueOf(c));
            i++;
        }
        return tokens;
    }

    private int skipQuotedLiteral(String src, int index, char quoteChar) {
        int n = src.length();
        int i = index;
        while (i < n) {
            char c = src.charAt(i);
            if (c == '\\') {
                i += 2;
            } else if (c == quoteChar) {
                return i + 1;
            } else {
                i++;
            }
        }
        return n;
    }

    private boolean isIdentifier(String token) {
        return !token.isEmpty()
                && !"STR".equals(token)
                && !"CHR".equals(token)
                && !"NUM".equals(token)
                && Character.isJavaIdentifierStart(token.charAt(0));
    }
}
