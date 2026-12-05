package com.nounou.autograder.grading;

import com.nounou.autograder.common.exception.BusinessRuleException;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import org.w3c.dom.Document;
import org.w3c.dom.Element;
import org.w3c.dom.Node;
import org.w3c.dom.NodeList;

import javax.xml.XMLConstants;
import javax.xml.parsers.DocumentBuilder;
import javax.xml.parsers.DocumentBuilderFactory;
import javax.xml.parsers.ParserConfigurationException;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;

/**
 * Parses Maven Surefire {@code TEST-*.xml} reports with strict XXE protections (DOCTYPE disabled).
 */
@Slf4j
@Component
public class SurefireReportParser {

    public record ParsedTestCase(String name, boolean passed, String message) {
    }

    public Map<String, ParsedTestCase> parseReports(Path reportsDir) {
        Map<String, ParsedTestCase> results = new LinkedHashMap<>();
        if (reportsDir == null || !Files.isDirectory(reportsDir)) {
            return results;
        }

        try (Stream<Path> files = Files.list(reportsDir)) {
            List<Path> xmlFiles = files
                    .filter(Files::isRegularFile)
                    .filter(p -> {
                        String fileName = p.getFileName().toString();
                        return fileName.startsWith("TEST-") && fileName.endsWith(".xml");
                    })
                    .sorted()
                    .toList();

            for (Path xmlFile : xmlFiles) {
                parseSingleReport(xmlFile, results);
            }
        } catch (IOException ex) {
            log.warn("Failed to list Surefire reports in {}: {}", reportsDir, ex.getMessage());
        }
        return results;
    }

    private void parseSingleReport(Path xmlFile, Map<String, ParsedTestCase> results) {
        try {
            DocumentBuilder builder = createSecureDocumentBuilder();
            Document doc = builder.parse(xmlFile.toFile());
            NodeList testCases = doc.getElementsByTagName("testcase");

            for (int i = 0; i < testCases.getLength(); i++) {
                Node node = testCases.item(i);
                if (node.getNodeType() != Node.ELEMENT_NODE) {
                    continue;
                }
                Element tc = (Element) node;
                String rawName = tc.getAttribute("name");
                if (rawName == null || rawName.isBlank()) {
                    continue;
                }
                String normalizedName = normalizeTestName(rawName);
                ParsedTestCase parsed = evaluateTestCase(normalizedName, tc);
                // If duplicate test names occur across suites, failure overrides pass (fail-closed)
                results.merge(normalizedName, parsed, (existing, incoming) ->
                        !existing.passed() ? existing : incoming);
            }
        } catch (Exception ex) {
            throw new BusinessRuleException("Impossible d'analyser le rapport XML Surefire (" + xmlFile.getFileName() + ") : "
                    + ex.getMessage());
        }
    }

    private ParsedTestCase evaluateTestCase(String name, Element testCaseElement) {
        Element failure = firstDirectChild(testCaseElement, "failure");
        if (failure != null) {
            return new ParsedTestCase(name, false, extractFailureMessage(failure, "Échec de l'assertion."));
        }
        Element error = firstDirectChild(testCaseElement, "error");
        if (error != null) {
            return new ParsedTestCase(name, false, extractFailureMessage(error, "Erreur d'exécution du test."));
        }
        Element skipped = firstDirectChild(testCaseElement, "skipped");
        if (skipped != null) {
            return new ParsedTestCase(name, false, extractFailureMessage(skipped, "Test ignoré (skipped)."));
        }
        return new ParsedTestCase(name, true, "OK");
    }

    private Element firstDirectChild(Element parent, String tagName) {
        NodeList children = parent.getChildNodes();
        for (int i = 0; i < children.getLength(); i++) {
            Node child = children.item(i);
            if (child.getNodeType() == Node.ELEMENT_NODE && tagName.equals(child.getNodeName())) {
                return (Element) child;
            }
        }
        return null;
    }

    private String extractFailureMessage(Element element, String fallback) {
        String msg = element.getAttribute("message");
        if (msg != null && !msg.isBlank()) {
            return msg.trim();
        }
        String type = element.getAttribute("type");
        if (type != null && !type.isBlank()) {
            return type.trim();
        }
        return fallback;
    }

    private String normalizeTestName(String rawName) {
        String trimmed = rawName.trim();
        if (trimmed.endsWith("()")) {
            return trimmed.substring(0, trimmed.length() - 2);
        }
        return trimmed;
    }

    private DocumentBuilder createSecureDocumentBuilder() throws ParserConfigurationException {
        DocumentBuilderFactory factory = DocumentBuilderFactory.newInstance();
        factory.setFeature(XMLConstants.FEATURE_SECURE_PROCESSING, true);
        factory.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true);
        factory.setFeature("http://xml.org/sax/features/external-general-entities", false);
        factory.setFeature("http://xml.org/sax/features/external-parameter-entities", false);
        factory.setFeature("http://apache.org/xml/features/nonvalidating/load-external-dtd", false);
        factory.setXIncludeAware(false);
        factory.setExpandEntityReferences(false);
        return factory.newDocumentBuilder();
    }
}
