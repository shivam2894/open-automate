package com.openautomate.service.data.format;

import com.openautomate.exception.DatasetValidationException;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Locale;

@Component
public class DatasetFormatRegistry {

    private final List<DatasetFormatHandler> handlers;

    public DatasetFormatRegistry(List<DatasetFormatHandler> handlers) {
        this.handlers = handlers != null ? handlers : List.of();
    }

    public DatasetFormatRegistry() {
        this(List.of(
                new CsvDatasetFormatHandler(),
                new JsonDatasetFormatHandler(),
                new ExcelDatasetFormatHandler(),
                new XmlDatasetFormatHandler(),
                new YamlDatasetFormatHandler()
        ));
    }

    public DatasetFormatHandler resolveHandler(String formatOrFilename) {
        if (formatOrFilename == null || formatOrFilename.isBlank()) {
            throw new DatasetValidationException("Dataset format or filename must be provided");
        }

        String format = inferFormat(formatOrFilename);
        for (DatasetFormatHandler handler : handlers) {
            if (handler.supports(format)) {
                return handler;
            }
        }
        throw new DatasetValidationException("Unsupported dataset format: " + format + ". Supported formats are: CSV, TSV, JSON, XLS, XLSX, XML, YAML, YML");
    }

    public String inferFormat(String filenameOrFormat) {
        String clean = filenameOrFormat.trim();
        int dotIdx = clean.lastIndexOf('.');
        if (dotIdx >= 0 && dotIdx < clean.length() - 1) {
            clean = clean.substring(dotIdx + 1);
        }
        return clean.toUpperCase(Locale.ROOT);
    }
}
