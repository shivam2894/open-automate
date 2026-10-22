package com.openautomate.dto.suite;

import com.fasterxml.jackson.annotation.JsonInclude;
import jakarta.validation.constraints.NotEmpty;

import java.util.ArrayList;
import java.util.List;

@JsonInclude(JsonInclude.Include.NON_NULL)
public class ReorderTestCasesRequest {

    @NotEmpty(message = "Ordered link IDs cannot be empty")
    private List<String> orderedLinkIds = new ArrayList<>();

    public ReorderTestCasesRequest() {
    }

    public ReorderTestCasesRequest(List<String> orderedLinkIds) {
        this.orderedLinkIds = orderedLinkIds != null ? orderedLinkIds : new ArrayList<>();
    }

    public List<String> getOrderedLinkIds() {
        return orderedLinkIds;
    }

    public void setOrderedLinkIds(List<String> orderedLinkIds) {
        this.orderedLinkIds = orderedLinkIds != null ? orderedLinkIds : new ArrayList<>();
    }
}
