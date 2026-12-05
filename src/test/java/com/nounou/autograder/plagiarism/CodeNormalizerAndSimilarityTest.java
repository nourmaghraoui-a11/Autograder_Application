package com.nounou.autograder.plagiarism;

import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;

class CodeNormalizerAndSimilarityTest {

    private final CodeNormalizer normalizer = new CodeNormalizer();

    @Test
    void detectsPlagiarismDespiteRenamedVariablesAndDifferentComments() {
        String studentA = """
                // Student A implementation
                public class Calculator {
                    public int add(int firstNumber, int secondNumber) {
                        int sum = firstNumber + secondNumber;
                        return sum;
                    }
                }
                """;

        String studentB = """
                /* Completely rewritten comments */
                public class MathHelper {
                    public int compute(int alpha, int beta) {
                        int result = alpha + beta;
                        return result;
                    }
                }
                """;

        String studentC = """
                public class Fibonacci {
                    public int fib(int n) {
                        if (n <= 1) return n;
                        int a = 0, b = 1;
                        for (int i = 2; i <= n; i++) {
                            int next = a + b;
                            a = b;
                            b = next;
                        }
                        return b;
                    }
                }
                """;

        List<String> tokensA = normalizer.normalizeToTokens(studentA);
        List<String> tokensB = normalizer.normalizeToTokens(studentB);
        List<String> tokensC = normalizer.normalizeToTokens(studentC);

        assertThat(tokensA).isEqualTo(tokensB);

        Set<String> ngramsA = extract5Grams(tokensA);
        Set<String> ngramsB = extract5Grams(tokensB);
        Set<String> ngramsC = extract5Grams(tokensC);

        assertThat(jaccard(ngramsA, ngramsB)).isEqualTo(1.0);
        assertThat(jaccard(ngramsA, ngramsC)).isLessThan(0.2);
    }

    private Set<String> extract5Grams(List<String> tokens) {
        SimilarityService helper = new SimilarityService(null, null, null, null, normalizer);
        return helper.extractNGrams(tokens, 5);
    }

    private double jaccard(Set<String> a, Set<String> b) {
        SimilarityService helper = new SimilarityService(null, null, null, null, normalizer);
        return helper.jaccardSimilarity(a, b);
    }
}
