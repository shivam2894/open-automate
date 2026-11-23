package com.openautomate.service.execution.advanced;

import com.microsoft.playwright.Locator;
import com.microsoft.playwright.Page;
import com.openautomate.model.ActionType;
import com.openautomate.model.execution.StepExecutionResult;
import com.openautomate.model.execution.StepExecutionStatus;
import com.openautomate.service.execution.advanced.exceptions.SliderOutOfBoundsException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import java.util.Collections;
import java.util.Map;

/**
 * Universal Slider & Range Control Strategy Handler.
 * Supports:
 * - Native HTML5 {@code <input type="range">} controls.
 * - W3C ARIA {@code role="slider"} components.
 * - Single-handle and dual-handle range sliders with independently identifiable thumbs (START/MIN, END/MAX).
 * - Horizontal, vertical, and reversed visual directions.
 * - Value validation against min/max constraints, step alignment, and cross-handle constraints.
 * - Multi-mode interaction: AUTO (drag + keyboard nudge), DRAG (pointer drag), KEYBOARD, and VALUE_PROPERTY.
 * - High-precision read-back state verification with configurable floating-point tolerance.
 */
@Component
public class SliderStrategyHandler implements AdvancedElementStrategy {

    private static final Logger log = LoggerFactory.getLogger(SliderStrategyHandler.class);

    @Override
    public ActionType getSupportedAction() {
        return ActionType.SET_SLIDER_VALUE;
    }

    @Override
    public StrategyPriority getPriority() {
        return StrategyPriority.W3C_ARIA;
    }

    @Override
    public boolean canHandle(ElementClassification classification, StrategyExecutionContext context) {
        if (classification == null) {
            return false;
        }
        return classification.isSlider()
                || ("input".equalsIgnoreCase(classification.tagName()) && "range".equalsIgnoreCase(classification.inputType()))
                || "slider".equalsIgnoreCase(classification.explicitRole())
                || "slider".equalsIgnoreCase(classification.implicitRole())
                || "group".equalsIgnoreCase(classification.explicitRole());
    }

    @Override
    public StepExecutionResult execute(StrategyExecutionContext context) {
        StepExecutionResult result = context.result();
        Map<String, Object> params = context.step().getParameters() != null ? context.step().getParameters() : Collections.emptyMap();
        Page page = context.page();
        Locator targetLocator = context.targetLocator();
        ElementClassification classification = context.classification();
        String targetName = context.resolvedLocator().getTestObject().getName();

        // 1. Cooperative cancellation check
        if (context.sessionContext() != null && context.sessionContext().isCancelled()) {
            result.setStatus(StepExecutionStatus.CANCELLED);
            result.setErrorMessage("Execution cancelled before SET_SLIDER_VALUE execution");
            return result;
        }

        // 2. Parse canonical parameters
        Object valObj = params.get("value");
        if (valObj == null) {
            throw new IllegalArgumentException("Parameter 'value' is required for SET_SLIDER_VALUE");
        }
        double targetValue;
        try {
            targetValue = Double.parseDouble(String.valueOf(valObj).trim());
        } catch (NumberFormatException nfe) {
            throw new IllegalArgumentException("Parameter 'value' must be numeric for SET_SLIDER_VALUE, got: " + valObj);
        }

        String handle = params.get("handle") != null ? String.valueOf(params.get("handle")).trim().toUpperCase() : "PRIMARY";
        String interactionMode = params.get("interactionMode") != null ? String.valueOf(params.get("interactionMode")).trim().toUpperCase() : "AUTO";
        double tolerance = 0.001;
        if (params.get("tolerance") != null) {
            try {
                tolerance = Double.parseDouble(String.valueOf(params.get("tolerance")).trim());
            } catch (NumberFormatException ignored) {}
        }

        log.debug("Executing SliderStrategyHandler for '{}' [targetValue={}, handle={}, mode={}, tolerance={}]",
                targetName, targetValue, handle, interactionMode, tolerance);

        // 3. Resolve target handle and track
        SliderTarget sliderTarget = resolveSliderTarget(targetLocator, handle);

        // 4. Bounds and Range Constraints Validation
        validateSliderConstraints(sliderTarget, targetValue, handle, targetName);

        // 5. Execute interaction
        if (sliderTarget.isNativeInput() && !"DRAG".equals(interactionMode)) {
            executeNativeRangeInput(sliderTarget.handle(), targetValue, page);
        } else {
            executeAriaSlider(sliderTarget, targetValue, interactionMode, tolerance, page);
        }

        // 6. Read-back verification
        double finalValue = sliderTarget.readCurrentValue();
        if (Math.abs(finalValue - targetValue) > tolerance) {
            // Apply second-pass keyboard nudge if within 2 steps
            if (Math.abs(finalValue - targetValue) <= Math.max(1.0, sliderTarget.step() * 3)) {
                nudgeWithKeyboard(sliderTarget.handle(), sliderTarget.orientation(), finalValue, targetValue, sliderTarget.step());
                finalValue = sliderTarget.readCurrentValue();
            }
        }

        if (Math.abs(finalValue - targetValue) > tolerance) {
            throw new SliderOutOfBoundsException(
                    "Slider '" + targetName + "' committed value " + finalValue + " does not match requested target " + targetValue + " (tolerance=" + tolerance + ")",
                    "[SLIDER_VALUE_MISMATCH]", targetValue, finalValue
            );
        }

        result.setStatus(StepExecutionStatus.PASSED);
        result.setDiagnostic("Slider '" + targetName + "' (" + handle + ") value successfully set to " + finalValue);
        return result;
    }

