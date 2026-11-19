package com.openautomate.model.execution;

import java.util.Objects;

/**
 * Immutable composite key uniquely identifying a browser tab session generation.
 * Prevents asynchronous operations or callbacks from a previous document generation
 * from acting on a new or repurposed tab session.
 */
public final class PageSessionKey {

    private final String pageId;
    private final long generation;

    public PageSessionKey(String pageId, long generation) {
        this.pageId = Objects.requireNonNull(pageId, "pageId cannot be null");
        this.generation = generation;
    }

    public String getPageId() {
        return pageId;
    }

    public long getGeneration() {
        return generation;
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (o == null || getClass() != o.getClass()) return false;
        PageSessionKey that = (PageSessionKey) o;
        return generation == that.generation && Objects.equals(pageId, that.pageId);
    }

    @Override
    public int hashCode() {
        return Objects.hash(pageId, generation);
    }

    @Override
    public String toString() {
        return "PageSessionKey{" +
                "pageId='" + pageId + '\'' +
                ", generation=" + generation +
                '}';
    }
}
