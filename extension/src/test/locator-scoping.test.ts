// @vitest-environment jsdom
import { describe, it, expect, beforeEach } from 'vitest';
import {
  computeXPath,
  computeCssSelector,
  evaluateSelectorMatch,
  generateLocatorCandidates,
} from '../content/locator-engine';

describe('Locator Engine — Duplicate IDs, Substring Text & Ancestor Scoping', () => {
  beforeEach(() => {
    document.body.innerHTML = `
      <ul id="menu">
        <li class="nav-item dropdown">
          <a id="dropdownMenuButton" role="button">Establishment</a>
        </li>
        <li class="nav-item dropdown">
          <a id="dropdownMenuButton" role="button">Member</a>
        </li>
        <li class="nav-item dropdown">
          <a id="dropdownMenuButton" role="button">VDR Member Beneficiary</a>
        </li>
      </ul>
    `;
  });

  it('generates ancestor-scoped XPath and CSS when id is duplicated across navbar items', () => {
    const memberLink = Array.from(document.querySelectorAll('a')).find(
      (a) => a.textContent?.trim() === 'Member',
    )!;
    expect(memberLink).toBeTruthy();

    const xpath = computeXPath(memberLink);
    expect(xpath).toBeTruthy();
    expect(evaluateSelectorMatch('XPATH', xpath, memberLink)).toMatchObject({
      matchCount: 1,
      isUnique: true,
      matchesTarget: true,
    });

    const css = computeCssSelector(memberLink);
    expect(css).toBeTruthy();
    expect(css).not.toBe('#dropdownMenuButton');
    expect(evaluateSelectorMatch('CSS', css, memberLink)).toMatchObject({
      matchCount: 1,
      isUnique: true,
      matchesTarget: true,
    });
  });

  it('counts TEXT substring matches so Web Spy does not falsely mark substring-ambiguous text as unique', () => {
    const memberLink = Array.from(document.querySelectorAll('a')).find(
      (a) => a.textContent?.trim() === 'Member',
    )!;

    const textEval = evaluateSelectorMatch('TEXT', 'Member', memberLink);
    expect(textEval.matchCount).toBe(2);
    expect(textEval.isUnique).toBe(false);

    const candidates = generateLocatorCandidates(memberLink, {
      tagName: 'a',
      id: 'dropdownMenuButton',
      role: 'button',
      textPreview: 'Member',
      sensitive: false,
      archetype: 'UNKNOWN',
    } as any);
    expect(candidates[0].isUnique).toBe(true);
    expect(['XPATH', 'CSS']).toContain(candidates[0].strategy);
  });
});
