package com.openautomate.service.execution;

import com.microsoft.playwright.FrameLocator;
import com.microsoft.playwright.Locator;
import com.microsoft.playwright.Page;
import com.openautomate.model.LocatorStrategy;
import com.openautomate.model.TestObject;
import com.openautomate.model.TestObjectLocator;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.*;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Deterministic DOM-similarity self-healing engine for broken locators
 * (especially XPath/CSS).
 * When all configured locators on a TestObject fail, extracts structural and
 * semantic hints
 * from the failed locators and object metadata, scores live DOM candidates in a
 * single
 * browser evaluation, generates a stable healed XPath, and verifies uniqueness.
 */
public class SelfHealingLocatorEngine {

  private static final Logger log = LoggerFactory.getLogger(SelfHealingLocatorEngine.class);

  public static final double DEFAULT_CONFIDENCE_THRESHOLD = 0.45;

  private static final Pattern XPATH_TAG_PATTERN = Pattern.compile("^//([a-zA-Z][a-zA-Z0-9_-]*)");
  private static final Pattern CSS_TAG_PATTERN = Pattern.compile("^([a-zA-Z][a-zA-Z0-9_-]*)(?:[#\\.\\[:]|$)");
  private static final Pattern ATTR_PATTERN = Pattern.compile("@([a-zA-Z0-9_-]+)\\s*=\\s*['\"]([^'\"]+)['\"]");
  private static final Pattern CSS_ATTR_PATTERN = Pattern.compile("\\[([a-zA-Z0-9_-]+)\\s*=\\s*['\"]([^'\"]+)['\"]\\]");
  private static final Pattern CSS_ID_PATTERN = Pattern.compile("#([a-zA-Z0-9_-]+)");
  private static final Pattern CSS_CLASS_PATTERN = Pattern.compile("\\.([a-zA-Z0-9_-]+)");
  private static final Pattern XPATH_TEXT_PATTERN = Pattern
      .compile("(?:normalize-space\\(\\s*\\.?\\s*\\)|text\\(\\))\\s*=\\s*['\"]([^'\"]+)['\"]");
  private static final Pattern XPATH_CONTAINS_TEXT_PATTERN = Pattern.compile(
      "contains\\(\\s*(?:normalize-space\\(\\s*\\.?\\s*\\)|text\\(\\)|\\.)\\s*,\\s*['\"]([^'\"]+)['\"]\\s*\\)");
  private static final Pattern ROLE_NAME_PATTERN = Pattern
      .compile("^([a-zA-Z0-9_-]+)(?:\\[name=['\"]([^'\"]+)['\"]\\])?$");

  public record HealingHints(
      String tag,
      String id,
      String name,
      String testId,
      String ariaLabel,
      String placeholder,
      String title,
      String text,
      String role,
      String inputType,
      List<String> classes,
      String objectName) {
    public Map<String, Object> toJsMap() {
      Map<String, Object> map = new LinkedHashMap<>();
      map.put("tag", tag != null ? tag : "");
      map.put("id", id != null ? id : "");
      map.put("name", name != null ? name : "");
      map.put("testId", testId != null ? testId : "");
      map.put("ariaLabel", ariaLabel != null ? ariaLabel : "");
      map.put("placeholder", placeholder != null ? placeholder : "");
      map.put("title", title != null ? title : "");
      map.put("text", text != null ? text : "");
      map.put("role", role != null ? role : "");
      map.put("inputType", inputType != null ? inputType : "");
      map.put("classes", classes != null ? classes : List.of());
      map.put("objectName", objectName != null ? objectName : "");
      return map;
    }
  }

  public record HealingResult(
      Locator playwrightLocator,
      TestObjectLocator healedLocator,
      double confidence,
      String originalBrokenLocator,
      String reason) {
  }

  /**
   * Attempts to heal a broken TestObject in the root document.
   */
  public Optional<HealingResult> attemptHealInRoot(Page page, TestObject testObject, boolean requireUnique) {
    if (page == null || page.isClosed() || testObject == null) {
      return Optional.empty();
    }
    HealingHints hints = extractHints(testObject);
    if (!hasUsableHints(hints)) {
      return Optional.empty();
    }
    try {
      @SuppressWarnings("unchecked")
      Map<String, Object> evalResult = (Map<String, Object>) page.evaluate(
          BUILD_HEAL_CANDIDATE_JS,
          Map.of("hints", hints.toJsMap(), "minScore", DEFAULT_CONFIDENCE_THRESHOLD));
      return verifyAndBuildResult(evalResult, testObject, requireUnique,
          xpath -> page.locator("xpath=" + xpath));
    } catch (Exception ex) {
      log.debug("Self-healing root evaluation failed for object '{}': {}", testObject.getName(), ex.getMessage());
      return Optional.empty();
    }
  }

