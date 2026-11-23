package com.openautomate.service.execution.advanced;

import com.microsoft.playwright.Locator;
import com.microsoft.playwright.Page;
import com.microsoft.playwright.options.WaitForSelectorState;
import com.openautomate.model.ActionType;
import com.openautomate.model.execution.StepExecutionResult;
import com.openautomate.model.execution.StepExecutionStatus;
import com.openautomate.service.execution.advanced.exceptions.CalendarTraversalException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.time.LocalDate;
import java.time.YearMonth;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.time.temporal.ChronoUnit;
import java.util.*;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Universal handler for SELECT_CALENDAR_DATE.
 * Automates native HTML5 date inputs, custom calendar popovers, date-picker widgets,
 * and date-range pickers using bounded month navigation, Full Date Identity resolution,
 * and verified application state commits.
 */
public class CalendarStrategyHandler implements AdvancedElementStrategy {

    private static final Logger log = LoggerFactory.getLogger(CalendarStrategyHandler.class);

    private static final Pattern DATE_PATTERN = Pattern.compile("^\\d{4}-\\d{2}-\\d{2}$");
    private static final Pattern HEADER_YEAR_PATTERN = Pattern.compile("\\b(\\d{4})\\b");

    private static final Map<String, Integer> MONTH_LOOKUP = new HashMap<>();
    static {
        String[] months = {
                "january", "february", "march", "april", "may", "june",
                "july", "august", "september", "october", "november", "december"
        };
        for (int i = 0; i < months.length; i++) {
            MONTH_LOOKUP.put(months[i], i + 1);
            MONTH_LOOKUP.put(months[i].substring(0, 3), i + 1);
        }
    }

    @Override
    public ActionType getSupportedAction() {
        return ActionType.SELECT_CALENDAR_DATE;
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
        return "date".equalsIgnoreCase(classification.inputType())
                || "datetime-local".equalsIgnoreCase(classification.inputType())
                || "input".equalsIgnoreCase(classification.tagName())
                || "button".equalsIgnoreCase(classification.tagName())
                || "dialog".equalsIgnoreCase(classification.explicitRole())
                || "grid".equalsIgnoreCase(classification.explicitRole())
                || (classification.ariaHasPopup() != null && "dialog".equalsIgnoreCase(classification.ariaHasPopup()));
    }

