package com.openautomate.exception;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.ResponseStatus;

import java.util.Collections;
import java.util.List;

@ResponseStatus(HttpStatus.CONFLICT)
public class DatasetInUseException extends RuntimeException {

    private final String datasetPath;
    private final List<String> referencingSuites;

    public DatasetInUseException(String datasetPath, List<String> referencingSuites) {
        super(String.format("Dataset '%s' cannot be deleted because it is referenced by suite(s): %s",
                datasetPath, referencingSuites != null ? String.join(", ", referencingSuites) : ""));
        this.datasetPath = datasetPath;
        this.referencingSuites = referencingSuites != null ? referencingSuites : Collections.emptyList();
    }

    public DatasetInUseException(String message) {
        super(message);
        this.datasetPath = "";
        this.referencingSuites = Collections.emptyList();
    }

    public String getDatasetPath() {
        return datasetPath;
    }

    public List<String> getReferencingSuites() {
        return referencingSuites;
    }
}