  /**
   * Attempts to heal a broken TestObject inside an active FrameLocator.
   */
  public Optional<HealingResult> attemptHealInFrame(FrameLocator frameLocator, TestObject testObject,
      boolean requireUnique) {
    if (frameLocator == null || testObject == null) {
      return Optional.empty();
    }
    HealingHints hints = extractHints(testObject);
    if (!hasUsableHints(hints)) {
      return Optional.empty();
    }
    try {
      @SuppressWarnings("unchecked")
      Map<String, Object> evalResult = (Map<String, Object>) frameLocator.locator(":root").evaluate(
          BUILD_HEAL_CANDIDATE_JS,
          Map.of("hints", hints.toJsMap(), "minScore", DEFAULT_CONFIDENCE_THRESHOLD));
      return verifyAndBuildResult(evalResult, testObject, requireUnique,
          xpath -> frameLocator.locator("xpath=" + xpath));
    } catch (Exception ex) {
      log.debug("Self-healing frame evaluation failed for object '{}': {}", testObject.getName(), ex.getMessage());
      return Optional.empty();
    }
  }

  private Optional<HealingResult> verifyAndBuildResult(
      Map<String, Object> evalResult,
      TestObject testObject,
      boolean requireUnique,
      java.util.function.Function<String, Locator> locatorFactory) {
    if (evalResult == null) {
      return Optional.empty();
    }
    Object xpathObj = evalResult.get("xpath");
    Object scoreObj = evalResult.get("score");
    Object reasonObj = evalResult.get("reason");
    if (!(xpathObj instanceof String healedXpath) || healedXpath.isBlank()) {
      return Optional.empty();
    }
    double score = scoreObj instanceof Number n ? n.doubleValue() : 0.0;
    if (score < DEFAULT_CONFIDENCE_THRESHOLD) {
      return Optional.empty();
    }

    Locator candidate = locatorFactory.apply(healedXpath);
    int count = candidate.count();
    if (count == 0 || (requireUnique && count > 1)) {
      log.debug("Self-healing candidate '{}' for '{}' rejected (matched {} elements, requireUnique={})",
          healedXpath, testObject.getName(), count, requireUnique);
      return Optional.empty();
    }

    String originalBroken = testObject.getLocators() != null && !testObject.getLocators().isEmpty()
        ? testObject.getLocators().stream()
            .filter(TestObjectLocator::isEnabled)
            .min(Comparator.comparingInt(TestObjectLocator::getPriority))
            .map(l -> l.getStrategy() + ": " + l.getValue())
            .orElse(testObject.getLocators().get(0).getStrategy() + ": " + testObject.getLocators().get(0).getValue())
        : testObject.getName();

    TestObjectLocator healedLoc = new TestObjectLocator(
        "healed-" + UUID.randomUUID().toString().substring(0, 8),
        LocatorStrategy.XPATH,
        healedXpath,
        1,
        true,
        false);

    String reason = reasonObj instanceof String r && !r.isBlank()
        ? r
        : "Matched DOM element via self-healing heuristics";

    log.info("Self-healed locator for '{}' ({}): [{}] -> [XPATH: {}] (confidence={})",
        testObject.getName(), testObject.getId(), originalBroken, healedXpath,
        String.format(Locale.ROOT, "%.2f", score));

    return Optional.of(new HealingResult(candidate, healedLoc, score, originalBroken, reason));
  }

