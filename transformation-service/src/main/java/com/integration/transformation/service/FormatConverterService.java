package com.integration.transformation.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.dataformat.csv.CsvMapper;
import com.fasterxml.jackson.dataformat.csv.CsvSchema;
import com.fasterxml.jackson.dataformat.xml.XmlMapper;
import org.springframework.stereotype.Service;

import java.util.*;

/**
 * Converts CSV / XML / JSON into a common flat Map<String,String> ("source fields")
 * so the mapping engine can treat every input format identically.
 * Also converts the canonical output tree back into JSON, XML or CSV on request.
 */
@Service
public class FormatConverterService {

    private final ObjectMapper jsonMapper = new ObjectMapper();
    private final XmlMapper xmlMapper = new XmlMapper();
    private final CsvMapper csvMapper = new CsvMapper();

    /**
     * Parses raw content of the given format into a flat map of dot-notation
     * keys to string values, e.g. {"customer.name": "John Doe", "policyNo": "POL-1"}
     */
    public Map<String, String> toFlatMap(String content, String format) throws Exception {
        JsonNode tree = switch (format.toUpperCase()) {
            case "JSON" -> jsonMapper.readTree(content);
            case "XML", "SOAP" -> xmlMapper.readTree(content.getBytes());
            case "CSV", "TXT" -> csvToJsonNode(content);
            default -> throw new IllegalArgumentException("Unsupported format: " + format);
        };

        Map<String, String> flat = new LinkedHashMap<>();
        flatten("", tree, flat);
        return flat;
    }

    /** CSV has no nesting — read header row + first data row into a JsonNode tree (one record). */
    private JsonNode csvToJsonNode(String content) throws Exception {
        CsvSchema schema = CsvSchema.emptySchema().withHeader();
        var it = csvMapper.readerFor(Map.class).with(schema).readValues(content);
        if (it.hasNext()) {
            @SuppressWarnings("unchecked")
            Map<String, String> row = (Map<String, String>) it.next();
            return jsonMapper.valueToTree(row);
        }
        return jsonMapper.createObjectNode();
    }

    private void flatten(String prefix, JsonNode node, Map<String, String> out) {
        if (node.isObject()) {
            node.fields().forEachRemaining(entry -> {
                String key = prefix.isEmpty() ? entry.getKey() : prefix + "." + entry.getKey();
                flatten(key, entry.getValue(), out);
            });
        } else if (node.isArray()) {
            for (int i = 0; i < node.size(); i++) {
                flatten(prefix + "[" + i + "]", node.get(i), out);
            }
        } else if (!node.isMissingNode()) {
            out.put(prefix, node.asText());
        }
    }

    /** Rebuilds a nested JSON tree from dot-notation flat map (e.g. after mapping is applied). */
    public JsonNode unflatten(Map<String, String> flat) {
        var root = jsonMapper.createObjectNode();
        for (var entry : flat.entrySet()) {
            String[] parts = entry.getKey().split("\\.");
            var current = root;
            for (int i = 0; i < parts.length - 1; i++) {
                if (!current.has(parts[i])) {
                    current.putObject(parts[i]);
                }
                current = (com.fasterxml.jackson.databind.node.ObjectNode) current.get(parts[i]);
            }
            current.put(parts[parts.length - 1], entry.getValue());
        }
        return root;
    }

    public String toJson(JsonNode tree) throws Exception {
        return jsonMapper.writeValueAsString(tree);
    }

    public String toXml(JsonNode tree) throws Exception {
        return xmlMapper.writer().withRootName("record").writeValueAsString(tree);
    }
}
