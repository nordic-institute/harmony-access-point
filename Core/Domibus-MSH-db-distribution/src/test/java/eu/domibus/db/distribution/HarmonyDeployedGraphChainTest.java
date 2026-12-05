package eu.domibus.db.distribution;

import org.junit.jupiter.api.Test;
import org.w3c.dom.Document;
import org.w3c.dom.Element;
import org.w3c.dom.Node;
import org.w3c.dom.NodeList;
import org.xml.sax.SAXException;

import javax.xml.XMLConstants;
import javax.xml.parsers.DocumentBuilderFactory;
import javax.xml.parsers.ParserConfigurationException;
import java.io.IOException;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;

class HarmonyDeployedGraphChainTest {

    private static final String WRAPPER = "src/main/db/db.changelog.xml";

    private static final List<String> CONVERSION_CHAIN = List.of(
            "3.0.0-tsid-prepare",
            "3.0.0-tsid-convert",
            "3.0.0-tsid-finalize",
            "3.0.0-tsid-fk-post",
            "3.0.0-tsid-validate-cleanup",
            "3.0.0-converge");

    private static final Map<String, String> PREDECESSOR = Map.of(
            "3.0.0-tsid-convert", "3.0.0-tsid-prepare",
            "3.0.0-tsid-finalize", "3.0.0-tsid-convert",
            "3.0.0-tsid-fk-post", "3.0.0-tsid-finalize",
            "3.0.0-tsid-validate-cleanup", "3.0.0-tsid-fk-post");

    @Test
    void theConversionChainRunsInTheOrderTheMigrationNeeds() throws Exception {
        List<String> ids = changeSetIds();
        assertEquals(CONVERSION_CHAIN, ids.subList(ids.size() - CONVERSION_CHAIN.size(), ids.size()),
                "the conversion chain is not the last run, or not in its declared order: " + ids);
    }

    @Test
    void eachConversionStepWaitsForThePrecedingOne() throws Exception {
        for (Map.Entry<String, String> step : PREDECESSOR.entrySet()) {
            assertEquals(List.of(step.getValue()), executionPreconditions(step.getKey()),
                    "changeset " + step.getKey() + " does not wait for " + step.getValue());
        }
    }

    @Test
    void theReferentialCorrectionCarriesNothingButItsOwnBody() throws Exception {
        assertEquals(List.of("migrations/2.6.0-to-3.0.0-step-01-post.sql"),
                wrappedBodies("3.0.0-tsid-fk-post"));
    }

    private static List<String> changeSetIds() throws Exception {
        List<String> ids = new ArrayList<>();
        NodeList changeSets = wrapper().getElementsByTagName("changeSet");
        for (int i = 0; i < changeSets.getLength(); i++) {
            ids.add(((Element) changeSets.item(i)).getAttribute("id"));
        }
        return ids;
    }

    private static List<String> executionPreconditions(String changeSetId) throws Exception {
        List<String> required = new ArrayList<>();
        NodeList executed = changeSet(changeSetId).getElementsByTagName("changeSetExecuted");
        for (int i = 0; i < executed.getLength(); i++) {
            required.add(((Element) executed.item(i)).getAttribute("id"));
        }
        return required;
    }

    private static List<String> wrappedBodies(String changeSetId) throws Exception {
        List<String> paths = new ArrayList<>();
        NodeList files = changeSet(changeSetId).getElementsByTagName("sqlFile");
        for (int i = 0; i < files.getLength(); i++) {
            paths.add(((Element) files.item(i)).getAttribute("path"));
        }
        return paths;
    }

    private static Element changeSet(String changeSetId) throws Exception {
        NodeList changeSets = wrapper().getElementsByTagName("changeSet");
        for (int i = 0; i < changeSets.getLength(); i++) {
            Node node = changeSets.item(i);
            if (changeSetId.equals(((Element) node).getAttribute("id"))) {
                return (Element) node;
            }
        }
        throw new IllegalStateException("no changeset " + changeSetId + " in " + WRAPPER);
    }

    private static Document wrapper() throws ParserConfigurationException, SAXException, IOException {
        DocumentBuilderFactory factory = DocumentBuilderFactory.newInstance();
        factory.setAttribute(XMLConstants.ACCESS_EXTERNAL_DTD, "");
        factory.setAttribute(XMLConstants.ACCESS_EXTERNAL_SCHEMA, "");
        Path file = Paths.get(System.getProperty("basedir", "."), WRAPPER);
        return factory.newDocumentBuilder().parse(file.toFile());
    }
}
