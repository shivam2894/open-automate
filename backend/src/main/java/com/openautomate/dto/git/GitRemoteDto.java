package com.openautomate.dto.git;

import com.fasterxml.jackson.annotation.JsonInclude;

@JsonInclude(JsonInclude.Include.NON_NULL)
public class GitRemoteDto {

    private String name;
    private String fetchUrl;
    private String pushUrl;

    public GitRemoteDto() {
    }

    public GitRemoteDto(String name, String fetchUrl, String pushUrl) {
        this.name = name;
        this.fetchUrl = fetchUrl;
        this.pushUrl = pushUrl;
    }

    public String getName() {
        return name;
    }

    public void setName(String name) {
        this.name = name;
    }

    public String getFetchUrl() {
        return fetchUrl;
    }

    public void setFetchUrl(String fetchUrl) {
        this.fetchUrl = fetchUrl;
    }

    public String getPushUrl() {
        return pushUrl;
    }

    public void setPushUrl(String pushUrl) {
        this.pushUrl = pushUrl;
    }
}