    @Override
    public StepExecutionResult execute(StrategyExecutionContext context) {
        StepExecutionResult result = context.result();
        Map<String, Object> params = context.step().getParameters() != null ? context.step().getParameters() : Collections.emptyMap();
        Page page = context.page();
        Locator targetLocator = context.targetLocator();
        ElementClassification classification = context.classification();
        String targetName = context.resolvedLocator().getTestObject().getName();
        int timeoutMs = context.timeoutMs();

        // 1. Cooperative cancellation check
        if (context.sessionContext() != null && context.sessionContext().isCancelled()) {
            result.setStatus(StepExecutionStatus.CANCELLED);
            result.setErrorMessage("Execution cancelled before SELECT_CALENDAR_DATE execution");
            return result;
        }

        // 2. Parse & validate canonical parameters
        Object dateObj = params.get("date");
        if (dateObj == null || String.valueOf(dateObj).isBlank()) {
            throw new IllegalArgumentException("Action SELECT_CALENDAR_DATE requires a non-empty 'date' parameter");
        }
        String dateStr = String.valueOf(dateObj).trim();
        if (!DATE_PATTERN.matcher(dateStr).matches()) {
            throw new IllegalArgumentException("Parameter 'date' must strictly match ISO format YYYY-MM-DD. Found: '" + dateStr + "'");
        }
        LocalDate targetDate;
        try {
            targetDate = LocalDate.parse(dateStr);
        } catch (DateTimeParseException ex) {
            throw new IllegalArgumentException("Parameter 'date' is not a valid calendar date: '" + dateStr + "'");
        }

        String endDateStr = null;
        LocalDate endDate = null;
        if (params.containsKey("endDate") && params.get("endDate") != null && !String.valueOf(params.get("endDate")).isBlank()) {
            endDateStr = String.valueOf(params.get("endDate")).trim();
            if (!DATE_PATTERN.matcher(endDateStr).matches()) {
                throw new IllegalArgumentException("Parameter 'endDate' must strictly match ISO format YYYY-MM-DD. Found: '" + endDateStr + "'");
            }
            try {
                endDate = LocalDate.parse(endDateStr);
            } catch (DateTimeParseException ex) {
                throw new IllegalArgumentException("Parameter 'endDate' is not a valid calendar date: '" + endDateStr + "'");
            }
            if (endDate.isBefore(targetDate)) {
                throw new IllegalArgumentException("[CALENDAR_TRAVERSAL_FAILED] Parameter 'endDate' (" + endDateStr + ") cannot precede 'date' (" + dateStr + ")");
            }
        }

        String interactionMode = params.get("interactionMode") != null
                ? String.valueOf(params.get("interactionMode")).trim().toUpperCase()
                : "AUTO";
        if (!Set.of("AUTO", "CALENDAR_ONLY", "DIRECT_ONLY").contains(interactionMode)) {
            throw new IllegalArgumentException("Invalid interactionMode '" + interactionMode + "'. Supported: AUTO, CALENDAR_ONLY, DIRECT_ONLY");
        }

        log.debug("Executing CalendarStrategyHandler on '{}' [date={}, endDate={}, mode={}]",
                targetName, dateStr, endDateStr, interactionMode);

        // 3. Branch A: Native HTML5 Date Input
        boolean isNativeDate = classification != null
                && ("date".equalsIgnoreCase(classification.inputType()) || "datetime-local".equalsIgnoreCase(classification.inputType()));

        if (isNativeDate && !"CALENDAR_ONLY".equals(interactionMode)) {
            return executeNativeDateInput(targetLocator, dateStr, result, targetName);
        }

        if (isNativeDate && "CALENDAR_ONLY".equals(interactionMode)) {
            throw new CalendarTraversalException(
                    "Native date input '" + targetName + "' does not expose a custom calendar widget in CALENDAR_ONLY mode",
                    "[CALENDAR_TRAVERSAL_FAILED]", dateStr, "Native input"
            );
        }

        // 4. Branch B: Custom Calendar Widget / Popover
        return executeCustomCalendar(page, targetLocator, targetDate, endDate, interactionMode, timeoutMs, result, targetName);
    }

    private StepExecutionResult executeNativeDateInput(Locator locator, String dateStr, StepExecutionResult result, String targetName) {
        try {
            String inputType = locator.first().getAttribute("type");
            String fillValue = dateStr;
            if ("datetime-local".equalsIgnoreCase(inputType)) {
                String existing = locator.first().inputValue();
                String timePart = "T00:00";
                if (existing != null && existing.contains("T")) {
                    timePart = existing.substring(existing.indexOf("T"));
                }
                fillValue = dateStr.contains("T") ? dateStr : dateStr + timePart;
            }

            // User-facing input operation via Playwright fill
            locator.first().fill(fillValue);
            locator.first().evaluate("el => { el.dispatchEvent(new Event('input', { bubbles: true })); el.dispatchEvent(new Event('change', { bubbles: true })); }");

            // Verify committed DOM value
            String committed = locator.first().inputValue();
            if (committed == null || !committed.contains(dateStr)) {
                throw new CalendarTraversalException(
                        "Native date input '" + targetName + "' committed value '" + committed + "' does not match requested date '" + dateStr + "'",
                        "[DATE_COMMIT_VERIFICATION_FAILED]", dateStr, committed
                );
            }

            // Verify committed application state & validation
            Object appValid = locator.first().evaluate("""
                    (el) => {
                        if (el.checkValidity && !el.checkValidity()) {
                            return false;
                        }
                        if (el.classList.contains('invalid') || el.classList.contains('is-invalid') || el.getAttribute('aria-invalid') === 'true') {
                            return false;
                        }
                        return true;
                    }
                    """);
            if (!Boolean.TRUE.equals(appValid)) {
                throw new CalendarTraversalException(
                        "Native date input '" + targetName + "' rejected value '" + fillValue + "' during application validation",
                        "[DATE_COMMIT_VERIFICATION_FAILED]", dateStr, committed
                );
            }

            result.setStatus(StepExecutionStatus.PASSED);
            result.setDiagnostic("Successfully set native date input '" + targetName + "' to " + fillValue);
            return result;
        } catch (CalendarTraversalException cte) {
            throw cte;
        } catch (Exception ex) {
            throw new CalendarTraversalException(
                    "Failed to set native date input '" + targetName + "': " + ex.getMessage(),
                    "[CALENDAR_TRAVERSAL_FAILED]", dateStr, ex.getMessage(), ex
            );
        }
    }

