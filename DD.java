import java.io.BufferedReader;
import java.io.BufferedWriter;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import javax.xml.parsers.DocumentBuilder;
import javax.xml.parsers.DocumentBuilderFactory;
import javax.xml.parsers.ParserConfigurationException;
import javax.xml.transform.OutputKeys;
import javax.xml.transform.Transformer;
import javax.xml.transform.TransformerException;
import javax.xml.transform.TransformerFactory;
import javax.xml.transform.dom.DOMSource;
import javax.xml.transform.stream.StreamResult;
import javax.xml.xpath.XPathExpressionException;

import org.w3c.dom.Document;
import org.w3c.dom.Element;
import org.xml.sax.SAXException;

class MyFolder {
    private final Set<String> objectFiles = new HashSet<String>();
    private final Set<String> assetFiles = new HashSet<String>();
    private final String folderName;

    MyFolder(String folderName) {
        this.folderName = folderName;
    }

    String getFolderName() {
        return folderName;
    }

    Set<String> getObjectFiles() {
        return objectFiles;
    }

    Set<String> getAssetFiles() {
        return assetFiles;
    }

    void addObjectFile(String fileName) {
        objectFiles.add(fileName);
    }

    void addAssetFile(String fileName) {
        assetFiles.add(fileName);
    }

    boolean hasContent() {
        return !objectFiles.isEmpty() || !assetFiles.isEmpty();
    }

    @Override
    public String toString() {
        return "MyFolder{" +
                "folderName='" + folderName + '\'' +
                ", objectFiles=" + objectFiles +
                ", assetFiles=" + assetFiles +
                '}';
    }
}

public class DD {
    private static final String CHANGES_FILE = "./changes.txt";
    private static final String FOLDERS_FILE = "folders.txt";
    private static final String SORT_ORDER_FILE = "./sortorder.txt";
    private static final String USER_HOME_ALIAS = "~";
    private static final String DEFAULT_SORT_BUCKET = "allothersss";

    private static final Map<String, MyFolder> FOLDERS = new HashMap<String, MyFolder>();
    private static final Set<String> DEPLOYED_FILE_PATHS = new HashSet<String>();

    public static void main(String[] args) throws ParserConfigurationException, TransformerException, IOException,
            SAXException, XPathExpressionException {
        processChangesFile();
        generateDeployFiles();
        writeFoldersFile();
    }

    private static void processChangesFile() throws IOException, ParserConfigurationException, SAXException,
            XPathExpressionException {
        try (BufferedReader reader = Files.newBufferedReader(Paths.get(CHANGES_FILE), StandardCharsets.UTF_8)) {
            String rawLine;
            while ((rawLine = reader.readLine()) != null) {
                processChangeLine(rawLine);
            }
        }
    }

    private static void processChangeLine(String rawLine) throws ParserConfigurationException, SAXException,
            IOException, XPathExpressionException {
        String filePath = rawLine == null ? "" : rawLine.trim();
        if (filePath.isEmpty()) {
            return;
        }

        int separatorIndex = filePath.indexOf('/');
        if (separatorIndex < 0) {
            System.out.println("Skipping incompatible path: " + filePath);
            return;
        }

        String folderName = filePath.substring(0, separatorIndex);
        if (folderName.contains("build")) {
            return;
        }

        String relativePath = filePath.substring(separatorIndex + 1);
        String extension = getExtension(relativePath);
        if (extension == null) {
            System.out.println("Skipping file without extension: " + filePath);
            return;
        }

        MyFolder folder = getOrCreateFolder(folderName);

        if (isDeployableObjectFile(relativePath, extension)) {
            handleObjectFile(folder, relativePath);
            return;
        }

        if (isAssetFile(extension)) {
            folder.addAssetFile(relativePath);
            System.out.println("Asset file found: " + relativePath);
        }
    }