  /**
   * Parses structural and semantic hints from all configured locators and object
   * name.
   */
  public HealingHints extractHints(TestObject testObject) {
    String tag = null;
    String id = null;
    String name = null;
    String testId = null;
    String ariaLabel = null;
    String placeholder = null;
    String title = null;
    String text = null;
    String role = null;
    String inputType = null;
    Set<String> classes = new LinkedHashSet<>();

    List<TestObjectLocator> locators = testObject.getLocators() != null ? testObject.getLocators() : List.of();
    for (TestObjectLocator loc : locators) {
      if (loc == null || loc.getValue() == null || loc.getValue().isBlank())
        continue;
      String val = loc.getValue().trim();
      LocatorStrategy strategy = loc.getStrategy();
      if (strategy == null)
        continue;

      switch (strategy) {
        case TEST_ID -> testId = firstNonBlank(testId, val);
        case LABEL -> ariaLabel = firstNonBlank(ariaLabel, val);
        case PLACEHOLDER -> placeholder = firstNonBlank(placeholder, val);
        case TEXT -> text = firstNonBlank(text, val);
        case ALT_TEXT -> title = firstNonBlank(title, val);
        case ROLE -> {
          Matcher m = ROLE_NAME_PATTERN.matcher(val);
          if (m.matches()) {
            role = firstNonBlank(role, m.group(1));
            text = firstNonBlank(text, m.group(2));
          }
        }
        case XPATH -> {
          Matcher tm = XPATH_TAG_PATTERN.matcher(val);
          if (tm.find() && !"*".equals(tm.group(1))) {
            tag = firstNonBlank(tag, tm.group(1).toLowerCase(Locale.ROOT));
          }
          Matcher am = ATTR_PATTERN.matcher(val);
          while (am.find()) {
            String attr = am.group(1).toLowerCase(Locale.ROOT);
            String attrVal = am.group(2);
            switch (attr) {
              case "id" -> id = firstNonBlank(id, attrVal);
              case "name" -> name = firstNonBlank(name, attrVal);
              case "data-testid", "data-test-id", "data-test", "data-qa", "data-cy" ->
                testId = firstNonBlank(testId, attrVal);
              case "aria-label" -> ariaLabel = firstNonBlank(ariaLabel, attrVal);
              case "placeholder" -> placeholder = firstNonBlank(placeholder, attrVal);
              case "title" -> title = firstNonBlank(title, attrVal);
              case "type" -> inputType = firstNonBlank(inputType, attrVal);
              case "role" -> role = firstNonBlank(role, attrVal);
              case "class" -> {
                for (String cls : attrVal.split("\\s+")) {
                  if (!cls.isBlank())
                    classes.add(cls);
                }
              }
              default -> {
              }
            }
          }
          Matcher txtM = XPATH_TEXT_PATTERN.matcher(val);
          if (txtM.find()) {
            text = firstNonBlank(text, txtM.group(1));
          }
          Matcher cTxtM = XPATH_CONTAINS_TEXT_PATTERN.matcher(val);
          if (cTxtM.find()) {
            text = firstNonBlank(text, cTxtM.group(1));
          }
        }
        case CSS -> {
          Matcher ctm = CSS_TAG_PATTERN.matcher(val);
          if (ctm.find()) {
            tag = firstNonBlank(tag, ctm.group(1).toLowerCase(Locale.ROOT));
          }
          Matcher idM = CSS_ID_PATTERN.matcher(val);
          if (idM.find()) {
            id = firstNonBlank(id, idM.group(1));
          }
          Matcher clsM = CSS_CLASS_PATTERN.matcher(val);
          while (clsM.find()) {
            classes.add(clsM.group(1));
          }
          Matcher cam = CSS_ATTR_PATTERN.matcher(val);
          while (cam.find()) {
            String attr = cam.group(1).toLowerCase(Locale.ROOT);
            String attrVal = cam.group(2);
            switch (attr) {
              case "id" -> id = firstNonBlank(id, attrVal);
              case "name" -> name = firstNonBlank(name, attrVal);
              case "data-testid", "data-test-id", "data-test" -> testId = firstNonBlank(testId, attrVal);
              case "aria-label" -> ariaLabel = firstNonBlank(ariaLabel, attrVal);
              case "placeholder" -> placeholder = firstNonBlank(placeholder, attrVal);
              case "title" -> title = firstNonBlank(title, attrVal);
              case "type" -> inputType = firstNonBlank(inputType, attrVal);
              default -> {
              }
            }
          }
        }
      }
    }

    return new HealingHints(
        tag, id, name, testId, ariaLabel, placeholder, title, text, role, inputType,
        new ArrayList<>(classes), testObject.getName());
  }

  private boolean hasUsableHints(HealingHints hints) {
    return nonBlank(hints.id()) || nonBlank(hints.name()) || nonBlank(hints.testId())
        || nonBlank(hints.ariaLabel()) || nonBlank(hints.placeholder()) || nonBlank(hints.title())
        || nonBlank(hints.text()) || nonBlank(hints.role())
        || (hints.classes() != null && !hints.classes().isEmpty())
        || nonBlank(hints.objectName());
  }