    private StepExecutionResult executeCustomCalendar(Page page, Locator triggerLocator, LocalDate targetDate,
                                                      LocalDate endDate, String interactionMode, int timeoutMs,
                                                      StepExecutionResult result, String targetName) {
        // Step 1: Open calendar popover if not visible
        Locator popover = resolveCalendarPopover(page, triggerLocator);
        if (popover == null || !popover.first().isVisible()) {
            log.debug("Opening calendar popover for '{}'", targetName);
            triggerLocator.first().click();
            popover = resolveCalendarPopover(page, triggerLocator);
        }

        if (popover == null || popover.count() == 0) {
            if ("DIRECT_ONLY".equals(interactionMode)) {
                try {
                    triggerLocator.first().fill(targetDate.toString());
                    triggerLocator.first().evaluate("el => { el.dispatchEvent(new Event('input', { bubbles: true })); el.dispatchEvent(new Event('change', { bubbles: true })); }");
                    result.setStatus(StepExecutionStatus.PASSED);
                    result.setDiagnostic("Directly entered date " + targetDate + " into '" + targetName + "'");
                    return result;
                } catch (Exception ignored) {}
            }
            throw new CalendarTraversalException(
                    "Could not open or locate calendar popover for '" + targetName + "'",
                    "[CALENDAR_TRAVERSAL_FAILED]", targetDate.toString(), "closed"
            );
        }

        // Wait for popover visibility
        try {
            popover.first().waitFor(new Locator.WaitForOptions().setState(WaitForSelectorState.VISIBLE).setTimeout(Math.min(timeoutMs, 5000)));
        } catch (Exception ex) {
            log.debug("Popover wait timed out for '{}', attempting navigation", targetName);
        }

        // Step 2: Navigate to target month and year
        navigateCalendarToMonth(popover, targetDate, targetName);

        // Step 3: Resolve and select day cell with Full Date Identity
        selectDayCellWithIdentity(popover, targetDate, targetName);

        // Step 4: Handle Date Range if endDate provided
        if (endDate != null) {
            if (!YearMonth.from(endDate).equals(YearMonth.from(targetDate))) {
                navigateCalendarToMonth(popover, endDate, targetName);
            }
            selectDayCellWithIdentity(popover, endDate, targetName);
        }

        // Step 5: Verify committed state
        verifyCommittedDate(triggerLocator, popover, targetDate, endDate, targetName);

        result.setStatus(StepExecutionStatus.PASSED);
        result.setDiagnostic("Successfully selected date " + targetDate + (endDate != null ? " to " + endDate : "") + " on calendar '" + targetName + "'");
        return result;
    }

    private Locator resolveCalendarPopover(Page page, Locator trigger) {
        String[] selectors = {
                "[role='dialog'][aria-modal='true']",
                ".calendar-popover",
                "[role='grid']",
                ".p-datepicker",
                ".ui-datepicker",
                ".react-calendar",
                ".flatpickr-calendar",
                ".date-picker-popup"
        };

        // 1. Check inside trigger's immediate parent container / sibling
        for (String sel : selectors) {
            Locator parentCandidates = trigger.locator("xpath=..").locator(sel);
            int count = parentCandidates.count();
            for (int i = 0; i < count; i++) {
                Locator c = parentCandidates.nth(i);
                if (c.isVisible()) {
                    return c;
                }
            }
        }

        // 2. Check across page for visible candidates
        for (String sel : selectors) {
            Locator candidates = page.locator(sel);
            int count = candidates.count();
            for (int i = 0; i < count; i++) {
                Locator c = candidates.nth(i);
                if (c.isVisible()) {
                    return c;
                }
            }
        }

        // 3. Fallback to first parent candidate if attached
        for (String sel : selectors) {
            Locator candidate = trigger.locator("xpath=..").locator(sel).first();
            if (candidate.count() > 0) {
                return candidate;
            }
        }

        return page.locator(".calendar-popover, [role='dialog']").first();
    }

