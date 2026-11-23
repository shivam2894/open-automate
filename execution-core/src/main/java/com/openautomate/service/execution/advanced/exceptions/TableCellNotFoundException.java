package com.openautomate.service.execution.advanced.exceptions;

/**
 * Thrown when a table row, column header, cell coordinate, or cell edit cannot be resolved or committed.
 */
public class TableCellNotFoundException extends AdvancedElementException {

    public TableCellNotFoundException(String message) {
        this(message, "[TABLE_CELL_NOT_FOUND]", null, null);
    }

    public TableCellNotFoundException(String message, String diagnosticCode) {
        this(message, diagnosticCode, null, null);
    }

    public TableCellNotFoundException(String message, String diagnosticCode, String expectedValue, String actualValue) {
        super(message, "TABLE_CELL_NOT_FOUND", diagnosticCode, expectedValue, actualValue);
    }

    public TableCellNotFoundException(String message, String diagnosticCode, String expectedValue, String actualValue, Throwable cause) {
        super(message, "TABLE_CELL_NOT_FOUND", diagnosticCode, expectedValue, actualValue, cause);
    }

    public static TableCellNotFoundException tableNotFound(String message) {
        return new TableCellNotFoundException(message, "[TABLE_NOT_FOUND]");
    }

    public static TableCellNotFoundException rowNotFound(String message, String expected, String actual) {
        return new TableCellNotFoundException(message, "[TABLE_ROW_NOT_FOUND]", expected, actual);
    }

    public static TableCellNotFoundException rowAmbiguous(String message, String expected, String actual) {
        return new TableCellNotFoundException(message, "[TABLE_ROW_AMBIGUOUS]", expected, actual);
    }

    public static TableCellNotFoundException columnNotFound(String message, String expected, String actual) {
        return new TableCellNotFoundException(message, "[TABLE_COLUMN_NOT_FOUND]", expected, actual);
    }

    public static TableCellNotFoundException columnAmbiguous(String message, String expected, String actual) {
        return new TableCellNotFoundException(message, "[TABLE_COLUMN_AMBIGUOUS]", expected, actual);
    }

    public static TableCellNotFoundException cellNotFound(String message, String expected, String actual) {
        return new TableCellNotFoundException(message, "[TABLE_CELL_NOT_FOUND]", expected, actual);
    }

    public static TableCellNotFoundException cellNotEditable(String message, String expected, String actual) {
        return new TableCellNotFoundException(message, "[TABLE_CELL_NOT_EDITABLE]", expected, actual);
    }

    public static TableCellNotFoundException commitFailed(String message, String expected, String actual) {
        return new TableCellNotFoundException(message, "[TABLE_CELL_COMMIT_FAILED]", expected, actual);
    }

    public static TableCellNotFoundException valueMismatch(String message, String expected, String actual) {
        return new TableCellNotFoundException(message, "[TABLE_CELL_VALUE_MISMATCH]", expected, actual);
    }
}
