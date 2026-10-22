package com.openautomate.service.execution;

import com.openautomate.model.TestObject;

/**
 * Functional interface for resolving TestObject definitions during step execution.
 * Allows transparently resolving from immutable Git commit trees or working-tree storage.
 */
@FunctionalInterface
public interface TestObjectResolver {
    TestObject resolveObject(String objectId);
}