    private void navigateCalendarToMonth(Locator popover, LocalDate targetDate, String targetName) {
        YearMonth targetYM = YearMonth.from(targetDate);
        int maxBudget = 120; // 10 years navigation budget
        int budget = maxBudget;

        while (budget-- > 0) {
            YearMonth currentYM = parseDisplayedMonthYear(popover);
            if (currentYM == null) {
                log.warn("Could not parse current month/year from calendar header for '{}', attempting direct day resolution", targetName);
                break;
            }

            if (currentYM.equals(targetYM)) {
                log.debug("Calendar view matches target month/year: {}", currentYM);
                return;
            }

            long monthsDiff = ChronoUnit.MONTHS.between(currentYM, targetYM);
            if (monthsDiff > 0) {
                Locator nextBtn = findNavigationButton(popover, true);
                if (nextBtn == null || nextBtn.count() == 0) {
                    throw new CalendarTraversalException(
                            "Next month navigation button not found in calendar for '" + targetName + "'",
                            "[CALENDAR_TRAVERSAL_FAILED]", targetDate.toString(), currentYM.toString()
                    );
                }
                nextBtn.click();
            } else {
                Locator prevBtn = findNavigationButton(popover, false);
                if (prevBtn == null || prevBtn.count() == 0) {
                    throw new CalendarTraversalException(
                            "Previous month navigation button not found in calendar for '" + targetName + "'",
                            "[CALENDAR_TRAVERSAL_FAILED]", targetDate.toString(), currentYM.toString()
                    );
                }
                prevBtn.click();
            }
        }

        YearMonth finalYM = parseDisplayedMonthYear(popover);
        if (finalYM != null && !finalYM.equals(targetYM)) {
            throw new CalendarTraversalException(
                    "Exceeded navigation budget (" + maxBudget + " clicks) attempting to reach " + targetYM + " on calendar '" + targetName + "'",
                    "[CALENDAR_NAVIGATION_BUDGET_EXCEEDED]", targetDate.toString(), finalYM.toString()
            );
        }
    }

    private YearMonth parseDisplayedMonthYear(Locator popover) {
        String[] headerSelectors = {
                "#calendar-header-title",
                "#range-header-title",
                "[aria-live='polite']",
                ".calendar-header span",
                ".calendar-title",
                ".react-calendar__navigation__label",
                ".ui-datepicker-title",
                ".p-datepicker-title"
        };

        for (String selector : headerSelectors) {
            Locator header = popover.locator(selector).first();
            if (header.count() > 0 && header.isVisible()) {
                String text = header.innerText().trim();
                YearMonth ym = parseYearMonthFromText(text);
                if (ym != null) {
                    return ym;
                }
            }
        }
        return null;
    }

    private YearMonth parseYearMonthFromText(String text) {
        if (text == null || text.isBlank()) {
            return null;
        }

        Matcher yearMatcher = HEADER_YEAR_PATTERN.matcher(text);
        if (!yearMatcher.find()) {
            return null;
        }
        int year = Integer.parseInt(yearMatcher.group(1));

        String lower = text.toLowerCase();
        int month = 0;
        for (Map.Entry<String, Integer> entry : MONTH_LOOKUP.entrySet()) {
            if (lower.contains(entry.getKey())) {
                month = entry.getValue();
                break;
            }
        }

        if (month > 0) {
            return YearMonth.of(year, month);
        }
        return null;
    }

    private Locator findNavigationButton(Locator popover, boolean next) {
        String[] selectors = next
                ? new String[]{
                "#btn-next-month",
                "#btn-range-next",
                "button[aria-label*='next' i]",
                "button[title*='next' i]",
                ".next-month",
                ".p-datepicker-next",
                ".react-calendar__navigation__next-button",
                "button.next"
        }
                : new String[]{
                "#btn-prev-month",
                "#btn-range-prev",
                "button[aria-label*='prev' i]",
                "button[title*='prev' i]",
                ".prev-month",
                ".p-datepicker-prev",
                ".react-calendar__navigation__prev-button",
                "button.prev"
        };

        for (String sel : selectors) {
            Locator btn = popover.locator(sel).first();
            if (btn.count() > 0 && btn.isVisible()) {
                return btn;
            }
        }
        return null;
    }

