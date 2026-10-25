package com.openautomate.service.data.format;

import com.openautomate.exception.DatasetValidationException;
import com.openautomate.model.data.TabularDataset;

import java.io.IOException;
import java.io.InputStream;

public interface DatasetFormatHandler {

    int MAX_DATASET_ROWS = 500;
    int MAX_DATASET_COLUMNS = 100;
    int MAX_DATASET_CELLS = 50_000;
    int MAX_CELL_LENGTH = 32_768;
    long MAX_FILE_SIZE = 5 * 1024 * 1024; // 5 MB

    boolean supports(String format);

    TabularDataset parse(InputStream inputStream, String filename) throws IOException, DatasetValidationException;

    byte[] serialize(TabularDataset dataset) throws IOException;
}