  private static String firstNonBlank(String current, String candidate) {
    return (current != null && !current.isBlank()) ? current
        : (candidate != null && !candidate.isBlank() ? candidate.trim() : null);
  }

  private static boolean nonBlank(String s) {
    return s != null && !s.isBlank();
  }

  private static final String BUILD_HEAL_CANDIDATE_JS = """
      (arg) => {
        const hints = arg.hints || {};
        const minScore = typeof arg.minScore === 'number' ? arg.minScore : 0.45;

        const norm = (v) => (v || '').toString().trim().toLowerCase().replace(/\\s+/g, ' ');
        const tokens = (v) => norm(v).split(/[^a-z0-9]+/).filter(t => t.length >= 2);
        const similarity = (a, b) => {
          const na = norm(a), nb = norm(b);
          if (!na || !nb) return 0;
          if (na === nb) return 1.0;
          if (na.includes(nb) || nb.includes(na)) return 0.8;
          const ta = new Set(tokens(na));
          const tb = new Set(tokens(nb));
          if (ta.size === 0 || tb.size === 0) return 0;
          let overlap = 0;
          for (const t of ta) { if (tb.has(t)) overlap++; }
          return overlap / Math.max(ta.size, tb.size);
        };

        const escapeXpathLiteral = (str) => {
          if (!str.includes("'")) return "'" + str + "'";
          if (!str.includes('"')) return '"' + str + '"';
          const parts = str.split("'");
          return "concat(" + parts.map((p, i) => (i > 0 ? ",\\"'\\"," : "") + "'" + p + "'").join("") + ")";
        };

        const isUniqueXpath = (xpath) => {
          try {
            const res = document.evaluate(xpath, document, null, XPathResult.ORDERED_NODE_SNAPSHOT_TYPE, null);
            return res.snapshotLength === 1;
          } catch (e) {
            return false;
          }
        };

        const buildStableXpath = (el) => {
          const tag = el.tagName.toLowerCase();
          const testId = el.getAttribute('data-testid') || el.getAttribute('data-test-id') || el.getAttribute('data-test');
          if (testId) {
            const xp = "//" + tag + "[@data-testid=" + escapeXpathLiteral(testId) + "]";
            if (isUniqueXpath(xp)) return xp;
          }
          if (el.id && !/^\\d+$/.test(el.id)) {
            const xp = "//" + tag + "[@id=" + escapeXpathLiteral(el.id) + "]";
            if (isUniqueXpath(xp)) return xp;
          }
          const name = el.getAttribute('name');
          if (name) {
            const xp = "//" + tag + "[@name=" + escapeXpathLiteral(name) + "]";
            if (isUniqueXpath(xp)) return xp;
          }
          const ariaLabel = el.getAttribute('aria-label');
          if (ariaLabel) {
            const xp = "//" + tag + "[@aria-label=" + escapeXpathLiteral(ariaLabel) + "]";
            if (isUniqueXpath(xp)) return xp;
          }
          const placeholder = el.getAttribute('placeholder');
          if (placeholder) {
            const xp = "//" + tag + "[@placeholder=" + escapeXpathLiteral(placeholder) + "]";
            if (isUniqueXpath(xp)) return xp;
          }
          const visText = (el.innerText || el.textContent || '').trim().replace(/\\s+/g, ' ');
          if (visText && visText.length <= 60) {
            const xp = "//" + tag + "[normalize-space(.)=" + escapeXpathLiteral(visText) + "]";
            if (isUniqueXpath(xp)) return xp;
          }
          const segs = [];
          let cur = el;
          while (cur && cur.nodeType === Node.ELEMENT_NODE && cur !== document.body) {
            if (cur.id && cur !== el) {
              const anchored = "//*[@id=" + escapeXpathLiteral(cur.id) + "]/" + segs.join("/");
              if (isUniqueXpath(anchored)) return anchored;
            }
            const curTag = cur.tagName.toLowerCase();
            let idx = 1;
            let sib = cur.previousElementSibling;
            while (sib) {
              if (sib.tagName.toLowerCase() === curTag) idx++;
              sib = sib.previousElementSibling;
            }
            segs.unshift(curTag + "[" + idx + "]");
            cur = cur.parentElement;
          }
          return "//" + segs.join("/");
        };

        const selector = hints.tag && /^[a-z][a-z0-9_-]*$/.test(hints.tag)
          ? hints.tag + ", button, a, input, select, textarea, [role], [data-testid]"
          : "button, a, input, select, textarea, [role], [data-testid], [aria-label], [id], [name]";

        const candidates = Array.from(document.querySelectorAll(selector));
        const seen = new Set();
        let best = null;

        for (const el of candidates) {
          if (seen.has(el)) continue;
          seen.add(el);
          if (!el.isConnected) continue;
          const style = window.getComputedStyle(el);
          if (style && (style.display === 'none' || style.visibility === 'hidden')) continue;

          let score = 0;
          const reasons = [];
          const elTag = el.tagName.toLowerCase();
          const elTestId = el.getAttribute('data-testid') || el.getAttribute('data-test-id') || el.getAttribute('data-test') || '';
          const elId = el.id || '';
          const elName = el.getAttribute('name') || '';
          const elAria = el.getAttribute('aria-label') || '';
          const elPlaceholder = el.getAttribute('placeholder') || '';
          const elTitle = el.getAttribute('title') || el.getAttribute('alt') || '';
          const elRole = el.getAttribute('role') || '';
          const elType = el.getAttribute('type') || '';
          const elText = (el.innerText || el.value || el.textContent || '').trim();

          if (hints.testId && elTestId) {
            const s = similarity(hints.testId, elTestId);
            if (s > 0.5) { score += 0.45 * s; reasons.push('testId'); }
          }
          if (hints.id && elId) {
            const s = similarity(hints.id, elId);
            if (s > 0.4) { score += 0.35 * s; reasons.push('id'); }
          }
          if (hints.name && elName) {
            const s = similarity(hints.name, elName);
            if (s > 0.4) { score += 0.30 * s; reasons.push('name'); }
          }
          if (hints.ariaLabel && elAria) {
            const s = similarity(hints.ariaLabel, elAria);
            if (s > 0.4) { score += 0.30 * s; reasons.push('aria-label'); }
          }
          if (hints.placeholder && elPlaceholder) {
            const s = similarity(hints.placeholder, elPlaceholder);
            if (s > 0.4) { score += 0.30 * s; reasons.push('placeholder'); }
          }
          if (hints.title && elTitle) {
            const s = similarity(hints.title, elTitle);
            if (s > 0.4) { score += 0.25 * s; reasons.push('title'); }
          }
          if (hints.text && elText) {
            const s = similarity(hints.text, elText);
            if (s > 0.4) { score += 0.35 * s; reasons.push('text'); }
          }
          if (hints.tag && elTag === norm(hints.tag)) {
            score += 0.15; reasons.push('tag');
          }
          if (hints.role && elRole && norm(hints.role) === norm(elRole)) {
            score += 0.15; reasons.push('role');
          }
          if (hints.inputType && elType && norm(hints.inputType) === norm(elType)) {
            score += 0.10; reasons.push('type');
          }
          if (Array.isArray(hints.classes) && hints.classes.length > 0 && el.classList && el.classList.length > 0) {
            const elClasses = Array.from(el.classList);
            let clsMatches = 0;
            for (const c of hints.classes) {
              if (elClasses.includes(c)) clsMatches++;
            }
            if (clsMatches > 0) {
              score += 0.15 * (clsMatches / hints.classes.length);
              reasons.push('class');
            }
          }
          if (hints.objectName) {
            const objTokens = tokens(hints.objectName.replace(/^(btn_|txt_|inp_|lnk_|cbo_|chk_)/i, ''));
            const elSignals = norm(elText + ' ' + elAria + ' ' + elPlaceholder + ' ' + elName + ' ' + elId);
            if (objTokens.length > 0 && elSignals) {
              let hits = 0;
              for (const t of objTokens) { if (elSignals.includes(t)) hits++; }
              if (hits > 0) {
                score += 0.20 * (hits / objTokens.length);
                reasons.push('objectName');
              }
            }
          }

          const boundedScore = Math.min(1.0, score);
          if (boundedScore >= minScore && (!best || boundedScore > best.score)) {
            best = { el, score: boundedScore, reasons };
          }
        }

        if (!best) return null;
        const xpath = buildStableXpath(best.el);
        return {
          xpath,
          score: Number(best.score.toFixed(3)),
          reason: 'Matched via ' + best.reasons.join(', ')
        };
      }
      """;
}