    private void selectDayCellWithIdentity(Locator popover, LocalDate targetDate, String targetName) {
        String isoDate = targetDate.toString();
        String dayNum = String.valueOf(targetDate.getDayOfMonth());

        // 1. Priority A: Exact data-date or data-value attribute
        Locator cell = popover.locator("[data-date='" + isoDate + "'], [data-value='" + isoDate + "']").first();

        // 2. Priority B: Accessible label containing full date
        if (cell.count() == 0) {
            String fullLabel = targetDate.format(DateTimeFormatter.ofPattern("MMMM d, yyyy", Locale.ENGLISH));
            cell = popover.locator("[aria-label*='" + fullLabel + "' i]").first();
        }

        // 3. Priority C: Active month gridcell matching day number (excluding other-month spillover)
        if (cell.count() == 0) {
            Locator activeCells = popover.locator(
                    "[role='gridcell']:not(.other-month):not(.prev-month):not(.next-month):not(.outside-month), " +
                            ".day-cell:not(.other-month):not(.prev-month):not(.next-month):not(.outside-month)"
            );
            int count = activeCells.count();
            for (int i = 0; i < count; i++) {
                Locator c = activeCells.nth(i);
                if (dayNum.equals(c.innerText().trim())) {
                    cell = c;
                    break;
                }
            }
        }

        // Validate cell existence
        if (cell == null || cell.count() == 0) {
            throw new CalendarTraversalException(
                    "Target date cell for '" + isoDate + "' could not be found in calendar for '" + targetName + "'",
                    "[DATE_CELL_NOT_FOUND]", isoDate, "none"
            );
        }

        // Validate disabled state
        String ariaDisabled = cell.first().getAttribute("aria-disabled");
        String classAttr = cell.first().getAttribute("class");
        boolean isDisabled = "true".equalsIgnoreCase(ariaDisabled)
                || (classAttr != null && classAttr.contains("disabled"));

        if (isDisabled) {
            throw new CalendarTraversalException(
                    "Cannot select disabled calendar date '" + isoDate + "' on calendar '" + targetName + "'",
                    "[DATE_DISABLED]", isoDate, "disabled"
            );
        }

        // Click cell
        log.debug("Clicking calendar day cell for date '{}'", isoDate);
        cell.first().click();
    }

    private void verifyCommittedDate(Locator triggerLocator, Locator popover, LocalDate targetDate,
                                     LocalDate endDate, String targetName) {
        String isoStartDate = targetDate.toString();
        String inputVal = null;
        try {
            inputVal = triggerLocator.first().inputValue();
        } catch (Exception ignored) {}

        if (inputVal == null || inputVal.isBlank()) {
            try {
                inputVal = triggerLocator.first().innerText();
            } catch (Exception ignored) {}
        }

        if (inputVal == null || inputVal.isBlank()) {
            try {
                Locator siblingInput = triggerLocator.locator("xpath=..").locator("input").first();
                if (siblingInput.count() > 0) {
                    inputVal = siblingInput.inputValue();
                }
            } catch (Exception ignored) {}
        }

        if (inputVal == null || inputVal.isBlank()) {
            throw new CalendarTraversalException(
                    "Calendar date selection on '" + targetName + "' failed to commit expected start date '" +
                            isoStartDate + "' into element (element value remains empty)",
                    "[DATE_COMMIT_VERIFICATION_FAILED]", isoStartDate, "empty"
            );
        }

        // Verify start date committed
        if (!inputVal.contains(isoStartDate) && !matchesCustomDateFormat(inputVal, targetDate)) {
            throw new CalendarTraversalException(
                    "Calendar date selection on '" + targetName + "' failed to commit expected start date '" +
                            isoStartDate + "' into element (committed value: '" + inputVal + "')",
                    "[DATE_COMMIT_VERIFICATION_FAILED]", isoStartDate, inputVal
            );
        }

        // Verify range end date committed if provided
        if (endDate != null) {
            String isoEndDate = endDate.toString();
            if (!inputVal.contains(isoEndDate) && !matchesCustomDateFormat(inputVal, endDate)) {
                throw new CalendarTraversalException(
                        "Calendar range selection on '" + targetName + "' failed to commit expected end date '" +
                                isoEndDate + "' into element (committed value: '" + inputVal + "')",
                        "[DATE_COMMIT_VERIFICATION_FAILED]", isoEndDate, inputVal
                );
            }
        }
    }

    private boolean matchesCustomDateFormat(String text, LocalDate date) {
        if (text == null || text.isBlank()) {
            return false;
        }
        String day = String.valueOf(date.getDayOfMonth());
        String year = String.valueOf(date.getYear());
        return text.contains(year) && text.contains(day);
    }
}