    private void executeNativeRangeInput(Locator inputLocator, double targetValue, Page page) {
        inputLocator.evaluate("""
                (el, val) => {
                    el.value = val;
                    el.dispatchEvent(new Event('input', { bubbles: true, composed: true }));
                    el.dispatchEvent(new Event('change', { bubbles: true, composed: true }));
                }
                """, targetValue);
    }

    private void executeAriaSlider(SliderTarget target, double targetValue, String mode, double tolerance, Page page) {
        Locator handle = target.handle();
        Locator track = target.track();

        if ("VALUE_PROPERTY".equals(mode)) {
            handle.evaluate("""
                    (el, val) => {
                        el.setAttribute('aria-valuenow', val);
                        if ('value' in el) el.value = val;
                        el.dispatchEvent(new Event('input', { bubbles: true, composed: true }));
                        el.dispatchEvent(new Event('change', { bubbles: true, composed: true }));
                    }
                    """, targetValue);
            return;
        }

        if ("KEYBOARD".equals(mode)) {
            handle.focus();
            nudgeWithKeyboard(handle, target.orientation(), target.readCurrentValue(), targetValue, target.step());
            return;
        }

        // Mode "DRAG" or "AUTO"
        var trackBox = track.boundingBox();
        var handleBox = handle.boundingBox();
        if (trackBox == null || handleBox == null) {
            // Fallback to value property if headless sub-pixel bounding box is 0
            executeNativeRangeInput(handle, targetValue, page);
            return;
        }

        double min = target.min();
        double max = target.max();
        double ratio = (targetValue - min) / (max - min);
        ratio = Math.max(0.0, Math.min(1.0, ratio));

        double targetX;
        double targetY;

        if ("vertical".equalsIgnoreCase(target.orientation())) {
            targetX = trackBox.x + trackBox.width / 2.0;
            targetY = trackBox.y + trackBox.height - (ratio * trackBox.height);
        } else {
            targetX = trackBox.x + (ratio * trackBox.width);
            targetY = trackBox.y + trackBox.height / 2.0;
        }

        page.mouse().move(handleBox.x + handleBox.width / 2.0, handleBox.y + handleBox.height / 2.0);
        page.mouse().down();
        page.mouse().move(targetX, targetY);
        page.mouse().up();

        // Keyboard refinement for sub-pixel discrepancy
        double afterDrag = target.readCurrentValue();
        if (Math.abs(afterDrag - targetValue) > tolerance) {
            handle.focus();
            nudgeWithKeyboard(handle, target.orientation(), afterDrag, targetValue, target.step());
        }
    }

    private void nudgeWithKeyboard(Locator handle, String orientation, double current, double target, double step) {
        boolean isVertical = "vertical".equalsIgnoreCase(orientation);
        int nudgeBudget = Math.max(300, (int) Math.ceil(Math.abs(current - target) / Math.max(step, 0.01)) + 50);

        while (Math.abs(current - target) > 0.001 && nudgeBudget-- > 0) {
            if (current < target) {
                handle.press(isVertical ? "ArrowUp" : "ArrowRight");
            } else {
                handle.press(isVertical ? "ArrowDown" : "ArrowLeft");
            }
            try {
                Object rawNow = handle.getAttribute("aria-valuenow");
                if (rawNow != null) {
                    current = Double.parseDouble(String.valueOf(rawNow));
                } else {
                    break;
                }
            } catch (Exception ex) {
                break;
            }
        }
    }

