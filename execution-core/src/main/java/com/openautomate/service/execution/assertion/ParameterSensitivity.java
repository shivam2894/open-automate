package com.openautomate.service.execution.assertion;

/**
 * Authoritative classification of parameter sensitivity.
 * Distinguishes explicit authoritative sensitivity from explicit non-sensitivity and unknown heuristics.
 */
public enum ParameterSensitivity {
    SENSITIVE,
    NON_SENSITIVE,
    UNKNOWN
}