    private static MyFolder getOrCreateFolder(String folderName) {
        MyFolder folder = FOLDERS.get(folderName);
        if (folder == null) {
            folder = new MyFolder(folderName);
            FOLDERS.put(folderName, folder);
        }
        return folder;
    }

    private static void handleObjectFile(MyFolder folder, String relativePath)
            throws ParserConfigurationException, SAXException, IOException, XPathExpressionException {
        StringBuilder message = new StringBuilder("Object file found: ").append(relativePath);

        if (relativePath.contains("customscript")) {
            Set<String> dependentFiles = ObjectFileDOMParser.getDependentFiles(folder.getFolderName(), relativePath);
            if (dependentFiles == null || dependentFiles.isEmpty()) {
                System.out.println(message.append(" -> dependency resolution failed"));
                return;
            }
            folder.getAssetFiles().addAll(dependentFiles);
            message.append(" -> dependent files: ").append(dependentFiles);
        }

        folder.addObjectFile(relativePath);
        System.out.println(message.toString());
    }

    private static boolean isDeployableObjectFile(String relativePath, String extension) {
        return "xml".equals(extension)
                && !relativePath.contains("attr.xml")
                && !relativePath.contains("deploy.xml")
                && !relativePath.contains("manifest.xml")
                && !relativePath.contains(".sh")
                && !relativePath.contains(".txt")
                && !relativePath.contains(".properties")
                && !relativePath.contains(".jar")
                && !relativePath.contains("build");
    }

    private static boolean isAssetFile(String extension) {
        return "js".equals(extension) || "html".equals(extension);
    }

    public static String getExtension(String fileName) {
        if (fileName == null) {
            return null;
        }
        int extensionIndex = fileName.lastIndexOf('.');
        if (extensionIndex < 0 || extensionIndex == fileName.length() - 1) {
            return null;
        }
        return fileName.substring(extensionIndex + 1);
    }

    public static List<String> getSortOrder(Set<String> files) throws IOException {
        LinkedHashMap<String, Set<String>> orderedGroups = new LinkedHashMap<String, Set<String>>();

        try (BufferedReader reader = Files.newBufferedReader(Paths.get(SORT_ORDER_FILE), StandardCharsets.UTF_8)) {
            String line;
            while ((line = reader.readLine()) != null) {
                orderedGroups.put(line, new HashSet<String>());
            }
        }

        if (!orderedGroups.containsKey(DEFAULT_SORT_BUCKET)) {
            orderedGroups.put(DEFAULT_SORT_BUCKET, new HashSet<String>());
        }

        for (String file : files) {
            boolean categorized = false;
            for (String category : orderedGroups.keySet()) {
                if (!DEFAULT_SORT_BUCKET.equals(category) && file.contains(category)) {
                    orderedGroups.get(category).add(file);
                    categorized = true;
                    break;
                }
            }
            if (!categorized) {
                orderedGroups.get(DEFAULT_SORT_BUCKET).add(file);
            }
        }

        List<String> orderedFiles = new ArrayList<String>();
        for (Set<String> groupedFiles : orderedGroups.values()) {
            List<String> sortedGroup = new ArrayList<String>(groupedFiles);
            Collections.sort(sortedGroup);
            orderedFiles.addAll(sortedGroup);
        }

        System.out.println("Object deploy order: " + orderedFiles);
        return orderedFiles;
    }

    private static void generateDeployFiles()
            throws ParserConfigurationException, TransformerException, IOException {
        System.out.println("Resolved folder changes: " + FOLDERS);
        for (MyFolder folder : FOLDERS.values()) {
            if (folder.hasContent()) {
                deployGenerator(folder);
            }
        }
    }

