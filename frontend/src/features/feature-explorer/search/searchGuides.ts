import { FeatureCategoryId, FeatureGuide } from '../types';

export interface GuideSearchResult {
  guide: FeatureGuide;
  score: number;
  matchedQuestion?: string;
}

const STOP_WORDS = new Set([
  'how',
  'do',
  'i',
  'a',
  'an',
  'the',
  'to',
  'in',
  'on',
  'of',
  'for',
  'is',
  'it',
  'can',
  'where',
  'what',
  'when',
  'my',
  'with',
]);

function tokenize(text: string): string[] {
  return text
    .toLowerCase()
    .replace(/[^a-z0-9\s]/g, ' ')
    .split(/\s+/)
    .filter((w) => w.length > 1 && !STOP_WORDS.has(w));
}

export function filterAndSearchGuides(
  guides: FeatureGuide[],
  query: string,
  selectedCategory: FeatureCategoryId | 'ALL'
): GuideSearchResult[] {
  const categoryFiltered =
    selectedCategory === 'ALL'
      ? guides
      : guides.filter((g) => g.categoryId === selectedCategory);

  const trimmed = query.trim().toLowerCase();
  if (!trimmed) {
    return categoryFiltered.map((guide) => ({ guide, score: 1 }));
  }

  // Exclude privileged/administrative phrases so compound queries like "admin console"
  // do not accidentally match normal-user "browser console" guides.
  const outOfScopePhrases = ['admin console', 'dev admin', 'admin dashboard', 'system operations'];
  if (outOfScopePhrases.some((phrase) => trimmed.includes(phrase))) {
    return [];
  }

  const tokens = tokenize(trimmed);
  const results: GuideSearchResult[] = [];

  for (const guide of categoryFiltered) {
    let score = 0;
    let matchedQuestion: string | undefined;

    const titleLower = guide.title.toLowerCase();
    const summaryLower = guide.plainSummary.toLowerCase();

    if (titleLower.includes(trimmed)) score += 100;
    if (summaryLower.includes(trimmed)) score += 50;

    for (const q of guide.commonQuestions) {
      if (q.toLowerCase().includes(trimmed)) {
        score += 80;
        matchedQuestion = q;
        break;
      }
    }

    const haystack = [
      titleLower,
      summaryLower,
      ...guide.searchKeywords.map((k) => k.toLowerCase()),
      ...guide.commonQuestions.map((q) => q.toLowerCase()),
      ...guide.steps.flatMap((s) => [
        s.title.toLowerCase(),
        s.instruction.toLowerCase(),
        s.whatToDo.toLowerCase(),
        ...s.callouts.map((c) => c.label.toLowerCase()),
      ]),
    ].join(' ');

    for (const token of tokens) {
      if (titleLower.includes(token)) score += 25;
      else if (guide.searchKeywords.some((k) => k.toLowerCase().includes(token))) score += 20;
      else if (haystack.includes(token)) score += 10;

      if (!matchedQuestion) {
        const qMatch = guide.commonQuestions.find((q) => q.toLowerCase().includes(token));
        if (qMatch) matchedQuestion = qMatch;
      }
    }

    if (score > 0) {
      results.push({ guide, score, matchedQuestion });
    }
  }

  return results.sort((a, b) => b.score - a.score);
}