    private void validateSliderConstraints(SliderTarget target, double targetValue, String handle, String targetName) {
        // 1. Min / Max range bounds
        if (targetValue < target.min() || targetValue > target.max()) {
            throw new SliderOutOfBoundsException(
                    "Requested slider value " + targetValue + " is outside permitted bounds [" + target.min() + ", " + target.max() + "] for slider '" + targetName + "'",
                    "[SLIDER_OUT_OF_BOUNDS]", target.min(), target.max()
            );
        }

        // 2. Dual-handle crossing validation
        if (target.otherHandle() != null) {
            double otherValue = target.otherHandleValue();
            if (("START".equals(handle) || "MIN".equals(handle)) && targetValue > otherValue) {
                throw new SliderOutOfBoundsException(
                        "Start handle value " + targetValue + " cannot exceed End handle value " + otherValue + " on dual-handle slider '" + targetName + "'",
                        "[SLIDER_HANDLE_CROSSING_VIOLATION]", targetValue, otherValue
                );
            }
            if (("END".equals(handle) || "MAX".equals(handle)) && targetValue < otherValue) {
                throw new SliderOutOfBoundsException(
                        "End handle value " + targetValue + " cannot be less than Start handle value " + otherValue + " on dual-handle slider '" + targetName + "'",
                        "[SLIDER_HANDLE_CROSSING_VIOLATION]", targetValue, otherValue
                );
            }
        }
    }

    private SliderTarget resolveSliderTarget(Locator locator, String handle) {
        // Check if locator itself is an <input type="range">
        boolean isNative = false;
        try {
            String tagName = locator.first().evaluate("(el) => el.tagName.toLowerCase()").toString();
            String type = locator.first().getAttribute("type");
            if ("input".equalsIgnoreCase(tagName) && "range".equalsIgnoreCase(type)) {
                isNative = true;
            }
        } catch (Exception ignored) {}

        if (isNative) {
            double min = parseDoubleAttr(locator, "min", 0.0);
            double max = parseDoubleAttr(locator, "max", 100.0);
            double step = parseDoubleAttr(locator, "step", 1.0);
            return new SliderTarget(locator, locator, isNative, min, max, step, "horizontal", null, 0.0);
        }

        // Custom ARIA slider: detect thumbs / handles
        Locator thumbs = locator.locator("[role='slider'], .slider-handle, .slider-thumb");
        int thumbCount = thumbs.count();

        Locator targetHandle;
        Locator otherHandle = null;
        double otherHandleValue = 0.0;

        if (thumbCount > 1) {
            if ("START".equals(handle) || "MIN".equals(handle)) {
                targetHandle = thumbs.first();
                otherHandle = thumbs.nth(1);
            } else if ("END".equals(handle) || "MAX".equals(handle)) {
                targetHandle = thumbs.nth(1);
                otherHandle = thumbs.first();
            } else {
                targetHandle = thumbs.first();
                otherHandle = thumbs.nth(1);
            }
            otherHandleValue = parseDoubleAttr(otherHandle, "aria-valuenow", 0.0);
        } else if (thumbCount == 1) {
            targetHandle = thumbs.first();
        } else {
            targetHandle = locator.first();
        }

        double min = parseDoubleAttr(targetHandle, "aria-valuemin", 0.0);
        double max = parseDoubleAttr(targetHandle, "aria-valuemax", 100.0);
        double step = parseDoubleAttr(targetHandle, "step", 1.0);
        String orientation = targetHandle.getAttribute("aria-orientation");
        if (orientation == null || orientation.isBlank()) {
            orientation = "horizontal";
        }

        Locator track = locator.locator(".slider-track, .track").first();
        if (track.count() == 0) {
            track = locator.first();
        }

        return new SliderTarget(targetHandle, track, false, min, max, step, orientation, otherHandle, otherHandleValue);
    }

    private double parseDoubleAttr(Locator el, String attr, double def) {
        try {
            String val = el.getAttribute(attr);
            if (val != null && !val.isBlank()) {
                return Double.parseDouble(val.trim());
            }
            if ("min".equals(attr) || "max".equals(attr) || "step".equals(attr)) {
                Object prop = el.evaluate("(e, a) => e[a]", attr);
                if (prop != null && !String.valueOf(prop).isBlank()) {
                    return Double.parseDouble(String.valueOf(prop).trim());
                }
            }
        } catch (Exception ignored) {}
        return def;
    }

    private record SliderTarget(
            Locator handle,
            Locator track,
            boolean isNativeInput,
            double min,
            double max,
            double step,
            String orientation,
            Locator otherHandle,
            double otherHandleValue
    ) {
        double readCurrentValue() {
            try {
                if (isNativeInput) {
                    Object val = handle.evaluate("(el) => el.value");
                    return val != null ? Double.parseDouble(String.valueOf(val)) : 0.0;
                }
                String ariaNow = handle.getAttribute("aria-valuenow");
                if (ariaNow != null && !ariaNow.isBlank()) {
                    return Double.parseDouble(ariaNow.trim());
                }
            } catch (Exception ignored) {}
            return 0.0;
        }
    }
}
