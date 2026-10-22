package com.openautomate.dto.spy;

public class SelectElementRequest {

    private String selector;
    private Integer x;
    private Integer y;

    public SelectElementRequest() {
    }

    public SelectElementRequest(String selector) {
        this.selector = selector;
    }

    public SelectElementRequest(Integer x, Integer y) {
        this.x = x;
        this.y = y;
    }

    public String getSelector() {
        return selector;
    }

    public void setSelector(String selector) {
        this.selector = selector;
    }

    public Integer getX() {
        return x;
    }

    public void setX(Integer x) {
        this.x = x;
    }

    public Integer getY() {
        return y;
    }

    public void setY(Integer y) {
        this.y = y;
    }
}
