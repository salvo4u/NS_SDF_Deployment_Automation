import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.HashSet;
import java.util.Set;

import javax.xml.parsers.DocumentBuilder;
import javax.xml.parsers.DocumentBuilderFactory;
import javax.xml.parsers.ParserConfigurationException;
import javax.xml.xpath.XPath;
import javax.xml.xpath.XPathConstants;
import javax.xml.xpath.XPathExpression;
import javax.xml.xpath.XPathExpressionException;
import javax.xml.xpath.XPathFactory;

import org.w3c.dom.Document;
import org.w3c.dom.NodeList;
import org.xml.sax.SAXException;

public class ObjectFileDOMParser {
    private static final String EMPTY_SCRIPT_REFERENCE = "[]";

    public static boolean fileExists(String fileName) {
        Path filePath = Paths.get(fileName);
        boolean exists = Files.exists(filePath);
        System.out.println(fileName + " found: " + exists);
        return exists;
    }

    public static HashSet<String> getDependentFiles(String folder, String xmlFile)
            throws ParserConfigurationException, SAXException, IOException, XPathExpressionException {
        System.out.println("Resolving dependencies for folder=" + folder + ", xmlFile=" + xmlFile);

        Document document = parseDocument(Paths.get(folder, xmlFile));
        XPath xpath = XPathFactory.newInstance().newXPath();
        Set<String> dependencies = new HashSet<String>();

        String mainScript = normalizeScriptReference(
                (String) xpath.evaluate("/" + document.getDocumentElement().getNodeName() + "/scriptfile/text()",
                        document, XPathConstants.STRING));

        if (mainScript == null) {
            return null;
        }

        if (!addIfExists(dependencies, folder, mainScript)) {
            return null;
        }

        XPathExpression libraryScriptExpression = xpath.compile("//library/scriptfile/text()");
        NodeList nodes = (NodeList) libraryScriptExpression.evaluate(document, XPathConstants.NODESET);

        for (int index = 0; index < nodes.getLength(); index++) {
            String libraryScript = normalizeScriptReference(nodes.item(index).getNodeValue());
            if (libraryScript == null) {
                continue;
            }
            if (!addIfExists(dependencies, folder, libraryScript)) {
                return null;
            }
        }

        return new HashSet<String>(dependencies);
    }

    private static Document parseDocument(Path xmlPath)
            throws ParserConfigurationException, SAXException, IOException {
        DocumentBuilderFactory factory = DocumentBuilderFactory.newInstance();
        factory.setNamespaceAware(true);
        DocumentBuilder builder = factory.newDocumentBuilder();
        return builder.parse(xmlPath.toFile());
    }

    private static boolean addIfExists(Set<String> dependencies, String folder, String scriptPath) {
        Path fullPath = Paths.get(folder, "FileCabinet", scriptPath);
        if (!fileExists(fullPath.toString())) {
            return false;
        }
        dependencies.add(scriptPath);
        return true;
    }

    private static String normalizeScriptReference(String scriptReference) {
        if (scriptReference == null) {
            return null;
        }

        String trimmed = scriptReference.trim();
        if (trimmed.isEmpty() || EMPTY_SCRIPT_REFERENCE.equals(trimmed)) {
            return null;
        }

        if (trimmed.length() >= 2 && trimmed.startsWith("[") && trimmed.endsWith("]")) {
            return trimmed.substring(1, trimmed.length() - 1);
        }

        return trimmed;
    }
}