    public static void deployGenerator(MyFolder folder)
            throws ParserConfigurationException, TransformerException, IOException {
        DocumentBuilderFactory factory = DocumentBuilderFactory.newInstance();
        DocumentBuilder builder = factory.newDocumentBuilder();
        Document document = builder.newDocument();

        Element rootElement = document.createElement("deploy");
        document.appendChild(rootElement);

        appendConfigurationNode(document, rootElement);
        appendFilesNode(document, rootElement, folder);
        appendObjectsNode(document, rootElement, folder);

        Path outputDir = Paths.get(System.getProperty("user.dir"), folder.getFolderName(), "Objects", "dummy");
        Files.createDirectories(outputDir);

        Path deployFilePath = Paths.get(System.getProperty("user.dir"), folder.getFolderName(), "deploy.xml");
        writeXml(document, deployFilePath);

        System.out.println("Deploy file created: " + deployFilePath);
        System.out.println("-------- File Content ----------");
        System.out.println(new String(Files.readAllBytes(deployFilePath), StandardCharsets.UTF_8));
        System.out.println("--------------------------------");
    }

    private static void appendConfigurationNode(Document document, Element rootElement) {
        Element configuration = document.createElement("configuration");
        rootElement.appendChild(configuration);
        appendPathElement(document, configuration, USER_HOME_ALIAS + "/AccountConfiguration/*");
    }

    private static void appendFilesNode(Document document, Element rootElement, MyFolder folder) {
        if (folder.getAssetFiles().isEmpty()) {
            return;
        }

        Element files = document.createElement("files");
        rootElement.appendChild(files);

        List<String> sortedAssetFiles = new ArrayList<String>(folder.getAssetFiles());
        Collections.sort(sortedAssetFiles);

        for (String assetFile : sortedAssetFiles) {
            String normalizedPath = normalizeFileCabinetPath(assetFile);
            String deployPath = USER_HOME_ALIAS + "/FileCabinet/" + normalizedPath;
            if (DEPLOYED_FILE_PATHS.add(deployPath)) {
                appendPathElement(document, files, deployPath);
            }
        }
    }

    private static void appendObjectsNode(Document document, Element rootElement, MyFolder folder) throws IOException {
        Element objects = document.createElement("objects");
        rootElement.appendChild(objects);

        for (String objectFile : getSortOrder(folder.getObjectFiles())) {
            appendPathElement(document, objects, USER_HOME_ALIAS + "/" + objectFile);
        }

        appendPathElement(document, objects, USER_HOME_ALIAS + "/Objects/dummy/*");
    }

    private static void appendPathElement(Document document, Element parent, String value) {
        Element path = document.createElement("path");
        path.appendChild(document.createTextNode(value));
        parent.appendChild(path);
    }

    private static String normalizeFileCabinetPath(String fileName) {
        int firstSeparator = fileName.indexOf('/');
        if (firstSeparator >= 0) {
            return fileName.substring(firstSeparator + 1);
        }
        return fileName;
    }

    private static void writeXml(Document document, Path filePath) throws TransformerException, IOException {
        TransformerFactory transformerFactory = TransformerFactory.newInstance();
        Transformer transformer = transformerFactory.newTransformer();
        transformer.setOutputProperty(OutputKeys.INDENT, "yes");
        transformer.setOutputProperty("{http://xml.apache.org/xslt}indent-amount", "2");

        try (BufferedWriter writer = Files.newBufferedWriter(filePath, StandardCharsets.UTF_8)) {
            transformer.transform(new DOMSource(document), new StreamResult(writer));
        }
    }

    private static void writeFoldersFile() throws IOException {
        List<String> folderNames = new ArrayList<String>();
        for (MyFolder folder : FOLDERS.values()) {
            if (folder.hasContent()) {
                folderNames.add(folder.getFolderName());
            }
        }
        Collections.sort(folderNames);

        try (BufferedWriter writer = Files.newBufferedWriter(Paths.get(FOLDERS_FILE), StandardCharsets.UTF_8)) {
            for (String folderName : folderNames) {
                writer.write(folderName);
                writer.newLine();
            }
        }
    }
}
