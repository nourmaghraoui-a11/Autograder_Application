package com.nounou.autograder.grading;

import com.nounou.autograder.common.exception.BusinessRuleException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class SurefireReportParserTest {

    @TempDir
    Path tempDir;

    private final SurefireReportParser parser = new SurefireReportParser();

    @Test
    void parsesPassingFailingErroredAndSkippedTests() throws IOException {
        String xml = """
                <?xml version="1.0" encoding="UTF-8"?>
                <testsuite name="CalculatorTest" tests="4" failures="1" errors="1" skipped="1">
                  <testcase name="testAddition()" classname="CalculatorTest" time="0.01"/>
                  <testcase name="testSubtraction" classname="CalculatorTest" time="0.01">
                    <failure message="expected: 4 but was: 5" type="AssertionError"/>
                  </testcase>
                  <testcase name="testDivisionParZero" classname="CalculatorTest" time="0.01">
                    <error message="/ by zero" type="java.lang.ArithmeticException"/>
                  </testcase>
                  <testcase name="testMultiply" classname="CalculatorTest" time="0.0">
                    <skipped message="disabled"/>
                  </testcase>
                </testsuite>
                """;
        Files.writeString(tempDir.resolve("TEST-CalculatorTest.xml"), xml);

        Map<String, SurefireReportParser.ParsedTestCase> parsed = parser.parseReports(tempDir);
        assertThat(parsed.get("testAddition").passed()).isTrue();
        assertThat(parsed.get("testSubtraction").passed()).isFalse();
        assertThat(parsed.get("testSubtraction").message()).contains("expected: 4");
        assertThat(parsed.get("testDivisionParZero").passed()).isFalse();
        assertThat(parsed.get("testMultiply").passed()).isFalse();
    }

    @Test
    void rejectsXmlWithDoctypeToPreventXxeAttacks() throws IOException {
        String maliciousXml = """
                <?xml version="1.0" encoding="UTF-8"?>
                <!DOCTYPE foo [ <!ENTITY xxe SYSTEM "file:///etc/passwd"> ]>
                <testsuite name="EvilTest" tests="1">
                  <testcase name="&xxe;" classname="EvilTest"/>
                </testsuite>
                """;
        Files.writeString(tempDir.resolve("TEST-EvilTest.xml"), maliciousXml);

        assertThatThrownBy(() -> parser.parseReports(tempDir))
                .isInstanceOf(BusinessRuleException.class)
                .hasMessageContaining("DOCTYPE");
    }
}
