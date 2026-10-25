package com.openautomate.service.data.format;

import com.openautomate.exception.DatasetValidationException;
import com.openautomate.model.data.TabularDataset;
import org.springframework.stereotype.Component;
import org.w3c.dom.Document;
import org.w3c.dom.Element;
import org.w3c.dom.Node;
import org.w3c.dom.NodeList;

import javax.xml.XMLConstants;
import javax.xml.parsers.DocumentBuilder;
import javax.xml.parsers.DocumentBuilderFactory;
import javax.xml.transform.OutputKeys;
import javax.xml.transform.Transformer;
import javax.xml.transform.TransformerFactory;
import javax.xml.transform.dom.DOMSource;
import javax.xml.transform.stream.StreamResult;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.*;

@Component
public class XmlDatasetFormatHandler implements DatasetFormatHandler {

    @Override
    public boolean supports(String format) {
        return format != null && "XML".equalsIgnoreCase(format.trim());
    }

    @Override
    public TabularDataset parse(InputStream inputStream, String filename) throws IOException, DatasetValidationException {
        byte[] bytes = inputStream.readAllBytes();
        if (bytes.length > MAX_FILE_SIZE) {
            throw new DatasetValidationException("Dataset file exceeds maximum allowed size of 5 MB (" + bytes.length + " bytes)");
        }

        Document document;
        try {
            DocumentBuilderFactory factory = DocumentBuilderFactory.newInstance();
            // Secure XML Processing & XXE Defenses
            factory.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true);
            factory.setFeature("http://xml.org/sax/features/external-general-entities", false);
            factory.setFeature("http://xml.org/sax/features/external-parameter-entities", false);
            factory.setFeature("http://apache.org/xml/features/nonvalidating/load-external-dtd", false);
            factory.setXIncludeAware(false);
            factory.setExpandEntityReferences(false);
            factory.setAttribute(XMLConstants.ACCESS_EXTERNAL_DTD, "");
            factory.setAttribute(XMLConstants.ACCESS_EXTERNAL_SCHEMA, "");

            DocumentBuilder builder = factory.newDocumentBuilder();
            document = builder.parse(new ByteArrayInputStream(bytes));
        } catch (Exception ex) {
            throw new DatasetValidationException("Failed to parse XML dataset (XXE/DTD rejected): " + ex.getMessage());
        }

        Element root = document.getDocumentElement();
        if (root == null) {
            throw new DatasetValidationException("XML dataset document is empty");
        }

        // Find child record nodes
        NodeList children = root.getChildNodes();
        List<Element> recordElements = new ArrayList<>();
        for (int i = 0; i < children.getLength(); i++) {
            Node node = children.item(i);
            if (node.getNodeType() == Node.ELEMENT_NODE) {
                recordElements.add((Element) node);
            }
        }

        if (recordElements.isEmpty()) {
            throw new DatasetValidationException("XML dataset must contain repeating record elements inside root <" + root.getTagName() + ">");
        }
        if (recordElements.size() > MAX_DATASET_ROWS) {
            throw new DatasetValidationException("Dataset exceeds maximum allowed rows of " + MAX_DATASET_ROWS);
        }

        Set<String> columnSet = new LinkedHashSet<>();
        for (Element record : recordElements) {
            NodeList fieldNodes = record.getChildNodes();
            for (int j = 0; j < fieldNodes.getLength(); j++) {
                Node field = fieldNodes.item(j);
                if (field.getNodeType() == Node.ELEMENT_NODE) {
                    columnSet.add(field.getNodeName());
                }
            }
        }

        if (columnSet.isEmpty()) {
            throw new DatasetValidationException("XML record elements contain no child field elements");
        }
        if (columnSet.size() > MAX_DATASET_COLUMNS) {
            throw new DatasetValidationException("Dataset exceeds maximum allowed columns of " + MAX_DATASET_COLUMNS);
        }

        List<String> columns = new ArrayList<>(columnSet);
        List<Map<String, String>> rows = new ArrayList<>();

        int rowIdx = 0;
        for (Element record : recordElements) {
            rowIdx++;
            Map<String, String> row = new LinkedHashMap<>();
            for (String col : columns) {
                NodeList match = record.getElementsByTagName(col);
                String val = (match.getLength() > 0) ? match.item(0).getTextContent() : "";
                if (val == null) val = "";
                if (val.length() > MAX_CELL_LENGTH) {
                    throw new DatasetValidationException("Row " + rowIdx + ", column '" + col + "' exceeds maximum cell length of " + MAX_CELL_LENGTH + " characters");
                }
                row.put(col, val);
            }
            rows.add(row);
        }

        long totalCells = (long) rows.size() * columns.size();
        if (totalCells > MAX_DATASET_CELLS) {
            throw new DatasetValidationException("Dataset exceeds maximum allowed cells limit of " + MAX_DATASET_CELLS);
        }

        TabularDataset dataset = new TabularDataset("XML", null, columns, rows);
        dataset.getFormatMetadata().put("rootElement", root.getTagName());
        dataset.getFormatMetadata().put("recordElement", recordElements.get(0).getTagName());
        return dataset;
    }

    @Override
    public byte[] serialize(TabularDataset dataset) throws IOException {
        try {
            DocumentBuilderFactory factory = DocumentBuilderFactory.newInstance();
            DocumentBuilder builder = factory.newDocumentBuilder();
            Document doc = builder.newDocument();

            String rootTag = (String) dataset.getFormatMetadata().getOrDefault("rootElement", "dataset");
            String recordTag = (String) dataset.getFormatMetadata().getOrDefault("recordElement", "record");

            Element root = doc.createElement(rootTag);
            doc.appendChild(root);

            for (Map<String, String> rowData : dataset.getRows()) {
                Element record = doc.createElement(recordTag);
                for (String col : dataset.getColumns()) {
                    Element field = doc.createElement(sanitizeXmlTag(col));
                    field.setTextContent(rowData.getOrDefault(col, ""));
                    record.appendChild(field);
                }
                root.appendChild(record);
            }

            TransformerFactory tf = TransformerFactory.newInstance();
            Transformer transformer = tf.newTransformer();
            transformer.setOutputProperty(OutputKeys.INDENT, "yes");
            transformer.setOutputProperty("{http://xml.apache.org/xslt}indent-amount", "2");

            ByteArrayOutputStream out = new ByteArrayOutputStream();
            transformer.transform(new DOMSource(doc), new StreamResult(out));
            return out.toByteArray();
        } catch (Exception ex) {
            throw new IOException("Failed to serialize XML dataset: " + ex.getMessage(), ex);
        }
    }

    private String sanitizeXmlTag(String name) {
        String tag = name.replaceAll("[^a-zA-Z0-9_.-]", "_");
        if (tag.isEmpty() || Character.isDigit(tag.charAt(0))) {
            tag = "_" + tag;
        }
        return tag;
    }
}
