package com.openautomate.model.spy;

import java.util.Objects;

/**
 * Encapsulates the extracted DOM and accessibility properties of an element
 * captured during an active Web Spy inspection session.
 */
public class InspectedElementMetadata {

    private String tagName;
    private String id;
    private String name;
    private String type;
    private String value;
    private String placeholder;
    private String title;
    private String alt;
    private String testId;
    private String role;
    private String ariaLabel;
    private String ariaLabelledBy;
    private String labelText;
    private String innerText;
    private String className;
    private boolean visible;
    private boolean enabled;
    private String xpath;
    private String cssSelector;

    public InspectedElementMetadata() {
    }

    public InspectedElementMetadata(String tagName, String id, String name, String type, String value,
                                    String placeholder, String title, String alt, String testId,
                                    String role, String ariaLabel, String ariaLabelledBy, String labelText,
                                    String innerText, String className, boolean visible, boolean enabled,
                                    String xpath, String cssSelector) {
        this.tagName = tagName;
        this.id = id;
        this.name = name;
        this.type = type;
        this.value = value;
        this.placeholder = placeholder;
        this.title = title;
        this.alt = alt;
        this.testId = testId;
        this.role = role;
        this.ariaLabel = ariaLabel;
        this.ariaLabelledBy = ariaLabelledBy;
        this.labelText = labelText;
        this.innerText = innerText;
        this.className = className;
        this.visible = visible;
        this.enabled = enabled;
        this.xpath = xpath;
        this.cssSelector = cssSelector;
    }

    public String getTagName() {
        return tagName;
    }

    public void setTagName(String tagName) {
        this.tagName = tagName;
    }

    public String getId() {
        return id;
    }

    public void setId(String id) {
        this.id = id;
    }

    public String getName() {
        return name;
    }

    public void setName(String name) {
        this.name = name;
    }

    public String getType() {
        return type;
    }

    public void setType(String type) {
        this.type = type;
    }

    public String getValue() {
        return value;
    }

    public void setValue(String value) {
        this.value = value;
    }

    public String getPlaceholder() {
        return placeholder;
    }

    public void setPlaceholder(String placeholder) {
        this.placeholder = placeholder;
    }

    public String getTitle() {
        return title;
    }

    public void setTitle(String title) {
        this.title = title;
    }

    public String getAlt() {
        return alt;
    }

    public void setAlt(String alt) {
        this.alt = alt;
    }

    public String getTestId() {
        return testId;
    }

    public void setTestId(String testId) {
        this.testId = testId;
    }

    public String getRole() {
        return role;
    }

    public void setRole(String role) {
        this.role = role;
    }

    public String getAriaLabel() {
        return ariaLabel;
    }

    public void setAriaLabel(String ariaLabel) {
        this.ariaLabel = ariaLabel;
    }

    public String getAriaLabelledBy() {
        return ariaLabelledBy;
    }

    public void setAriaLabelledBy(String ariaLabelledBy) {
        this.ariaLabelledBy = ariaLabelledBy;
    }

    public String getLabelText() {
        return labelText;
    }

    public void setLabelText(String labelText) {
        this.labelText = labelText;
    }

    public String getInnerText() {
        return innerText;
    }

    public void setInnerText(String innerText) {
        this.innerText = innerText;
    }

    public String getClassName() {
        return className;
    }

    public void setClassName(String className) {
        this.className = className;
    }

    public boolean isVisible() {
        return visible;
    }

    public void setVisible(boolean visible) {
        this.visible = visible;
    }

    public boolean isEnabled() {
        return enabled;
    }

    public void setEnabled(boolean enabled) {
        this.enabled = enabled;
    }

    public String getXpath() {
        return xpath;
    }

    public void setXpath(String xpath) {
        this.xpath = xpath;
    }

    public String getCssSelector() {
        return cssSelector;
    }

    public void setCssSelector(String cssSelector) {
        this.cssSelector = cssSelector;
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (o == null || getClass() != o.getClass()) return false;
        InspectedElementMetadata that = (InspectedElementMetadata) o;
        return visible == that.visible && enabled == that.enabled &&
                Objects.equals(tagName, that.tagName) && Objects.equals(id, that.id) &&
                Objects.equals(name, that.name) && Objects.equals(type, that.type) &&
                Objects.equals(value, that.value) && Objects.equals(placeholder, that.placeholder) &&
                Objects.equals(title, that.title) && Objects.equals(alt, that.alt) &&
                Objects.equals(testId, that.testId) && Objects.equals(role, that.role) &&
                Objects.equals(ariaLabel, that.ariaLabel) && Objects.equals(ariaLabelledBy, that.ariaLabelledBy) &&
                Objects.equals(labelText, that.labelText) && Objects.equals(innerText, that.innerText) &&
                Objects.equals(className, that.className) && Objects.equals(xpath, that.xpath) &&
                Objects.equals(cssSelector, that.cssSelector);
    }

    @Override
    public int hashCode() {
        return Objects.hash(tagName, id, name, type, value, placeholder, title, alt, testId, role,
                ariaLabel, ariaLabelledBy, labelText, innerText, className, visible, enabled, xpath, cssSelector);
    }
}
